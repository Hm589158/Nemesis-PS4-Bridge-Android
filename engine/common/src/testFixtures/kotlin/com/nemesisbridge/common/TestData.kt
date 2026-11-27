package com.nemesisbridge.common

import java.io.File
import java.util.Properties

/** Locates shared test fixtures (`testdata/`). Test fixture only. */
object TestData {
    val dir: File? get() = System.getProperty("testdata.dir")?.let(::File)?.takeIf { it.isDirectory }

    fun file(name: String): File = File(dir ?: error("testdata.dir not set"), name)
    fun bytes(name: String): ByteArray = file(name).readBytes()

    fun oracle(): Map<String, Long> {
        val p = Properties().apply { file("apollo_oracle.properties").inputStream().use { load(it) } }
        return p.stringPropertyNames().associateWith { p.getProperty(it).removePrefix("0x").toLong(16) }
    }

    /** The real PC save dump (not redistributable); null when SOW_PC_DUMP is not set. */
    val pcDump: File? get() = System.getProperty("sow.pcDump")?.let(::File)?.takeIf { it.isFile }

    val SYNTHETIC = listOf("synthetic_small.dat", "synthetic_large.dat", "synthetic_oneslot.dat")
}
