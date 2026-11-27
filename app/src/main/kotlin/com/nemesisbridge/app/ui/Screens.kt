package com.nemesisbridge.app.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.nemesisbridge.app.BridgeViewModel
import com.nemesisbridge.app.R
import com.nemesisbridge.app.SaveTarget
import com.nemesisbridge.app.UiState
import com.nemesisbridge.backup.BackupRecord
import com.nemesisbridge.common.CheckStatus
import com.nemesisbridge.common.LogLevel
import com.nemesisbridge.common.hex32
import com.nemesisbridge.exporter.ExportArtifact
import com.nemesisbridge.sow.DiffSeverity
import java.text.DateFormat
import java.util.Date

// ============================================================================ Home

private enum class StepState { DONE, READY, WAITING, BLOCKED }

@Composable
fun HomeScreen(state: UiState, padding: PaddingValues, go: (Screen) -> Unit, reset: () -> Unit) {
    val a = state.analysis
    val steps = listOf(
        Triple(R.string.step_import, Screen.Import, if (a != null) StepState.DONE else StepState.READY),
        Triple(
            R.string.step_analyze, Screen.Analyzer,
            when { a == null -> StepState.WAITING; a.canConvert -> StepState.DONE; else -> StepState.BLOCKED },
        ),
        Triple(
            R.string.step_editor, Screen.Bridge,
            when { a?.canConvert != true -> StepState.WAITING; state.savedEditorFiles.isNotEmpty() -> StepState.DONE; else -> StepState.READY },
        ),
        Triple(
            R.string.step_export, Screen.Export,
            when { state.build != null -> StepState.DONE; a?.canConvert == true -> StepState.READY; else -> StepState.WAITING },
        ),
    )
    ScreenColumn(padding) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
                Text(stringResource(R.string.home_hero), style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, null, tint = LocalStatusColors.current.pass, modifier = Modifier.size(16.dp))
                    Text(stringResource(R.string.home_privacy), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item { Text(stringResource(R.string.home_choose), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 4.dp)) }
        item {
            ModeCard(
                icon = Icons.Filled.Edit, title = stringResource(R.string.mode_edit_title), subtitle = stringResource(R.string.mode_edit_text),
                container = MaterialTheme.colorScheme.primaryContainer, content = MaterialTheme.colorScheme.onPrimaryContainer,
            ) { go(if (a == null) Screen.Import else Screen.Analyzer) }
        }
        item {
            ModeCard(
                icon = Icons.AutoMirrored.Filled.ArrowForward, title = stringResource(R.string.mode_pc_title), subtitle = stringResource(R.string.mode_pc_text),
                container = MaterialTheme.colorScheme.secondaryContainer, content = MaterialTheme.colorScheme.onSecondaryContainer,
            ) { go(Screen.PcToPs4) }
        }
        item {
            SectionCard(stringResource(R.string.home_workflow_edit)) {
                steps.forEachIndexed { i, (label, target, st) ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    val colors = LocalStatusColors.current
                    val (text, color) = when (st) {
                        StepState.DONE -> stringResource(R.string.status_done) to colors.pass
                        StepState.READY -> stringResource(R.string.status_ready) to MaterialTheme.colorScheme.primary
                        StepState.WAITING -> stringResource(R.string.status_waiting) to MaterialTheme.colorScheme.onSurfaceVariant
                        StepState.BLOCKED -> stringResource(R.string.status_blocked) to colors.fail
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable { go(target) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("${i + 1}", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        StatusPill(text, color)
                    }
                }
            }
        }
        item {
            SectionCard(stringResource(R.string.current_session)) {
                val pc = state.pcImport
                if (pc != null) {
                    KeyValue(stringResource(R.string.label_pc_save), pc.sourceName, mono = true)
                    VerdictBanner(pc.checks)
                    OutlinedButton(onClick = { go(Screen.PcToPs4) }) { Text(stringResource(R.string.open_pc_to_ps4)) }
                }
                if (a == null) {
                    if (pc == null) Text(stringResource(R.string.no_session), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    KeyValue(stringResource(R.string.label_source), a.bundle.sourceName)
                    a.bundle.paramSfo?.mainTitle?.let { KeyValue(stringResource(R.string.label_title), it) }
                    a.bundle.titleId?.let { KeyValue(stringResource(R.string.label_title_id), it, mono = true) }
                    VerdictBanner(a.checks)
                    OutlinedButton(onClick = reset) { Text(stringResource(R.string.start_over)) }
                }
            }
        }
    }
}

@Composable
private fun ModeCard(icon: ImageVector, title: String, subtitle: String, container: Color, content: Color, onClick: () -> Unit) {
    Card(
        onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Surface(shape = RoundedCornerShape(16.dp), color = content.copy(alpha = 0.12f)) {
                Icon(icon, null, tint = content, modifier = Modifier.padding(12.dp).size(28.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = content.copy(alpha = 0.85f))
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = content)
        }
    }
}

// ============================================================================ Import

@Composable
fun ImportScreen(state: UiState, padding: PaddingValues, vm: BridgeViewModel, go: (Screen) -> Unit) {
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importFile) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let(vm::importFolder) }
    ScreenColumn(padding) {
        item {
            SectionCard(null) {
                Text(stringResource(R.string.import_intro), style = MaterialTheme.typography.bodyLarge)
                Button(onClick = { pickFile.launch(arrayOf("*/*")) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.import_pick_file))
                }
                FilledTonalButton(onClick = { pickFolder.launch(null) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.import_pick_folder))
                }
                Notice(stringResource(R.string.import_backup_note))
            }
        }
        val a = state.analysis
        if (a != null) {
            item {
                SectionCard(stringResource(R.string.import_result)) {
                    KeyValue(stringResource(R.string.label_source), "${a.bundle.sourceName} (${sourceKindLabel(a.bundle.sourceKind)})")
                    KeyValue(stringResource(R.string.label_data), a.bundle.mainEntryPath, mono = true)
                    a.backup?.let { KeyValue(stringResource(R.string.label_backup), it.id, mono = true) }
                    val (p, w, f) = a.checks.counts()
                    Text(stringResource(R.string.checks_summary, p, w, f), style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { go(Screen.Analyzer) }) { Text(stringResource(R.string.go_analyzer)) }
                        if (a.canConvert) Button(onClick = { go(Screen.Bridge) }) { Text(stringResource(R.string.go_bridge)) }
                    }
                }
            }
        }
    }
}

