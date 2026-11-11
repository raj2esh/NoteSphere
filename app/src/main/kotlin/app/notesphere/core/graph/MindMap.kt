package app.notesphere.core.graph

import app.notesphere.core.canvas.Vec
import app.notesphere.core.model.*

/** Mind-map structure is stored as ordinary notes + PARENT_OF connections, so a mind map IS a canvas (conversion loses nothing). */
object MindMap {
    const val LEVEL_SPACING = 80f
    const val SIBLING_GAP = 22f
    val BRANCH_COLORS = intArrayOf(1, 3, 5, 6, 2, 7, 4)

    fun parentOf(doc: WorkspaceDoc, id: String): String? =
        doc.connections.firstOrNull { it.relationType == RelationType.PARENT_OF && it.targetNoteId == id }?.sourceNoteId

    fun children(doc: WorkspaceDoc, id: String): List<Note> {
        val kids = doc.connections.filter { it.relationType == RelationType.PARENT_OF && it.sourceNoteId == id }.mapNotNull { doc.note(it.targetNoteId) }
        return kids.sortedWith(compareBy<Note> { it.y }.thenBy { it.createdAt })
    }

    fun descendantsOrSelf(doc: WorkspaceDoc, id: String): Set<String> {
        val out = LinkedHashSet<String>(); val st = ArrayDeque<String>(); st.add(id)
        val kids = HashMap<String, MutableList<String>>()
        for (c in doc.connections) if (c.relationType == RelationType.PARENT_OF) kids.getOrPut(c.sourceNoteId) { ArrayList() }.add(c.targetNoteId)
        while (st.isNotEmpty()) { val c = st.removeLast(); if (out.add(c)) kids[c]?.forEach { st.add(it) } }
        return out
    }

    fun descendants(doc: WorkspaceDoc, id: String) = descendantsOrSelf(doc, id) - id

    fun hasParentCycle(doc: WorkspaceDoc): Boolean {
        val parent = HashMap<String, String>()
        for (c in doc.connections) if (c.relationType == RelationType.PARENT_OF) parent[c.targetNoteId] = c.sourceNoteId
        for (start in parent.keys) { var cur: String? = start; var steps = 0
            while (cur != null) { cur = parent[cur]; if (cur == start) return true; if (++steps > parent.size + 1) return true } }
        return false
    }

    /** Ids hidden because an ancestor is collapsed. */
    fun hiddenIds(doc: WorkspaceDoc): Set<String> {
        if (doc.notes.none { it.collapsed }) return emptySet()
        val hidden = HashSet<String>()
        for (n in doc.notes) if (n.collapsed) hidden += descendants(doc, n.id)
        return hidden
    }

    fun depth(doc: WorkspaceDoc, id: String): Int { var d = 0; var cur = parentOf(doc, id); while (cur != null && d < 10_000) { d++; cur = parentOf(doc, cur) }; return d }
    fun roots(doc: WorkspaceDoc): List<Note> { val hasParent = doc.connections.filter { it.relationType == RelationType.PARENT_OF }.map { it.targetNoteId }.toSet(); return doc.notes.filter { it.id !in hasParent } }

    /** Tidy horizontal tree layout for the subtree under [rootId], anchored at the root's current position. Collapsed branches take no space. */
    fun layout(doc: WorkspaceDoc, rootId: String): Map<String, Vec> {
        val root = doc.note(rootId) ?: return emptyMap()
        val kidsCache = HashMap<String, List<Note>>()
        fun kids(n: Note): List<Note> = if (n.collapsed) emptyList() else kidsCache.getOrPut(n.id) { children(doc, n.id) }
        val heightCache = HashMap<String, Float>()
        fun subtreeH(n: Note): Float = heightCache.getOrPut(n.id) {
            val ks = kids(n); if (ks.isEmpty()) n.height else maxOf(n.height, ks.sumOf { subtreeH(it).toDouble() }.toFloat() + SIBLING_GAP * (ks.size - 1))
        }
        val out = LinkedHashMap<String, Vec>()
        fun place(n: Note, x: Float, top: Float) {
            val h = subtreeH(n); out[n.id] = Vec(x, top + (h - n.height) / 2)
            var y = top
            for (k in kids(n)) { place(k, x + n.width + LEVEL_SPACING, y); y += subtreeH(k) + SIBLING_GAP }
        }
        val h = subtreeH(root)
        place(root, root.x, root.y + root.height / 2 - h / 2)
        return out
    }

