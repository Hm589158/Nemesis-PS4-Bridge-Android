package com.nemesisbridge.ps4

import com.nemesisbridge.common.OperationLog
import com.nemesisbridge.common.SaveFormatException
import com.nemesisbridge.common.sha256Hex
import java.io.ByteArrayInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

enum class SourceKind { SINGLE_FILE, APOLLO_ZIP, FOLDER }

/** One file of the PS4 save, exactly as imported. */
class BundleEntry(val path: String, val data: ByteArray, val modifiedTime: Long? = null) {
    val name: String get() = path.substringAfterLast('/')
    val sha256: String by lazy { data.sha256Hex() }
    val isSystemMetadata: Boolean get() = path.split('/').any { it.equals("sce_sys", ignoreCase = true) }
}

/**
 * A PS4 save as handed over by Apollo Save Tool: one data file (SYSTEM.DAT) plus, when available, the rest
 * of the save folder (sce_sys/param.sfo, icons, ...). All entries are kept byte for byte.
 */
class Ps4SaveBundle(
    val sourceName: String,
    val sourceKind: SourceKind,
    val entries: List<BundleEntry>,
    val mainEntryPath: String,
    val paramSfo: ParamSfo?,
    val apolloHints: ApolloHints,
) {
    val main: BundleEntry get() = entries.first { it.path == mainEntryPath }
    val others: List<BundleEntry> get() = entries.filter { it.path != mainEntryPath }
    val titleId: String? get() = paramSfo?.titleId ?: apolloHints.titleId
    val saveDirectory: String? get() = paramSfo?.saveDirectory ?: apolloHints.saveDirectory
}

/** Values recovered from Apollo's file naming, used when param.sfo is not part of the import. */
data class ApolloHints(val titleId: String? = null, val saveDirectory: String? = null, val userId: String? = null)

object KnownTitles {
    /** Title ids for which a checksum script exists in the Apollo patch database. */
    val SHADOW_OF_WAR: Map<String, String> = mapOf("CUSA04402" to "Middle-earth: Shadow of War (Apollo patch DB)")
    const val MAIN_FILE = "SYSTEM.DAT"
}

class Ps4SaveHandler(private val log: OperationLog = OperationLog.NONE) {
    companion object {
        private const val TAG = "PS4SaveHandler"
        const val MAX_TOTAL_BYTES = 256L * 1024 * 1024
        const val MAX_ENTRIES = 512
        private val APOLLO_ZIP_NAME = Regex("^(CUSA\\d{5})-(.+?)_\\d{4}-\\d{2}-\\d{2}_\\d{6}\\.zip$", RegexOption.IGNORE_CASE)
        private val APOLLO_FOLDER = Regex("(?:^|/)([0-9a-fA-F]{8})/(CUSA\\d{5})_([^/]+)/", RegexOption.IGNORE_CASE)
    }

    /** A single decrypted file, e.g. SYSTEM.DAT exported with Apollo's "Decrypt save file". */
    fun openSingleFile(name: String, data: ByteArray, sourcePath: String? = null): Ps4SaveBundle {
        checkSize(data.size.toLong())
        val hints = sourcePath?.let { folderHints(it) } ?: ApolloHints()
        log.info(TAG, "Opened single file $name (${data.size} bytes)")
        return Ps4SaveBundle(name, SourceKind.SINGLE_FILE, listOf(BundleEntry(name, data)), name, null, hints)
    }

