package com.nemesisbridge.sow

import com.nemesisbridge.common.TestData
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

class BuildAgeTest {
    private val full: SaveTree by lazy {
        // A save with every reference chunk at its reference version.
        val base = ShadowOfWarParser.parse(TestData.bytes("synthetic_small.dat")).tree
        val payload = byteArrayOf(1, 2, 3)
        val slot = base.slots[0]
        val chunks = PcReference.SLOT_CHUNKS.map { (t, v) -> Chunk(t, v, 0, payload) }
        base.copy(
            globalTag = PcReference.GLOBAL_TAG,
            globalChunks = PcReference.GLOBAL_CHUNKS.map { (t, v) -> Chunk(t, v, 0, payload) },
            slots = List(3) { Slot(slot.kind, slot.prefixReserved, SlotBody(31, 0x33, 0, slot.body!!.meta, chunks)) },
        )
    }

    @Test fun `current build`() = assertEquals(BuildAge.SAME, SaveAnalyzer.buildAge(full))

    /** Shaped like a real early-version PC save: format 0x1C2E, GMSC/IVSH absent, PICB 7, one slot. */
    @Test fun `older build`() {
        val s = full.slots[0]
        val older = full.copy(
            globalTag = 0x1C2E,
            globalChunks = full.globalChunks.filter { it.tag != "GMSC" }.map { if (it.tag == "PICB") Chunk("PICB", 7, 0, it.payload) else it },
            slots = listOf(Slot(s.kind, s.prefixReserved, SlotBody(31, 0x33, 0, s.body!!.meta, s.body!!.chunks.filter { it.tag != "IVSH" }))),
        )
        assertEquals(BuildAge.OLDER, SaveAnalyzer.buildAge(older))
        assertEquals(BuildAge.OLDER, SaveAnalyzer.buildAge(full.copy(globalTag = 0x1C2E)))
    }

    @Test fun `newer or unknown build`() {
        val newer = full.copy(globalChunks = full.globalChunks.map { if (it.tag == "PICB") Chunk("PICB", 9, 0, it.payload) else it })
        assertEquals(BuildAge.NEWER_OR_UNKNOWN, SaveAnalyzer.buildAge(newer))
        assertEquals(BuildAge.NEWER_OR_UNKNOWN, SaveAnalyzer.buildAge(full.copy(globalTag = 0x3000)))
        val unknownChunk = full.copy(globalChunks = full.globalChunks + Chunk("ZZZZ", 1, 0, byteArrayOf()))
        assertEquals(BuildAge.NEWER_OR_UNKNOWN, SaveAnalyzer.buildAge(unknownChunk))
    }

    @Test fun `real PC save is the current build`() {
        val dump = TestData.pcDump
        assumeTrue("SOW_PC_DUMP not set", dump != null)
        assertEquals(BuildAge.SAME, SaveAnalyzer.buildAge(ShadowOfWarParser.parse(dump!!.readBytes()).tree))
    }
}
