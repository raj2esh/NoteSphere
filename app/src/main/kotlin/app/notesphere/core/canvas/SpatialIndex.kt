package app.notesphere.core.canvas

import app.notesphere.core.model.Note
import kotlin.math.floor

/**
 * Uniform-grid spatial hash over note rectangles. Rect queries (viewport culling) and point queries (hit-testing) cost
 * O(cells touched + matches) instead of O(all notes). Rebuilt cheaply (O(n)) when the note set changes.
 */
class SpatialIndex(private val cell: Float = 256f) {
    private val cells = HashMap<Long, MutableList<Int>>()
    private var rects: List<Rect> = emptyList()
    private var ids: List<String> = emptyList()
    val size get() = ids.size

    private fun key(cx: Int, cy: Int): Long = (cx.toLong() shl 32) xor (cy.toLong() and 0xffffffffL)

    fun rebuild(notes: List<Note>) {
        cells.clear()
        rects = notes.map { Rect.of(it) }; ids = notes.map { it.id }
        for (i in rects.indices) forCells(rects[i]) { k -> cells.getOrPut(k) { ArrayList(4) }.add(i) }
    }

    private inline fun forCells(r: Rect, f: (Long) -> Unit) {
        val x0 = floor(r.left / cell).toInt(); val x1 = floor(r.right / cell).toInt()
        val y0 = floor(r.top / cell).toInt(); val y1 = floor(r.bottom / cell).toInt()
        for (cx in x0..x1) for (cy in y0..y1) f(key(cx, cy))
    }

    /** Indices (into the list given to [rebuild], i.e. z-order) of notes intersecting [r], ascending. */
    fun queryIndices(r: Rect): IntArray {
        val seen = HashSet<Int>(); val out = ArrayList<Int>()
        forCells(r) { k -> cells[k]?.forEach { i -> if (seen.add(i) && rects[i].intersects(r)) out.add(i) } }
        out.sort(); return out.toIntArray()
    }

    fun queryIds(r: Rect): List<String> = queryIndices(r).map { ids[it] }

    /** Topmost (highest z-order) note containing the point, or null. [slop] widens targets (world units) and may cross cell borders. */
    fun hit(x: Float, y: Float, slop: Float = 0f): String? {
        var best = -1
        val x0 = floor((x - slop) / cell).toInt(); val x1 = floor((x + slop) / cell).toInt(); val y0 = floor((y - slop) / cell).toInt(); val y1 = floor((y + slop) / cell).toInt()
        for (cx in x0..x1) for (cy in y0..y1) cells[key(cx, cy)]?.forEach { i -> if (i > best && rects[i].inflate(slop).contains(x, y)) best = i }
        return if (best >= 0) ids[best] else null
    }
}