    /** A zip created by Apollo's "Export save to Zip" (or any zip of a decrypted save folder). */
    fun openZip(name: String, zipData: ByteArray): Ps4SaveBundle {
        checkSize(zipData.size.toLong())
        val entries = mutableListOf<BundleEntry>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(zipData)).use { zin ->
            while (true) {
                val e: ZipEntry = zin.nextEntry ?: break
                if (e.isDirectory) continue
                val path = safePath(e.name)
                if (entries.any { it.path.equals(path, ignoreCase = true) }) {
                    throw SaveFormatException("ZIP_DUPLICATE", "Zip contains $path twice")
                }
                val bytes = zin.readBytes()
                total += bytes.size
                checkSize(total)
                if (entries.size >= MAX_ENTRIES) throw SaveFormatException("ZIP_TOO_MANY", "Zip has too many entries")
                entries += BundleEntry(path, bytes, e.time.takeIf { it > 0 })
            }
        }
        if (entries.isEmpty()) throw SaveFormatException("ZIP_EMPTY", "Zip is empty or not a zip file")
        val hints = APOLLO_ZIP_NAME.find(name)?.let { ApolloHints(it.groupValues[1].uppercase(), it.groupValues[2]) } ?: ApolloHints()
        log.info(TAG, "Opened zip $name: ${entries.size} entries, $total bytes")
        return assemble(name, SourceKind.APOLLO_ZIP, entries, hints)
    }

    /** A folder chosen with the system picker; [files] are (relative path, bytes). */
    fun openFolder(name: String, files: List<Pair<String, ByteArray>>): Ps4SaveBundle {
        var total = 0L
        val entries = files.map { (p, d) ->
            total += d.size
            checkSize(total)
            BundleEntry(safePath(p), d)
        }
        if (entries.size > MAX_ENTRIES) throw SaveFormatException("FOLDER_TOO_MANY", "Folder has too many files")
        if (entries.isEmpty()) throw SaveFormatException("FOLDER_EMPTY", "Folder is empty")
        log.info(TAG, "Opened folder $name: ${entries.size} files, $total bytes")
        return assemble(name, SourceKind.FOLDER, entries, folderHints("$name/"))
    }

    private fun assemble(name: String, kind: SourceKind, entries: List<BundleEntry>, hints: ApolloHints): Ps4SaveBundle {
        val candidates = entries.filter { it.name.equals(KnownTitles.MAIN_FILE, ignoreCase = true) && !it.isSystemMetadata }
        val main = when (candidates.size) {
            1 -> candidates[0]
            0 -> throw SaveFormatException(
                "NO_SYSTEM_DAT",
                "No ${KnownTitles.MAIN_FILE} found. Files: ${entries.take(10).joinToString { it.path }}",
            )
            else -> throw SaveFormatException(
                "MULTIPLE_SYSTEM_DAT",
                "More than one save folder in this import (${candidates.joinToString { it.path }}). Import one save at a time.",
            )
        }
        val folder = main.path.substringBeforeLast('/', "")
        val sfoPath = (if (folder.isEmpty()) "" else "$folder/") + "sce_sys/param.sfo"
        val sfoEntry = entries.firstOrNull { it.path.equals(sfoPath, ignoreCase = true) }
        val sfo = sfoEntry?.let {
            try {
                ParamSfo.parse(it.data)
            } catch (e: SaveFormatException) {
                log.warn(TAG, "param.sfo present but unreadable: ${e.message}. It is still preserved byte for byte.")
                null
            }
        }
        if (sfo == null && sfoEntry == null) log.warn(TAG, "No sce_sys/param.sfo next to ${main.path}")
        sfo?.let { log.info(TAG, "param.sfo: TITLE_ID=${it.titleId} DIR=${it.saveDirectory} TITLE=${it.mainTitle}") }
        return Ps4SaveBundle(name, kind, entries, main.path, sfo, hints)
    }

    private fun folderHints(path: String): ApolloHints {
        val m = APOLLO_FOLDER.find(path.replace('\\', '/')) ?: return ApolloHints()
        return ApolloHints(m.groupValues[2].uppercase(), m.groupValues[3], m.groupValues[1].lowercase())
    }

    private fun safePath(raw: String): String {
        val p = raw.replace('\\', '/').trimStart('/')
        if (p.isEmpty() || p.split('/').any { it == ".." } || p.contains('\u0000')) {
            throw SaveFormatException("UNSAFE_PATH", "Refusing unsafe entry name: $raw")
        }
        return p
    }

    private fun checkSize(total: Long) {
        if (total > MAX_TOTAL_BYTES) throw SaveFormatException("TOO_LARGE", "Input is larger than ${MAX_TOTAL_BYTES / (1024 * 1024)} MB")
    }
}
