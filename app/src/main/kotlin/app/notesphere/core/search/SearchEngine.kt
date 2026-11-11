package app.notesphere.core.search

import app.notesphere.core.model.*
import java.text.Normalizer

enum class HitKind { WORKSPACE, NOTE, CONNECTION }

data class SearchFilters(
    val workspaceId: String? = null,
    val types: Set<NoteType> = emptySet(),
    val tag: String? = null,
    val includeArchived: Boolean = false,
    val kinds: Set<HitKind> = emptySet(),
)

data class SearchHit(
    val kind: HitKind, val workspaceId: String, val workspaceName: String,
    val noteId: String? = null, val connectionId: String? = null,
    val title: String, val snippet: String, val matches: List<IntRange>, val field: String, val score: Int, val noteType: NoteType? = null,
)

object SearchEngine {
    fun fold(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
    fun tokens(q: String) = fold(q).split(Regex("\\s+")).filter { it.isNotEmpty() }.distinct()

    /** Ranges of all [tokens] occurrences in [text] (folded comparison keeps indices valid because folding never changes length for ASCII/Latin text; otherwise ranges are clamped). */
    fun highlight(text: String, tokens: List<String>): List<IntRange> {
        val f = fold(text); val out = ArrayList<IntRange>()
        if (f.length != text.length) return emptyList()
        for (t in tokens) { var i = f.indexOf(t); while (i >= 0) { out += i until i + t.length; i = f.indexOf(t, i + t.length) } }
        return out.sortedBy { it.first }
    }

    fun snippet(text: String, tokens: List<String>, max: Int = 90): Pair<String, List<IntRange>> {
        val oneLine = text.replace('\n', ' ')
        val f = fold(oneLine)
        val pos = tokens.map { f.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: 0
        val start = (pos - 20).coerceAtLeast(0); val end = (start + max).coerceAtMost(oneLine.length)
        val piece = (if (start > 0) "…" else "") + oneLine.substring(start, end) + (if (end < oneLine.length) "…" else "")
        return piece to highlight(piece, tokens)
    }

    fun search(docs: List<WorkspaceDoc>, query: String, filters: SearchFilters = SearchFilters(), limit: Int = 200): List<SearchHit> {
        val toks = tokens(query)
        if (toks.isEmpty()) return emptyList()
        val hits = ArrayList<SearchHit>()
        val tagFilter = filters.tag?.removePrefix("#")?.lowercase()
        for (d in docs) {
            val ws = d.workspace
            if (ws.archived && !filters.includeArchived) continue
            if (filters.workspaceId != null && ws.id != filters.workspaceId) continue
            val wantWs = filters.kinds.isEmpty() || HitKind.WORKSPACE in filters.kinds
            val wantNote = filters.kinds.isEmpty() || HitKind.NOTE in filters.kinds
            val wantConn = filters.kinds.isEmpty() || HitKind.CONNECTION in filters.kinds
            if (wantWs && filters.types.isEmpty() && tagFilter == null) {
                val hay = fold(ws.name + " " + ws.description)
                if (toks.all { hay.contains(it) }) hits += SearchHit(HitKind.WORKSPACE, ws.id, ws.name, title = ws.name, snippet = ws.description.ifBlank { "${d.notes.size} notes" }, matches = highlight(ws.name, toks), field = "workspace", score = 20)
            }
            if (wantNote) for (n in d.notes) {
                if (filters.types.isNotEmpty() && n.type !in filters.types) continue
                if (tagFilter != null && tagFilter !in n.tags) continue
                val checklist = n.checklist.joinToString(" ") { it.text }
                val fields = listOf("title" to n.title, "content" to n.content, "checklist" to checklist, "tags" to n.tags.joinToString(" "), "attachment" to (n.attachmentName ?: n.attachmentUri.orEmpty()))
                val hay = fold(fields.joinToString("\n") { it.second })
                if (!toks.all { hay.contains(it) }) continue
                var score = 1; var bestField = "content"
                val ft = fold(n.title)
                if (toks.all { ft.contains(it) }) { score += 10; bestField = "title"; if (toks.any { ft.startsWith(it) }) score += 4 }
                if (toks.all { t -> n.tags.any { fold(it).contains(t) } }) { score += 6; if (bestField != "title") bestField = "tags" }
                if (toks.any { fold(n.content).contains(it) }) score += 3
                if (n.pinned) score += 2
                val (snipSrc, field) = when (bestField) { "title" -> (n.content.ifBlank { checklist }) to "title"; "tags" -> n.tags.joinToString(" ") { "#$it" } to "tags"
                    else -> fields.firstOrNull { f -> f.first != "title" && toks.any { fold(f.second).contains(it) } }?.let { it.second to it.first } ?: (n.content to "content") }
                val (sn, ranges) = snippet(RichTextStrip.strip(snipSrc), toks)
                val title = n.title.ifBlank { RichTextStrip.strip(n.content).lineSequence().firstOrNull().orEmpty().take(40).ifBlank { n.type.label } }
                hits += SearchHit(HitKind.NOTE, ws.id, ws.name, noteId = n.id, title = title, snippet = sn, matches = if (field == "title") highlight(title, toks) else ranges, field = field, score = score, noteType = n.type)
            }
            if (wantConn && filters.types.isEmpty() && tagFilter == null) for (c in d.connections) {
                if (c.label.isBlank() || !toks.all { fold(c.label).contains(it) }) continue
                val a = d.note(c.sourceNoteId)?.title.orEmpty(); val b = d.note(c.targetNoteId)?.title.orEmpty()
                hits += SearchHit(HitKind.CONNECTION, ws.id, ws.name, noteId = c.sourceNoteId, connectionId = c.id, title = c.label, snippet = "$a → $b", matches = highlight(c.label, toks), field = "connection", score = 5)
            }
        }
        return hits.sortedWith(compareByDescending<SearchHit> { it.score }.thenBy { it.title.lowercase() }).take(limit)
    }
}

/** Search matches plain text, not formatting markers. */
private object RichTextStrip { fun strip(s: String) = app.notesphere.core.text.RichText.strip(s) }
