package com.nemesisbridge.exporter

import com.nemesisbridge.checksum.ShadowOfWarPs4Checksum
import com.nemesisbridge.common.OperationLog
import com.nemesisbridge.common.SaveFormatException
import com.nemesisbridge.common.firstDifference
import com.nemesisbridge.common.hex32
import com.nemesisbridge.common.sha256Hex
import com.nemesisbridge.ps4.KnownTitles
import com.nemesisbridge.ps4.Ps4SaveBundle
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ExportArtifact(val fileName: String, val mimeType: String, val data: ByteArray, val description: String) {
    val sha256: String get() = data.sha256Hex()
}

data class Ps4ExportResult(
    val systemDat: ExportArtifact,
    /** Zip with the same layout as the import, every other entry byte-identical. Null for single-file imports. */
    val zip: ExportArtifact?,
    /** Where Apollo's "Import decrypted save file" looks for the file on the console. */
    val apolloImportPath: String,
    val checksum: Long,
)

/**
 * Builds the files that go back to the PS4. Nothing is written to storage here: the caller receives bytes
 * that have already been re-read and verified, and decides where to save them (always a new file).
 */
class SaveExporter(private val log: OperationLog = OperationLog.NONE) {
    private companion object { const val TAG = "SaveExporter" }

    /**
     * @param plaintext the SAVE container to store (e.g. returned by the editor), already validated by the parser.
     */
    fun buildPs4(bundle: Ps4SaveBundle, plaintext: ByteArray, apolloUserId: String? = null): Ps4ExportResult {
        val systemDat = ShadowOfWarPs4Checksum.apply(plaintext)

        // 1. The checksum must verify on the bytes we hand out.
        val verify = ShadowOfWarPs4Checksum.verify(systemDat)
        if (!verify.matches) throw SaveFormatException("EXPORT_CHECKSUM", "Checksum self-check failed: ${verify.detail}")
        // 2. Only the 4 checksum bytes may differ from the content we were given.
        val sameOutsideChecksum = systemDat.size == plaintext.size &&
            firstDifference(plaintext.copyOfRange(0, 8), systemDat.copyOfRange(0, 8)) == -1 &&
            firstDifference(plaintext.copyOfRange(12, plaintext.size), systemDat.copyOfRange(12, systemDat.size)) == -1
        if (!sameOutsideChecksum) {
            throw SaveFormatException("EXPORT_INTEGRITY", "Checksum update changed bytes outside offset 0x08..0x0B")
        }
        log.success(TAG, "SYSTEM.DAT rebuilt: ${systemDat.size} bytes, checksum ${verify.computed.hex32()} verified")

        val mainName = bundle.main.name.ifBlank { KnownTitles.MAIN_FILE }
        val sysArtifact = ExportArtifact(mainName, "application/octet-stream", systemDat, "Decrypted SYSTEM.DAT for Apollo 'Import decrypted save file'")
        val zip = if (bundle.entries.size > 1) buildZip(bundle, systemDat) else null
        return Ps4ExportResult(sysArtifact, zip, apolloImportPath(bundle, apolloUserId), verify.computed)
    }

    private fun buildZip(bundle: Ps4SaveBundle, newMain: ByteArray): ExportArtifact {
        val bos = ByteArrayOutputStream(newMain.size + 64 * 1024)
        ZipOutputStream(bos).use { zout ->
            for (e in bundle.entries) {
                val entry = ZipEntry(e.path)
                e.modifiedTime?.let { entry.time = it }
                zout.putNextEntry(entry)
                zout.write(if (e.path == bundle.mainEntryPath) newMain else e.data)
                zout.closeEntry()
            }
        }
        val zipBytes = bos.toByteArray()

        // Re-read the archive and compare every entry with what it must contain.
        val seen = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                seen[e.name] = zin.readBytes().sha256Hex()
            }
        }
        for (e in bundle.entries) {
            val expected = if (e.path == bundle.mainEntryPath) newMain.sha256Hex() else e.sha256
            if (seen[e.path] != expected) throw SaveFormatException("EXPORT_ZIP_VERIFY", "Zip verification failed for ${e.path}")
        }
        if (seen.size != bundle.entries.size) throw SaveFormatException("EXPORT_ZIP_VERIFY", "Zip entry count mismatch")
        log.success(TAG, "Zip rebuilt: ${bundle.entries.size} entries verified; ${bundle.others.size} files (incl. sce_sys) byte-identical to the original")

        val title = bundle.titleId ?: "PS4"
        val dir = bundle.saveDirectory ?: "SAVE"
        return ExportArtifact("$title-$dir-nemesis-bridge.zip", "application/zip", zipBytes, "Full save folder, same layout as the Apollo export")
    }

    fun apolloImportPath(bundle: Ps4SaveBundle, apolloUserId: String?): String {
        val user = apolloUserId?.takeIf { it.matches(Regex("[0-9a-fA-F]{8}")) }?.lowercase() ?: bundle.apolloHints.userId ?: "<user id>"
        val title = bundle.titleId ?: "<TITLE_ID>"
        val dir = bundle.saveDirectory ?: "<SAVE_DIR>"
        return "/data/apollo/$user/${title}_$dir/${bundle.main.name}"
    }
}
