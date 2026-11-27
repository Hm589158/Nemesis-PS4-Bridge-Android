package com.nemesisbridge.checksum

import com.nemesisbridge.common.SaveFormatException
import com.nemesisbridge.common.hex32
import com.nemesisbridge.common.readU32LE
import com.nemesisbridge.common.writeU32LE
import java.util.zip.CRC32

data class ChecksumVerification(
    val algorithmId: String,
    val stored: Long,
    val computed: Long,
    /** False when the size field points outside the file; the checksum then cannot be trusted. */
    val rangeValid: Boolean,
    val detail: String,
) {
    val matches: Boolean get() = rangeValid && stored == computed
}

/**
 * The checksum the PS4 version of Middle-earth: Shadow of War stores in SYSTEM.DAT.
 *
 * Source (not invented): Apollo Save Tool patch database, `apollo-patches/PS4/CUSA04402.savepatch`
 * ("checksum by bucanero"):
 * ```
 * set [size]:read(0x10,4)
 * set [size]:endian_swap
 * set pointer:[size]+0x13
 * set [csum]:0
 * set [csum]:add(0x14,pointer)
 * set [csum]:endian_swap
 * write at 0x08:[csum]
 * ```
 * With Apollo's semantics (`add(start,end)` has an inclusive end, values are written little-endian after
 * `endian_swap`) this is: u32 LE at 0x08 = sum of the `size` unsigned bytes starting at 0x14, where
 * `size` is the u32 LE at 0x10. Verified against Apollo's own patcher (see `tools/apollo-oracle`).
 *
 * Difference from Apollo: Apollo clamps a size that runs past the end of the file. We refuse such a file
 * instead, because a size that does not match the data means the file is not what we think it is.
 */
object ShadowOfWarPs4Checksum {
    const val ID = "apollo-CUSA04402-add32"
    const val SOURCE = "Apollo Save Tool, apollo-patches/PS4/CUSA04402.savepatch (checksum by bucanero)"
    const val CHECKSUM_OFFSET = 0x08
    const val SIZE_OFFSET = 0x10
    const val DATA_OFFSET = 0x14

    fun sizeField(data: ByteArray): Long {
        if (data.size < DATA_OFFSET) {
            throw SaveFormatException("TOO_SMALL", "File is ${data.size} bytes, smaller than the ${DATA_OFFSET}-byte header")
        }
        return readU32LE(data, SIZE_OFFSET)
    }

    fun stored(data: ByteArray): Long {
        sizeField(data)
        return readU32LE(data, CHECKSUM_OFFSET)
    }

    /** Computes the checksum; throws if the size field does not fit the file. */
    fun compute(data: ByteArray): Long {
        val size = sizeField(data)
        if (DATA_OFFSET + size > data.size) {
            throw SaveFormatException(
                "SIZE_OUT_OF_RANGE",
                "Size field at 0x10 is $size but only ${data.size - DATA_OFFSET} bytes follow offset 0x14",
            )
        }
        return sum(data, DATA_OFFSET, size.toInt())
    }

    fun verify(data: ByteArray): ChecksumVerification {
        val size = sizeField(data)
        val stored = readU32LE(data, CHECKSUM_OFFSET)
        val available = (data.size - DATA_OFFSET).toLong()
        if (size > available) {
            return ChecksumVerification(
                ID, stored, sum(data, DATA_OFFSET, available.toInt()), rangeValid = false,
                detail = "Size field ($size) is larger than the data ($available bytes): file truncated or not a SYSTEM.DAT",
            )
        }
        val computed = sum(data, DATA_OFFSET, size.toInt())
        val trailing = available - size
        val detail = buildString {
            append("stored ${stored.hex32()}, computed ${computed.hex32()} over $size bytes from 0x14")
            if (trailing > 0) append("; $trailing trailing bytes are not covered")
        }
        return ChecksumVerification(ID, stored, computed, rangeValid = true, detail = detail)
    }

    /** Returns a copy of [data] with the checksum field rewritten. The input is never modified. */
    fun apply(data: ByteArray): ByteArray {
        val csum = compute(data)
        val out = data.copyOf()
        writeU32LE(out, CHECKSUM_OFFSET, csum)
        return out
    }

    private fun sum(data: ByteArray, offset: Int, length: Int): Long {
        var acc = 0L
        for (i in offset until offset + length) acc += (data[i].toLong() and 0xFF)
        return acc and 0xFFFF_FFFFL
    }
}

/** Standard CRC-32 (IEEE 802.3 / zip), as used by the PC "SOM3" header. */
object Crc32Ieee {
    fun compute(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Long {
        val crc = CRC32()
        crc.update(data, offset, length)
        return crc.value
    }
}
