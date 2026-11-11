package app.notesphere.core.persist

import app.notesphere.core.graph.MindMap
import app.notesphere.core.model.*

/** Human-readable export. Mind maps become an indented outline; canvases list notes top-to-bottom, left-to-right, then relations. */
object MarkdownExport {
    fun render(doc: WorkspaceDoc): String {
        val sb = StringBuilder()
        sb.append("# ").append(doc.workspace.name).append('\n')
        if (doc.workspace.description.isNotBlank()) sb.append('\n').append(doc.workspace.description).append('\n')
        if (doc.workspace.kind == WorkspaceKind.MINDMAP && doc.notes.isNotEmpty()) {
            sb.append("\n## Outline\n\n")
            fun walk(n: Note, depth: Int) { sb.append("  ".repeat(depth)).append("- ").append(n.title.ifBlank { "(untitled)" }.replace('\n', ' ')).append('\n')
                if (n.content.isNotBlank()) n.content.lines().forEach { sb.append("  ".repeat(depth + 1)).append("  ").append(it).append('\n') }
                MindMap.children(doc, n.id).forEach { walk(it, depth + 1) } }
            MindMap.roots(doc).sortedBy { it.y }.forEach { walk(it, 0) }
            return sb.toString()
        }
        sb.append("\n## Notes\n")
        for (n in doc.notes.sortedWith(compareBy({ (it.y / 200).toInt() }, { it.x }))) {
            sb.append('\n')
            when (n.type) {
                NoteType.HEADING -> sb.append("### ").append(n.title).append('\n')
                NoteType.TASK -> sb.append("- [").append(if (n.done) "x" else " ").append("] ").append(n.title.ifBlank { n.content.lineSequence().firstOrNull().orEmpty() }).append('\n')
                NoteType.CHECKLIST -> { sb.append("**").append(n.title.ifBlank { "Checklist" }).append("**\n\n"); n.checklist.forEach { sb.append("- [").append(if (it.done) "x" else " ").append("] ").append(it.text).append('\n') } }
                NoteType.CODE -> { sb.append("**").append(n.title.ifBlank { "Code" }).append("**\n\n```").append(n.language.orEmpty()).append('\n').append(n.content).append("\n```\n") }
                NoteType.QUOTE -> { n.content.lines().forEach { sb.append("> ").append(it).append('\n') }; if (n.title.isNotBlank()) sb.append("> — ").append(n.title).append('\n') }
                NoteType.LINK -> sb.append("[").append(n.title.ifBlank { n.attachmentUri.orEmpty() }).append("](").append(n.attachmentUri.orEmpty()).append(")\n")
                NoteType.IMAGE -> sb.append("*Image: ").append(n.attachmentName ?: n.title.ifBlank { "image" }).append("*\n")
                NoteType.TEXT -> { if (n.title.isNotBlank()) sb.append("**").append(n.title).append("**\n\n"); sb.append(n.content).append('\n') }
            }
            if (n.type != NoteType.HEADING && n.type != NoteType.TASK && n.content.isNotBlank() && n.type in setOf(NoteType.CHECKLIST, NoteType.IMAGE, NoteType.LINK)) sb.append('\n').append(n.content).append('\n')
            if (n.tags.isNotEmpty()) sb.append('\n').append(n.tags.joinToString(" ") { "#$it" }).append('\n')
        }
        if (doc.connections.isNotEmpty()) {
            sb.append("\n## Relations\n\n")
            for (c in doc.connections) {
                val a = doc.note(c.sourceNoteId)?.title?.ifBlank { null } ?: "(untitled)"; val b = doc.note(c.targetNoteId)?.title?.ifBlank { null } ?: "(untitled)"
                val rel = if (c.relationType == RelationType.CUSTOM && c.label.isNotBlank()) c.label else c.relationType.label.lowercase()
                sb.append("- ").append(a).append(if (c.directed) " → " else " — ").append(b).append(" (").append(rel).append(if (c.label.isNotBlank() && c.relationType != RelationType.CUSTOM) ": ${c.label}" else "").append(")\n")
            }
        }
        return sb.toString()
    }
}
