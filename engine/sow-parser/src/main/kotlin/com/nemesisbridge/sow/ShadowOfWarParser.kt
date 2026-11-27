package com.nemesisbridge.sow

import com.nemesisbridge.common.ByteCursor
import com.nemesisbridge.common.LeWriter
import com.nemesisbridge.common.SaveFormatException
import com.nemesisbridge.common.hexOffset
import com.nemesisbridge.common.hexPreview
import com.nemesisbridge.common.startsWithAscii

/**
 * Strict parser for the Shadow of War SAVE container. Structural inconsistencies (sizes that do not add up,
 * unknown bytes after the last slot, truncation) throw [SaveFormatException]; only harmless deviations from
 * the reference values (e.g. a different version number with a consistent structure) become [ParseNote]s.
 */
object ShadowOfWarParser {
    const val MAGIC = "SAVE"
    const val HEADER_SIZE = 0x14
    const val REFERENCE_CONTAINER_VERSION = 2L
    const val REFERENCE_SLOT_VERSION = 31L
    const val REFERENCE_SLOT_KIND = 6L

    /** Upper bounds that keep a corrupt count from allocating unbounded memory. */
    private const val MAX_COUNT = 100_000

    fun looksLikeSave(data: ByteArray): Boolean = data.size >= HEADER_SIZE && data.startsWithAscii(MAGIC)

    fun parse(data: ByteArray): ParsedSave {
        val notes = mutableListOf<ParseNote>()
        if (!looksLikeSave(data)) {
            throw SaveFormatException("NOT_SAVE", "Missing \"SAVE\" magic (first bytes: ${data.hexPreview(0, 8)})")
        }
        val c = ByteCursor(data)
        c.skip(4, "magic")
        val version = c.u32("container version")
        val field08 = c.u32("header field 0x08")
        val size0c = c.u32("body size @0x0C")
        val size10 = c.u32("body size @0x10")
        val actualBody = (data.size - HEADER_SIZE).toLong()
        if (size0c != actualBody || size10 != actualBody) {
            throw SaveFormatException(
                "BODY_SIZE_MISMATCH",
                "Header sizes (0x0C=$size0c, 0x10=$size10) do not match the body length $actualBody",
            )
        }
        if (version != REFERENCE_CONTAINER_VERSION) {
            notes += ParseNote("CONTAINER_VERSION", "Container version $version (reference PC save: $REFERENCE_CONTAINER_VERSION)")
        }

        val globalTag = c.u32("global tag")
        val globalCount = count(c, "global chunk count")
        val globals = (0 until globalCount).map { readChunk(c, c.limit, "global chunk #$it") }
        val slotCount = count(c, "slot count")
        val slots = (0 until slotCount).map { readSlot(c, it, notes) }
        if (c.remaining != 0) {
            throw SaveFormatException(
                "TRAILING_DATA",
                "${c.remaining} unexplained bytes after the last slot at ${c.position.hexOffset()}",
            )
        }
        return ParsedSave(SaveTree(version, field08, globalTag, globals, slots), notes)
    }

    private fun count(c: ByteCursor, what: String): Int {
        val n = c.length(what)
        if (n > MAX_COUNT) throw SaveFormatException("BAD_COUNT", "$what is implausible: $n")
        return n
    }

    private fun readChunk(c: ByteCursor, end: Int, what: String): Chunk {
        val at = c.position
        c.require(20, "$what header")
        val tagBytes = c.bytes(4, "$what tag")
        val tag = String(tagBytes, Charsets.ISO_8859_1)
        if (!tag.all { it in 'A'..'Z' || it in '0'..'9' || it == '_' }) {
            throw SaveFormatException("BAD_CHUNK_TAG", "$what at ${at.hexOffset()} has an invalid tag (${tagBytes.hexPreview(0, 4)})")
        }
        val version = c.u32("$tag version")
        val size = c.length("$tag size")
        val reserved = c.u32("$tag reserved")
        val inner = c.length("$tag inner length")
        if (size < 4 || inner != size - 4) {
            throw SaveFormatException(
                "CHUNK_SIZE_MISMATCH",
                "$tag at ${at.hexOffset()}: size $size and inner length $inner are inconsistent",
            )
        }
        if (c.position + inner > end) {
            throw SaveFormatException("CHUNK_OVERFLOW", "$tag at ${at.hexOffset()} runs past its container")
        }
        return Chunk(tag, version, reserved, c.bytes(inner, "$tag payload"))
    }

