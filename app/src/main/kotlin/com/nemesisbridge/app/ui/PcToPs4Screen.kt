package com.nemesisbridge.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import com.nemesisbridge.app.BridgeViewModel
import com.nemesisbridge.app.R
import com.nemesisbridge.app.SaveTarget
import com.nemesisbridge.app.UiState
import com.nemesisbridge.common.hex32
import com.nemesisbridge.pc.PcSaveWrapper

/** Direct conversion of a PC save to PS4, optionally into an imported PS4 save. */
@Composable
fun PcToPs4Screen(state: UiState, padding: PaddingValues, vm: BridgeViewModel, go: (Screen) -> Unit) {
    val pickPc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importPcSave) }
    val save = rememberArtifactSaver { a, uri -> vm.saveArtifact(a, uri, SaveTarget.PC_TO_PS4) }
    val pc = state.pcImport
    val target = state.analysis?.takeIf { it.canConvert }
    val warn = LocalStatusColors.current.warn

    ScreenColumn(padding) {
        item {
            SectionCard(stringResource(R.string.pc_step1)) {
                Text(stringResource(R.string.pc_intro), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = state.pcUserIdHex, onValueChange = vm::setPcUserId, singleLine = true,
                    label = { Text(stringResource(R.string.pc_user_id)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    isError = PcSaveWrapper.parseUserId(state.pcUserIdHex) == null,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = { pickPc.launch(arrayOf("*/*")) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.pc_pick))
                }
                if (pc != null) {
                    KeyValue(stringResource(R.string.label_source), pc.sourceName, mono = true)
                    pc.userId?.let { KeyValue(stringResource(R.string.label_pc_user), "%08x".format(it), mono = true) }
                    CheckList(pc.checks)
                }
            }
        }
        if (pc?.summary?.buildAge?.let { it != com.nemesisbridge.sow.BuildAge.SAME } == true) item { BuildAgeNotice(pc.summary, forEditor = false) }
        val summary = pc?.summary
        if (summary != null && summary.statistics.isNotEmpty()) {
            item {
                SectionCard(stringResource(R.string.analyzer_stats)) {
                    val locale = LocalConfiguration.current.locales[0]
                    summary.statistics.forEach { (k, v) -> KeyValue(statName(k), String.format(locale, "%,d", v)) }
                }
            }
        }
        if (pc != null && pc.canConvert) {
            item {
                SectionCard(stringResource(R.string.pc_step2)) {
                    if (target == null) {
                        Notice(stringResource(R.string.pc_target_none))
                        OutlinedButton(onClick = { go(Screen.Import) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pc_target_import)) }
                    } else {
                        val where = listOfNotNull(target.bundle.titleId, target.bundle.saveDirectory).joinToString(" · ").ifBlank { target.bundle.sourceName }
                        // First-strong isolate: keeps the Latin ids readable inside Arabic text.
                        OptionSwitch(stringResource(R.string.pc_use_target), stringResource(R.string.pc_use_target_help, "\u2068$where\u2069"), state.pcUseTarget, vm::setPcUseTarget)
                        if (state.pcUseTarget) {
                            OptionSwitch(stringResource(R.string.pc_use_global), stringResource(R.string.pc_use_global_help), state.pcOptions.useTargetGlobalBlock) {
                                vm.setPcOptions(state.pcOptions.copy(useTargetGlobalBlock = it))
                            }
                        } else {
                            Notice(stringResource(R.string.pc_target_none))
                        }
                    }
                    OutlinedTextField(
                        value = state.apolloUserIdHex, onValueChange = vm::setApolloUserId, singleLine = true,
                        label = { Text(stringResource(R.string.export_apollo_user)) }, modifier = Modifier.fillMaxWidth(),
                    )
                    Button(onClick = vm::buildPcToPs4, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pc_build)) }
                }
            }
        }
        val build = state.pcBuild
        if (build != null) {
            item {
                SectionCard(stringResource(R.string.pc_step3)) {
                    CheckList(build.checks)
                    KeyValue(stringResource(R.string.label_checksum), build.result.checksum.hex32(), mono = true)
                    ArtifactRow(
                        build.result.systemDat, stringResource(R.string.export_save_sysdat), stringResource(R.string.artifact_sysdat),
                        build.result.systemDat.fileName in state.savedPcOutputs, primary = true,
                    ) { save(build.result.systemDat) }
                    build.result.zip?.let { z ->
                        ArtifactRow(z, stringResource(R.string.export_save_zip), stringResource(R.string.artifact_zip), z.fileName in state.savedPcOutputs, primary = false) { save(z) }
                    }
                    Text(stringResource(R.string.export_ps4_steps), style = MaterialTheme.typography.bodyMedium)
                    Text(build.result.apolloImportPath, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    Notice(stringResource(R.string.pc_untested), warn, Icons.Filled.Warning)
                }
            }
        }
    }
}
