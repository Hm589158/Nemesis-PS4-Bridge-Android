package com.nemesisbridge.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.nemesisbridge.app.ui.AnalyzerScreen
import com.nemesisbridge.app.ui.BridgeScreen
import com.nemesisbridge.app.ui.ExportScreen
import com.nemesisbridge.app.ui.HomeScreen
import com.nemesisbridge.app.ui.ImportScreen
import com.nemesisbridge.app.ui.NemesisApp
import com.nemesisbridge.app.ui.NemesisTheme
import com.nemesisbridge.app.ui.PcToPs4Screen
import com.nemesisbridge.bridge.ImportKind
import com.nemesisbridge.bridge.NemesisBridge
import com.nemesisbridge.checksum.ShadowOfWarPs4Checksum
import com.nemesisbridge.common.SyntheticPs4
import com.nemesisbridge.common.TestData
import com.nemesisbridge.pc.PcSaveWrapper
import com.nemesisbridge.sow.ShadowOfWarParser
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders every screen with real engine results (synthetic PS4 save) on the JVM, checks key content,
 * and writes screenshots to $SCREENSHOT_DIR when it is set.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h1400dp-xxhdpi")
class ScreenRenderTest {
    @get:Rule val compose = createComposeRule()

    private val vm by lazy { BridgeViewModel(ApplicationProvider.getApplicationContext()) }

    private fun fullState(): UiState {
        val bridge = NemesisBridge()
        val sys = ShadowOfWarPs4Checksum.apply(TestData.bytes("synthetic_large.dat"))
        val analysis = bridge.importPs4("CUSA04402-SAVEDATA00_2026-11-27_101500.zip", SyntheticPs4.apolloZip(sys), ImportKind.ZIP)
        val pkg = bridge.exportForEditor(analysis)
        val tree = ShadowOfWarParser.parse(sys).tree
        val g = tree.globalChunks.map { if (it.tag == "GPDC") it.withPayload(it.payload + byteArrayOf(1)) else it }
        val editedPc = PcSaveWrapper.wrap(ShadowOfWarParser.serialize(tree.copy(globalChunks = g)), 0)
        val edited = bridge.importEdited(analysis, pkg.pcSave.fileName, editedPc)
        val build = bridge.buildPs4(analysis, edited)
        return UiState(analysis = analysis, editorPackage = pkg, savedEditorFiles = setOf(pkg.pcSave.fileName), edited = edited, build = build)
    }

