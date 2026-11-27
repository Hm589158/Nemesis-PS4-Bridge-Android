package com.nemesisbridge.common

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Builders for synthetic PS4 artifacts used in tests (no real console data). */
object SyntheticPs4 {
    /** Builds a param.sfo in the public PSF layout. Strings use format 0x0204, ints 0x0404, byte arrays 0x0004. */
    fun paramSfo(values: Map<String, Any>): ByteArray {
        val keys = values.keys.sorted()
        val keyTable = ByteArrayOutputStream()
        val dataTable = ByteArrayOutputStream()
        val index = LeWriter()
        for (k in keys) {
            val keyOff = keyTable.size()
            keyTable.write(k.toByteArray(Charsets.UTF_8)); keyTable.write(0)
            val (fmt, raw, max) = when (val v = values.getValue(k)) {
                is String -> Triple(0x0204, v.toByteArray(Charsets.UTF_8) + 0, maxOf(v.length + 1, 16))
                is Int -> Triple(0x0404, LeWriter().u32(v).toByteArray(), 4)
                is ByteArray -> Triple(0x0004, v, v.size)
                else -> error("unsupported $v")
            }
            val dataOff = dataTable.size()
            dataTable.write(raw); dataTable.write(ByteArray(max - raw.size))
            index.bytes(byteArrayOf((keyOff and 0xFF).toByte(), (keyOff shr 8).toByte(), (fmt and 0xFF).toByte(), (fmt shr 8).toByte()))
                .u32(raw.size).u32(max).u32(dataOff)
        }
        while (keyTable.size() % 4 != 0) keyTable.write(0)
        val keyStart = 20 + keys.size * 16
        val dataStart = keyStart + keyTable.size()
        return LeWriter().bytes(byteArrayOf(0, 'P'.code.toByte(), 'S'.code.toByte(), 'F'.code.toByte()))
            .u32(0x101).u32(keyStart).u32(dataStart).u32(keys.size)
            .bytes(index.toByteArray()).bytes(keyTable.toByteArray()).bytes(dataTable.toByteArray()).toByteArray()
    }

    fun shadowOfWarSfo(dir: String = "SAVEDATA00"): ByteArray = paramSfo(
        mapOf(
            "TITLE_ID" to "CUSA04402",
            "MAINTITLE" to "Middle-earth: Shadow of War",
            "SUBTITLE" to "Test save",
            "SAVEDATA_DIRECTORY" to dir,
            "ACCOUNT_ID" to byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8),
            "SAVEDATA_BLOCKS" to 1024,
        ),
    )

    /** A zip laid out like Apollo's "Export save to Zip". */
    fun apolloZip(systemDat: ByteArray, folder: String = "savedata0", extra: Map<String, ByteArray> = emptyMap()): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            val files = linkedMapOf(
                "$folder/sce_sys/param.sfo" to shadowOfWarSfo(),
                "$folder/sce_sys/icon0.png" to ByteArray(300) { (it * 7).toByte() },
                "$folder/SYSTEM.DAT" to systemDat,
            ) + extra
            for ((p, d) in files) {
                z.putNextEntry(ZipEntry(p).apply { time = 1_700_000_000_000 })
                z.write(d)
                z.closeEntry()
            }
        }
        return bos.toByteArray()
    }
}
