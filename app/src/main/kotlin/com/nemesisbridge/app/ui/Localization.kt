package com.nemesisbridge.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.nemesisbridge.app.R
import com.nemesisbridge.checksum.ShadowOfWarPs4Checksum
import com.nemesisbridge.common.CheckResult
import com.nemesisbridge.ps4.SourceKind

/*
 * The engine is platform-neutral and reports in English. These helpers map its stable identifiers
 * (check ids, statistic names, labels) to the app's localized strings. Technical details such as
 * offsets, hashes and file names are shown as reported.
 */

private val CHECK_TITLES: Map<String, Int> = mapOf(
    "data" to R.string.check_data,
    "title" to R.string.check_title,
    "sfo" to R.string.check_sfo,
    "structure" to R.string.check_structure,
    "roundtrip" to R.string.check_roundtrip,
    "versions" to R.string.check_versions,
    "slots" to R.string.check_slots,
    "globaltag" to R.string.check_globaltag,
    "pcwrap" to R.string.check_pcwrap,
    "pcunwrap" to R.string.check_pcunwrap,
    "diff" to R.string.check_diff,
    "output" to R.string.check_output,
    "noop" to R.string.check_noop,
    "delta" to R.string.check_delta,
    "pcreencrypt" to R.string.check_pcreencrypt,
    "field08" to R.string.check_field08,
    "ps4global" to R.string.check_ps4global,
    "carried" to R.string.check_carried,
    "container" to R.string.check_container,
)

@Composable
fun checkTitle(check: CheckResult): String = when {
    check.id == "checksum" -> stringResource(R.string.check_checksum, ShadowOfWarPs4Checksum.ID)
    check.id.startsWith("note.") -> stringResource(R.string.check_note)
    else -> CHECK_TITLES[check.id]?.let { stringResource(it) } ?: check.title
}

private val STAT_NAMES: Map<String, Int> = mapOf(
    "MaxLevelReached" to R.string.stat_level,
    "TotalMirian" to R.string.stat_mirian,
    "TotalSkillPoints" to R.string.stat_skill_points,
    "Quests" to R.string.stat_quests,
    "Kills" to R.string.stat_kills,
    "KilledUruks" to R.string.stat_uruks,
    "KilledCaptains" to R.string.stat_captains,
    "BrandedCaptains" to R.string.stat_branded,
    "UruksDominated" to R.string.stat_dominated,
    "GearCollected" to R.string.stat_gear,
    "FortAttacks" to R.string.stat_forts,
    "VendettasCompleted" to R.string.stat_vendettas,
)

@Composable
fun statName(name: String): String = STAT_NAMES[name]?.let { stringResource(it) } ?: name

/** Backup labels written by the engine. */
private val BACKUP_LABELS: Map<String, Int> = mapOf(
    "PS4 import" to R.string.backup_ps4_import,
    "PS4 import (folder)" to R.string.backup_ps4_import,
    "Edited file from editor" to R.string.backup_edited,
    "Rebuilt PS4 SYSTEM.DAT" to R.string.backup_rebuilt,
    "PC save import" to R.string.backup_pc_import,
    "PS4 SYSTEM.DAT from PC save" to R.string.backup_pc_output,
)

@Composable
fun backupLabel(label: String): String = BACKUP_LABELS[label]?.let { stringResource(it) } ?: label

@Composable
fun sourceKindLabel(kind: SourceKind): String = stringResource(
    when (kind) {
        SourceKind.SINGLE_FILE -> R.string.source_single
        SourceKind.APOLLO_ZIP -> R.string.source_zip
        SourceKind.FOLDER -> R.string.source_folder
    },
)