    private fun shot(name: String, dark: Boolean = true, content: @Composable () -> Unit) {
        compose.setContent {
            NemesisTheme(dark = dark, dynamic = false) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() }
            }
        }
        val dir = System.getProperty("screenshot.dir")
        if (dir != null) compose.onRoot().captureRoboImage(File(dir, "$name.png").path)
    }

    /**
     * Expands every folded "passed checks" row ("Show" / "عرض"). performScrollToNode searches the whole lazy
     * list, so rows that are not composed yet are found too; each is scrolled into view before the click.
     */
    private fun expandPassed(label: String = "Show") {
        repeat(6) {
            try {
                compose.onNode(hasScrollAction()).performScrollToNode(hasText(label))
            } catch (e: AssertionError) {
                return // no folded row left
            }
            compose.onAllNodesWithText(label)[0].performClick()
            compose.waitForIdle()
        }
        error("passed-checks rows did not expand")
    }

    private fun scrollTo(text: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text, substring = true))
    }

    /** Fails unless an item with exactly this text exists somewhere in the screen's scrolling list. */
    private fun assertInList(text: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))
    }

    @Test fun app_home_empty() {
        shot("01_home_empty") { NemesisApp(vm) }
        compose.onNodeWithText("Nemesis PS4 Bridge").assertExists()
    }

    @Test fun home_session() { shot("02_home_session") { HomeScreen(fullState(), PaddingValues(), {}, {}) } }
    @Test fun import_result() { shot("03_import") { ImportScreen(fullState(), PaddingValues(), vm) {} } }

    @Test fun analyzer() {
        shot("04_analyzer") { AnalyzerScreen(fullState(), PaddingValues()) {} }
        compose.onNodeWithText("Passed checks: 6").assertExists()
        expandPassed()
        assertInList("PS4 checksum (apollo-CUSA04402-add32)")
    }

    @Test fun bridge() { shot("05_bridge") { BridgeScreen(fullState(), PaddingValues(), vm) {} } }

    @Test fun export() {
        shot("06_export") { ExportScreen(fullState(), PaddingValues(), vm) }
        expandPassed()
        compose.onNodeWithText("Output re-analysis").assertExists()
    }

    @Test fun analyzer_light() { shot("07_analyzer_light", dark = false) { AnalyzerScreen(fullState(), PaddingValues()) {} } }

    @Config(qualifiers = "ar-w411dp-h1400dp-xxhdpi")
    @Test fun home_arabic() { shot("08_home_arabic") { HomeScreen(fullState(), PaddingValues(), {}, {}) } }

    @Config(qualifiers = "ar-w411dp-h1400dp-xxhdpi")
    @Test fun analyzer_arabic() {
        shot("10_analyzer_arabic") { AnalyzerScreen(fullState(), PaddingValues()) {} }
        // The folded row is on the first screen: tap it and check the result in place.
        compose.onNodeWithText("عرض").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("إخفاء").assertExists()
        compose.onNodeWithText("دورة كاملة دون فقدان").assertExists()
        scrollTo("الحاوية")
        compose.onNodeWithText("الحاوية").assertExists()
    }

    private fun pcState(withTarget: Boolean): UiState {
        val bridge = NemesisBridge()
        val pc = bridge.importPcSave("5a26db8b_ShadowOfWar.sav", PcSaveWrapper.wrap(TestData.bytes("synthetic_large.dat"), 0x5a26db8bL))
        val target = if (withTarget) bridge.importPs4(
            "CUSA04408-SAVEDATA00_2026-11-27_101500.zip",
            SyntheticPs4.apolloZip(ShadowOfWarPs4Checksum.apply(TestData.bytes("synthetic_small.dat"))), ImportKind.ZIP,
        ) else null
        return UiState(analysis = target, pcImport = pc, pcBuild = bridge.buildPs4FromPc(pc, target))
    }

    @Test fun pc_to_ps4() {
        shot("11_pc_to_ps4") { PcToPs4Screen(pcState(withTarget = false), PaddingValues(), vm) {} }
        expandPassed()
        assertInList("Game data carried over")
    }

    @Config(qualifiers = "ar-w411dp-h1400dp-xxhdpi")
    @Test fun pc_to_ps4_arabic_with_target() {
        shot("12_pc_to_ps4_ar_target") { PcToPs4Screen(pcState(withTarget = true), PaddingValues(), vm) {} }
        expandPassed("عرض")
        assertInList("نقل بيانات اللعبة")
    }

    /** Shaped like the user's early-version PC save: format value 0x1C2E and a single story slot. */
    private fun olderPcState(): UiState {
        val base = ShadowOfWarParser.parse(TestData.bytes("synthetic_large.dat")).tree
        val older = base.copy(globalTag = 0x1C2E, slots = base.slots.take(1))
        val bridge = NemesisBridge()
        val pc = bridge.importPcSave("1c2ce90c_ShadowOfWar.sav", PcSaveWrapper.wrap(ShadowOfWarParser.serialize(older), 0x1c2ce90cL))
        return UiState(pcImport = pc)
    }

    @Config(qualifiers = "ar-w411dp-h1400dp-xxhdpi")
    @Test fun pc_to_ps4_older_build_arabic() {
        shot("13_pc_older_ar") { PcToPs4Screen(olderPcState(), PaddingValues(), vm) {} }
        compose.onNodeWithText("هذا الحفظ من إصدار أقدم للعبة").assertExists()
        compose.onNodeWithText("جاهز للمتابعة", substring = true).assertExists()
    }

    @Test fun pc_to_ps4_older_build() {
        shot("14_pc_older_en") { PcToPs4Screen(olderPcState(), PaddingValues(), vm) {} }
        compose.onNodeWithText("This save is from an older game version").assertExists()
    }

    @Config(qualifiers = "ar-w411dp-h1400dp-xxhdpi")
    @Test fun home_arabic_modes() {
        shot("15_home_ar") { HomeScreen(olderPcState(), PaddingValues(), {}, {}) }
        compose.onNodeWithText("تحويل حفظ PC إلى PS4").assertExists()
    }

    @Test fun refused_save() {
        val bad = ShadowOfWarPs4Checksum.apply(TestData.bytes("synthetic_small.dat")).also { it[300] = (it[300] + 1).toByte() }
        val state = UiState(analysis = NemesisBridge().importPs4("SYSTEM.DAT", bad, ImportKind.SINGLE_FILE))
        shot("09_analyzer_refused") { AnalyzerScreen(state, PaddingValues()) {} }
        compose.onNodeWithText("PS4 checksum (apollo-CUSA04402-add32)").assertExists()
    }
}
