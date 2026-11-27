package com.nemesisbridge.bridge

import com.nemesisbridge.backup.BackupManager
import com.nemesisbridge.backup.BackupRecord
import com.nemesisbridge.checksum.ChecksumVerification
import com.nemesisbridge.checksum.ShadowOfWarPs4Checksum
import com.nemesisbridge.common.CheckResult
import com.nemesisbridge.common.CheckStatus
import com.nemesisbridge.common.OperationLog
import com.nemesisbridge.common.SaveFormatException
import com.nemesisbridge.common.firstDifference
import com.nemesisbridge.common.hasFailures
import com.nemesisbridge.common.hex32
import com.nemesisbridge.common.hexOffset
import com.nemesisbridge.decryptor.DataState
import com.nemesisbridge.decryptor.SaveDecryptorAdapter
import com.nemesisbridge.exporter.ExportArtifact
import com.nemesisbridge.exporter.Ps4ExportResult
import com.nemesisbridge.exporter.SaveExporter
import com.nemesisbridge.pc.PcSaveWrapper
import com.nemesisbridge.ps4.KnownTitles
import com.nemesisbridge.ps4.Ps4SaveBundle
import com.nemesisbridge.ps4.Ps4SaveHandler
import com.nemesisbridge.sow.BuildAge
import com.nemesisbridge.sow.ParsedSave
import com.nemesisbridge.sow.PcReference
import com.nemesisbridge.sow.SaveAnalyzer
import com.nemesisbridge.sow.SaveDiff
import com.nemesisbridge.sow.SaveDiffer
import com.nemesisbridge.sow.SaveSummary
import com.nemesisbridge.sow.ShadowOfWarParser

enum class ImportKind { SINGLE_FILE, ZIP, FOLDER }

class Ps4Analysis(
    val bundle: Ps4SaveBundle,
    val backup: BackupRecord?,
    val dataState: DataState,
    val checksum: ChecksumVerification?,
    val parsed: ParsedSave?,
    val summary: SaveSummary?,
    val checks: List<CheckResult>,
) {
    val canConvert: Boolean get() = !checks.hasFailures() && parsed != null
}

class EditorPackage(
    val userId: Long,
    /** The PC-format save (SOM3) to open in Nemesis Save Editor. */
    val pcSave: ExportArtifact,
    /** The same data without the PC wrapper, for editors that accept decrypted saves. */
    val decryptedSave: ExportArtifact,
    val checks: List<CheckResult>,
)

class EditedSave(
    val sourceName: String,
    val wasPcWrapped: Boolean,
    val userId: Long?,
    val plaintext: ByteArray,
    val parsed: ParsedSave,
    val diff: SaveDiff,
    val checks: List<CheckResult>,
) {
    val canBuild: Boolean get() = !checks.hasFailures()
}

data class BuildOptions(
    /** Put the original PS4 global block (profile/statistics chunks) back, discarding editor changes there. */
    val restoreOriginalGlobalBlock: Boolean = false,
    /** Accept container-level changes (slot count, chunk list, versions). Off by default. */
    val allowStructuralChanges: Boolean = false,
    /** PS4 local user id (8 hex digits) for the Apollo import path shown to the user. */
    val apolloUserId: String? = null,
)

/** A PC save imported for conversion to PS4. */
class PcImport(
    val sourceName: String,
    val wasPcWrapped: Boolean,
    val userId: Long?,
    val plaintext: ByteArray,
    val parsed: ParsedSave?,
    val summary: SaveSummary?,
    val checks: List<CheckResult>,
    val backup: BackupRecord?,
) {
    val canConvert: Boolean get() = !checks.hasFailures() && parsed != null
}

data class PcToPs4Options(
    /** With a target PS4 save: use its global block (profile/settings, incl. the PC-only PERF graphics settings). */
    val useTargetGlobalBlock: Boolean = true,
    /** PS4 local user id (8 hex digits) for the Apollo import path shown to the user. */
    val apolloUserId: String? = null,
)

