package com.nemesisbridge.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nemesisbridge.backup.BackupManager
import com.nemesisbridge.backup.BackupRecord
import com.nemesisbridge.bridge.BuildOptions
import com.nemesisbridge.bridge.EditedSave
import com.nemesisbridge.bridge.EditorPackage
import com.nemesisbridge.bridge.FinalBuild
import com.nemesisbridge.bridge.ImportKind
import com.nemesisbridge.bridge.NemesisBridge
import com.nemesisbridge.bridge.PcImport
import com.nemesisbridge.bridge.PcToPs4Options
import com.nemesisbridge.bridge.Ps4Analysis
import com.nemesisbridge.common.SaveFormatException
import com.nemesisbridge.exporter.ExportArtifact
import com.nemesisbridge.pc.PcSaveWrapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** A string resource reference used as a message argument, resolved in the UI's (localized) context. */
data class Res(val id: Int)

/** A localized message: [res] with [args]; [Res] arguments are resolved too. Engine details stay as given. */
data class UserMessage(val res: Int, val args: List<Any> = emptyList(), val isError: Boolean = false, val id: Long = System.nanoTime())

data class UiState(
    val busy: Boolean = false,
    val analysis: Ps4Analysis? = null,
    val sourceUris: List<Uri> = emptyList(),
    val editorPackage: EditorPackage? = null,
    val savedEditorFiles: Set<String> = emptySet(),
    val edited: EditedSave? = null,
    val build: FinalBuild? = null,
    val savedOutputs: Set<String> = emptySet(),
    val buildOptions: BuildOptions = BuildOptions(),
    val backups: List<BackupRecord> = emptyList(),
    val message: UserMessage? = null,
    val editorUrl: String = Settings.DEFAULT_EDITOR_URL,
    val pcUserIdHex: String = "00000000",
    val apolloUserIdHex: String = "",
    // PC -> PS4 conversion
    val pcImport: PcImport? = null,
    val pcUseTarget: Boolean = true,
    val pcOptions: PcToPs4Options = PcToPs4Options(),
    val pcBuild: FinalBuild? = null,
    val savedPcOutputs: Set<String> = emptySet(),
)

/** Which flow a saved file belongs to (for the "saved" markers). */
enum class SaveTarget { EDITOR, PS4_OUTPUT, PC_TO_PS4 }

/** User-facing explanations for the engine errors people actually hit; the English technical text stays in the log. */
private val ERROR_TEXT: Map<String, Int> = mapOf(
    "NO_SAVE" to R.string.err_no_save,
    "NO_EDIT" to R.string.err_no_edit,
    "NO_PC_SAVE" to R.string.err_no_pc_save,
    "BAD_ID" to R.string.err_bad_id,
    "NOT_DECRYPTED" to R.string.err_not_decrypted,
    "NO_SYSTEM_DAT" to R.string.err_no_system_dat,
    "MULTIPLE_SYSTEM_DAT" to R.string.err_multiple_system_dat,
    "SOM3_WRONG_ID" to R.string.err_wrong_id,
    "EDITED_UNKNOWN" to R.string.err_edited_unknown,
    "EDITED_STRUCTURE" to R.string.err_edited_structure,
    "STRUCTURAL_CHANGES" to R.string.err_structural,
    "NOT_CONVERTIBLE" to R.string.err_not_convertible,
    "OVERWRITE_REFUSED" to R.string.err_overwrite,
    "TOO_LARGE" to R.string.err_too_large,
    "ZIP_EMPTY" to R.string.err_zip,
    "READ_FAILED" to R.string.err_read,
    "WRITE_FAILED" to R.string.err_write,
    "WRITE_VERIFY" to R.string.err_write,
    "NOT_PC_SAVE" to R.string.err_not_pc_save,
    "OUTPUT_MISMATCH" to R.string.err_output,
    "OUTPUT_INVALID" to R.string.err_output,
)

class BridgeViewModel(app: Application) : AndroidViewModel(app) {
    private val TAG = "App"
    val log = AppLog(File(app.filesDir, "logs/operations.log"))
    private val backupManager = BackupManager(File(app.filesDir, "backups"), log)
    private val bridge = NemesisBridge(log, backupManager)
    private val io = SafIo(app)
    private val settings = Settings(app)

    private val _state = MutableStateFlow(
        UiState(editorUrl = settings.editorUrl, pcUserIdHex = settings.pcUserIdHex, apolloUserIdHex = settings.apolloUserIdHex),
    )
    val state: StateFlow<UiState> = _state

    init {
        refreshBackups()
        log.info(TAG, "Session started. All processing is local; this app has no internet permission.")
    }

