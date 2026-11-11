package app.notesphere.core.doc

import app.notesphere.core.canvas.Vec
import app.notesphere.core.graph.ConnectCheck
import app.notesphere.core.graph.GraphOps
import app.notesphere.core.model.*
import kotlin.math.roundToInt

/** Clipboard payload: notes plus the connections whose both ends are inside the selection. */
data class ClipData(val notes: List<Note>, val connections: List<Connection>)

sealed interface ConnectResult {
    data class Added(val doc: WorkspaceDoc, val id: String) : ConnectResult
    data class Rejected(val reason: String) : ConnectResult
}

/** Every editing operation is a pure function WorkspaceDoc → WorkspaceDoc (so undo/redo is a snapshot swap and tests need no Android). */
object DocOps {
    fun defaultSize(type: NoteType): Pair<Float, Float> = when (type) {
        NoteType.HEADING -> 260f to 72f
        NoteType.CHECKLIST -> 210f to 150f
        NoteType.TASK -> 210f to 92f
        NoteType.CODE -> 260f to 140f
        NoteType.QUOTE -> 240f to 120f
        NoteType.IMAGE -> 220f to 180f
        NoteType.LINK -> 230f to 84f
        NoteType.TEXT -> Note.DEFAULT_W to Note.DEFAULT_H
    }

    private fun touch(doc: WorkspaceDoc, now: Long) = doc.copy(workspace = doc.workspace.copy(updatedAt = now))
    private fun mapNotes(doc: WorkspaceDoc, ids: Set<String>, now: Long, f: (Note) -> Note) =
        touch(doc.copy(notes = doc.notes.map { if (it.id in ids) f(it).copy(updatedAt = now) else it }), now)

    fun snap(v: Float, grid: Float) = if (grid <= 0f) v else (v / grid).roundToInt() * grid

    fun addNote(doc: WorkspaceDoc, type: NoteType, centerX: Float, centerY: Float, now: Long, title: String = "", color: Int = 0): Pair<WorkspaceDoc, String> {
        val (w, h) = defaultSize(type)
        var x = centerX - w / 2; var y = centerY - h / 2
        if (doc.workspace.settings.snapToGrid) { x = snap(x, doc.workspace.settings.gridSize); y = snap(y, doc.workspace.settings.gridSize) }
        val n = Note(newId(), doc.workspace.id, type, title, "", x, y, w, h, color, createdAt = now, updatedAt = now,
            checklist = if (type == NoteType.CHECKLIST) listOf(CheckItem(newId(), "First item")) else emptyList(), language = if (type == NoteType.CODE) "kotlin" else null)
        return touch(doc.copy(notes = doc.notes + n), now) to n.id
    }

    fun updateNote(doc: WorkspaceDoc, id: String, now: Long, f: (Note) -> Note) = mapNotes(doc, setOf(id), now, f)

    /** Selected ids expanded with every member of any touched group. */
    fun expandGroups(doc: WorkspaceDoc, ids: Set<String>): Set<String> {
        val groups = doc.notes.filter { it.id in ids }.mapNotNull { it.groupId }.toSet()
        return if (groups.isEmpty()) ids else ids + doc.notes.filter { it.groupId in groups }.map { it.id }
    }

    fun moveNotes(doc: WorkspaceDoc, ids: Set<String>, dx: Float, dy: Float, now: Long): WorkspaceDoc {
        val all = expandGroups(doc, ids)
        return mapNotes(doc, all, now) { it.copy(x = it.x + dx, y = it.y + dy) }
    }

    fun moveNotesTo(doc: WorkspaceDoc, original: List<Note>, dx: Float, dy: Float, now: Long, snapGrid: Boolean): WorkspaceDoc {
        val g = doc.workspace.settings.gridSize
        val map = original.associateBy { it.id }
        return touch(doc.copy(notes = doc.notes.map { n -> map[n.id]?.let { o ->
            val nx = o.x + dx; val ny = o.y + dy
            n.copy(x = if (snapGrid) snap(nx, g) else nx, y = if (snapGrid) snap(ny, g) else ny, updatedAt = now) } ?: n }), now)
    }

    fun resizeNote(doc: WorkspaceDoc, id: String, w: Float, h: Float, now: Long) =
        mapNotes(doc, setOf(id), now) { it.copy(width = w.coerceIn(Note.MIN_W, Note.MAX_W), height = h.coerceIn(Note.MIN_H, Note.MAX_H)) }

    fun deleteNotes(doc: WorkspaceDoc, ids: Set<String>, now: Long): WorkspaceDoc {
        if (ids.isEmpty()) return doc
        val root = doc.workspace.rootNoteId
        return touch(doc.copy(
            notes = doc.notes.filterNot { it.id in ids },
            connections = doc.connections.filterNot { it.sourceNoteId in ids || it.targetNoteId in ids },
            workspace = doc.workspace.copy(rootNoteId = if (root in ids) null else root),
        ), now)
    }

    fun extract(doc: WorkspaceDoc, ids: Set<String>): ClipData {
        val ns = doc.notes.filter { it.id in ids }
        val conns = doc.connections.filter { it.sourceNoteId in ids && it.targetNoteId in ids }
        return ClipData(ns, conns)
    }

