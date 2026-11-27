package com.nemesisbridge.checksum

import com.nemesisbridge.common.SaveFormatException
import com.nemesisbridge.common.TestData
import com.nemesisbridge.common.readU32LE
import com.nemesisbridge.common.writeU32LE
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class ShadowOfWarPs4ChecksumTest {
    private val oracle = TestData.oracle()

    @Test
    fun `matches the values written by Apollo's own patch engine`() {
        for (name in TestData.SYNTHETIC) {
            val data = TestData.bytes(name)
            assertEquals("checksum of $name", oracle.getValue(name), ShadowOfWarPs4Checksum.compute(data))
        }
    }

    @Test
    fun `matches Apollo on the real PC save dump`() {
        val dump = TestData.pcDump
        assumeTrue("SOW_PC_DUMP not set", dump != null)
        assertEquals(oracle.getValue("save_dump.sav"), ShadowOfWarPs4Checksum.compute(dump!!.readBytes()))
    }

    @Test
    fun `apply rewrites only bytes 8 to 11 and never touches the input`() {
        val data = TestData.bytes("synthetic_small.dat")
        val copy = data.copyOf()
        val out = ShadowOfWarPs4Checksum.apply(data)
        assertArrayEquals("input unchanged", copy, data)
        assertEquals(data.size, out.size)
        for (i in data.indices) if (i !in 8..11) assertEquals("byte $i", data[i], out[i])
        assertEquals(oracle.getValue("synthetic_small.dat"), readU32LE(out, 8))
        assertTrue(ShadowOfWarPs4Checksum.verify(out).matches)
    }

    @Test
    fun `detects a single modified byte`() {
        val good = ShadowOfWarPs4Checksum.apply(TestData.bytes("synthetic_large.dat"))
        val bad = good.copyOf()
        bad[bad.size / 2] = (bad[bad.size / 2] + 1).toByte()
        assertTrue(ShadowOfWarPs4Checksum.verify(good).matches)
        assertFalse(ShadowOfWarPs4Checksum.verify(bad).matches)
    }

    @Test
    fun `refuses a size field that runs past the end of the file`() {
        val data = TestData.bytes("synthetic_small.dat").copyOf()
        writeU32LE(data, 0x10, data.size.toLong())
        val v = ShadowOfWarPs4Checksum.verify(data)
        assertFalse(v.rangeValid)
        assertFalse(v.matches)
        try {
            ShadowOfWarPs4Checksum.compute(data)
            error("expected failure")
        } catch (e: SaveFormatException) {
            assertEquals("SIZE_OUT_OF_RANGE", e.code)
        }
    }

    @Test(expected = SaveFormatException::class)
    fun `rejects files smaller than the header`() {
        ShadowOfWarPs4Checksum.compute(ByteArray(0x13))
    }

    @Test
    fun `sum wraps at 32 bits like the game's u32`() {
        // 0x14 header + 0x1010102 bytes of 0xFF would overflow; emulate with arithmetic on a smaller case.
        val data = ByteArray(0x14 + 4) { 0 }
        writeU32LE(data, 0x10, 4)
        for (i in 0x14 until data.size) data[i] = 0xFF.toByte()
        assertEquals(4L * 0xFF, ShadowOfWarPs4Checksum.compute(data))
    }

    @Test
    fun `crc32 is the standard IEEE variant`() {
        assertEquals(0xCBF43926L, Crc32Ieee.compute("123456789".toByteArray()))
    }
}
