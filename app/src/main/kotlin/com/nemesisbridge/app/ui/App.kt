package com.nemesisbridge.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nemesisbridge.app.BridgeViewModel
import com.nemesisbridge.app.R
import com.nemesisbridge.app.Res

enum class Screen(val label: Int, val title: Int, val icon: ImageVector) {
    Home(R.string.nav_home, R.string.title_home, Icons.Filled.Home),
    Import(R.string.nav_import, R.string.title_import, Icons.Filled.Add),
    Analyzer(R.string.nav_analyzer, R.string.title_analyzer, Icons.Filled.Search),
    Bridge(R.string.nav_bridge, R.string.title_bridge, Icons.Filled.Edit),
    Export(R.string.nav_export, R.string.title_export, Icons.AutoMirrored.Filled.Send),
    Logs(R.string.nav_logs, R.string.title_logs, Icons.AutoMirrored.Filled.List),
    PcToPs4(R.string.nav_pc_to_ps4, R.string.title_pc_to_ps4, Icons.AutoMirrored.Filled.ArrowForward),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NemesisApp(vm: BridgeViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf(Screen.Home) }
    val snackbar = remember { SnackbarHostState() }
    val dismiss = stringResource(R.string.dismiss)

    val context = LocalContext.current
    LaunchedEffect(state.message) {
        val m = state.message ?: return@LaunchedEffect
        val args = m.args.map { if (it is Res) context.getString(it.id) else it }.toTypedArray()
        snackbar.showSnackbar(context.getString(m.res, *args), actionLabel = dismiss, duration = if (m.isError) SnackbarDuration.Long else SnackbarDuration.Short)
        vm.consumeMessage()
    }

    NavigationSuiteScaffold(
        navigationSuiteItems = {
            // Logs (top bar) and PC -> PS4 (Home card) are reached from elsewhere: a phone bar holds five items.
            Screen.entries.filter { it != Screen.Logs && it != Screen.PcToPs4 }.forEach { s ->
                item(
                    selected = screen == s,
                    onClick = { screen = s },
                    icon = { Icon(s.icon, contentDescription = null) },
                    label = { Text(stringResource(s.label), maxLines = 1) },
                )
            }
        },
    ) {
        Scaffold(
            topBar = {
                Column {
                    TopAppBar(
                        title = { Text(stringResource(screen.title)) },
                        actions = {
                            IconButton(onClick = { screen = Screen.Logs }) {
                                Icon(Screen.Logs.icon, contentDescription = stringResource(R.string.nav_logs))
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                    )
                    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            val go: (Screen) -> Unit = { screen = it }
            when (screen) {
                Screen.Home -> HomeScreen(state, padding, go, vm::resetSession)
                Screen.Import -> ImportScreen(state, padding, vm, go)
                Screen.Analyzer -> AnalyzerScreen(state, padding, go)
                Screen.Bridge -> BridgeScreen(state, padding, vm, go)
                Screen.Export -> ExportScreen(state, padding, vm)
                Screen.Logs -> LogsScreen(vm, padding)
                Screen.PcToPs4 -> PcToPs4Screen(state, padding, vm, go)
            }
        }
    }
}
