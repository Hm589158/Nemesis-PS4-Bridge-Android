package com.nemesisbridge.ps4

import com.nemesisbridge.common.SaveFormatException
import com.nemesisbridge.common.SyntheticPs4
import com.nemesisbridge.common.TestData
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class Ps4SaveHandlerTest {
    private val handler = Ps4SaveHandler()
    private val sys = TestData.bytes("synthetic_small.dat")

    @Test
    fun `param sfo fields are read`() {
        val sfo = ParamSfo.parse(SyntheticPs4.shadowOfWarSfo("SAVE0001"))
        assertEquals("CUSA04402", sfo.titleId)
        assertEquals("SAVE0001", sfo.saveDirectory)
        assertEquals("Middle-earth: Shadow of War", sfo.mainTitle)
        assertEquals("0807060504030201", sfo.accountIdHex)
        assertEquals(1024L, sfo.int("SAVEDATA_BLOCKS"))
    }

    @Test
    fun `apollo zip is opened and every entry kept byte for byte`() {
        val zip = SyntheticPs4.apolloZip(sys)
        val b = handler.openZip("CUSA04402-SAVEDATA00_2026-11-27_101500.zip", zip)
        assertEquals("savedata0/SYSTEM.DAT", b.mainEntryPath)
        assertArrayEquals(sys, b.main.data)
        assertEquals(3, b.entries.size)
        assertEquals("CUSA04402", b.titleId)
        assertEquals("SAVEDATA00", b.saveDirectory)
        assertArrayEquals(SyntheticPs4.shadowOfWarSfo(), b.entries.first { it.name == "param.sfo" }.data)
    }

    @Test
    fun `apollo zip name gives hints when param sfo is missing`() {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z -> z.putNextEntry(ZipEntry("X/SYSTEM.DAT")); z.write(sys); z.closeEntry() }
        val b = handler.openZip("CUSA04402-ABCDEF_2026-01-02_030405.zip", bos.toByteArray())
        assertNull(b.paramSfo)
        assertEquals("CUSA04402", b.titleId)
        assertEquals("ABCDEF", b.saveDirectory)
    }

    @Test
    fun `apollo decrypt folder path gives hints for single files`() {
        val b = handler.openSingleFile("SYSTEM.DAT", sys, "/data/apollo/1a2b3c4d/CUSA04402_SAVEDATA00/SYSTEM.DAT")
        assertEquals("CUSA04402", b.titleId)
        assertEquals("SAVEDATA00", b.saveDirectory)
        assertEquals("1a2b3c4d", b.apolloHints.userId)
    }

    @Test
    fun `folder import`() {
        val b = handler.openFolder("SAVEDATA00", listOf("SYSTEM.DAT" to sys, "sce_sys/param.sfo" to SyntheticPs4.shadowOfWarSfo()))
        assertEquals("CUSA04402", b.titleId)
        assertEquals(1, b.others.size)
    }

    private fun code(block: () -> Unit): String = try {
        block(); "none"
    } catch (e: SaveFormatException) { e.code }

    @Test
    fun `bad zips are refused`() {
        assertEquals("ZIP_EMPTY", code { handler.openZip("x.zip", ByteArray(100)) })
        val noMain = ByteArrayOutputStream().also { bos -> ZipOutputStream(bos).use { z -> z.putNextEntry(ZipEntry("a.bin")); z.write(1); z.closeEntry() } }
        assertEquals("NO_SYSTEM_DAT", code { handler.openZip("x.zip", noMain.toByteArray()) })
        val two = ByteArrayOutputStream().also { bos ->
            ZipOutputStream(bos).use { z ->
                for (p in listOf("a/SYSTEM.DAT", "b/SYSTEM.DAT")) { z.putNextEntry(ZipEntry(p)); z.write(sys); z.closeEntry() }
            }
        }
        assertEquals("MULTIPLE_SYSTEM_DAT", code { handler.openZip("x.zip", two.toByteArray()) })
        val slip = ByteArrayOutputStream().also { bos -> ZipOutputStream(bos).use { z -> z.putNextEntry(ZipEntry("../SYSTEM.DAT")); z.write(sys); z.closeEntry() } }
        assertEquals("UNSAFE_PATH", code { handler.openZip("x.zip", slip.toByteArray()) })
    }

    @Test(expected = SaveFormatException::class)
    fun `bad param sfo is refused by the sfo parser`() {
        ParamSfo.parse(ByteArray(40))
    }
}