    /** Insert a copy of [clip] with fresh ids, shifted by (dx,dy). Returns the new note ids. */
    fun paste(doc: WorkspaceDoc, clip: ClipData, dx: Float, dy: Float, now: Long): Pair<WorkspaceDoc, Set<String>> {
        if (clip.notes.isEmpty()) return doc to emptySet()
        val idMap = clip.notes.associate { it.id to newId() }
        val groupMap = clip.notes.mapNotNull { it.groupId }.distinct().associateWith { newId() }
        val ns = clip.notes.map { it.copy(id = idMap[it.id]!!, workspaceId = doc.workspace.id, x = it.x + dx, y = it.y + dy, createdAt = now, updatedAt = now, groupId = it.groupId?.let(groupMap::get),
            checklist = it.checklist.map { c -> c.copy(id = newId()) }) }
        val cs = clip.connections.map { it.copy(id = newId(), workspaceId = doc.workspace.id, sourceNoteId = idMap[it.sourceNoteId]!!, targetNoteId = idMap[it.targetNoteId]!!) }
        // PARENT_OF links to the originals are not duplicated (they point outside the clip), so no double parents are created
        return touch(doc.copy(notes = doc.notes + ns, connections = doc.connections + cs), now) to ns.map { it.id }.toSet()
    }

    fun duplicate(doc: WorkspaceDoc, ids: Set<String>, now: Long, offset: Float = 36f) = paste(doc, extract(doc, expandGroups(doc, ids)), offset, offset, now)

    fun setColor(doc: WorkspaceDoc, ids: Set<String>, color: Int, now: Long) = mapNotes(doc, ids, now) { it.copy(color = color) }
    fun setPinned(doc: WorkspaceDoc, ids: Set<String>, pinned: Boolean, now: Long) = mapNotes(doc, ids, now) { it.copy(pinned = pinned) }

    fun convertToTask(doc: WorkspaceDoc, ids: Set<String>, now: Long) = mapNotes(doc, ids, now) {
        if (it.type == NoteType.TASK) it else {
            val (w, h) = defaultSize(NoteType.TASK)
            it.copy(type = NoteType.TASK, done = false, width = maxOf(it.width, w), height = maxOf(it.height.coerceAtMost(h * 1.4f), h),
                title = it.title.ifBlank { it.content.lineSequence().firstOrNull().orEmpty() }, checklist = emptyList())
        }
    }

    fun convertType(doc: WorkspaceDoc, id: String, type: NoteType, now: Long) = mapNotes(doc, setOf(id), now) {
        it.copy(type = type, checklist = if (type == NoteType.CHECKLIST && it.checklist.isEmpty()) listOf(CheckItem(newId(), "Item")) else it.checklist)
    }

    fun toggleDone(doc: WorkspaceDoc, id: String, now: Long) = mapNotes(doc, setOf(id), now) { it.copy(done = !it.done) }

    fun toggleCheck(doc: WorkspaceDoc, noteId: String, itemId: String, now: Long) =
        mapNotes(doc, setOf(noteId), now) { n -> n.copy(checklist = n.checklist.map { if (it.id == itemId) it.copy(done = !it.done) else it }) }

    fun addTag(doc: WorkspaceDoc, ids: Set<String>, tag: String, now: Long): WorkspaceDoc {
        val t = tag.trim().removePrefix("#").lowercase(); if (t.isEmpty()) return doc
        return mapNotes(doc, ids, now) { if (t in it.tags) it else it.copy(tags = it.tags + t) }
    }
    fun removeTag(doc: WorkspaceDoc, ids: Set<String>, tag: String, now: Long) = mapNotes(doc, ids, now) { it.copy(tags = it.tags - tag) }

    fun group(doc: WorkspaceDoc, ids: Set<String>, now: Long): WorkspaceDoc {
        if (ids.size < 2) return doc
        val g = newId(); return mapNotes(doc, ids, now) { it.copy(groupId = g) }
    }
    fun ungroup(doc: WorkspaceDoc, ids: Set<String>, now: Long) = mapNotes(doc, expandGroups(doc, ids), now) { it.copy(groupId = null) }

    /** Raise notes to the top of the z-order. */
    fun bringToFront(doc: WorkspaceDoc, ids: Set<String>): WorkspaceDoc {
        if (ids.isEmpty() || doc.notes.takeLast(ids.size).all { it.id in ids }) return doc
        return doc.copy(notes = doc.notes.filterNot { it.id in ids } + doc.notes.filter { it.id in ids })
    }

    fun connect(doc: WorkspaceDoc, src: String, tgt: String, type: RelationType, now: Long, label: String = "", style: LineStyle = LineStyle.CURVED, directed: Boolean = type.directedByDefault): ConnectResult =
        when (val c = GraphOps.canConnect(doc, src, tgt, type)) {
            is ConnectCheck.Rejected -> ConnectResult.Rejected(c.reason)
            ConnectCheck.Ok -> { val conn = Connection(newId(), doc.workspace.id, src, tgt, type, label, style, directed); ConnectResult.Added(touch(doc.copy(connections = doc.connections + conn), now), conn.id) }
        }

    fun updateConnection(doc: WorkspaceDoc, id: String, now: Long, f: (Connection) -> Connection) =
        touch(doc.copy(connections = doc.connections.map { if (it.id == id) f(it) else it }), now)

    fun deleteConnection(doc: WorkspaceDoc, id: String, now: Long) = touch(doc.copy(connections = doc.connections.filterNot { it.id == id }), now)
    fun reverseConnection(doc: WorkspaceDoc, id: String, now: Long) = updateConnection(doc, id, now) { it.copy(sourceNoteId = it.targetNoteId, targetNoteId = it.sourceNoteId) }

    fun setBackground(doc: WorkspaceDoc, bg: BackgroundType, now: Long) = touch(doc.copy(workspace = doc.workspace.copy(background = bg)), now)
    fun renameWorkspace(doc: WorkspaceDoc, name: String, description: String, now: Long) = touch(doc.copy(workspace = doc.workspace.copy(name = name.trim().ifBlank { doc.workspace.name }, description = description)), now)
}
