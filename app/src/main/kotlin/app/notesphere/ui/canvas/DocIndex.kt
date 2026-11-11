package app.notesphere.ui.canvas

import app.notesphere.core.canvas.Rect
import app.notesphere.core.canvas.SpatialIndex
import app.notesphere.core.graph.MindMap
import app.notesphere.core.model.*

/** Read-optimised view of a document: id lookup, spatial index, hidden (collapsed) notes, child counts. Rebuilt when the note set changes. */
class DocIndex private constructor(val doc: WorkspaceDoc, val spatial: SpatialIndex, val shared: Boolean) {
    val byId: Map<String, Note> = doc.notes.associateBy { it.id }
    val hidden: Set<String> = if (doc.notes.any { it.collapsed }) MindMap.hiddenIds(doc) else emptySet()
    val childCount: Map<String, Int> by lazy {
        val m = HashMap<String, Int>(); for (c in doc.connections) if (c.relationType == RelationType.PARENT_OF) m.merge(c.sourceNoteId, 1, Int::plus); m
    }
    val contentBounds: Rect? by lazy { Rect.ofAll(doc.notes.filter { it.id !in hidden }) }

    /** Topmost visible note under a world point. */
    fun hitNote(x: Float, y: Float, slop: Float = 0f): Note? {
        val id = spatial.hit(x, y, slop) ?: return null
        if (id in hidden) {
            // the spatial index returns the topmost box; fall back to scanning visible candidates at that point
            val cand = spatial.queryIds(Rect(x - slop, y - slop, x + slop, y + slop)).asReversed()
            return cand.firstOrNull { it !in hidden && byId[it]?.let { n -> Rect.of(n).inflate(slop).contains(x, y) } == true }?.let { byId[it] }
        }
        return byId[id]
    }

    /** Notes intersecting a world rect, in z-order, excluding hidden ones. [extra] are always included (e.g. notes being dragged). */
    fun visible(r: Rect, extra: Set<String> = emptySet()): List<Note> {
        val idxs = spatial.queryIndices(r.inflate(60f))
        val out = ArrayList<Note>(idxs.size + extra.size)
        val seen = HashSet<String>()
        val notes = doc.notes
        // the spatial index may be stale during a drag (rects of moved notes), so resolve ids against the CURRENT notes
        val staleIds = spatial.queryIds(r.inflate(60f))
        for (id in staleIds) { val n = byId[id] ?: continue; if (id !in hidden && id !in extra && seen.add(id)) out.add(n) }
        out.sortBy { byIdx[it.id] ?: 0 }
        for (id in extra) byId[id]?.let { if (it.id !in hidden) out.add(it) }
        return out
    }
    private val byIdx: Map<String, Int> by lazy { doc.notes.withIndex().associate { it.value.id to it.index } }

    companion object {
        fun build(doc: WorkspaceDoc) = DocIndex(doc, SpatialIndex().also { it.rebuild(doc.notes) }, false)
        /** Same spatial index, new note values (used while dragging so the index isn't rebuilt per pointer event). */
        fun withSharedIndex(doc: WorkspaceDoc, from: DocIndex) = DocIndex(doc, from.spatial, true)
    }
}
