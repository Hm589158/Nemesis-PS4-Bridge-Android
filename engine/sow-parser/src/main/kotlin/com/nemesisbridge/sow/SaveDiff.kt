package com.nemesisbridge.sow

enum class DiffSeverity { INFO, CAUTION, STRUCTURAL }

data class DiffItem(val location: String, val severity: DiffSeverity, val description: String)

data class SaveDiff(val items: List<DiffItem>) {
    val identical: Boolean get() = items.isEmpty()
    val hasStructuralChanges: Boolean get() = items.any { it.severity == DiffSeverity.STRUCTURAL }
    val changedLocations: List<String> get() = items.map { it.location }
}

/**
 * Structural comparison of an original save and the version that came back from the editor.
 * Payload edits inside chunks are what an editor is expected to make (INFO). Changes to the container
 * itself (slot count, chunk order, versions, header fields) are not, and are flagged STRUCTURAL.
 */
object SaveDiffer {
    fun diff(original: SaveTree, edited: SaveTree): SaveDiff {
        val items = mutableListOf<DiffItem>()
        if (original.version != edited.version) {
            items += DiffItem("header", DiffSeverity.STRUCTURAL, "Container version ${original.version} -> ${edited.version}")
        }
        if (original.headerField08 != edited.headerField08) {
            items += DiffItem("header", DiffSeverity.INFO, "Header field 0x08 changed (checksum field; recomputed on export)")
        }
        if (original.globalTag != edited.globalTag) {
            items += DiffItem("header", DiffSeverity.STRUCTURAL, "Global tag ${original.globalTag} -> ${edited.globalTag}")
        }
        diffChunks("global", original.globalChunks, edited.globalChunks, items, globalBlock = true)
        if (original.slots.size != edited.slots.size) {
            items += DiffItem("slots", DiffSeverity.STRUCTURAL, "Slot count ${original.slots.size} -> ${edited.slots.size}")
        }
        for (i in 0 until minOf(original.slots.size, edited.slots.size)) {
            val a = original.slots[i]
            val b = edited.slots[i]
            val where = "slot #$i"
            if (a.kind != b.kind || a.prefixReserved != b.prefixReserved) {
                items += DiffItem(where, DiffSeverity.STRUCTURAL, "Slot prefix fields changed")
            }
            val ab = a.body
            val bb = b.body
            when {
                ab == null && bb == null -> Unit
                ab == null || bb == null -> items += DiffItem(where, DiffSeverity.STRUCTURAL, "Slot became ${if (bb == null) "empty" else "populated"}")
                else -> {
                    if (ab.version != bb.version || ab.headerExtra != bb.headerExtra || ab.reserved != bb.reserved) {
                        items += DiffItem(where, DiffSeverity.STRUCTURAL, "Slot header fields changed")
                    }
                    if (!ab.meta.contentEquals(bb.meta)) {
                        items += DiffItem(where, DiffSeverity.INFO, "Slot summary metadata changed (${ab.meta.size} -> ${bb.meta.size} bytes)")
                    }
                    diffChunks(where, ab.chunks, bb.chunks, items, globalBlock = false)
                }
            }
        }
        return SaveDiff(items)
    }

    private fun diffChunks(where: String, a: List<Chunk>, b: List<Chunk>, items: MutableList<DiffItem>, globalBlock: Boolean) {
        if (a.map { it.tag } != b.map { it.tag }) {
            items += DiffItem(where, DiffSeverity.STRUCTURAL, "Chunk list changed: ${a.joinToString(",") { it.tag }} -> ${b.joinToString(",") { it.tag }}")
            return
        }
        for (i in a.indices) {
            val x = a[i]
            val y = b[i]
            if (x.version != y.version || x.reserved != y.reserved) {
                items += DiffItem("$where/${x.tag}", DiffSeverity.STRUCTURAL, "Chunk version ${x.version} -> ${y.version}")
            }
            if (!x.payload.contentEquals(y.payload)) {
                val severity = if (globalBlock) DiffSeverity.CAUTION else DiffSeverity.INFO
                items += DiffItem("$where/${x.tag}", severity, "Payload modified (${x.payload.size} -> ${y.payload.size} bytes)")
            }
        }
    }
}
