package com.nemesisbridge.backup

import com.nemesisbridge.common.SaveFormatException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BackupManagerTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun `create list and load`() {
        var t = 1_700_000_000_000L
        val m = BackupManager(File(tmp.root, "b"), clock = { t++ })
        val a = m.create("SYSTEM.DAT", byteArrayOf(1, 2, 3))
        val b = m.create("other.sav", byteArrayOf(4, 5))
        assertNotEquals(a.id, b.id)
        assertEquals(2, m.list().size)
        assertArrayEquals(byteArrayOf(1, 2, 3), m.load(a.id))
        // Same content is not duplicated and the existing backup is not rewritten.
        assertEquals(a.id, m.create("SYSTEM.DAT", byteArrayOf(1, 2, 3)).id)
        assertEquals(2, m.list().size)
    }

    @Test
    fun `corrupted backup is detected on load`() {
        val m = BackupManager(File(tmp.root, "b"))
        val r = m.create("SYSTEM.DAT", ByteArray(100) { it.toByte() })
        r.dataFile.setWritable(true)
        r.dataFile.writeBytes(ByteArray(100))
        try {
            m.load(r.id)
            error("expected failure")
        } catch (e: SaveFormatException) {
            assertEquals("BACKUP_CORRUPT", e.code)
        }
    }
}
