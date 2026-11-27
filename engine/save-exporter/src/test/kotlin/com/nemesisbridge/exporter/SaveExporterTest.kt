package com.nemesisbridge.exporter

import com.nemesisbridge.checksum.ShadowOfWarPs4Checksum
import com.nemesisbridge.common.SaveFormatException
import com.nemesisbridge.common.SyntheticPs4
import com.nemesisbridge.common.TestData
import com.nemesisbridge.ps4.Ps4SaveHandler
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveExporterTest {
    private val exporter = SaveExporter()

    @Test
    fun `single file export sets the checksum and nothing else`() {
        val plain = TestData.bytes("synthetic_oneslot.dat")
        val bundle = Ps4SaveHandler().openSingleFile("SYSTEM.DAT", plain, "/data/apollo/0badc0de/CUSA04402_SAVE1/SYSTEM.DAT")
        val r = exporter.buildPs4(bundle, plain)
        assertNull(r.zip)
        assertEquals(TestData.oracle().getValue("synthetic_oneslot.dat"), r.checksum)
        assertArrayEquals(ShadowOfWarPs4Checksum.apply(plain), r.systemDat.data)
        assertEquals("/data/apollo/0badc0de/CUSA04402_SAVE1/SYSTEM.DAT", r.apolloImportPath)
    }

    @Test
    fun `zip export keeps the layout`() {
        val plain = TestData.bytes("synthetic_small.dat")
        val bundle = Ps4SaveHandler().openZip("x.zip", SyntheticPs4.apolloZip(ShadowOfWarPs4Checksum.apply(plain)))
        val r = exporter.buildPs4(bundle, plain, apolloUserId = "1A2B3C4D")
        assertTrue(r.zip!!.fileName.startsWith("CUSA04402-SAVEDATA00"))
        assertEquals("/data/apollo/1a2b3c4d/CUSA04402_SAVEDATA00/SYSTEM.DAT", r.apolloImportPath)
    }

    @Test(expected = SaveFormatException::class)
    fun `size field beyond the data is refused`() {
        val plain = TestData.bytes("synthetic_small.dat").copyOf(100)
        exporter.buildPs4(Ps4SaveHandler().openSingleFile("SYSTEM.DAT", plain), plain)
    }
}
