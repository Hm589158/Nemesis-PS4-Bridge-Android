package com.nemesisbridge.backup

import com.nemesisbridge.common.OperationLog
import com.nemesisbridge.common.SaveFormatException
import com.nemesisbridge.common.sha256Hex
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Properties
import java.util.TimeZone

data class BackupRecord(
    val id: String,
    val label: String,
    val originalName: String,
    val createdMillis: Long,
    val size: Long,
    val sha256: String,
    val dataFile: File,
)

/**
 * Write-once backups of original inputs. Every backup is a new directory; existing files are never
 * opened for writing. The SHA-256 is stored in a manifest and re-checked after writing and before restore.
 */
class BackupManager(private val root: File, private val log: OperationLog = OperationLog.NONE, private val clock: () -> Long = System::currentTimeMillis) {
    private companion object {
        const val TAG = "BackupManager"
        const val MANIFEST = "manifest.properties"
        const val DATA = "original.bin"
    }

    fun create(originalName: String, data: ByteArray, label: String = "original"): BackupRecord {
        if (!root.isDirectory && !root.mkdirs()) throw SaveFormatException("BACKUP_DIR", "Cannot create backup folder $root")
        val sha = data.sha256Hex()
        existing(sha)?.let {
            log.info(TAG, "Backup of $originalName already exists (${it.id}); not duplicated")
            return it
        }
        val now = clock()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(now))
        var dir = File(root, "$stamp-${sha.take(12)}")
        var n = 1
        while (dir.exists()) dir = File(root, "$stamp-${sha.take(12)}-${n++}")
        if (!dir.mkdirs()) throw SaveFormatException("BACKUP_DIR", "Cannot create $dir")

        val dataFile = File(dir, DATA)
        writeNew(dataFile, data)
        val check = dataFile.readBytes().sha256Hex()
        if (check != sha) {
            throw SaveFormatException("BACKUP_VERIFY", "Backup verification failed for $originalName (hash mismatch)")
        }
        val props = Properties().apply {
            setProperty("id", dir.name)
            setProperty("label", label)
            setProperty("originalName", originalName)
            setProperty("created", now.toString())
            setProperty("size", data.size.toString())
            setProperty("sha256", sha)
        }
        FileOutputStream(File(dir, MANIFEST).also { if (it.exists()) error("manifest exists") }).use { props.store(it, "Nemesis PS4 Bridge backup") }
        dir.setWritable(false, false)
        dataFile.setWritable(false, false)
        log.success(TAG, "Backup ${dir.name} created for $originalName (${data.size} bytes, sha256 ${sha.take(16)}…)")
        return BackupRecord(dir.name, label, originalName, now, data.size.toLong(), sha, dataFile)
    }

    fun list(): List<BackupRecord> =
        (root.listFiles()?.filter { it.isDirectory } ?: emptyList())
            .mapNotNull { read(it) }
            .sortedByDescending { it.createdMillis }

    /** Returns the backed-up bytes after checking them against the manifest hash. */
    fun load(id: String): ByteArray {
        val rec = list().firstOrNull { it.id == id } ?: throw SaveFormatException("BACKUP_MISSING", "Backup $id not found")
        val data = rec.dataFile.readBytes()
        if (data.sha256Hex() != rec.sha256) throw SaveFormatException("BACKUP_CORRUPT", "Backup $id does not match its recorded SHA-256")
        return data
    }

    private fun existing(sha: String) = list().firstOrNull { it.sha256 == sha && it.dataFile.isFile }

    private fun read(dir: File): BackupRecord? {
        val m = File(dir, MANIFEST)
        if (!m.isFile) return null
        val p = Properties().apply { m.inputStream().use { load(it) } }
        return BackupRecord(
            id = p.getProperty("id") ?: dir.name,
            label = p.getProperty("label") ?: "",
            originalName = p.getProperty("originalName") ?: "",
            createdMillis = p.getProperty("created")?.toLongOrNull() ?: 0L,
            size = p.getProperty("size")?.toLongOrNull() ?: 0L,
            sha256 = p.getProperty("sha256") ?: return null,
            dataFile = File(dir, DATA),
        )
    }

    private fun writeNew(file: File, data: ByteArray) {
        if (!file.createNewFile()) throw SaveFormatException("BACKUP_EXISTS", "Refusing to overwrite $file")
        FileOutputStream(file).use { out ->
            out.write(data)
            out.fd.sync()
        }
    }
}
