package com.nemesisbridge.ps4

import com.nemesisbridge.common.SaveFormatException
import com.nemesisbridge.common.readU32LE

/**
 * Read-only parser for `sce_sys/param.sfo` (public PSF format: "\0PSF", version, key table offset,
 * data table offset, entry count, then 16-byte index entries). The file itself is never rewritten by
 * this app; it is carried over byte for byte so account and ownership data stay intact.
 */
data class ParamSfo(val version: Long, val entries: Map<String, SfoValue>) {
    fun string(key: String): String? = (entries[key] as? SfoValue.Text)?.value
    fun int(key: String): Long? = (entries[key] as? SfoValue.Integer)?.value

    val titleId: String? get() = string("TITLE_ID")
    val mainTitle: String? get() = string("MAINTITLE")
    val subTitle: String? get() = string("SUBTITLE")
    val detail: String? get() = string("DETAIL")
    val saveDirectory: String? get() = string("SAVEDATA_DIRECTORY")

    /** ACCOUNT_ID as hex (PSN account id, 8 bytes, little-endian). */
    val accountIdHex: String?
        get() = (entries["ACCOUNT_ID"] as? SfoValue.Binary)?.value?.reversedArray()?.joinToString("") { "%02x".format(it) }

    companion object {
        private const val FMT_UTF8_SPECIAL = 0x0004
        private const val FMT_UTF8 = 0x0204
        private const val FMT_INT32 = 0x0404

        fun parse(data: ByteArray): ParamSfo {
            if (data.size < 20 || data[0] != 0.toByte() || data[1] != 'P'.code.toByte() ||
                data[2] != 'S'.code.toByte() || data[3] != 'F'.code.toByte()
            ) {
                throw SaveFormatException("NOT_SFO", "param.sfo does not start with \\0PSF")
            }
            val version = readU32LE(data, 4)
            val keyTable = readU32LE(data, 8)
            val dataTable = readU32LE(data, 12)
            val count = readU32LE(data, 16)
            if (count > 1024 || 20 + count * 16 > data.size || keyTable > data.size || dataTable > data.size) {
                throw SaveFormatException("BAD_SFO", "param.sfo header is inconsistent")
            }
            val entries = linkedMapOf<String, SfoValue>()
            for (i in 0 until count.toInt()) {
                val e = 20 + i * 16
                val keyOff = u16(data, e)
                val fmt = u16(data, e + 2)
                val len = readU32LE(data, e + 4)
                val dataOff = readU32LE(data, e + 12)
                val kStart = (keyTable + keyOff).toInt()
                if (kStart >= data.size) throw SaveFormatException("BAD_SFO", "param.sfo key #$i out of range")
                var kEnd = kStart
                while (kEnd < data.size && data[kEnd] != 0.toByte()) kEnd++
                val key = String(data, kStart, kEnd - kStart, Charsets.UTF_8)
                val vStart = dataTable + dataOff
                if (vStart + len > data.size) throw SaveFormatException("BAD_SFO", "param.sfo value $key out of range")
                val raw = data.copyOfRange(vStart.toInt(), (vStart + len).toInt())
                entries[key] = when (fmt) {
                    FMT_INT32 -> if (raw.size >= 4) SfoValue.Integer(readU32LE(raw, 0)) else SfoValue.Binary(raw)
                    FMT_UTF8 -> SfoValue.Text(String(raw, Charsets.UTF_8).trimEnd('\u0000'))
                    FMT_UTF8_SPECIAL -> SfoValue.Binary(raw)
                    else -> SfoValue.Binary(raw)
                }
            }
            return ParamSfo(version, entries)
        }

        private fun u16(d: ByteArray, o: Int) = (d[o].toInt() and 0xFF) or ((d[o + 1].toInt() and 0xFF) shl 8)
    }
}

sealed class SfoValue {
    data class Text(val value: String) : SfoValue()
    data class Integer(val value: Long) : SfoValue()
    class Binary(val value: ByteArray) : SfoValue() {
        override fun toString(): String = value.joinToString("") { "%02x".format(it) }
    }
}