    fun autoLayout(doc: WorkspaceDoc, now: Long): WorkspaceDoc {
        val roots = roots(doc)
        if (roots.isEmpty()) return doc
        var pos = HashMap<String, Vec>()
        var offsetY = roots.first().y
        for (r in roots) {
            val rr = doc.note(r.id)!!.copy(y = offsetY)
            val tmp = doc.copy(notes = doc.notes.map { if (it.id == r.id) rr else it })
            val l = layout(tmp, r.id); pos.putAll(l)
            val bottom = l.entries.maxOf { (id, v) -> v.y + (doc.note(id)?.height ?: 0f) }
            offsetY = bottom + 80f
        }
        return doc.copy(notes = doc.notes.map { n -> pos[n.id]?.let { n.copy(x = it.x, y = it.y, updatedAt = now) } ?: n })
    }

    fun recolorBranches(doc: WorkspaceDoc, now: Long): WorkspaceDoc {
        val color = HashMap<String, Int>()
        for (r in roots(doc)) {
            color[r.id] = r.color
            children(doc, r.id).forEachIndexed { i, k ->
                val c = BRANCH_COLORS[i % BRANCH_COLORS.size]
                for (d in descendantsOrSelf(doc, k.id)) color[d] = c
            }
        }
        return doc.copy(notes = doc.notes.map { n -> color[n.id]?.takeIf { it != n.color }?.let { n.copy(color = it, updatedAt = now) } ?: n })
    }

    fun create(name: String, rootTitle: String, now: Long, id: String = newId()): WorkspaceDoc {
        val root = Note(newId(), id, NoteType.HEADING, rootTitle, "", 0f, 0f, 220f, 80f, color = 1, createdAt = now, updatedAt = now)
        return WorkspaceDoc(workspace = Workspace(id, name, createdAt = now, updatedAt = now, kind = WorkspaceKind.MINDMAP, rootNoteId = root.id), notes = listOf(root))
    }

    fun addChild(doc: WorkspaceDoc, parentId: String, now: Long, title: String = "New idea"): Pair<WorkspaceDoc, String>? {
        val parent = doc.note(parentId) ?: return null
        if (parent.collapsed) return null
        val sibs = children(doc, parentId)
        val y = if (sibs.isEmpty()) parent.y else sibs.maxOf { it.y + it.height } + SIBLING_GAP
        val child = Note(newId(), doc.workspace.id, NoteType.TEXT, title, "", parent.right + LEVEL_SPACING, y, 180f, 64f, color = parent.color, createdAt = now, updatedAt = now)
        val conn = Connection(newId(), doc.workspace.id, parentId, child.id, RelationType.PARENT_OF, directed = false)
        return doc.copy(notes = doc.notes + child, connections = doc.connections + conn) to child.id
    }

    fun addSibling(doc: WorkspaceDoc, id: String, now: Long): Pair<WorkspaceDoc, String>? {
        val p = parentOf(doc, id) ?: return null
        return addChild(doc, p, now)
    }

    /** Move [id] (with its subtree) under [newParent]. Rejects loops and self-parenting. */
    fun reparent(doc: WorkspaceDoc, id: String, newParent: String): WorkspaceDoc? {
        if (id == newParent || newParent in descendantsOrSelf(doc, id)) return null
        if (parentOf(doc, id) == newParent) return doc
        val without = doc.connections.filterNot { it.relationType == RelationType.PARENT_OF && it.targetNoteId == id }
        val conn = Connection(newId(), doc.workspace.id, newParent, id, RelationType.PARENT_OF, directed = false)
        return doc.copy(connections = without + conn)
    }

    fun toggleCollapse(doc: WorkspaceDoc, id: String, now: Long): WorkspaceDoc =
        doc.copy(notes = doc.notes.map { if (it.id == id && children(doc, id).isNotEmpty()) it.copy(collapsed = !it.collapsed, updatedAt = now) else it })

    /** Delete a node together with everything beneath it. */
    fun deleteBranch(doc: WorkspaceDoc, id: String): WorkspaceDoc {
        val gone = descendantsOrSelf(doc, id)
        return doc.copy(notes = doc.notes.filterNot { it.id in gone }, connections = doc.connections.filterNot { it.sourceNoteId in gone || it.targetNoteId in gone })
    }

    /** Mind map → free canvas. Structure (PARENT_OF links, positions, colours) is kept exactly. */
    fun toCanvas(doc: WorkspaceDoc, now: Long) = doc.copy(workspace = doc.workspace.copy(kind = WorkspaceKind.CANVAS, updatedAt = now))
}