    private fun readSlot(c: ByteCursor, index: Int, notes: MutableList<ParseNote>): Slot {
        val at = c.position
        val kind = c.u32("slot #$index kind")
        val length = c.length("slot #$index length")
        val reserved = c.u32("slot #$index reserved")
        c.require(length, "slot #$index body")
        if (kind != REFERENCE_SLOT_KIND) notes += ParseNote("SLOT_KIND", "Slot #$index kind $kind (reference: $REFERENCE_SLOT_KIND)")
        if (length == 0) return Slot(kind, reserved, null)

        val end = c.position + length
        val bodyStart = c.position
        if (c.peekAscii(4) != MAGIC) {
            throw SaveFormatException("SLOT_NOT_SAVE", "Slot #$index at ${at.hexOffset()} does not start with SAVE")
        }
        c.skip(4, "slot magic")
        val version = c.u32("slot #$index version")
        val headerExtra = c.u32("slot #$index header field")
        val slotReserved = c.u32("slot #$index reserved")
        val metaLength = c.length("slot #$index meta length")
        if (bodyStart + 0x14 + metaLength + 4 > end) {
            throw SaveFormatException("SLOT_META_OVERFLOW", "Slot #$index meta length $metaLength exceeds slot length $length")
        }
        val meta = c.bytes(metaLength, "slot #$index meta")
        val remaining = c.length("slot #$index remaining")
        if (c.position + remaining != end) {
            throw SaveFormatException(
                "SLOT_REMAINING_MISMATCH",
                "Slot #$index: remaining field $remaining but ${end - c.position} bytes are left in the slot",
            )
        }
        val chunks = mutableListOf<Chunk>()
        while (c.position < end) chunks += readChunk(c, end, "slot #$index chunk #${chunks.size}")
        if (version != REFERENCE_SLOT_VERSION) {
            notes += ParseNote("SLOT_VERSION", "Slot #$index version $version (reference PC save: $REFERENCE_SLOT_VERSION)")
        }
        if (headerExtra != metaLength + 4L) {
            notes += ParseNote("SLOT_HEADER_FIELD", "Slot #$index header field $headerExtra (reference: meta length + 4 = ${metaLength + 4})")
        }
        return Slot(kind, reserved, SlotBody(version, headerExtra, slotReserved, meta, chunks))
    }

    // ---------------------------------------------------------------- serialization

    fun serialize(tree: SaveTree): ByteArray {
        val body = LeWriter(1 shl 20)
        body.u32(tree.globalTag)
        body.u32(tree.globalChunks.size)
        tree.globalChunks.forEach { writeChunk(body, it) }
        body.u32(tree.slots.size)
        tree.slots.forEach { writeSlot(body, it) }
        val bodyBytes = body.toByteArray()

        return LeWriter(bodyBytes.size + HEADER_SIZE)
            .ascii(MAGIC)
            .u32(tree.version)
            .u32(tree.headerField08)
            .u32(bodyBytes.size)
            .u32(bodyBytes.size)
            .bytes(bodyBytes)
            .toByteArray()
    }

    private fun writeChunk(w: LeWriter, chunk: Chunk) {
        require(chunk.tag.length == 4) { "Chunk tag must be 4 characters: ${chunk.tag}" }
        w.ascii(chunk.tag).u32(chunk.version).u32(chunk.payload.size + 4).u32(chunk.reserved)
            .u32(chunk.payload.size).bytes(chunk.payload)
    }

    private fun writeSlot(w: LeWriter, slot: Slot) {
        val body = slot.body
        if (body == null) {
            w.u32(slot.kind).u32(0).u32(slot.prefixReserved)
            return
        }
        val chunks = LeWriter(1 shl 16)
        body.chunks.forEach { writeChunk(chunks, it) }
        val chunkBytes = chunks.toByteArray()
        val inner = LeWriter(chunkBytes.size + 0x80)
            .ascii(MAGIC).u32(body.version).u32(body.headerExtra).u32(body.reserved).u32(body.meta.size)
            .bytes(body.meta).u32(chunkBytes.size).bytes(chunkBytes)
            .toByteArray()
        w.u32(slot.kind).u32(inner.size).u32(slot.prefixReserved).bytes(inner)
    }
}
