package com.nemesisbridge.decryptor

import com.nemesisbridge.common.SaveFormatException
import com.nemesisbridge.common.hexPreview
import com.nemesisbridge.common.startsWithAscii
import com.nemesisbridge.ps4.Ps4SaveBundle
import kotlin.math.ln

/** What the main data file of an imported save actually is. */
sealed class DataState(val label: String) {
    /** Plain SAVE container, as Apollo's decrypt produces it. The only state the bridge converts. */
    object DecryptedSave : DataState("Decrypted Shadow of War save (SAVE container)")
    /** A PC save (SOM3). Valid input for the return trip, not for the PS4 import. */
    object PcWrapped : DataState("PC save (SOM3, AES-256-CBC)")
    /** PS4 sealed key file next to an encrypted PFS image: the save was copied, not decrypted. */
    object Ps4SealedKey : DataState("Encrypted PS4 save: sealed key file")
    /** High-entropy data with no known header: still encrypted (PFS image) or not a save. */
    data class Opaque(val entropy: Double) : DataState("Encrypted or unknown data (entropy %.2f bits/byte)".format(entropy))
    object Compressed : DataState("Compressed data (zlib/gzip header)")
    object ParamSfoOnly : DataState("This is param.sfo, not the save data")
    data class Unknown(val preview: String) : DataState("Unknown format ($preview)")
}

/**
 * Bridges what Apollo Save Tool produces to what the converter accepts. PS4 save decryption itself requires
 * the console (PFS keys never leave it), so this adapter does not decrypt; it recognises Apollo's output and
 * rejects inputs that are still encrypted, with instructions instead of a guess.
 */
object SaveDecryptorAdapter {
    fun classify(data: ByteArray): DataState = when {
        data.size >= 0x14 && data.startsWithAscii("SAVE") -> DataState.DecryptedSave
        data.size >= 32 && data.startsWithAscii("SOM3") -> DataState.PcWrapped
        data.startsWithAscii("pfsSKKey") -> DataState.Ps4SealedKey
        data.size >= 4 && data[0] == 0.toByte() && data.startsWithAscii("PSF", 1) -> DataState.ParamSfoOnly
        data.size >= 2 && ((data[0] == 0x78.toByte() && (data[1] == 0x9C.toByte() || data[1] == 0xDA.toByte() || data[1] == 0x01.toByte())) ||
            (data[0] == 0x1F.toByte() && data[1] == 0x8B.toByte())) -> DataState.Compressed
        else -> {
            val e = entropy(data)
            if (data.size >= 4096 && e > 7.9) DataState.Opaque(e) else DataState.Unknown(data.hexPreview(0, 8))
        }
    }

    /** Throws with an actionable message unless the bundle's main file is a decrypted save. */
    fun requireDecrypted(bundle: Ps4SaveBundle): DataState {
        val state = classify(bundle.main.data)
        if (state == DataState.DecryptedSave) return state
        val hint = when (state) {
            DataState.PcWrapped -> "This is a PC save. Use it in 'Restore & Export' after editing, not as the PS4 import."
            DataState.Ps4SealedKey, is DataState.Opaque ->
                "The file is still encrypted. On the PS4, open Apollo Save Tool, select the Shadow of War save, and use " +
                    "'Decrypt save file' (SYSTEM.DAT) or 'Export save game to Zip', then import that output."
            DataState.Compressed -> "Compressed saves are not a documented Shadow of War PS4 format; refusing to guess."
            DataState.ParamSfoOnly -> "Pick SYSTEM.DAT (or the whole zip/folder), not param.sfo."
            else -> "Expected a file starting with \"SAVE\"."
        }
        throw SaveFormatException("NOT_DECRYPTED", "${bundle.main.path}: ${state.label}. $hint")
    }

    fun entropy(data: ByteArray): Double {
        if (data.isEmpty()) return 0.0
        val sample = if (data.size > 1 shl 20) data.copyOfRange(0, 1 shl 20) else data
        val counts = IntArray(256)
        for (b in sample) counts[b.toInt() and 0xFF]++
        var h = 0.0
        for (c in counts) if (c > 0) {
            val p = c.toDouble() / sample.size
            h -= p * ln(p) / ln(2.0)
        }
        return h
    }
}
