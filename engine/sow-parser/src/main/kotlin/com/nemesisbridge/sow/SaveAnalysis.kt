package com.nemesisbridge.sow

import com.nemesisbridge.common.readU32LE
import java.util.zip.CRC32

data class ChunkInfo(val tag: String, val version: Long, val payloadSize: Int)

data class SlotInfo(
    val index: Int,
    val kind: Long,
    val version: Long?,
    val metaSize: Int,
    val encodedSize: Int,
    val chunks: List<ChunkInfo>,
)

data class VersionDifference(val location: String, val tag: String, val found: Long?, val reference: Long?) {
    /** The chunk is absent or has a lower version than in the reference build. */
    val isOlder: Boolean get() = reference != null && (found == null || found < reference)
}

/**
 * Which game build wrote a save, relative to the reference PC save (the final game version).
 * Chunk versions only grow between builds and new builds add chunks, so a save whose differences are all
 * "older or not present yet" was written by an earlier build. Observed on a real save with format value 0x1C2E.
 */
enum class BuildAge { SAME, OLDER, NEWER_OR_UNKNOWN }

data class SaveSummary(
    val totalSize: Int,
    val containerVersion: Long,
    val headerField08: Long,
    val globalTag: Long,
    val globalChunks: List<ChunkInfo>,
    val slots: List<SlotInfo>,
    /** Differences against the chunk versions of the reference PC save (game build). */
    val versionDifferences: List<VersionDifference>,
    val statistics: Map<String, Long>,
    val buildAge: BuildAge,
)

/**
 * Chunk versions observed in the reference PC save (docs/PHASE1_RESEARCH.md §2.2). They identify the game
 * build that wrote the file; Nemesis Save Editor was made for PC saves of this build.
 */
object PcReference {
    val GLOBAL_TAG = 0x22AAL
    val GLOBAL_CHUNKS: List<Pair<String, Long>> =
        listOf("GOXC" to 5L, "PERF" to 6L, "PICB" to 8L, "GPDC" to 5L, "GMSC" to 5L)
    val SLOT_CHUNKS: List<Pair<String, Long>> = listOf(
        "IVGD" to 3L, "ENT2" to 3L, "IVSH" to 1L, "PPDC" to 3L, "PDIC" to 9L, "PAIC" to 1L, "IEUC" to 1L,
        "IVMG" to 43L, "IVPD" to 4L, "TTRL" to 10L, "LTMR" to 1L, "WHDC" to 1190L, "FAST" to 1L, "FOTP" to 1L,
        "ASMC" to 8L, "DIFF" to 9L, "CBTC" to 1L, "GCPT" to 5L, "INVA" to 9L, "REEL" to 2L, "QSTD" to 23L,
        "PDCC" to 5L, "LPDC" to 4L, "AUDI" to 1L, "IIUC" to 48L, "UITC" to 3L, "STOR" to 159L,
    )
    const val SLOT_COUNT = 3
}

object SaveAnalyzer {
    /**
     * Lifetime counters stored as `04 <CRC-32 of name> 04 <u32 value>` in the GPDC global chunk.
     * Each was located exactly once on the reference PC save; a name that is missing or found more than
     * once is left out rather than guessed. Read-only.
     */
    val STAT_NAMES = listOf(
        "MaxLevelReached", "TotalMirian", "TotalSkillPoints", "Quests", "Kills", "KilledUruks",
        "KilledCaptains", "BrandedCaptains", "UruksDominated", "GearCollected", "FortAttacks", "VendettasCompleted",
    )

    fun summarize(tree: SaveTree, encodedSize: Int = ShadowOfWarParser.serialize(tree).size): SaveSummary {
        val globals = tree.globalChunks.map { it.info() }
        val slots = tree.slots.mapIndexed { i, s ->
            SlotInfo(
                index = i,
                kind = s.kind,
                version = s.body?.version,
                metaSize = s.body?.meta?.size ?: 0,
                encodedSize = 12 + (s.body?.let { b -> 0x18 + b.meta.size + b.chunks.sumOf { it.encodedLength } } ?: 0),
                chunks = s.body?.chunks?.map { it.info() } ?: emptyList(),
            )
        }
        return SaveSummary(
            totalSize = encodedSize,
            containerVersion = tree.version,
            headerField08 = tree.headerField08,
            globalTag = tree.globalTag,
            globalChunks = globals,
            slots = slots,
            versionDifferences = versionDifferences(tree),
            buildAge = buildAge(tree),
            statistics = statistics(tree),
        )
    }

    fun buildAge(tree: SaveTree): BuildAge {
        val diffs = versionDifferences(tree)
        val olderTag = tree.globalTag < PcReference.GLOBAL_TAG
        return when {
            diffs.isEmpty() && tree.globalTag == PcReference.GLOBAL_TAG -> BuildAge.SAME
            diffs.all { it.isOlder } && (olderTag || tree.globalTag == PcReference.GLOBAL_TAG) -> BuildAge.OLDER
            else -> BuildAge.NEWER_OR_UNKNOWN
        }
    }

    fun versionDifferences(tree: SaveTree): List<VersionDifference> {
        val out = mutableListOf<VersionDifference>()
        compareList("global", tree.globalChunks, PcReference.GLOBAL_CHUNKS, out)
        tree.slots.forEachIndexed { i, s -> s.body?.let { compareList("slot #$i", it.chunks, PcReference.SLOT_CHUNKS, out) } }
        return out
    }

    private fun compareList(where: String, chunks: List<Chunk>, ref: List<Pair<String, Long>>, out: MutableList<VersionDifference>) {
        val refMap = ref.toMap()
        val found = chunks.associate { it.tag to it.version }
        for (c in chunks) {
            val r = refMap[c.tag]
            if (r != c.version) out += VersionDifference(where, c.tag, c.version, r)
        }
        for ((tag, v) in ref) if (tag !in found) out += VersionDifference(where, tag, null, v)
    }

    fun statistics(tree: SaveTree): Map<String, Long> {
        val gpdc = tree.globalChunks.firstOrNull { it.tag == "GPDC" }?.payload ?: return emptyMap()
        val result = linkedMapOf<String, Long>()
        for (name in STAT_NAMES) {
            val crc = CRC32().apply { update(name.toByteArray(Charsets.US_ASCII)) }.value
            val hits = mutableListOf<Int>()
            var p = 0
            while (p + 10 <= gpdc.size) {
                if (gpdc[p] == 4.toByte() && gpdc[p + 5] == 4.toByte() && readU32LE(gpdc, p + 1) == crc) hits += p
                p++
            }
            if (hits.size == 1) result[name] = readU32LE(gpdc, hits[0] + 6)
        }
        return result
    }

    private fun Chunk.info() = ChunkInfo(tag, version, payload.size)
}
