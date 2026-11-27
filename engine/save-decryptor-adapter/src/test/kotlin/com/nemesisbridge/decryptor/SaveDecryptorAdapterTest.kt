package com.nemesisbridge.decryptor

import com.nemesisbridge.common.SaveFormatException
import com.nemesisbridge.common.SyntheticPs4
import com.nemesisbridge.common.TestData
import com.nemesisbridge.ps4.Ps4SaveHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SaveDecryptorAdapterTest {
    @Test
    fun classification() {
        assertEquals(DataState.DecryptedSave, SaveDecryptorAdapter.classify(TestData.bytes("synthetic_small.dat")))
        assertEquals(DataState.PcWrapped, SaveDecryptorAdapter.classify(TestData.bytes("5fe91ade_ShadowOfWar.sav")))
        assertEquals(DataState.ParamSfoOnly, SaveDecryptorAdapter.classify(SyntheticPs4.shadowOfWarSfo()))
        assertEquals(DataState.Ps4SealedKey, SaveDecryptorAdapter.classify("pfsSKKey".toByteArray() + ByteArray(88)))
        assertEquals(DataState.Compressed, SaveDecryptorAdapter.classify(byteArrayOf(0x78, 0x9C.toByte(), 1, 2)))
        assertTrue(SaveDecryptorAdapter.classify(Random(1).nextBytes(64 * 1024)) is DataState.Opaque)
        assertTrue(SaveDecryptorAdapter.classify(ByteArray(10)) is DataState.Unknown)
    }

    @Test
    fun `encrypted input is refused with instructions`() {
        val b = Ps4SaveHandler().openSingleFile("SYSTEM.DAT", Random(2).nextBytes(64 * 1024))
        try {
            SaveDecryptorAdapter.requireDecrypted(b)
            error("expected failure")
        } catch (e: SaveFormatException) {
            assertEquals("NOT_DECRYPTED", e.code)
            assertTrue(e.message!!.contains("Apollo"))
        }
    }
}
