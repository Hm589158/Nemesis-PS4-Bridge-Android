package com.nemesisbridge.bridge

import com.nemesisbridge.backup.BackupManager
import com.nemesisbridge.checksum.ShadowOfWarPs4Checksum
import com.nemesisbridge.common.CheckStatus
import com.nemesisbridge.common.MemoryLog
import com.nemesisbridge.common.SaveFormatException
import com.nemesisbridge.common.SyntheticPs4
import com.nemesisbridge.common.TestData
import com.nemesisbridge.common.sha256Hex
import com.nemesisbridge.pc.PcSaveWrapper
import com.nemesisbridge.sow.Slot
import com.nemesisbridge.sow.SlotBody
import com.nemesisbridge.sow.ShadowOfWarParser
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * Phase 2 proof of concept: the full PS4 -> PC -> (editor) -> PC -> PS4 cycle on PS4-shaped data
 * (a SAVE container with the Apollo CUSA04402 checksum, inside an Apollo-style zip with param.sfo).
 */
class RoundTripTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun ps4SystemDat(name: String) = ShadowOfWarPs4Checksum.apply(TestData.bytes(name))

    private fun bridge(log: MemoryLog = MemoryLog()) = NemesisBridge(log, BackupManager(tmp.newFolder(), log))

    /** Stands in for Nemesis Save Editor: decrypts, changes one chunk payload, re-encrypts for the same id. */
    private fun simulatedEditor(pcFile: ByteArray, userId: Long, tag: String = "WHDC"): ByteArray {
        val plain = PcSaveWrapper.unwrap(pcFile, listOf(userId)).plaintext
        val tree = ShadowOfWarParser.parse(plain).tree
        val slot = tree.slots[0]
        val body = slot.body!!
        val chunks = body.chunks.map { c ->
            if (c.tag == tag) c.withPayload(c.payload.copyOf().also { it[0] = (it[0] + 1).toByte() } + byteArrayOf(9, 9, 9)) else c
        }
        val edited = tree.copy(slots = listOf(Slot(slot.kind, slot.prefixReserved, SlotBody(body.version, body.headerExtra, body.reserved, body.meta, chunks))) + tree.slots.drop(1))
        return PcSaveWrapper.wrap(ShadowOfWarParser.serialize(edited), userId)
    }

    @Test
    fun `full cycle with an edit keeps every other byte and file intact`() {
        val log = MemoryLog()
        val b = bridge(log)
        val sys = ps4SystemDat("synthetic_large.dat")
        val zip = SyntheticPs4.apolloZip(sys)
        val analysis = b.importPs4("CUSA04402-SAVEDATA00_2026-11-27_101500.zip", zip, ImportKind.ZIP)
        assertTrue(analysis.checks.joinToString("\n"), analysis.canConvert)
        assertNotNull(analysis.backup)

        val pkg = b.exportForEditor(analysis)
        assertEquals("00000000_ShadowOfWar.sav", pkg.pcSave.fileName)
        assertArrayEquals(sys, pkg.decryptedSave.data)

        val fromEditor = simulatedEditor(pkg.pcSave.data, 0)
        val edited = b.importEdited(analysis, "00000000_ShadowOfWar (1).sav", fromEditor)
        assertTrue(edited.checks.joinToString("\n"), edited.canBuild)
        assertEquals(listOf("slot #0/WHDC"), edited.diff.changedLocations)

        val final = b.buildPs4(analysis, edited)
        val out = final.result.systemDat.data
        assertTrue(ShadowOfWarPs4Checksum.verify(out).matches)
        assertEquals(sys.size + 3, out.size)
        assertEquals("/data/apollo/<user id>/CUSA04402_SAVEDATA00/SYSTEM.DAT", final.result.apolloImportPath)

        // Everything except the edited chunk, the derived sizes and the checksum is unchanged:
        val o = ShadowOfWarParser.parse(sys).tree
        val n = ShadowOfWarParser.parse(out).tree
        assertEquals(o.globalChunks, n.globalChunks)
        assertEquals(o.slots.drop(1), n.slots.drop(1))
        assertEquals(o.slots[0].body!!.chunks.filter { it.tag != "WHDC" }, n.slots[0].body!!.chunks.filter { it.tag != "WHDC" })

        // The rebuilt zip carries sce_sys (account/ownership metadata) and the icon byte for byte.
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(final.result.zip!!.data)).use { z ->
            while (true) { val e = z.nextEntry ?: break; entries[e.name] = z.readBytes() }
        }
        assertArrayEquals(SyntheticPs4.shadowOfWarSfo(), entries["savedata0/sce_sys/param.sfo"])
        assertEquals(analysis.bundle.entries.first { it.name == "icon0.png" }.sha256, entries["savedata0/sce_sys/icon0.png"]!!.sha256Hex())
        assertArrayEquals(out, entries["savedata0/SYSTEM.DAT"])
        assertTrue(log.snapshot().none { it.level.name == "ERROR" })
    }

    @Test
    fun `cycle without edits returns the original SYSTEM DAT byte for byte`() {
        for (name in TestData.SYNTHETIC) {
            val b = bridge()
            val sys = ps4SystemDat(name)
            val analysis = b.importPs4("SYSTEM.DAT", sys, ImportKind.SINGLE_FILE)
            val pkg = b.exportForEditor(analysis, 0x5fe91adeL)
            val edited = b.importEdited(analysis, pkg.pcSave.fileName, pkg.pcSave.data)
            assertTrue(edited.diff.identical)
            val final = b.buildPs4(analysis, edited)
            assertArrayEquals(name, sys, final.result.systemDat.data)
            assertTrue(final.checks.any { it.id == "noop" && it.status == CheckStatus.PASS })
        }
    }

    @Test
    fun `decrypted save from the editor is accepted too`() {
        val b = bridge()
        val sys = ps4SystemDat("synthetic_small.dat")
        val analysis = b.importPs4("SYSTEM.DAT", sys, ImportKind.SINGLE_FILE)
        val plain = PcSaveWrapper.unwrap(simulatedEditor(b.exportForEditor(analysis).pcSave.data, 0, "QSTD"), listOf(0)).plaintext
        val edited = b.importEdited(analysis, "ShadowOfWar_decrypted.sav", plain)
        assertFalse(edited.wasPcWrapped)
        assertTrue(ShadowOfWarPs4Checksum.verify(b.buildPs4(analysis, edited).result.systemDat.data).matches)
    }

    @Test
    fun `real PC save data as a PS4 SYSTEM DAT survives the full cycle`() {
        val dump = TestData.pcDump
        assumeTrue("SOW_PC_DUMP not set", dump != null)
        val sys = ShadowOfWarPs4Checksum.apply(dump!!.readBytes())
        val b = bridge()
        val analysis = b.importPs4("SYSTEM.DAT", sys, ImportKind.SINGLE_FILE)
        assertTrue(analysis.checks.joinToString("\n"), analysis.canConvert)
        assertTrue(analysis.checks.first { it.id == "versions" }.status == CheckStatus.PASS)
        val pkg = b.exportForEditor(analysis)
        val noEdit = b.buildPs4(analysis, b.importEdited(analysis, pkg.pcSave.fileName, pkg.pcSave.data))
        assertArrayEquals(sys, noEdit.result.systemDat.data)
        val withEdit = b.buildPs4(analysis, b.importEdited(analysis, pkg.pcSave.fileName, simulatedEditor(pkg.pcSave.data, 0)))
        assertTrue(ShadowOfWarPs4Checksum.verify(withEdit.result.systemDat.data).matches)
    }

    @Test
    fun `bad checksum, encrypted data and broken structure are refused before conversion`() {
        val b = bridge()
        val sys = ps4SystemDat("synthetic_small.dat")
        val badSum = sys.copyOf().also { it[200] = (it[200] + 1).toByte() }
        val a1 = b.importPs4("SYSTEM.DAT", badSum, ImportKind.SINGLE_FILE)
        assertFalse(a1.canConvert)
        assertEquals(CheckStatus.FAIL, a1.checks.first { it.id == "checksum" }.status)
        try { b.exportForEditor(a1); error("expected failure") } catch (e: SaveFormatException) { assertEquals("NOT_CONVERTIBLE", e.code) }

        val a2 = b.importPs4("SYSTEM.DAT", kotlin.random.Random(5).nextBytes(100_000), ImportKind.SINGLE_FILE)
        assertFalse(a2.canConvert)
        assertEquals(CheckStatus.FAIL, a2.checks.first { it.id == "data" }.status)

        val truncated = ShadowOfWarPs4Checksum.apply(sys.copyOf(sys.size))
        val a3 = b.importPs4("SYSTEM.DAT", truncated.copyOf(truncated.size - 10), ImportKind.SINGLE_FILE)
        assertFalse(a3.canConvert)
    }

    @Test
    fun `structural changes by the editor need explicit consent`() {
        val b = bridge()
        val analysis = b.importPs4("SYSTEM.DAT", ps4SystemDat("synthetic_small.dat"), ImportKind.SINGLE_FILE)
        val tree = ShadowOfWarParser.parse(analysis.bundle.main.data).tree
        val fewerSlots = PcSaveWrapper.wrap(ShadowOfWarParser.serialize(tree.copy(slots = tree.slots.dropLast(1))), 0)
        val edited = b.importEdited(analysis, "00000000_ShadowOfWar.sav", fewerSlots)
        assertTrue(edited.diff.hasStructuralChanges)
        try { b.buildPs4(analysis, edited); error("expected failure") } catch (e: SaveFormatException) { assertEquals("STRUCTURAL_CHANGES", e.code) }
        val forced = b.buildPs4(analysis, edited, BuildOptions(allowStructuralChanges = true))
        assertTrue(ShadowOfWarPs4Checksum.verify(forced.result.systemDat.data).matches)
    }

    @Test
    fun `original global block can be restored`() {
        val b = bridge()
        val sys = ps4SystemDat("synthetic_small.dat")
        val analysis = b.importPs4("SYSTEM.DAT", sys, ImportKind.SINGLE_FILE)
        val tree = ShadowOfWarParser.parse(sys).tree
        val g = tree.globalChunks.map { if (it.tag == "GPDC") it.withPayload(it.payload.copyOf().also { p -> p[0] = 0x55 }) else it }
        val pc = PcSaveWrapper.wrap(ShadowOfWarParser.serialize(tree.copy(globalChunks = g)), 0)
        val edited = b.importEdited(analysis, "00000000_ShadowOfWar.sav", pc)
        assertEquals(listOf("global/GPDC"), edited.diff.changedLocations)
        val restored = b.buildPs4(analysis, edited, BuildOptions(restoreOriginalGlobalBlock = true))
        assertArrayEquals(sys, restored.result.systemDat.data)
    }

    @Test
    fun `wrong user id on the edited file is reported, not guessed`() {
        val b = bridge()
        val analysis = b.importPs4("SYSTEM.DAT", ps4SystemDat("synthetic_small.dat"), ImportKind.SINGLE_FILE)
        val other = PcSaveWrapper.wrap(analysis.bundle.main.data, 0x77777777L)
        try { b.importEdited(analysis, "edited.sav", other); error("expected failure") } catch (e: SaveFormatException) { assertEquals("SOM3_WRONG_ID", e.code) }
        assertTrue(b.importEdited(analysis, "edited.sav", other, listOf(0x77777777L)).diff.identical)
    }

    /** Writes edited outputs for verification with external tools (tools/apollo-oracle) when BRIDGE_ARTIFACT_DIR is set. */
    @Test
    fun `write artifacts for external verification`() {
        val dir = System.getenv("BRIDGE_ARTIFACT_DIR")?.let { java.io.File(it) }
        assumeTrue("BRIDGE_ARTIFACT_DIR not set", dir != null)
        dir!!.mkdirs()
        val sources = TestData.SYNTHETIC.map { it to TestData.bytes(it) } + listOfNotNull(TestData.pcDump?.let { "save_dump.sav" to it.readBytes() })
        for ((name, plain) in sources) {
            val b = bridge()
            val analysis = b.importPs4("SYSTEM.DAT", ShadowOfWarPs4Checksum.apply(plain), ImportKind.SINGLE_FILE)
            val pkg = b.exportForEditor(analysis)
            val final = b.buildPs4(analysis, b.importEdited(analysis, pkg.pcSave.fileName, simulatedEditor(pkg.pcSave.data, 0)))
            java.io.File(dir, "$name.edited.SYSTEM.DAT").writeBytes(final.result.systemDat.data)
            java.io.File(dir, "$name.00000000_ShadowOfWar.sav").writeBytes(pkg.pcSave.data)
        }
    }
}
