package com.nemesisbridge.common

import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/** Thrown when input does not have the structure a module requires. Never caught and ignored by the engine. */
class SaveFormatException(val code: String, message: String) : Exception(message)

/** Little-endian, bounds-checked reader over an immutable byte range. */
class ByteCursor(private val data: ByteArray, start: Int = 0, private val end: Int = data.size) {
    var position: Int = start
        private set

    init {
        require(start in 0..data.size && end in start..data.size) { "Invalid cursor range $start..$end" }
    }

    val remaining: Int get() = end - position
    val limit: Int get() = end

    fun require(count: Int, what: String) {
        if (count < 0 || count > remaining) {
            throw SaveFormatException(
                "TRUNCATED",
                "Truncated data while reading $what at 0x${position.toString(16)}: need $count bytes, ${remaining} left",
            )
        }
    }

    fun u32(what: String): Long {
        require(4, what)
        val v = readU32LE(data, position)
        position += 4
        return v
    }

    /** Reads a u32 that is used as a length/count; it must fit in an Int. */
    fun length(what: String): Int {
        val v = u32(what)
        if (v > Int.MAX_VALUE) throw SaveFormatException("BAD_LENGTH", "$what is too large: $v")
        return v.toInt()
    }

    fun bytes(count: Int, what: String): ByteArray {
        require(count, what)
        val out = data.copyOfRange(position, position + count)
        position += count
        return out
    }

    fun peekAscii(count: Int): String? {
        if (remaining < count) return null
        return String(data, position, count, Charsets.ISO_8859_1)
    }

    fun skip(count: Int, what: String) {
        require(count, what)
        position += count
    }
}

/** Little-endian writer. */
class LeWriter(initial: Int = 1024) {
    private val out = ByteArrayOutputStream(initial)

    val size: Int get() = out.size()

    fun u32(value: Long): LeWriter {
        require(value in 0..0xFFFF_FFFFL) { "u32 out of range: $value" }
        out.write((value and 0xFF).toInt())
        out.write(((value shr 8) and 0xFF).toInt())
        out.write(((value shr 16) and 0xFF).toInt())
        out.write(((value shr 24) and 0xFF).toInt())
        return this
    }

    fun u32(value: Int): LeWriter = u32(value.toLong() and 0xFFFF_FFFFL)

    fun bytes(value: ByteArray): LeWriter {
        out.write(value)
        return this
    }

    fun ascii(value: String): LeWriter = bytes(value.toByteArray(Charsets.ISO_8859_1))

    fun toByteArray(): ByteArray = out.toByteArray()
}

fun readU32LE(data: ByteArray, offset: Int): Long =
    (data[offset].toLong() and 0xFF) or
        ((data[offset + 1].toLong() and 0xFF) shl 8) or
        ((data[offset + 2].toLong() and 0xFF) shl 16) or
        ((data[offset + 3].toLong() and 0xFF) shl 24)

fun writeU32LE(data: ByteArray, offset: Int, value: Long) {
    data[offset] = (value and 0xFF).toByte()
    data[offset + 1] = ((value shr 8) and 0xFF).toByte()
    data[offset + 2] = ((value shr 16) and 0xFF).toByte()
    data[offset + 3] = ((value shr 24) and 0xFF).toByte()
}

fun ByteArray.startsWithAscii(magic: String, offset: Int = 0): Boolean {
    if (size < offset + magic.length) return false
    for (i in magic.indices) if (this[offset + i] != magic[i].code.toByte()) return false
    return true
}

fun ByteArray.sha256Hex(): String =
    MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { "%02x".format(it) }

fun ByteArray.hexPreview(offset: Int = 0, count: Int = 32): String {
    val end = minOf(size, offset + count)
    if (offset >= end) return ""
    return (offset until end).joinToString(" ") { "%02x".format(this[it]) }
}

fun Long.hex32(): String = "0x%08X".format(this)
fun Int.hexOffset(): String = "0x%X".format(this)

/** Index of the first differing byte, or -1 if equal. */
fun firstDifference(a: ByteArray, b: ByteArray): Int {
    val n = minOf(a.size, b.size)
    for (i in 0 until n) if (a[i] != b[i]) return i
    return if (a.size == b.size) -1 else n
}