class FinalBuild(val result: Ps4ExportResult, val checks: List<CheckResult>, val backup: BackupRecord?)

/**
 * The conversion bridge: PS4 (Apollo-decrypted) -> PC format for Nemesis Save Editor -> back to PS4.
 * Every step validates its own output before returning it; any failure is reported and nothing is produced.
 */
class NemesisBridge(
    private val log: OperationLog = OperationLog.NONE,
    private val backups: BackupManager? = null,
) {
    private companion object { const val TAG = "NemesisBridge" }

    /** Why a save is being validated; changes only the wording of advice. */
    private enum class Purpose { EDITOR, PC_TO_PS4 }

    private val handler = Ps4SaveHandler(log)
    private val exporter = SaveExporter(log)

    /** Backs up the raw input first, then opens and analyzes it. The input bytes are never modified. */
    fun importPs4(name: String, data: ByteArray, kind: ImportKind, sourcePath: String? = null): Ps4Analysis {
        val backup = backups?.create(name, data, "PS4 import")
        val bundle = when (kind) {
            ImportKind.SINGLE_FILE -> handler.openSingleFile(name, data, sourcePath)
            ImportKind.ZIP -> handler.openZip(name, data)
            ImportKind.FOLDER -> error("Use importPs4Folder for folders")
        }
        return analyze(bundle, backup)
    }

    fun importPs4Folder(name: String, files: List<Pair<String, ByteArray>>): Ps4Analysis {
        val bundle = handler.openFolder(name, files)
        val backup = backups?.create("$name/${bundle.mainEntryPath}", bundle.main.data, "PS4 import (folder)")
        return analyze(bundle, backup)
    }

    fun analyze(bundle: Ps4SaveBundle, backup: BackupRecord? = null): Ps4Analysis {
        val checks = mutableListOf<CheckResult>()
        val data = bundle.main.data
        val state = SaveDecryptorAdapter.classify(data)

        if (state != DataState.DecryptedSave) {
            val msg = try {
                SaveDecryptorAdapter.requireDecrypted(bundle); state.label
            } catch (e: SaveFormatException) { e.message ?: state.label }
            checks += CheckResult("data", "Decrypted save data", CheckStatus.FAIL, msg)
            return finish(bundle, backup, state, null, null, checks)
        }
        checks += CheckResult("data", "Decrypted save data", CheckStatus.PASS, "${bundle.main.path}: ${state.label}, ${data.size} bytes")

        val title = bundle.titleId
        checks += when {
            title == null -> CheckResult("title", "Game title", CheckStatus.INFO, "No param.sfo/Apollo name: title id unknown")
            title.uppercase() in KnownTitles.SHADOW_OF_WAR -> CheckResult("title", "Game title", CheckStatus.PASS, "$title — ${KnownTitles.SHADOW_OF_WAR.getValue(title.uppercase())}")
            else -> CheckResult("title", "Game title", CheckStatus.WARN, "$title is not in the Apollo patch database for Shadow of War; continuing only if every structural check passes")
        }
        bundle.paramSfo?.let {
            checks += CheckResult(
                "sfo", "PS4 metadata (param.sfo)", CheckStatus.PASS,
                "Preserved byte for byte. Title: ${it.mainTitle ?: "?"}, dir: ${it.saveDirectory ?: "?"}, account id: ${if (it.accountIdHex != null) "present" else "absent"}",
            )
        } ?: run {
            checks += CheckResult(
                "sfo", "PS4 metadata (param.sfo)", if (bundle.entries.size > 1) CheckStatus.WARN else CheckStatus.INFO,
                "Not part of this import. Single-file mode: Apollo keeps the console's own metadata when you import SYSTEM.DAT.",
            )
        }

        val checksum = try {
            ShadowOfWarPs4Checksum.verify(data)
        } catch (e: SaveFormatException) {
            checks += CheckResult("checksum", "PS4 checksum", CheckStatus.FAIL, e.message ?: "unreadable")
            return finish(bundle, backup, state, null, null, checks)
        }
        checks += if (checksum.matches) {
            CheckResult("checksum", "PS4 checksum (${ShadowOfWarPs4Checksum.ID})", CheckStatus.PASS, checksum.detail)
        } else {
            CheckResult(
                "checksum", "PS4 checksum (${ShadowOfWarPs4Checksum.ID})", CheckStatus.FAIL,
                "${checksum.detail}. The file was modified outside the game, damaged, or does not use the documented layout. Conversion refused.",
            )
        }

        val (parsed, summary) = validateStructure(data, checks, Purpose.EDITOR)
        if (parsed == null) return finish(bundle, backup, state, checksum, null, checks)
        return finish(bundle, backup, state, checksum, parsed, checks, summary)
    }

    /**
     * The structural checks shared by every import (PS4 and PC): strict parse, parser notes, lossless
     * round trip, game build versus the PC reference, slot count and global header value.
     */
    private fun validateStructure(data: ByteArray, checks: MutableList<CheckResult>, purpose: Purpose): Pair<ParsedSave?, SaveSummary?> {
        val parsed = try {
            ShadowOfWarParser.parse(data)
        } catch (e: SaveFormatException) {
            checks += CheckResult("structure", "Save structure", CheckStatus.FAIL, "${e.code}: ${e.message}")
            return null to null
        }
        checks += CheckResult(
            "structure", "Save structure", CheckStatus.PASS,
            "SAVE v${parsed.tree.version}: ${parsed.tree.globalChunks.size} global chunks, ${parsed.tree.slots.size} slots, all sizes consistent to the last byte",
        )
        parsed.notes.forEach { checks += CheckResult("note.${it.code}", "Parser note", CheckStatus.WARN, it.message) }

        val again = ShadowOfWarParser.serialize(parsed.tree)
        val diffAt = firstDifference(again, data)
        checks += if (diffAt == -1) {
            CheckResult("roundtrip", "Lossless round trip", CheckStatus.PASS, "Re-serialized data is byte-identical (${data.size} bytes)")
        } else {
            CheckResult("roundtrip", "Lossless round trip", CheckStatus.FAIL, "Re-serialized data differs at ${diffAt.hexOffset()}")
        }

        val summary = SaveAnalyzer.summarize(parsed.tree, data.size)
        val diffList = summary.versionDifferences.take(6).joinToString { "${it.location}/${it.tag} ${it.found ?: "missing"} (current ${it.reference ?: "none"})" }
        checks += when (summary.buildAge) {
            BuildAge.SAME -> CheckResult("versions", "Game build vs PC reference", CheckStatus.PASS, "All chunk versions match the current game version")
            BuildAge.OLDER -> CheckResult(
                "versions", "Game build vs PC reference", CheckStatus.WARN,
                "Saved by an older game version: ${summary.versionDifferences.size} chunk(s) older or not present yet ($diffList). " +
                    when (purpose) {
                        Purpose.EDITOR -> "Nemesis Save Editor targets the current version and may not read it correctly."
                        Purpose.PC_TO_PS4 -> "The game is expected to upgrade older saves when it loads them (not verified on PS4)."
                    } + " Safest: load and save it once in the current game version, then import it again.",
            )
            BuildAge.NEWER_OR_UNKNOWN -> CheckResult(
                "versions", "Game build vs PC reference", CheckStatus.WARN,
                "${summary.versionDifferences.size} difference(s) that do not match a known game version ($diffList). The data may not load correctly.",
            )
        }
        val older = summary.buildAge == BuildAge.OLDER
        if (summary.slots.size != PcReference.SLOT_COUNT) {
            checks += CheckResult(
                "slots", "Slot count", if (older && summary.slots.size < PcReference.SLOT_COUNT) CheckStatus.INFO else CheckStatus.WARN,
                "${summary.slots.size} slot(s) (current version: ${PcReference.SLOT_COUNT})" + if (older) "; older versions store fewer story slots" else "",
            )
        }
        if (summary.globalTag != PcReference.GLOBAL_TAG) {
            checks += CheckResult(
                "globaltag", "Global header value", if (older) CheckStatus.INFO else CheckStatus.WARN,
                "${summary.globalTag.hex32()} (current version: ${PcReference.GLOBAL_TAG.hex32()})" + if (older) "; consistent with an older game version" else "",
            )
        }
        return parsed to summary
    }

    private fun finish(
        bundle: Ps4SaveBundle, backup: BackupRecord?, state: DataState, checksum: ChecksumVerification?,
        parsed: ParsedSave?, checks: List<CheckResult>, summary: SaveSummary? = null,
    ): Ps4Analysis {
        checks.forEach {
            when (it.status) {
                CheckStatus.FAIL -> log.error(TAG, "${it.title}: ${it.detail}")
                CheckStatus.WARN -> log.warn(TAG, "${it.title}: ${it.detail}")
                CheckStatus.PASS -> log.success(TAG, "${it.title}: ${it.detail}")
                CheckStatus.INFO -> log.info(TAG, "${it.title}: ${it.detail}")
            }
        }
        return Ps4Analysis(bundle, backup, state, checksum, parsed, summary, checks)
    }

    // ------------------------------------------------------------------ PC -> PS4

    /**
     * Imports a PC save (`<id>_ShadowOfWar.sav`, or decrypted SAVE data) for conversion to PS4. The input is backed
     * up first and validated with the same structural checks as a PS4 import.
     */
    fun importPcSave(fileName: String, data: ByteArray, extraUserIds: List<Long> = emptyList()): PcImport {
        val backup = backups?.create(fileName, data, "PC save import")
        val checks = mutableListOf<CheckResult>()
        val state = SaveDecryptorAdapter.classify(data)
        val (plain, userId) = when (state) {
            DataState.PcWrapped -> {
                val candidates = listOfNotNull(PcSaveWrapper.idFromFileName(fileName)) + extraUserIds + listOf(0L)
                val r = PcSaveWrapper.unwrap(data, candidates)
                checks += CheckResult("pcunwrap", "PC wrapper", CheckStatus.PASS, "Decrypted with user id %08x, CRC-32 ${r.header.crc32.hex32()} verified".format(r.userId))
                // Deterministic encryption: re-encrypting must reproduce the file exactly if nothing was lost.
                val same = PcSaveWrapper.wrap(r.plaintext, r.userId).contentEquals(data)
                checks += CheckResult(
                    "pcreencrypt", "PC re-encryption", if (same) CheckStatus.PASS else CheckStatus.WARN,
                    if (same) "Re-encrypting the decrypted data reproduces the file byte for byte"
                    else "Re-encrypting does not reproduce the file byte for byte (padding written by another tool); the decrypted data itself is valid",
                )
                r.plaintext to r.userId
            }
            DataState.DecryptedSave -> {
                checks += CheckResult("pcunwrap", "PC wrapper", CheckStatus.INFO, "File is already decrypted SAVE data")
                data to null
            }
            else -> throw SaveFormatException(
                "NOT_PC_SAVE",
                "$fileName: ${state.label}. Expected a PC save (<id>_ShadowOfWar.sav) or decrypted SAVE data.",
            )
        }
        val (parsed, summary) = validateStructure(plain, checks, Purpose.PC_TO_PS4)
        if (parsed != null) {
            val f08 = parsed.tree.headerField08
            if (f08 != 0L) {
                val ps4 = runCatching { ShadowOfWarPs4Checksum.verify(plain).matches }.getOrDefault(false)
                checks += CheckResult(
                    "field08", "Header field 0x08", CheckStatus.INFO,
                    "${f08.hex32()} (PC saves store 0${if (ps4) "; this value is a valid PS4 checksum, so the data was already in PS4 form" else ""}). It is replaced by the PS4 checksum.",
                )
            }
        }
        checks.forEach { logCheck(it) }
        return PcImport(fileName, state == DataState.PcWrapped, userId, plain, parsed, summary, checks, backup)
    }

    /**
     * Builds PS4 output from a PC save. With [target] (an analyzed PS4 save), the result goes into that save's folder
     * (its param.sfo and other files are kept byte for byte) and, if [PcToPs4Options.useTargetGlobalBlock], the
     * PS4 save's global block replaces the PC one. Without a target the result is a SYSTEM.DAT for Apollo's
     * "Import decrypted save file" into an existing Shadow of War save on the console.
     */
    fun buildPs4FromPc(pc: PcImport, target: Ps4Analysis? = null, options: PcToPs4Options = PcToPs4Options()): FinalBuild {
        if (!pc.canConvert) throw SaveFormatException("NOT_CONVERTIBLE", "The PC save did not pass validation")
        if (target != null && !target.canConvert) throw SaveFormatException("NOT_CONVERTIBLE", "The target PS4 save did not pass analysis")
        val source = pc.parsed!!.tree
        val checks = mutableListOf<CheckResult>()
        var tree = source
        val replaceGlobal = target != null && options.useTargetGlobalBlock
        if (replaceGlobal) {
            val t = target!!.parsed!!.tree
            tree = tree.copy(globalTag = t.globalTag, globalChunks = t.globalChunks)
            checks += CheckResult("ps4global", "PS4 global block", CheckStatus.INFO, "Profile/settings chunks (${t.globalChunks.joinToString(",") { it.tag }}) taken from the PS4 save; all slots come from the PC save")
        }
        val plaintext = ShadowOfWarParser.serialize(tree)
        val bundle = target?.bundle ?: handler.openSingleFile(KnownTitles.MAIN_FILE, plaintext)
        val result = exporter.buildPs4(bundle, plaintext, options.apolloUserId)

        val re = NemesisBridge().analyze(Ps4SaveHandler().openSingleFile(result.systemDat.fileName, result.systemDat.data))
        if (!re.canConvert) {
            throw SaveFormatException("OUTPUT_INVALID", "Output failed re-analysis: " + re.checks.filter { it.status == CheckStatus.FAIL }.joinToString { it.detail })
        }
        checks += CheckResult("output", "Output re-analysis", CheckStatus.PASS, "SYSTEM.DAT passes checksum, structure and round-trip checks")

        // Prove that the game data was carried over: only the checksum field (and the global block, if
        // replaced on purpose) may differ from the PC save.
        val diff = SaveDiffer.diff(source, re.parsed!!.tree)
        val unexpected = diff.items.filterNot { it.location == "header" && it.description.startsWith("Header field 0x08") }
            .filterNot { replaceGlobal && (it.location == "global" || it.location.startsWith("global/") || (it.location == "header" && it.description.startsWith("Global tag"))) }
        if (unexpected.isNotEmpty()) {
            throw SaveFormatException("OUTPUT_MISMATCH", "Output differs from the PC save: " + unexpected.joinToString { "${it.location}: ${it.description}" })
        }
        val slotChunks = source.slots.sumOf { it.body?.chunks?.size ?: 0 }
        checks += CheckResult(
            "carried", "Game data carried over", CheckStatus.PASS,
            "All ${source.slots.size} slots ($slotChunks chunks) are identical to the PC save; only " +
                if (replaceGlobal) "the PS4 checksum and the global block differ" else "the PS4 checksum differs",
        )
        if (target == null) {
            checks += CheckResult(
                "container", "PS4 container", CheckStatus.INFO,
                "No PS4 save selected: import SYSTEM.DAT with Apollo into an existing Shadow of War save on your console; Apollo keeps that save's own metadata",
            )
        }
        val backup = backups?.create(result.systemDat.fileName, result.systemDat.data, "PS4 SYSTEM.DAT from PC save")
        checks.forEach { logCheck(it) }
        log.success(TAG, "PC -> PS4: ${result.systemDat.fileName} ready, checksum ${result.checksum.hex32()}")
        return FinalBuild(result, checks, backup)
    }

    private fun logCheck(it: CheckResult) = when (it.status) {
        CheckStatus.FAIL -> log.error(TAG, "${it.title}: ${it.detail}")
        CheckStatus.WARN -> log.warn(TAG, "${it.title}: ${it.detail}")
        CheckStatus.PASS -> log.success(TAG, "${it.title}: ${it.detail}")
        CheckStatus.INFO -> log.info(TAG, "${it.title}: ${it.detail}")
    }

    /** Wraps the analyzed PS4 data in the PC format. Throws unless [analysis] passed every check. */
    fun exportForEditor(analysis: Ps4Analysis, userId: Long = 0L): EditorPackage {
        if (!analysis.canConvert) throw SaveFormatException("NOT_CONVERTIBLE", "The save did not pass analysis; see the analyzer report")
        val plain = analysis.bundle.main.data
        val pc = PcSaveWrapper.wrap(plain, userId) // self-verifying
        val back = PcSaveWrapper.unwrap(pc, listOf(userId)).plaintext
        if (!back.contentEquals(plain)) throw SaveFormatException("PC_ROUNDTRIP", "PC wrapper round trip failed")
        val checks = listOf(
            CheckResult("pcwrap", "PC wrapper round trip", CheckStatus.PASS, "SOM3 for user id %08x decrypts back to the identical ${plain.size} bytes".format(userId)),
        )
        log.success(TAG, "Editor files ready: ${PcSaveWrapper.fileNameFor(userId)} (${pc.size} bytes)")
        return EditorPackage(
            userId,
            ExportArtifact(PcSaveWrapper.fileNameFor(userId), "application/octet-stream", pc, "PC save for Nemesis Save Editor"),
            ExportArtifact("ShadowOfWar_decrypted.sav", "application/octet-stream", plain, "Decrypted SAVE data (no PC wrapper)"),
            checks,
        )
    }

    /** Reads the file that came back from the editor (PC SOM3 or decrypted SAVE) and compares it with the original. */
    fun importEdited(analysis: Ps4Analysis, fileName: String, data: ByteArray, extraUserIds: List<Long> = emptyList()): EditedSave {
        val original = analysis.parsed ?: throw SaveFormatException("NO_ORIGINAL", "Import and analyze the original PS4 save first")
        backups?.create(fileName, data, "Edited file from editor")
        val checks = mutableListOf<CheckResult>()
        val state = SaveDecryptorAdapter.classify(data)
        val (plain, userId) = when (state) {
            DataState.PcWrapped -> {
                val candidates = listOfNotNull(PcSaveWrapper.idFromFileName(fileName)) + extraUserIds + listOf(0L)
                val r = PcSaveWrapper.unwrap(data, candidates)
                checks += CheckResult("pcunwrap", "PC wrapper", CheckStatus.PASS, "Decrypted with user id %08x, CRC-32 ${r.header.crc32.hex32()} verified".format(r.userId))
                r.plaintext to r.userId
            }
            DataState.DecryptedSave -> {
                checks += CheckResult("pcunwrap", "PC wrapper", CheckStatus.INFO, "File is already decrypted SAVE data")
                data to null
            }
            else -> throw SaveFormatException("EDITED_UNKNOWN", "$fileName: ${state.label}. Expected the .sav file saved by Nemesis Save Editor.")
        }
        val parsed = try {
            ShadowOfWarParser.parse(plain)
        } catch (e: SaveFormatException) {
            throw SaveFormatException("EDITED_STRUCTURE", "The edited save is not a valid SAVE container (${e.code}: ${e.message}). Nothing will be exported.")
        }
        checks += CheckResult("structure", "Edited save structure", CheckStatus.PASS, "${parsed.tree.slots.size} slots, all sizes consistent")
        parsed.notes.forEach { checks += CheckResult("note.${it.code}", "Parser note", CheckStatus.WARN, it.message) }
        val rt = firstDifference(ShadowOfWarParser.serialize(parsed.tree), plain)
        checks += if (rt == -1) CheckResult("roundtrip", "Lossless round trip", CheckStatus.PASS, "Edited data re-serializes identically")
        else CheckResult("roundtrip", "Lossless round trip", CheckStatus.FAIL, "Edited data does not re-serialize identically (offset ${rt.hexOffset()})")

        val diff = SaveDiffer.diff(original.tree, parsed.tree)
        checks += when {
            diff.identical -> CheckResult("diff", "Changes", CheckStatus.INFO, "No changes compared with the original")
            diff.hasStructuralChanges -> CheckResult("diff", "Changes", CheckStatus.WARN, "Container-level changes found: " + diff.items.filter { it.severity.name == "STRUCTURAL" }.joinToString { "${it.location}: ${it.description}" })
            else -> CheckResult("diff", "Changes", CheckStatus.PASS, "${diff.items.size} change(s), all inside chunk payloads/slot summaries")
        }
        log.info(TAG, "Edited save $fileName: ${diff.items.size} difference(s)")
        return EditedSave(fileName, state == DataState.PcWrapped, userId, plain, parsed, diff, checks)
    }

    /** Builds the PS4 files from an edited save, then re-analyzes the output exactly as an import would. */
    fun buildPs4(analysis: Ps4Analysis, edited: EditedSave, options: BuildOptions = BuildOptions()): FinalBuild {
        if (!analysis.canConvert) throw SaveFormatException("NOT_CONVERTIBLE", "Original save did not pass analysis")
        if (!edited.canBuild) throw SaveFormatException("EDITED_INVALID", "Edited save did not pass validation")
        if (edited.diff.hasStructuralChanges && !options.allowStructuralChanges) {
            throw SaveFormatException(
                "STRUCTURAL_CHANGES",
                "The editor changed the container structure (${edited.diff.items.count { it.severity.name == "STRUCTURAL" }} item(s)). " +
                    "Enable 'Allow structural changes' only if you understand why.",
            )
        }
        val original = analysis.parsed!!.tree
        var tree = edited.parsed.tree
        if (options.restoreOriginalGlobalBlock) {
            tree = tree.copy(globalTag = original.globalTag, globalChunks = original.globalChunks)
            log.info(TAG, "Original PS4 global block restored (${original.globalChunks.joinToString(",") { it.tag }})")
        }
        val plaintext = ShadowOfWarParser.serialize(tree)
        val result = exporter.buildPs4(analysis.bundle, plaintext, options.apolloUserId)

        // Re-import our own output and require it to pass the same analysis as a fresh PS4 save.
        val reBundle = Ps4SaveHandler().openSingleFile(result.systemDat.fileName, result.systemDat.data)
        val re = NemesisBridge().analyze(reBundle)
        val checks = mutableListOf<CheckResult>()
        if (!re.canConvert) {
            throw SaveFormatException("OUTPUT_INVALID", "Output failed re-analysis: " + re.checks.filter { it.status == CheckStatus.FAIL }.joinToString { it.detail })
        }
        checks += CheckResult("output", "Output re-analysis", CheckStatus.PASS, "SYSTEM.DAT passes checksum, structure and round-trip checks")

        val finalDiff = SaveDiffer.diff(original, re.parsed!!.tree)
        if (finalDiff.identical) {
            val same = result.systemDat.data.contentEquals(analysis.bundle.main.data)
            if (!same) throw SaveFormatException("NO_OP_MISMATCH", "No edits were made, yet the output differs from the original")
            checks += CheckResult("noop", "Unchanged save", CheckStatus.PASS, "No edits: output is byte-identical to the original SYSTEM.DAT")
        } else {
            checks += CheckResult("delta", "Changes carried to PS4", CheckStatus.INFO, finalDiff.items.joinToString { "${it.location}: ${it.description}" })
        }
        val backup = backups?.create(result.systemDat.fileName, result.systemDat.data, "Rebuilt PS4 SYSTEM.DAT")
        log.success(TAG, "PS4 export ready: ${result.systemDat.fileName}, checksum ${result.checksum.hex32()}")
        return FinalBuild(result, checks, backup)
    }
}