    private fun run(action: Int, block: suspend () -> Unit) {
        val actionName = getApplication<Application>().resources.getResourceEntryName(action)
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.Default) { block() }
            } catch (e: SaveFormatException) {
                log.error(TAG, "$actionName failed: ${e.message}")
                val detail: Any = ERROR_TEXT[e.code]?.let { Res(it) } ?: (e.message ?: e.code)
                notify(UserMessage(R.string.msg_failed, listOf(Res(action), detail), true))
            } catch (e: Exception) {
                log.error(TAG, "$actionName failed unexpectedly: ${e::class.simpleName}: ${e.message}")
                notify(UserMessage(R.string.msg_failed, listOf(Res(action), e.message ?: e::class.simpleName.orEmpty()), true))
            } catch (e: OutOfMemoryError) {
                log.error(TAG, "$actionName failed: not enough memory")
                notify(UserMessage(R.string.msg_out_of_memory, listOf(Res(action)), true))
            } finally {
                _state.update { it.copy(busy = false) }
                refreshBackups()
            }
        }
    }

    private fun notify(message: UserMessage) = _state.update { it.copy(message = message) }
    fun consumeMessage() = _state.update { it.copy(message = null) }

    private fun refreshBackups() {
        val list = runCatching { backupManager.list() }.getOrDefault(emptyList())
        _state.update { it.copy(backups = list) }
    }

    // ------------------------------------------------------------------ import

    fun importFile(uri: Uri) = run(R.string.action_import) {
        val f = io.read(uri)
        val isZip = f.data.size >= 4 && f.data[0] == 'P'.code.toByte() && f.data[1] == 'K'.code.toByte() &&
            f.data[2] == 3.toByte() && f.data[3] == 4.toByte()
        log.info(TAG, "Importing ${f.name} (${f.data.size} bytes) as ${if (isZip) "zip" else "single file"}")
        val analysis = bridge.importPs4(f.name, f.data, if (isZip) ImportKind.ZIP else ImportKind.SINGLE_FILE, uri.path)
        newSession(analysis, listOf(uri))
    }

    fun importFolder(treeUri: Uri) = run(R.string.action_import_folder) {
        val (name, files) = io.readTree(treeUri)
        log.info(TAG, "Importing folder $name (${files.size} files)")
        newSession(bridge.importPs4Folder(name, files), listOf(treeUri))
    }

    private fun newSession(analysis: Ps4Analysis, uris: List<Uri>) {
        _state.update {
            it.copy(analysis = analysis, sourceUris = uris, editorPackage = null, savedEditorFiles = emptySet(), edited = null, build = null, savedOutputs = emptySet())
        }
        notify(if (analysis.canConvert) UserMessage(R.string.msg_ready_for_editor) else UserMessage(R.string.msg_problems_found, isError = true))
    }

    fun resetSession() {
        _state.update { it.copy(analysis = null, sourceUris = emptyList(), editorPackage = null, savedEditorFiles = emptySet(), edited = null, build = null, savedOutputs = emptySet()) }
        log.info(TAG, "Session cleared (backups are kept)")
    }

    // ------------------------------------------------------------------ editor bridge

    fun setPcUserId(hex: String) {
        val clean = hex.filter { it.isLetterOrDigit() }.take(8)
        settings.pcUserIdHex = clean
        _state.update { it.copy(pcUserIdHex = clean, editorPackage = null, savedEditorFiles = emptySet()) }
    }

    fun setEditorUrl(url: String) {
        settings.editorUrl = url.trim()
        _state.update { it.copy(editorUrl = url.trim()) }
    }

    fun setApolloUserId(hex: String) {
        val clean = hex.filter { it.isLetterOrDigit() }.take(8)
        settings.apolloUserIdHex = clean
        _state.update { it.copy(apolloUserIdHex = clean, buildOptions = it.buildOptions.copy(apolloUserId = clean.ifBlank { null })) }
    }

    fun prepareEditorFiles() = run(R.string.action_prepare) {
        val analysis = _state.value.analysis ?: throw SaveFormatException("NO_SAVE", "Import a PS4 save first")
        val id = PcSaveWrapper.parseUserId(_state.value.pcUserIdHex)
            ?: throw SaveFormatException("BAD_ID", "PC user id must be up to 8 hex digits")
        val pkg = bridge.exportForEditor(analysis, id)
        _state.update { it.copy(editorPackage = pkg, savedEditorFiles = emptySet()) }
        notify(UserMessage(R.string.msg_editor_ready, listOf(pkg.pcSave.fileName)))
    }

    fun saveArtifact(artifact: ExportArtifact, target: Uri, kind: SaveTarget) = run(R.string.action_save) {
        io.writeVerified(target, artifact.data, _state.value.sourceUris)
        log.success(TAG, "Saved ${artifact.fileName} (${artifact.data.size} bytes, sha256 ${artifact.sha256.take(16)}…) and verified the written copy")
        _state.update {
            when (kind) {
                SaveTarget.EDITOR -> it.copy(savedEditorFiles = it.savedEditorFiles + artifact.fileName)
                SaveTarget.PS4_OUTPUT -> it.copy(savedOutputs = it.savedOutputs + artifact.fileName)
                SaveTarget.PC_TO_PS4 -> it.copy(savedPcOutputs = it.savedPcOutputs + artifact.fileName)
            }
        }
        notify(UserMessage(R.string.msg_saved, listOf(io.displayName(target))))
    }

    // ------------------------------------------------------------------ restore & export

    fun importEdited(uri: Uri) = run(R.string.action_import_edited) {
        val analysis = _state.value.analysis ?: throw SaveFormatException("NO_SAVE", "Import the original PS4 save first")
        val f = io.read(uri)
        val extra = listOfNotNull(PcSaveWrapper.parseUserId(_state.value.pcUserIdHex), _state.value.editorPackage?.userId)
        val edited = bridge.importEdited(analysis, f.name, f.data, extra)
        _state.update { it.copy(edited = edited, build = null, savedOutputs = emptySet()) }
        notify(
            when {
                edited.diff.identical -> UserMessage(R.string.msg_no_changes)
                edited.diff.hasStructuralChanges -> UserMessage(R.string.msg_structural, isError = true)
                else -> UserMessage(R.string.msg_changes_found, listOf(edited.diff.items.size))
            },
        )
    }

    fun setBuildOptions(options: BuildOptions) = _state.update { it.copy(buildOptions = options, build = null, savedOutputs = emptySet()) }

    fun buildPs4() = run(R.string.action_build) {
        val s = _state.value
        val analysis = s.analysis ?: throw SaveFormatException("NO_SAVE", "Import the original PS4 save first")
        val edited = s.edited ?: throw SaveFormatException("NO_EDIT", "Import the edited save first")
        val build = bridge.buildPs4(analysis, edited, s.buildOptions.copy(apolloUserId = s.apolloUserIdHex.ifBlank { null }))
        _state.update { it.copy(build = build, savedOutputs = emptySet()) }
        notify(UserMessage(R.string.msg_rebuilt))
    }

    // ------------------------------------------------------------------ PC -> PS4

    fun importPcSave(uri: Uri) = run(R.string.action_pc_import) {
        val f = io.read(uri)
        log.info(TAG, "Importing PC save ${f.name} (${f.data.size} bytes)")
        val extra = listOfNotNull(PcSaveWrapper.parseUserId(_state.value.pcUserIdHex))
        val pc = bridge.importPcSave(f.name, f.data, extra)
        _state.update { it.copy(pcImport = pc, pcBuild = null, savedPcOutputs = emptySet(), sourceUris = it.sourceUris + uri) }
        notify(if (pc.canConvert) UserMessage(R.string.msg_pc_ready) else UserMessage(R.string.msg_pc_problems, isError = true))
    }

    fun setPcUseTarget(use: Boolean) = _state.update { it.copy(pcUseTarget = use, pcBuild = null, savedPcOutputs = emptySet()) }

    fun setPcOptions(options: PcToPs4Options) = _state.update { it.copy(pcOptions = options, pcBuild = null, savedPcOutputs = emptySet()) }

    fun buildPcToPs4() = run(R.string.action_pc_build) {
        val s = _state.value
        val pc = s.pcImport ?: throw SaveFormatException("NO_PC_SAVE", "Import a PC save first")
        val target = s.analysis?.takeIf { s.pcUseTarget && it.canConvert }
        val build = bridge.buildPs4FromPc(pc, target, s.pcOptions.copy(apolloUserId = s.apolloUserIdHex.ifBlank { null }))
        _state.update { it.copy(pcBuild = build, savedPcOutputs = emptySet()) }
        notify(UserMessage(R.string.msg_pc_converted))
    }

    fun exportBackup(record: BackupRecord, target: Uri) = run(R.string.action_export_backup) {
        val data = backupManager.load(record.id)
        io.writeVerified(target, data)
        log.success(TAG, "Backup ${record.id} exported (${data.size} bytes)")
        notify(UserMessage(R.string.msg_backup_exported))
    }

    fun exportLog(target: Uri) = run(R.string.action_export_log) {
        io.writeVerified(target, log.exportText().toByteArray())
        notify(UserMessage(R.string.msg_log_exported))
    }

    fun clearLog() = log.clearAll()
}
