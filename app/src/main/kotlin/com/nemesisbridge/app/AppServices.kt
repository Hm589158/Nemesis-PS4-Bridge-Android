package com.nemesisbridge.app

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.edit
import androidx.documentfile.provider.DocumentFile
import com.nemesisbridge.common.LogEntry
import com.nemesisbridge.common.MemoryLog
import com.nemesisbridge.common.SaveFormatException
import com.nemesisbridge.common.sha256Hex
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Operation log kept in memory for the Logs screen and appended to a private file. */
class AppLog(private val file: File) : MemoryLog() {
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    override fun onEntry(entry: LogEntry) {
        _entries.value = snapshot()
        runCatching {
            file.parentFile?.mkdirs()
            file.appendText(format(entry) + "\n")
        }
    }

    fun format(e: LogEntry) = "${fmt.format(Date(e.timestampMillis))} [${e.level}] ${e.module}: ${e.message}"

    fun exportText(): String = snapshot().joinToString("\n") { format(it) }

    fun clearAll() {
        clear()
        _entries.value = emptyList()
        runCatching { file.delete() }
    }
}

data class PickedFile(val name: String, val data: ByteArray, val uri: Uri)

/** Storage Access Framework helpers. Reads are bounded; writes go to new documents only. */
class SafIo(private val context: Context) {
    private val resolver: ContentResolver get() = context.contentResolver

    companion object {
        const val MAX_FILE_BYTES = 256L * 1024 * 1024
        const val MAX_FOLDER_FILES = 512
    }

    fun displayName(uri: Uri): String =
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"

    fun read(uri: Uri): PickedFile {
        val size = resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
        }
        if (size != null && size > MAX_FILE_BYTES) throw SaveFormatException("TOO_LARGE", "File is larger than 256 MB")
        val data = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw SaveFormatException("READ_FAILED", "Cannot open the selected file")
        return PickedFile(displayName(uri), data, uri)
    }

    /** Reads every file below a picked folder as (relative path, bytes). */
    fun readTree(treeUri: Uri): Pair<String, List<Pair<String, ByteArray>>> {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: throw SaveFormatException("READ_FAILED", "Cannot open the folder")
        val out = mutableListOf<Pair<String, ByteArray>>()
        fun walk(dir: DocumentFile, prefix: String, depth: Int) {
            if (depth > 6) return
            for (f in dir.listFiles()) {
                val name = f.name ?: continue
                if (f.isDirectory) walk(f, "$prefix$name/", depth + 1)
                else if (f.isFile) {
                    if (out.size >= MAX_FOLDER_FILES) throw SaveFormatException("FOLDER_TOO_MANY", "Folder has too many files")
                    if (f.length() > MAX_FILE_BYTES) throw SaveFormatException("TOO_LARGE", "$name is larger than 256 MB")
                    val bytes = resolver.openInputStream(f.uri)?.use { it.readBytes() } ?: continue
                    out += "$prefix$name" to bytes
                }
            }
        }
        walk(root, "", 0)
        return (root.name ?: "folder") to out
    }

    /**
     * Writes [data] to a document the user just created, then reads it back and compares hashes.
     * The target is always a new document from ACTION_CREATE_DOCUMENT; [forbidden] are the source documents.
     */
    fun writeVerified(target: Uri, data: ByteArray, forbidden: Collection<Uri> = emptyList()) {
        if (target in forbidden) throw SaveFormatException("OVERWRITE_REFUSED", "Refusing to overwrite the original file")
        resolver.openOutputStream(target, "wt")?.use { it.write(data) }
            ?: throw SaveFormatException("WRITE_FAILED", "Cannot write to the selected location")
        val back = resolver.openInputStream(target)?.use { it.readBytes() }
            ?: throw SaveFormatException("WRITE_VERIFY", "Cannot read back the written file")
        if (back.sha256Hex() != data.sha256Hex()) throw SaveFormatException("WRITE_VERIFY", "Written file does not match (storage error)")
    }
}

/** User settings (SharedPreferences, excluded from backup). */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var editorUrl: String
        get() = prefs.getString("editorUrl", DEFAULT_EDITOR_URL) ?: DEFAULT_EDITOR_URL
        set(v) = prefs.edit { putString("editorUrl", v) }

    var pcUserIdHex: String
        get() = prefs.getString("pcUserId", "00000000") ?: "00000000"
        set(v) = prefs.edit { putString("pcUserId", v) }

    var apolloUserIdHex: String
        get() = prefs.getString("apolloUserId", "") ?: ""
        set(v) = prefs.edit { putString("apolloUserId", v) }

    companion object {
        const val DEFAULT_EDITOR_URL = "https://shadow.systemfailu.re/"
    }
}
