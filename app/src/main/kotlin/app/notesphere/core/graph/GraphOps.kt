package app.notesphere.core.graph

import app.notesphere.core.model.*

sealed interface ConnectCheck {
    data object Ok : ConnectCheck
    data class Rejected(val reason: String) : ConnectCheck
}

data class GraphIssue(val message: String, val fatal: Boolean = true)

object GraphOps {
    /** Can a connection of [type] be created from [src] to [tgt]? Never mutates. */
    fun canConnect(doc: WorkspaceDoc, src: String, tgt: String, type: RelationType): ConnectCheck {
        if (src == tgt) return ConnectCheck.Rejected("A note can't be connected to itself.")
        if (doc.note(src) == null || doc.note(tgt) == null) return ConnectCheck.Rejected("Both notes must exist.")
        val dup = doc.connections.firstOrNull { c ->
            c.relationType == type && ((c.sourceNoteId == src && c.targetNoteId == tgt) || (!c.directed && c.sourceNoteId == tgt && c.targetNoteId == src))
        }
        if (dup != null) return ConnectCheck.Rejected("These notes are already connected as “${type.label}”.")
        if (type == RelationType.PARENT_OF) {
            if (doc.connections.any { it.relationType == RelationType.PARENT_OF && it.targetNoteId == tgt })
                return ConnectCheck.Rejected("That note already has a parent.")
            if (MindMap.descendantsOrSelf(doc, tgt).contains(src)) return ConnectCheck.Rejected("That would create a loop in the hierarchy.")
        }
        return ConnectCheck.Ok
    }

    /** Structural validation used by import and tests. */
    fun validate(doc: WorkspaceDoc): List<GraphIssue> {
        val issues = ArrayList<GraphIssue>()
        val ids = HashSet<String>()
        for (n in doc.notes) if (!ids.add(n.id)) issues += GraphIssue("Duplicate note id ${n.id}")
        val cids = HashSet<String>()
        for (c in doc.connections) {
            if (!cids.add(c.id)) issues += GraphIssue("Duplicate connection id ${c.id}")
            if (c.sourceNoteId !in ids) issues += GraphIssue("Connection ${c.id} has a missing source note")
            if (c.targetNoteId !in ids) issues += GraphIssue("Connection ${c.id} has a missing target note")
            if (c.sourceNoteId == c.targetNoteId) issues += GraphIssue("Connection ${c.id} connects a note to itself")
        }
        val seen = HashSet<String>()
        for (c in doc.connections) if (!seen.add("${c.sourceNoteId}>${c.targetNoteId}>${c.relationType}")) issues += GraphIssue("Duplicate connection ${c.sourceNoteId}→${c.targetNoteId}", fatal = false)
        val parents = HashMap<String, Int>()
        for (c in doc.connections) if (c.relationType == RelationType.PARENT_OF) parents.merge(c.targetNoteId, 1, Int::plus)
        parents.filter { it.value > 1 }.forEach { issues += GraphIssue("Note ${it.key} has more than one parent", fatal = false) }
        if (MindMap.hasParentCycle(doc)) issues += GraphIssue("The parent hierarchy contains a loop")
        return issues
    }

    /** Undirected adjacency, optionally restricted to relationship [types] (empty = all). */
    fun adjacency(doc: WorkspaceDoc, types: Set<RelationType> = emptySet()): Map<String, Set<String>> {
        val m = HashMap<String, MutableSet<String>>()
        for (c in doc.connections) {
            if (types.isNotEmpty() && c.relationType !in types) continue
            m.getOrPut(c.sourceNoteId) { LinkedHashSet() }.add(c.targetNoteId)
            m.getOrPut(c.targetNoteId) { LinkedHashSet() }.add(c.sourceNoteId)
        }
        return m
    }

    /** Hop distance (0 = the focus itself) for every note within [maxHops]. */
    fun neighborhood(doc: WorkspaceDoc, focus: String, maxHops: Int, types: Set<RelationType> = emptySet()): Map<String, Int> {
        val adj = adjacency(doc, types)
        val dist = LinkedHashMap<String, Int>(); dist[focus] = 0
        val q = ArrayDeque<String>(); q.add(focus)
        while (q.isNotEmpty()) {
            val cur = q.removeFirst(); val d = dist[cur]!!
            if (d >= maxHops) continue
            for (n in adj[cur].orEmpty()) if (n !in dist) { dist[n] = d + 1; q.add(n) }
        }
        return dist
    }

    /** Shortest undirected path (inclusive of endpoints), or null if unreachable. */
    fun shortestPath(doc: WorkspaceDoc, from: String, to: String, types: Set<RelationType> = emptySet()): List<String>? {
        if (from == to) return listOf(from)
        val adj = adjacency(doc, types)
        val prev = HashMap<String, String>(); val q = ArrayDeque<String>(); q.add(from); prev[from] = from
        while (q.isNotEmpty()) {
            val cur = q.removeFirst()
            for (n in adj[cur].orEmpty()) if (n !in prev) {
                prev[n] = cur
                if (n == to) { val path = ArrayList<String>(); var x = to; while (x != from) { path.add(x); x = prev[x]!! }; path.add(from); return path.reversed() }
                q.add(n)
            }
        }
        return null
    }

    /** Connections that lie on [path] (either direction). */
    fun pathConnections(doc: WorkspaceDoc, path: List<String>): Set<String> {
        val out = HashSet<String>()
        for (i in 1 until path.size) { val a = path[i - 1]; val b = path[i]
            doc.connections.firstOrNull { (it.sourceNoteId == a && it.targetNoteId == b) || (it.sourceNoteId == b && it.targetNoteId == a) }?.let { out += it.id } }
        return out
    }

    fun connectedComponents(doc: WorkspaceDoc): List<Set<String>> {
        val adj = adjacency(doc); val seen = HashSet<String>(); val out = ArrayList<Set<String>>()
        for (n in doc.notes) if (seen.add(n.id)) {
            val comp = LinkedHashSet<String>(); val st = ArrayDeque<String>(); st.add(n.id)
            while (st.isNotEmpty()) { val c = st.removeLast(); comp.add(c); for (m in adj[c].orEmpty()) if (seen.add(m)) st.add(m) }
            out += comp
        }
        return out
    }

    fun degree(doc: WorkspaceDoc, id: String) = doc.connections.count { it.sourceNoteId == id || it.targetNoteId == id }
}
