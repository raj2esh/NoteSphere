package app.notesphere.core

import app.notesphere.core.model.*

const val NOW = 1_700_000_000_000L
fun ws(id: String = "w1", kind: WorkspaceKind = WorkspaceKind.CANVAS) = Workspace(id, "WS $id", createdAt = NOW, updatedAt = NOW, kind = kind)
fun note(id: String, x: Float = 0f, y: Float = 0f, w: Float = 100f, h: Float = 60f, type: NoteType = NoteType.TEXT, title: String = id, content: String = "", color: Int = 0, tags: List<String> = emptyList(), group: String? = null, wsId: String = "w1") =
    Note(id, wsId, type, title, content, x, y, w, h, color, tags, createdAt = NOW, updatedAt = NOW, groupId = group)
fun conn(id: String, a: String, b: String, t: RelationType = RelationType.RELATED_TO, label: String = "", directed: Boolean = t.directedByDefault) = Connection(id, "w1", a, b, t, label, LineStyle.CURVED, directed)
fun docOf(vararg n: Note, c: List<Connection> = emptyList(), kind: WorkspaceKind = WorkspaceKind.CANVAS) = WorkspaceDoc(workspace = ws(kind = kind), notes = n.toList(), connections = c)
