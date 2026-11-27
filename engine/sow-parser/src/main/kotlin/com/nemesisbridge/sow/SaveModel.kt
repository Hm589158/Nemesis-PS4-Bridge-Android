package com.nemesisbridge.sow

/**
 * In-memory model of a Middle-earth: Shadow of War "SAVE" container (the plaintext that PC encrypts as
 * SOM3 and that, on PS4, is stored as SYSTEM.DAT). Layout, verified on a real PC save
 * (see docs/PHASE1_RESEARCH.md §2.2):
 *
 * ```
 * "SAVE" u32 version(2) u32 headerField08 u32 bodySize u32 bodySize
 * body: u32 globalTag u32 globalCount chunk[globalCount] u32 slotCount slot[slotCount]
 * chunk: tag[4] u32 version u32 size u32 reserved u32 innerLength(size-4) payload[size-4]
 * slot:  u32 kind(6) u32 length u32 reserved, then `length` bytes:
 *        "SAVE" u32 version(31) u32 headerExtra(0x33) u32 reserved u32 metaLength meta[metaLength]
 *        u32 remaining chunk...
 * ```
 *
 * Every field that is not a derived size is stored exactly as read, so `serialize(parse(x)) == x`.
 * Derived sizes are recomputed on serialization, so a modified payload produces consistent sizes.
 */
data class SaveTree(
    val version: Long,
    /** 0 on PC; on PS4 this is where the Apollo CUSA04402 checksum lives. Kept as-is by this module. */
    val headerField08: Long,
    /** Unknown constant at body start (0x22AA on the reference PC save). Preserved verbatim. */
    val globalTag: Long,
    val globalChunks: List<Chunk>,
    val slots: List<Slot>,
)

class Chunk(
    val tag: String,
    val version: Long,
    val reserved: Long,
    val payload: ByteArray,
) {
    /** Total serialized length: 16-byte header + 4-byte inner length + payload. */
    val encodedLength: Int get() = 20 + payload.size

    fun withPayload(newPayload: ByteArray) = Chunk(tag, version, reserved, newPayload)

    override fun equals(other: Any?): Boolean =
        other is Chunk && tag == other.tag && version == other.version && reserved == other.reserved &&
            payload.contentEquals(other.payload)

    override fun hashCode(): Int = (tag.hashCode() * 31 + version.hashCode()) * 31 + payload.contentHashCode()
    override fun toString(): String = "Chunk($tag v$version, ${payload.size} bytes)"
}

class Slot(
    val kind: Long,
    val prefixReserved: Long,
    /** Null when the slot's length is 0 (no inner SAVE block). */
    val body: SlotBody?,
) {
    override fun equals(other: Any?): Boolean =
        other is Slot && kind == other.kind && prefixReserved == other.prefixReserved && body == other.body

    override fun hashCode(): Int = (kind.hashCode() * 31 + prefixReserved.hashCode()) * 31 + body.hashCode()
}

class SlotBody(
    val version: Long,
    val headerExtra: Long,
    val reserved: Long,
    val meta: ByteArray,
    val chunks: List<Chunk>,
) {
    override fun equals(other: Any?): Boolean =
        other is SlotBody && version == other.version && headerExtra == other.headerExtra &&
            reserved == other.reserved && meta.contentEquals(other.meta) && chunks == other.chunks

    override fun hashCode(): Int = (version.hashCode() * 31 + meta.contentHashCode()) * 31 + chunks.hashCode()
}

/** Non-fatal observations made while parsing (fatal problems throw SaveFormatException). */
data class ParseNote(val code: String, val message: String)

data class ParsedSave(val tree: SaveTree, val notes: List<ParseNote>)
