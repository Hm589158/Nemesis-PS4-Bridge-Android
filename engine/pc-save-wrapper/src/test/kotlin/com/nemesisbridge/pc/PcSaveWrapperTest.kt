package com.nemesisbridge.pc

import com.nemesisbridge.common.SaveFormatException
import com.nemesisbridge.common.TestData
import com.nemesisbridge.common.sha256Hex
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PcSaveWrapperTest {
    private val plain = TestData.bytes("synthetic_small.dat")

    @Test
    fun `output is identical to the independent reference implementation`() {
        // testdata/5fe91ade_ShadowOfWar.sav was made by tools/apollo-oracle/pc_vector.py (port of the MIT converter).
        val reference = TestData.bytes("5fe91ade_ShadowOfWar.sav")
        val ours = PcSaveWrapper.wrap(plain, 0x5fe91adeL)
        assertEquals(reference.sha256Hex(), ours.sha256Hex())
        assertArrayEquals(plain, PcSaveWrapper.unwrap(reference, listOf(0x5fe91adeL)).plaintext)
    }

    @Test
    fun `round trip for several ids`() {
        for (id in listOf(0L, 1L, 0x5fe91adeL, 0xFFFFFFFFL)) {
            val wrapped = PcSaveWrapper.wrap(plain, id)
            val r = PcSaveWrapper.unwrap(wrapped, listOf(id))
            assertEquals(id, r.userId)
            assertArrayEquals(plain, r.plaintext)
        }
    }

    @Test
    fun `wrong id is detected`() {
        val wrapped = PcSaveWrapper.wrap(plain, 0x12345678L)
        assertNull(PcSaveWrapper.decryptWith(wrapped, 0x12345679L))
        try {
            PcSaveWrapper.unwrap(wrapped, listOf(0L, 1L))
            error("expected failure")
        } catch (e: SaveFormatException) {
            assertEquals("SOM3_WRONG_ID", e.code)
        }
        assertEquals(0x12345678L, PcSaveWrapper.unwrap(wrapped, listOf(0L, 0x12345678L)).userId)
    }

    @Test
    fun `tampered ciphertext is detected`() {
        val wrapped = PcSaveWrapper.wrap(plain, 0L)
        wrapped[100] = (wrapped[100] + 1).toByte()
        assertNull(PcSaveWrapper.decryptWith(wrapped, 0L))
    }

    @Test(expected = SaveFormatException::class)
    fun `inconsistent header length is rejected`() {
        PcSaveWrapper.readHeader(PcSaveWrapper.wrap(plain, 0L).copyOf(200))
    }

    @Test
    fun `file names`() {
        assertEquals("00000000_ShadowOfWar.sav", PcSaveWrapper.fileNameFor(0))
        assertEquals("0a1b2c3d_ShadowOfWar.sav", PcSaveWrapper.fileNameFor(0x0a1b2c3dL))
        assertEquals(0x5fe91adeL, PcSaveWrapper.idFromFileName("5fe91ade_ShadowOfWar.sav"))
        assertEquals(0x5fe91adeL, PcSaveWrapper.idFromFileName("5fe91ade_2_ShadowOfWar (1).sav"))
        assertNull(PcSaveWrapper.idFromFileName("DESKTOP-ABC_ShadowOfWar.sav"))
        assertEquals(0x10L, PcSaveWrapper.parseUserId("0x10"))
        assertNull(PcSaveWrapper.parseUserId("xyz"))
        assertTrue(PcSaveWrapper.isWrapped(PcSaveWrapper.wrap(plain, 0)))
    }
}
