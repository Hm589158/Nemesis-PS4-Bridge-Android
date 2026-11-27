package com.nemesisbridge.bridge

import com.nemesisbridge.backup.BackupManager
import com.nemesisbridge.checksum.ShadowOfWarPs4Checksum
import com.nemesisbridge.common.CheckStatus
import com.nemesisbridge.common.MemoryLog
import com.nemesisbridge.common.SaveFormatException
import com.nemesisbridge.common.SyntheticPs4
import com.nemesisbridge.common.TestData
import com.nemesisbridge.pc.PcSaveWrapper
import com.nemesisbridge.sow.ShadowOfWarParser
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class PcToPs4Test {
    @get:Rule val tmp = TemporaryFolder()

    private fun bridge() = MemoryLog().let { NemesisBridge(it, BackupManager(tmp.newFolder(), it)) }

    private fun code(block: () -> Unit): String = try { block(); "none" } catch (e: SaveFormatException) { e.code }

    @Test
    fun `PC save becomes a SYSTEM DAT that differs only in the checksum field`() {
        val oracle = TestData.oracle()
        for (name in TestData.SYNTHETIC) {
            val plain = TestData.bytes(name)
            val pcFile = PcSaveWrapper.wrap(plain, 0x5a26db8bL)
            val b = bridge()
            val pc = b.importPcSave("5a26db8b_ShadowOfWar.sav", pcFile)
            assertTrue(pc.checks.joinToString("\n"), pc.canConvert)
            assertEquals(0x5a26db8bL, pc.userId)
            assertEquals(CheckStatus.PASS, pc.checks.first { it.id == "pcreencrypt" }.status)

            val out = b.buildPs4FromPc(pc)
            val sys = out.result.systemDat.data
            assertEquals("SYSTEM.DAT", out.result.systemDat.fileName)
            assertNull(out.result.zip)
            // The checksum is the one Apollo writes, and nothing else changes.
            assertEquals(name, oracle.getValue(name), ShadowOfWarPs4Checksum.stored(sys))
            assertArrayEquals(ShadowOfWarPs4Checksum.apply(plain), sys)
            assertTrue(out.checks.any { it.id == "carried" && it.status == CheckStatus.PASS })
            assertTrue(out.checks.any { it.id == "container" })
        }
    }

    @Test
    fun `decrypted PC data and the id typed by the user are accepted`() {
        val plain = TestData.bytes("synthetic_small.dat")
        val b = bridge()
        assertFalse(b.importPcSave("ShadowOfWar_decrypted.sav", plain).wasPcWrapped)
        val renamed = PcSaveWrapper.wrap(plain, 0x11223344L)
        assertEquals("SOM3_WRONG_ID", code { b.importPcSave("MYPC_ShadowOfWar.sav", renamed) })
        assertEquals(0x11223344L, b.importPcSave("MYPC_ShadowOfWar.sav", renamed, listOf(0x11223344L)).userId)
    }

    @Test
    fun `invalid inputs are refused`() {
        val b = bridge()
        assertEquals("NOT_PC_SAVE", code { b.importPcSave("x.sav", kotlin.random.Random(3).nextBytes(50_000)) })
        assertEquals("NOT_PC_SAVE", code { b.importPcSave("x.sav", SyntheticPs4.shadowOfWarSfo()) })
        val broken = TestData.bytes("synthetic_small.dat").copyOf(3000)
        val pc = b.importPcSave("x.sav", PcSaveWrapper.wrap(broken, 0))
        assertFalse(pc.canConvert)
        assertEquals(CheckStatus.FAIL, pc.checks.first { it.id == "structure" }.status)
        assertEquals("NOT_CONVERTIBLE", code { b.buildPs4FromPc(pc) })
    }

    @Test
    fun `writing into an imported PS4 save keeps its files and can use its global block`() {
        val b = bridge()
        val ps4Plain = TestData.bytes("synthetic_small.dat")
        val target = b.importPs4("CUSA04402-SAVEDATA00_2026-11-27_101500.zip", SyntheticPs4.apolloZip(ShadowOfWarPs4Checksum.apply(ps4Plain)), ImportKind.ZIP)
        val pcPlain = TestData.bytes("synthetic_large.dat")
        val pc = b.importPcSave("00000000_ShadowOfWar.sav", PcSaveWrapper.wrap(pcPlain, 0))

        // Default: global block from the PS4 save, slots from the PC save.
        val out = b.buildPs4FromPc(pc, target)
        val tree = ShadowOfWarParser.parse(out.result.systemDat.data).tree
        assertEquals(ShadowOfWarParser.parse(ps4Plain).tree.globalChunks, tree.globalChunks)
        assertEquals(ShadowOfWarParser.parse(pcPlain).tree.slots, tree.slots)
        assertTrue(out.checks.any { it.id == "ps4global" })
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(out.result.zip!!.data)).use { z ->
            while (true) { val e = z.nextEntry ?: break; entries[e.name] = z.readBytes() }
        }
        assertArrayEquals(SyntheticPs4.shadowOfWarSfo(), entries["savedata0/sce_sys/param.sfo"])
        assertArrayEquals(out.result.systemDat.data, entries["savedata0/SYSTEM.DAT"])
        assertEquals("/data/apollo/<user id>/CUSA04402_SAVEDATA00/SYSTEM.DAT", out.result.apolloImportPath)

        // Opt-out: the PC global block is kept as well.
        val pcGlobal = b.buildPs4FromPc(pc, target, PcToPs4Options(useTargetGlobalBlock = false))
        assertArrayEquals(ShadowOfWarPs4Checksum.apply(pcPlain), pcGlobal.result.systemDat.data)
    }

    @Test
    fun `real PC save converts with only the checksum changing`() {
        val dump = TestData.pcDump
        assumeTrue("SOW_PC_DUMP not set", dump != null)
        val plain = dump!!.readBytes()
        val b = bridge()
        val pc = b.importPcSave("5fe91ade_ShadowOfWar.sav", PcSaveWrapper.wrap(plain, 0x5fe91adeL))
        assertTrue(pc.checks.joinToString("\n"), pc.canConvert)
        val sys = b.buildPs4FromPc(pc).result.systemDat.data
        assertEquals(TestData.oracle().getValue("save_dump.sav"), ShadowOfWarPs4Checksum.stored(sys))
        assertArrayEquals(ShadowOfWarPs4Checksum.apply(plain), sys)
    }

    @Test
    fun `older-build PC save converts with an explained warning`() {
        val base = ShadowOfWarParser.parse(TestData.bytes("synthetic_large.dat")).tree
        val older = base.copy(globalTag = 0x1C2E, slots = base.slots.take(1))
        val b = bridge()
        val pc = b.importPcSave("1c2ce90c_ShadowOfWar.sav", PcSaveWrapper.wrap(ShadowOfWarParser.serialize(older), 0x1c2ce90cL))
        assertTrue(pc.checks.joinToString("\n"), pc.canConvert)
        val versions = pc.checks.first { it.id == "versions" }
        assertEquals(CheckStatus.WARN, versions.status)
        assertTrue(versions.detail, versions.detail.contains("older game version"))
        assertEquals(CheckStatus.INFO, pc.checks.first { it.id == "slots" }.status)
        assertEquals(CheckStatus.INFO, pc.checks.first { it.id == "globaltag" }.status)
        assertEquals(com.nemesisbridge.sow.BuildAge.OLDER, pc.summary!!.buildAge)
        assertTrue(ShadowOfWarPs4Checksum.verify(b.buildPs4FromPc(pc).result.systemDat.data).matches)
    }
}
