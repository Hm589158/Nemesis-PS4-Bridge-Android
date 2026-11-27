package com.nemesisbridge.pc

import com.nemesisbridge.checksum.Crc32Ieee
import com.nemesisbridge.common.LeWriter
import com.nemesisbridge.common.SaveFormatException
import com.nemesisbridge.common.readU32LE
import com.nemesisbridge.common.startsWithAscii
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

data class PcHeader(val crc32: Long, val cipherLength: Int, val plainLength: Int)

data class UnwrapResult(val userId: Long, val plaintext: ByteArray, val header: PcHeader)

/**
 * The PC save wrapper `<id>_ShadowOfWar.sav`: "SOM3" header + AES-256-CBC (PKCS#7).
 *
 * Re-implemented from two public, MIT-licensed descriptions that agree with each other:
 *  - SystematicSkid/shadow-of-war-save-converter (convert.py)
 *  - MarcelloCuoghi/shadowofwar-save-tools (sow-saves.ps1, README "File format")
 *
 * key = KEY_BASE with key[2]=id>>24, key[10]=id, key[22]=id>>16, key[30]=id>>8,
 *       key[11]=crc>>8, key[17]=crc>>24, key[18]=crc>>16, key[26]=crc  (crc = CRC-32 of the plaintext)
 */
object PcSaveWrapper {
    const val MAGIC = "SOM3"
    const val HEADER_SIZE = 16
    const val FILE_SUFFIX = "_ShadowOfWar.sav"
    private const val KEY_BASE = "ad@210766@vac94Cd_?dVt5\$alivjz\$e"
    private const val IV = "yuwgb@oftv@gx\$t3"

    fun isWrapped(data: ByteArray): Boolean = data.size >= HEADER_SIZE + 16 && data.startsWithAscii(MAGIC)

    fun readHeader(data: ByteArray): PcHeader {
        if (!isWrapped(data)) throw SaveFormatException("NOT_SOM3", "Not a PC Shadow of War save (missing SOM3 header)")
        val crc = readU32LE(data, 4)
        val cipherLen = readU32LE(data, 8)
        val plainLen = readU32LE(data, 12)
        if (cipherLen <= 0 || cipherLen % 16 != 0L || HEADER_SIZE + cipherLen != data.size.toLong()) {
            throw SaveFormatException("SOM3_LENGTH", "Ciphertext length $cipherLen does not match file size ${data.size}")
        }
        if (plainLen > cipherLen || cipherLen - plainLen > 16) {
            throw SaveFormatException("SOM3_LENGTH", "Plaintext length $plainLen is inconsistent with ciphertext length $cipherLen")
        }
        return PcHeader(crc, cipherLen.toInt(), plainLen.toInt())
    }

    fun key(crc: Long, userId: Long): ByteArray {
        val k = KEY_BASE.toByteArray(Charsets.US_ASCII)
        k[11] = (crc shr 8).toByte()
        k[17] = (crc shr 24).toByte()
        k[18] = (crc shr 16).toByte()
        k[26] = crc.toByte()
        k[2] = (userId shr 24).toByte()
        k[10] = userId.toByte()
        k[22] = (userId shr 16).toByte()
        k[30] = (userId shr 8).toByte()
        return k
    }

    private fun cipher(mode: Int, key: ByteArray): Cipher =
        Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
            init(mode, SecretKeySpec(key, "AES"), IvParameterSpec(IV.toByteArray(Charsets.US_ASCII)))
        }

    /** Encrypts [plaintext] for [userId]. The result is verified by decrypting it again before it is returned. */
    fun wrap(plaintext: ByteArray, userId: Long): ByteArray {
        requireUserId(userId)
        val crc = Crc32Ieee.compute(plaintext)
        val body = cipher(Cipher.ENCRYPT_MODE, key(crc, userId)).doFinal(plaintext)
        val out = LeWriter(body.size + HEADER_SIZE)
            .ascii(MAGIC).u32(crc).u32(body.size).u32(plaintext.size).bytes(body).toByteArray()
        val check = decryptWith(out, userId)
        if (check == null || !check.contentEquals(plaintext)) {
            throw SaveFormatException("SOM3_SELF_CHECK", "Encryption self-check failed; nothing was written")
        }
        return out
    }

    /** Decrypts with one id; returns null when the id is wrong (bad padding, wrong length or CRC mismatch). */
    fun decryptWith(data: ByteArray, userId: Long): ByteArray? {
        val header = readHeader(data)
        val plain = try {
            cipher(Cipher.DECRYPT_MODE, key(header.crc32, userId)).doFinal(data, HEADER_SIZE, header.cipherLength)
        } catch (e: GeneralSecurityException) {
            return null
        }
        if (plain.size != header.plainLength) return null
        if (Crc32Ieee.compute(plain) != header.crc32) return null
        return plain
    }

    /** Tries each candidate id in order; throws if none decrypts the file with a matching CRC-32. */
    fun unwrap(data: ByteArray, candidates: List<Long>): UnwrapResult {
        val header = readHeader(data)
        for (id in candidates.distinct()) {
            val plain = decryptWith(data, id)
            if (plain != null) return UnwrapResult(id, plain, header)
        }
        throw SaveFormatException(
            "SOM3_WRONG_ID",
            "None of the user ids ${candidates.distinct().joinToString { "%08x".format(it) }} decrypts this file. " +
                "Enter the id that the editor used (the 8 hex digits at the start of the file name).",
        )
    }

    fun fileNameFor(userId: Long): String = "%08x".format(userId) + FILE_SUFFIX

    /** "0a1b2c3d_ShadowOfWar.sav", "0a1b2c3d_2_ShadowOfWar.sav", browser copies like "... (1).sav" included. */
    fun idFromFileName(name: String): Long? {
        val m = Regex("^([0-9a-fA-F]{8})_").find(name.substringAfterLast('/')) ?: return null
        return m.groupValues[1].toLong(16)
    }

    fun parseUserId(text: String): Long? {
        val t = text.trim().removePrefix("0x").removePrefix("0X")
        if (t.isEmpty() || t.length > 8 || !t.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
        return t.toLong(16)
    }

    private fun requireUserId(id: Long) = require(id in 0..0xFFFF_FFFFL) { "User id must be 32-bit: $id" }
}
