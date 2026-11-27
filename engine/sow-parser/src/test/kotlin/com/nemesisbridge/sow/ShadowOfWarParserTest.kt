package com.nemesisbridge.sow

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
import kotlin.random.Random

class ShadowOfWarParserTest {

    private fun expectError(code: String, block: () -> Unit) {
        try {
            block()
            error("expected $code")
        } catch (e: SaveFormatException) {
            assertEquals(e.message, code, e.code)
        }
    }

    @Test
    fun `synthetic saves round-trip byte for byte`() {
        for (name in TestData.SYNTHETIC) {
            val data = TestData.bytes(name)
            val parsed = ShadowOfWarParser.parse(data)
            assertArrayEquals(name, data, ShadowOfWarParser.serialize(parsed.tree))
            assertTrue("$name notes: ${parsed.notes}", parsed.notes.isEmpty())
        }
    }

    @Test
    fun `real PC save parses completely and round-trips`() {
        val file = TestData.pcDump
        assumeTrue("SOW_PC_DUMP not set", file != null)
        val data = file!!.readBytes()
        val parsed = ShadowOfWarParser.parse(data)
        assertArrayEquals(data, ShadowOfWarParser.serialize(parsed.tree))
        val tree = parsed.tree
        assertEquals(listOf("GOXC", "PERF", "PICB", "GPDC", "GMSC"), tree.globalChunks.map { it.tag })
        assertEquals(3, tree.slots.size)
        tree.slots.forEach { assertEquals(27, it.body!!.chunks.size) }
        val summary = SaveAnalyzer.summarize(tree, data.size)
        assertTrue("version diffs: ${summary.versionDifferences}", summary.versionDifferences.isEmpty())
        assertEquals(43L, summary.statistics["MaxLevelReached"])
        assertEquals(91190L, summary.statistics["TotalMirian"])
        assertEquals(4979L, summary.statistics["Kills"])
        assertEquals(SaveAnalyzer.STAT_NAMES.size, summary.statistics.size)
    }

    @Test
    fun `editing a payload recomputes every size field`() {
        val data = TestData.bytes("synthetic_small.dat")
        val tree = ShadowOfWarParser.parse(data).tree
        val slot = tree.slots[1]
        val body = slot.body!!
        val grown = body.chunks.map { if (it.tag == "IVMG") it.withPayload(it.payload + ByteArray(37) { 7 }) else it }
        val edited = tree.copy(slots = tree.slots.toMutableList().also { it[1] = Slot(slot.kind, slot.prefixReserved, SlotBody(body.version, body.headerExtra, body.reserved, body.meta, grown)) })
        val bytes = ShadowOfWarParser.serialize(edited)
        assertEquals(data.size + 37, bytes.size)
        val reparsed = ShadowOfWarParser.parse(bytes).tree
        assertEquals(edited, reparsed)
        assertEquals((bytes.size - 0x14).toLong(), readU32LE(bytes, 0x0C))
        val diff = SaveDiffer.diff(tree, reparsed)
        assertEquals(1, diff.items.size)
        assertEquals("slot #1/IVMG", diff.items[0].location)
        assertFalse(diff.hasStructuralChanges)
    }

    @Test
    fun `diff flags container-level changes as structural`() {
        val tree = ShadowOfWarParser.parse(TestData.bytes("synthetic_small.dat")).tree
        val fewer = tree.copy(slots = tree.slots.dropLast(1))
        assertTrue(SaveDiffer.diff(tree, fewer).hasStructuralChanges)
        val s = tree.slots[0]
        val noChunk = tree.copy(slots = listOf(Slot(s.kind, s.prefixReserved, SlotBody(s.body!!.version, s.body!!.headerExtra, s.body!!.reserved, s.body!!.meta, s.body!!.chunks.drop(1)))) + tree.slots.drop(1))
        assertTrue(SaveDiffer.diff(tree, noChunk).hasStructuralChanges)
        assertTrue(SaveDiffer.diff(tree, tree).identical)
    }

    @Test
    fun `truncated file is rejected`() {
        val data = TestData.bytes("synthetic_small.dat")
        expectError("BODY_SIZE_MISMATCH") { ShadowOfWarParser.parse(data.copyOf(data.size - 1)) }
    }

    @Test
    fun `truncated file with patched header sizes is still rejected`() {
        val data = TestData.bytes("synthetic_small.dat").copyOf(3000)
        writeU32LE(data, 0x0C, (data.size - 0x14).toLong())
        writeU32LE(data, 0x10, (data.size - 0x14).toLong())
        try {
            ShadowOfWarParser.parse(data)
            error("expected failure")
        } catch (e: SaveFormatException) {
            assertTrue(e.code, e.code in setOf("TRUNCATED", "CHUNK_OVERFLOW", "SLOT_REMAINING_MISMATCH"))
        }
    }

    @Test
    fun `trailing bytes are rejected`() {
        val data = TestData.bytes("synthetic_small.dat") + ByteArray(8)
        writeU32LE(data, 0x0C, (data.size - 0x14).toLong())
        writeU32LE(data, 0x10, (data.size - 0x14).toLong())
        expectError("TRAILING_DATA") { ShadowOfWarParser.parse(data) }
    }

    @Test
    fun `inconsistent chunk size is rejected`() {
        val data = TestData.bytes("synthetic_small.dat").copyOf()
        // first global chunk starts at 0x1C; its size field is at +8
        writeU32LE(data, 0x1C + 8, readU32LE(data, 0x1C + 8) + 1)
        expectError("CHUNK_SIZE_MISMATCH") { ShadowOfWarParser.parse(data) }
    }

    @Test
    fun `non-SAVE data is rejected`() {
        expectError("NOT_SAVE") { ShadowOfWarParser.parse(ByteArray(64) { 0x41 }) }
    }

    @Test
    fun `random corruption never crashes with anything but SaveFormatException`() {
        val base = TestData.bytes("synthetic_large.dat")
        val rnd = Random(1234)
        var rejected = 0
        repeat(3000) {
            val d = base.copyOf()
            repeat(1 + rnd.nextInt(4)) { d[0x14 + rnd.nextInt(d.size - 0x14)] = rnd.nextInt(256).toByte() }
            try {
                val p = ShadowOfWarParser.parse(d)
                // Accepted inputs must still round-trip exactly (corruption inside payloads is legal data).
                assertArrayEquals(d, ShadowOfWarParser.serialize(p.tree))
            } catch (e: SaveFormatException) {
                rejected++
            }
        }
        assertTrue("some corruptions should be detected", rejected > 0)
    }
}