// ============================================================================ Analyzer

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalyzerScreen(state: UiState, padding: PaddingValues, go: (Screen) -> Unit) {
    val a = state.analysis
    ScreenColumn(padding) {
        if (a == null) {
            item { EmptyState(stringResource(R.string.empty_import_first)) }
            return@ScreenColumn
        }
        item { SectionCard(stringResource(R.string.analyzer_checks)) { CheckList(a.checks) } }
        if (a.summary?.buildAge?.let { it != com.nemesisbridge.sow.BuildAge.SAME } == true) item { BuildAgeNotice(a.summary, forEditor = true) }
        item {
            SectionCard(stringResource(R.string.analyzer_metadata)) {
                val sfo = a.bundle.paramSfo
                KeyValue(stringResource(R.string.label_title_id), a.bundle.titleId ?: "—", mono = true)
                KeyValue(stringResource(R.string.label_title), sfo?.mainTitle ?: "—")
                sfo?.subTitle?.takeIf { it.isNotBlank() }?.let { KeyValue(stringResource(R.string.label_subtitle), it) }
                KeyValue(stringResource(R.string.label_dir), a.bundle.saveDirectory ?: "—", mono = true)
                // Shown masked: the account id is preserved, never displayed in full or sent anywhere.
                KeyValue(stringResource(R.string.label_account), sfo?.accountIdHex?.let { it.take(4) + "…" + it.takeLast(2) } ?: "—", mono = true)
                a.checksum?.let { KeyValue(stringResource(R.string.label_checksum), "${it.stored.hex32()} ${if (it.matches) "✓" else "✗"}", mono = true) }
            }
        }
        item {
            SectionCard(stringResource(R.string.analyzer_files)) {
                a.bundle.entries.forEach { e ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            e.path, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontWeight = if (e.path == a.bundle.mainEntryPath) FontWeight.Bold else null,
                        )
                        Text(formatBytes(e.data.size.toLong()), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        val summary = a.summary ?: return@ScreenColumn
        if (summary.statistics.isNotEmpty()) {
            item {
                SectionCard(stringResource(R.string.analyzer_stats)) {
                    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
                    summary.statistics.forEach { (k, v) -> KeyValue(statName(k), String.format(locale, "%,d", v)) }
                }
            }
        }
        item {
            SectionCard(stringResource(R.string.analyzer_structure)) {
                KeyValue(stringResource(R.string.label_container), "SAVE v${summary.containerVersion}")
                KeyValue(stringResource(R.string.label_size), formatBytes(summary.totalSize.toLong()))
                KeyValue(stringResource(R.string.label_header08), summary.headerField08.hex32(), mono = true)
                KeyValue(stringResource(R.string.label_global), summary.globalTag.hex32(), mono = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    summary.globalChunks.forEach { StatusPill("${it.tag} v${it.version} · ${formatBytes(it.payloadSize.toLong())}", MaterialTheme.colorScheme.secondary) }
                }
            }
        }
        items(summary.slots) { slot ->
            var open by rememberSaveable(slot.index) { mutableStateOf(false) }
            SectionCard(null) {
                Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.analyzer_slot, slot.index + 1), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            stringResource(R.string.slot_line, "${slot.version ?: "-"}", slot.chunks.size, formatBytes(slot.encodedSize.toLong())),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null)
                }
                AnimatedVisibility(open) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        slot.chunks.forEach { c ->
                            Row(Modifier.fillMaxWidth()) {
                                Text(c.tag, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(0.3f), style = MaterialTheme.typography.bodySmall)
                                Text("v${c.version}", fontFamily = FontFamily.Monospace, modifier = Modifier.weight(0.3f), style = MaterialTheme.typography.bodySmall)
                                Text(formatBytes(c.payloadSize.toLong()), modifier = Modifier.weight(0.4f), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
        if (summary.versionDifferences.isNotEmpty()) {
            item {
                SectionCard(stringResource(R.string.analyzer_versions)) {
                    summary.versionDifferences.forEach {
                        Text(
                            stringResource(
                                R.string.version_diff_line, "${it.location}/${it.tag}",
                                it.found?.toString() ?: stringResource(R.string.version_missing),
                                it.reference?.toString() ?: stringResource(R.string.version_none),
                            ),
                            fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
        if (a.canConvert) item { Button(onClick = { go(Screen.Bridge) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.go_bridge)) } }
    }
}

// ============================================================================ Bridge

/** Holds the artifact a CreateDocument launcher is saving, so the result callback knows what to write. */
@Composable
internal fun rememberArtifactSaver(onSave: (ExportArtifact, Uri) -> Unit): (ExportArtifact) -> Unit {
    var pending by remember { mutableStateOf<ExportArtifact?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val a = pending
        pending = null
        if (uri != null && a != null) onSave(a, uri)
    }
    return { artifact -> pending = artifact; launcher.launch(artifact.fileName) }
}

@Composable
fun BridgeScreen(state: UiState, padding: PaddingValues, vm: BridgeViewModel, go: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val noBrowser = stringResource(R.string.no_browser)
    val save = rememberArtifactSaver { a, uri -> vm.saveArtifact(a, uri, SaveTarget.EDITOR) }
    val a = state.analysis
    ScreenColumn(padding) {
        if (a == null) { item { EmptyState(stringResource(R.string.empty_import_first)) }; return@ScreenColumn }
        if (!a.canConvert) {
            item { SectionCard(null) { Notice(stringResource(R.string.bridge_not_ready), LocalStatusColors.current.fail, Icons.Filled.Warning) } }
            return@ScreenColumn
        }
        item {
            SectionCard(stringResource(R.string.bridge_settings)) {
                OutlinedTextField(
                    value = state.pcUserIdHex, onValueChange = vm::setPcUserId, singleLine = true,
                    label = { Text(stringResource(R.string.bridge_user_id)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    isError = com.nemesisbridge.pc.PcSaveWrapper.parseUserId(state.pcUserIdHex) == null,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.bridge_user_id_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = state.editorUrl, onValueChange = vm::setEditorUrl, singleLine = true,
                    label = { Text(stringResource(R.string.bridge_editor_url)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        item {
            SectionCard(stringResource(R.string.bridge_step1)) {
                val pkg = state.editorPackage
                if (pkg == null) {
                    Button(onClick = vm::prepareEditorFiles, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.bridge_prepare)) }
                } else {
                    CheckList(pkg.checks)
                    ArtifactRow(pkg.pcSave, stringResource(R.string.bridge_save_pc), stringResource(R.string.artifact_pc), pkg.pcSave.fileName in state.savedEditorFiles, primary = true) { save(pkg.pcSave) }
                    ArtifactRow(pkg.decryptedSave, stringResource(R.string.bridge_save_raw), stringResource(R.string.artifact_raw), pkg.decryptedSave.fileName in state.savedEditorFiles, primary = false) { save(pkg.decryptedSave) }
                }
            }
        }
        item {
            SectionCard(stringResource(R.string.bridge_step2)) {
                Notice(stringResource(R.string.bridge_third_party), LocalStatusColors.current.warn, Icons.Filled.Warning)
                Button(
                    onClick = {
                        try {
                            val uri = state.editorUrl.ifBlank { com.nemesisbridge.app.Settings.DEFAULT_EDITOR_URL }.toUri()
                            if (uri.scheme != "https" && uri.scheme != "http") throw ActivityNotFoundException()
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
                        } catch (e: ActivityNotFoundException) {
                            Toast.makeText(ctx, noBrowser, Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.bridge_open_editor)) }
            }
        }
        item {
            SectionCard(stringResource(R.string.bridge_step3)) {
                Text(stringResource(R.string.bridge_step3_text), style = MaterialTheme.typography.bodyMedium)
                FilledTonalButton(onClick = { go(Screen.Export) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.bridge_go_export)) }
            }
        }
    }
}

@Composable
internal fun ArtifactRow(artifact: ExportArtifact, action: String, description: String, saved: Boolean, primary: Boolean, onSave: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(artifact.fileName, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (saved) Icon(Icons.Filled.CheckCircle, stringResource(R.string.saved), tint = LocalStatusColors.current.pass, modifier = Modifier.size(18.dp))
            Text(formatBytes(artifact.data.size.toLong()), style = MaterialTheme.typography.bodySmall)
        }
        Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (primary) Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) { Text(action) }
        else OutlinedButton(onClick = onSave, modifier = Modifier.fillMaxWidth()) { Text(action) }
    }
}

// ============================================================================ Restore & Export

@Composable
fun ExportScreen(state: UiState, padding: PaddingValues, vm: BridgeViewModel) {
    val pickEdited = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importEdited) }
    val save = rememberArtifactSaver { a, uri -> vm.saveArtifact(a, uri, SaveTarget.PS4_OUTPUT) }
    var pendingBackup by remember { mutableStateOf<BackupRecord?>(null) }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val b = pendingBackup
        pendingBackup = null
        if (uri != null && b != null) vm.exportBackup(b, uri)
    }
    val a = state.analysis
    ScreenColumn(padding) {
        if (a == null || !a.canConvert) {
            item { EmptyState(stringResource(if (a == null) R.string.empty_import_first else R.string.bridge_not_ready)) }
        } else {
            item {
                SectionCard(stringResource(R.string.export_step1)) {
                    Button(onClick = { pickEdited.launch(arrayOf("*/*")) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.export_pick_edited))
                    }
                    state.edited?.let { CheckList(it.checks) }
                }
            }
            val edited = state.edited
            if (edited != null) {
                item {
                    SectionCard(stringResource(R.string.export_changes)) {
                        if (edited.diff.identical) Text(stringResource(R.string.export_no_changes))
                        edited.diff.items.forEach { d ->
                            val color = when (d.severity) {
                                DiffSeverity.STRUCTURAL -> LocalStatusColors.current.fail
                                DiffSeverity.CAUTION -> LocalStatusColors.current.warn
                                DiffSeverity.INFO -> LocalStatusColors.current.info
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                StatusPill(d.location, color)
                                Text(d.description, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content), modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                item {
                    SectionCard(stringResource(R.string.export_step2)) {
                        val o = state.buildOptions
                        OptionSwitch(stringResource(R.string.export_opt_global), stringResource(R.string.export_opt_global_help), o.restoreOriginalGlobalBlock) {
                            vm.setBuildOptions(o.copy(restoreOriginalGlobalBlock = it))
                        }
                        OptionSwitch(stringResource(R.string.export_opt_structural), stringResource(R.string.export_opt_structural_help), o.allowStructuralChanges) {
                            vm.setBuildOptions(o.copy(allowStructuralChanges = it))
                        }
                        OutlinedTextField(
                            value = state.apolloUserIdHex, onValueChange = vm::setApolloUserId, singleLine = true,
                            label = { Text(stringResource(R.string.export_apollo_user)) }, modifier = Modifier.fillMaxWidth(),
                        )
                        Button(onClick = vm::buildPs4, enabled = !state.busy && edited.canBuild, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.export_build))
                        }
                    }
                }
            }
            val build = state.build
            if (build != null) {
                item {
                    SectionCard(stringResource(R.string.export_step3)) {
                        CheckList(build.checks)
                        KeyValue(stringResource(R.string.label_checksum), build.result.checksum.hex32(), mono = true)
                        ArtifactRow(build.result.systemDat, stringResource(R.string.export_save_sysdat), stringResource(R.string.artifact_sysdat), build.result.systemDat.fileName in state.savedOutputs, primary = true) {
                            save(build.result.systemDat)
                        }
                        build.result.zip?.let { z ->
                            ArtifactRow(z, stringResource(R.string.export_save_zip), stringResource(R.string.artifact_zip), z.fileName in state.savedOutputs, primary = false) { save(z) }
                        }
                        Text(stringResource(R.string.export_ps4_steps), style = MaterialTheme.typography.bodyMedium)
                        Text(build.result.apolloImportPath, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                        Notice(stringResource(R.string.export_untested), LocalStatusColors.current.warn, Icons.Filled.Warning)
                    }
                }
            }
        }
        item {
            SectionCard(stringResource(R.string.export_backups)) {
                if (state.backups.isEmpty()) Text(stringResource(R.string.export_no_backups), color = MaterialTheme.colorScheme.onSurfaceVariant)
                state.backups.forEach { b ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(b.originalName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${backupLabel(b.label)} · ${formatBytes(b.size)} · ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(b.createdMillis))}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { pendingBackup = b; backupLauncher.launch(b.originalName.substringAfterLast('/')) }) {
                            Text(stringResource(R.string.export_backup_copy))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun OptionSwitch(title: String, help: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

// ============================================================================ Logs

@Composable
fun LogsScreen(vm: BridgeViewModel, padding: PaddingValues) {
    val entries by vm.log.entries.collectAsState()
    val exportLog = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri -> uri?.let(vm::exportLog) }
    val colors = LocalStatusColors.current
    ScreenColumn(padding) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { exportLog.launch("nemesis-bridge-log.txt") }, enabled = entries.isNotEmpty()) { Text(stringResource(R.string.logs_export)) }
                OutlinedButton(onClick = vm::clearLog, enabled = entries.isNotEmpty()) { Text(stringResource(R.string.logs_clear)) }
            }
        }
        if (entries.isEmpty()) item { EmptyState(stringResource(R.string.logs_empty)) }
        items(entries.asReversed()) { e ->
            val status = when (e.level) {
                LogLevel.SUCCESS -> CheckStatus.PASS
                LogLevel.WARNING -> CheckStatus.WARN
                LogLevel.ERROR -> CheckStatus.FAIL
                LogLevel.INFO -> CheckStatus.INFO
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                Icon(statusIcon(status), null, tint = when (status) {
                    CheckStatus.PASS -> colors.pass; CheckStatus.WARN -> colors.warn; CheckStatus.FAIL -> colors.fail; CheckStatus.INFO -> colors.info
                }, modifier = Modifier.padding(top = 2.dp).size(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "${DateFormat.getTimeInstance(DateFormat.MEDIUM).format(Date(e.timestampMillis))} · ${e.module}",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(e.message, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content))
                }
            }
        }
    }
}
