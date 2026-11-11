package app.notesphere.core

import app.notesphere.core.doc.*
import app.notesphere.core.graph.*
import app.notesphere.core.history.UndoStack
import app.notesphere.core.model.*
import kotlin.test.*

class DocOpsTests {
    private val base = docOf(note("a", 0f, 0f), note("b", 200f, 0f), note("c", 400f, 0f), c = listOf(conn("ab", "a", "b"), conn("bc", "b", "c")))

    @Test fun addNoteCreatesTypedNoteAtCentre() {
        val (d, id) = DocOps.addNote(base, NoteType.CHECKLIST, 1000f, 500f, NOW + 5, "Todo"); val n = d.note(id)!!
        assertEquals(NoteType.CHECKLIST, n.type); assertEquals(1000f, n.cx, 1e-3f); assertEquals(500f, n.cy, 1e-3f); assertEquals(1, n.checklist.size); assertEquals(NOW + 5, d.workspace.updatedAt)
    }
    @Test fun addNoteSnapsWhenEnabled() {
        val d0 = base.copy(workspace = base.workspace.copy(settings = WorkspaceSettings(gridSize = 32f, snapToGrid = true)))
        val n = DocOps.addNote(d0, NoteType.TEXT, 517f, 333f, NOW).let { it.first.note(it.second)!! }; assertEquals(0f, n.x % 32f); assertEquals(0f, n.y % 32f)
    }
    @Test fun deleteRemovesIncidentConnections() { val d = DocOps.deleteNotes(base, setOf("b"), NOW); assertEquals(2, d.notes.size); assertTrue(d.connections.isEmpty()) }
    @Test fun deleteNothingIsNoOp() = assertSame(base, DocOps.deleteNotes(base, emptySet(), NOW))
    @Test fun moveMovesGroupMembersTogether() {
        val g = docOf(note("a", group = "g"), note("b", 200f, 0f, group = "g"), note("c", 400f, 0f)); val d = DocOps.moveNotes(g, setOf("a"), 50f, 20f, NOW)
        assertEquals(50f, d.note("a")!!.x); assertEquals(250f, d.note("b")!!.x); assertEquals(400f, d.note("c")!!.x)
    }
    @Test fun moveToIsAbsoluteFromTheDragStartSoDragsAreStable() {
        val orig = base.notes.filter { it.id == "a" }; var d = base
        for (step in 1..20) d = DocOps.moveNotesTo(d, orig, step * 5f, step * 3f, NOW, false)
        assertEquals(100f, d.note("a")!!.x); assertEquals(60f, d.note("a")!!.y)
    }
    @Test fun resizeIsClamped() {
        val d = DocOps.resizeNote(base, "a", 5f, 5f, NOW); assertEquals(Note.MIN_W, d.note("a")!!.width); assertEquals(Note.MIN_H, d.note("a")!!.height)
        assertEquals(Note.MAX_W, DocOps.resizeNote(base, "a", 99999f, 100f, NOW).note("a")!!.width)
    }
    @Test fun duplicateCopiesNotesAndInternalConnectionsWithNewIds() {
        val (d, ids) = DocOps.duplicate(base, setOf("a", "b"), NOW + 1)
        assertEquals(5, d.notes.size); assertEquals(2, ids.size); assertTrue(ids.none { it in setOf("a", "b", "c") })
        assertEquals(3, d.connections.size)                                                       // only the a–b link is copied, not b–c
        val copyConn = d.connections.last(); assertTrue(copyConn.sourceNoteId in ids && copyConn.targetNoteId in ids)
        assertEquals(36f, d.note(ids.first())!!.x - base.note(if (d.note(ids.first())!!.title == "a") "a" else "b")!!.x, 1e-3f)
    }
    @Test fun duplicateGroupGetsItsOwnGroup() {
        val g = docOf(note("a", group = "g"), note("b", 200f, 0f, group = "g")); val (d, ids) = DocOps.duplicate(g, setOf("a"), NOW)
        assertEquals(2, ids.size); val gids = ids.mapNotNull { d.note(it)!!.groupId }.toSet(); assertEquals(1, gids.size); assertNotEquals("g", gids.first())
    }
    @Test fun pasteAfterCopyAcrossWorkspaces() {
        val clip = DocOps.extract(base, setOf("a", "b", "c")); val other = docOf(wsId = "w2" , n = emptyArray()).copy(workspace = ws("w2"))
        val (d, ids) = DocOps.paste(other, clip, 10f, 10f, NOW); assertEquals(3, d.notes.size); assertTrue(d.notes.all { it.workspaceId == "w2" }); assertEquals(2, d.connections.size); assertEquals(3, ids.size)
    }
    private fun docOf(wsId: String, n: Array<Note>) = WorkspaceDoc(workspace = ws(wsId), notes = n.toList())
    @Test fun convertToTask() { val d = DocOps.convertToTask(docOf(note("a", content = "Buy milk\nand eggs", title = "")), setOf("a"), NOW); assertEquals(NoteType.TASK, d.note("a")!!.type); assertEquals("Buy milk", d.note("a")!!.title); assertFalse(d.note("a")!!.done) }
    @Test fun toggleDoneAndChecklist() {
        val (d, id) = DocOps.addNote(base, NoteType.CHECKLIST, 0f, 0f, NOW); val item = d.note(id)!!.checklist[0].id
        assertTrue(DocOps.toggleCheck(d, id, item, NOW).note(id)!!.checklist[0].done); assertTrue(DocOps.toggleDone(base, "a", NOW).note("a")!!.done)
    }
    @Test fun tagsAreNormalisedAndDeduplicated() {
        var d = DocOps.addTag(base, setOf("a"), "  #Research ", NOW); d = DocOps.addTag(d, setOf("a"), "research", NOW); d = DocOps.addTag(d, setOf("a"), "  ", NOW)
        assertEquals(listOf("research"), d.note("a")!!.tags); assertTrue(DocOps.removeTag(d, setOf("a"), "research", NOW).note("a")!!.tags.isEmpty())
    }
    @Test fun groupRequiresTwoAndUngroupClears() {
        assertSame(base, DocOps.group(base, setOf("a"), NOW)); val g = DocOps.group(base, setOf("a", "b"), NOW); assertEquals(g.note("a")!!.groupId, g.note("b")!!.groupId); assertNotNull(g.note("a")!!.groupId)
        assertNull(DocOps.ungroup(g, setOf("a"), NOW).note("b")!!.groupId)
    }
    @Test fun bringToFrontReordersOnlyWhenNeeded() { assertEquals("a", DocOps.bringToFront(base, setOf("a")).notes.last().id); assertSame(base, DocOps.bringToFront(base, setOf("c"))) }
    @Test fun colourPinAndRename() {
        assertEquals(3, DocOps.setColor(base, setOf("a"), 3, NOW).note("a")!!.color); assertTrue(DocOps.setPinned(base, setOf("a"), true, NOW).note("a")!!.pinned)
        assertEquals("New", DocOps.renameWorkspace(base, " New ", "d", NOW).workspace.name); assertEquals("WS w1", DocOps.renameWorkspace(base, "  ", "d", NOW).workspace.name)
    }
    @Test fun timestampsUpdateOnlyOnChangedNotes() { val d = DocOps.updateNote(base, "a", NOW + 99) { it.copy(title = "x") }; assertEquals(NOW + 99, d.note("a")!!.updatedAt); assertEquals(NOW, d.note("b")!!.updatedAt) }
    @Test fun snap() { assertEquals(64f, DocOps.snap(50f, 32f)); assertEquals(50f, DocOps.snap(50f, 0f)) }
}

class ConnectionTests {
    private val d = docOf(note("a"), note("b"), note("c"), c = listOf(conn("ab", "a", "b", RelationType.RELATED_TO)))
    @Test fun addsValidConnection() { val r = DocOps.connect(d, "b", "c", RelationType.DEPENDS_ON, NOW, "needs"); assertTrue(r is ConnectResult.Added); r as ConnectResult.Added; assertEquals(2, r.doc.connections.size); assertEquals("needs", r.doc.connection(r.id)!!.label); assertTrue(r.doc.connection(r.id)!!.directed) }
    @Test fun rejectsSelfConnection() = assertTrue(DocOps.connect(d, "a", "a", RelationType.RELATED_TO, NOW) is ConnectResult.Rejected)
    @Test fun rejectsMissingNotes() = assertTrue(DocOps.connect(d, "a", "zzz", RelationType.RELATED_TO, NOW) is ConnectResult.Rejected)
    @Test fun rejectsExactDuplicate() = assertTrue(DocOps.connect(d, "a", "b", RelationType.RELATED_TO, NOW) is ConnectResult.Rejected)
    @Test fun rejectsReverseDuplicateForUndirectedTypes() = assertTrue(DocOps.connect(d, "b", "a", RelationType.RELATED_TO, NOW) is ConnectResult.Rejected)
    @Test fun allowsReverseForDirectedTypesAndOtherTypesBetweenSamePair() {
        val dd = (DocOps.connect(d, "a", "c", RelationType.DEPENDS_ON, NOW) as ConnectResult.Added).doc
        assertTrue(DocOps.connect(dd, "c", "a", RelationType.DEPENDS_ON, NOW) is ConnectResult.Added)
        assertTrue(DocOps.connect(d, "a", "b", RelationType.SUPPORTS, NOW) is ConnectResult.Added)
    }
    @Test fun parentOfIsSingleParentAndLoopFree() {
        var dd = (DocOps.connect(d, "a", "b", RelationType.PARENT_OF, NOW) as ConnectResult.Added).doc; dd = (DocOps.connect(dd, "b", "c", RelationType.PARENT_OF, NOW) as ConnectResult.Added).doc
        assertTrue(DocOps.connect(dd, "c", "a", RelationType.PARENT_OF, NOW) is ConnectResult.Rejected, "loop")
        assertTrue(DocOps.connect(dd, "a", "c", RelationType.PARENT_OF, NOW) is ConnectResult.Rejected, "second parent")
    }
    @Test fun updateReverseDelete() {
        val u = DocOps.updateConnection(d, "ab", NOW) { it.copy(label = "x", style = LineStyle.ELBOW) }; assertEquals(LineStyle.ELBOW, u.connection("ab")!!.style)
        assertEquals("b", DocOps.reverseConnection(d, "ab", NOW).connection("ab")!!.sourceNoteId); assertTrue(DocOps.deleteConnection(d, "ab", NOW).connections.isEmpty())
    }
}

class GraphTests {
    // a—b—c—d, a—e ; f isolated
    private val g = docOf(note("a"), note("b"), note("c"), note("d"), note("e"), note("f"),
        c = listOf(conn("1", "a", "b"), conn("2", "b", "c", RelationType.SUPPORTS), conn("3", "c", "d"), conn("4", "a", "e", RelationType.CONTRADICTS)))
    @Test fun neighbourhoodHops() {
        assertEquals(mapOf("a" to 0, "b" to 1, "e" to 1), g.let { GraphOps.neighborhood(it, "a", 1) }); val two = GraphOps.neighborhood(g, "a", 2); assertEquals(2, two["c"]); assertFalse("d" in two)
    }
    @Test fun neighbourhoodFilteredByRelation() { val m = GraphOps.neighborhood(g, "a", 3, setOf(RelationType.RELATED_TO)); assertEquals(setOf("a", "b", "e").filter { it != "e" }.toSet(), m.keys); assertFalse("c" in m) }
    @Test fun shortestPath() { assertEquals(listOf("a", "b", "c", "d"), GraphOps.shortestPath(g, "a", "d")); assertNull(GraphOps.shortestPath(g, "a", "f")); assertEquals(listOf("a"), GraphOps.shortestPath(g, "a", "a")); assertEquals(listOf("e", "a", "b"), GraphOps.shortestPath(g, "e", "b")) }
    @Test fun pathConnectionsHighlightTheRightEdges() { assertEquals(setOf("1", "2", "3"), GraphOps.pathConnections(g, listOf("a", "b", "c", "d"))) }
    @Test fun components() { val comps = GraphOps.connectedComponents(g); assertEquals(2, comps.size); assertTrue(comps.any { it == setOf("f") }) }
    @Test fun degree() { assertEquals(2, GraphOps.degree(g, "a")); assertEquals(0, GraphOps.degree(g, "f")) }
    @Test fun validateFindsProblems() {
        val bad = docOf(note("a"), note("a"), note("b"), c = listOf(conn("1", "a", "zzz"), conn("1", "a", "b"), conn("2", "b", "b"), conn("3", "a", "b"), conn("p1", "a", "b", RelationType.PARENT_OF), conn("p2", "b", "a", RelationType.PARENT_OF)))
        val msgs = GraphOps.validate(bad).map { it.message }; assertTrue(msgs.any { "Duplicate note id" in it }); assertTrue(msgs.any { "missing target" in it }); assertTrue(msgs.any { "itself" in it }); assertTrue(msgs.any { "loop" in it }); assertTrue(msgs.any { "Duplicate connection id" in it })
        assertTrue(GraphOps.validate(g).isEmpty())
    }
}

class MindMapTests {
    private fun tree(): WorkspaceDoc {
        var d = MindMap.create("M", "Root", NOW); val root = d.workspace.rootNoteId!!
        val (d1, a) = MindMap.addChild(d, root, NOW + 1, "A")!!; val (d2, b) = MindMap.addChild(d1, root, NOW + 2, "B")!!
        val (d3, a1) = MindMap.addChild(d2, a, NOW + 3, "A1")!!; val (d4, a2) = MindMap.addChild(d3, a, NOW + 4, "A2")!!; val (d5, _) = MindMap.addChild(d4, b, NOW + 5, "B1")!!
        return d5
    }
    private fun idOf(d: WorkspaceDoc, t: String) = d.notes.first { it.title == t }.id
    @Test fun buildsHierarchy() { val d = tree(); val root = d.workspace.rootNoteId!!; assertEquals(2, MindMap.children(d, root).size); assertEquals(2, MindMap.depth(d, idOf(d, "A1"))); assertEquals(root, MindMap.parentOf(d, idOf(d, "A"))); assertEquals(1, MindMap.roots(d).size) }
    @Test fun descendants() { val d = tree(); assertEquals(setOf(idOf(d, "A1"), idOf(d, "A2")), MindMap.descendants(d, idOf(d, "A"))); assertEquals(5, MindMap.descendantsOrSelf(d, d.workspace.rootNoteId!!).size - 1 + 0) }
    @Test fun layoutHasNoOverlapsAndLevelsGoRight() {
        val d = MindMap.autoLayout(tree(), NOW); val ns = d.notes
        for (i in ns.indices) for (j in i + 1 until ns.size) { val a = ns[i]; val b = ns[j]; assertFalse(a.x < b.right && b.x < a.right && a.y < b.bottom && b.y < a.bottom, "${a.title} overlaps ${b.title}") }
        val root = d.note(d.workspace.rootNoteId)!!; MindMap.children(d, root.id).forEach { assertTrue(it.x >= root.right) }
    }
    @Test fun parentIsVerticallyCentredOnItsChildren() {
        val d = MindMap.autoLayout(tree(), NOW); val a = d.note(idOf(d, "A"))!!; val kids = MindMap.children(d, a.id); val mid = (kids.first().y + kids.last().bottom) / 2
        assertEquals(mid, a.cy, 1f)
    }
    @Test fun collapseHidesDescendantsAndLayoutIgnoresThem() {
        var d = tree(); val a = idOf(d, "A"); d = MindMap.toggleCollapse(d, a, NOW); assertEquals(setOf(idOf(d, "A1"), idOf(d, "A2")), MindMap.hiddenIds(d))
        val lay = MindMap.layout(d, d.workspace.rootNoteId!!); assertFalse(idOf(d, "A1") in lay); assertTrue(a in lay)
        assertTrue(MindMap.hiddenIds(MindMap.toggleCollapse(d, a, NOW)).isEmpty())
    }
    @Test fun leafCannotCollapse() { val d = tree(); assertFalse(MindMap.toggleCollapse(d, idOf(d, "B1"), NOW).note(idOf(d, "B1"))!!.collapsed) }
    @Test fun reparentMovesSubtree() { val d = tree(); val r = MindMap.reparent(d, idOf(d, "A1"), idOf(d, "B"))!!; assertEquals(idOf(d, "B"), MindMap.parentOf(r, idOf(d, "A1"))); assertEquals(1, MindMap.children(r, idOf(d, "A")).size); assertEquals(d.connections.size, r.connections.size) }
    @Test fun reparentRejectsLoops() { val d = tree(); assertNull(MindMap.reparent(d, idOf(d, "A"), idOf(d, "A1"))); assertNull(MindMap.reparent(d, idOf(d, "A"), idOf(d, "A"))) }
    @Test fun siblingAndDeleteBranch() {
        val d = tree(); val (d2, s) = MindMap.addSibling(d, idOf(d, "A1"), NOW + 10)!!; assertEquals(idOf(d, "A"), MindMap.parentOf(d2, s)); assertNull(MindMap.addSibling(d, d.workspace.rootNoteId!!, NOW))
        val del = MindMap.deleteBranch(d, idOf(d, "A")); assertEquals(3, del.notes.size); assertTrue(GraphOpsValid(del))
    }
    private fun GraphOpsValid(d: WorkspaceDoc) = GraphOps.validate(d).isEmpty()
    @Test fun recolorGivesEachBranchItsOwnColourAndInheritance() {
        val d = MindMap.recolorBranches(tree(), NOW); val a = d.note(idOf(d, "A"))!!; val b = d.note(idOf(d, "B"))!!
        assertNotEquals(a.color, b.color); assertEquals(a.color, d.note(idOf(d, "A1"))!!.color); assertEquals(b.color, d.note(idOf(d, "B1"))!!.color)
    }
    @Test fun convertingToCanvasKeepsEverything() { val d = tree(); val c = MindMap.toCanvas(d, NOW + 1); assertEquals(WorkspaceKind.CANVAS, c.workspace.kind); assertEquals(d.notes, c.notes); assertEquals(d.connections, c.connections); assertEquals(1, MindMap.roots(c).size) }
    @Test fun collapsedParentRejectsNewChildren() { var d = tree(); d = MindMap.toggleCollapse(d, idOf(d, "A"), NOW); assertNull(MindMap.addChild(d, idOf(d, "A"), NOW)) }
}

class UndoTests {
    @Test fun undoRedo() { val u = UndoStack<Int>(); u.record("a", 0, 1); u.record("b", 1, 2); assertEquals("b" to 1, u.undo()); assertEquals("a" to 0, u.undo()); assertNull(u.undo()); assertEquals("a" to 1, u.redo()); assertTrue(u.canRedo) }
    @Test fun newEditClearsRedo() { val u = UndoStack<Int>(); u.record("a", 0, 1); u.undo(); u.record("b", 0, 5); assertFalse(u.canRedo) }
    @Test fun coalescingMergesGestureSteps() { val u = UndoStack<Int>(); for (i in 1..30) u.record("drag", i - 1, i, "drag"); assertEquals("drag" to 0, u.undo()); assertFalse(u.canUndo) }
    @Test fun sealSeparatesGestures() { val u = UndoStack<Int>(); u.record("m", 0, 1, "k"); u.seal(); u.record("m", 1, 2, "k"); assertEquals("m" to 1, u.undo()); assertEquals("m" to 0, u.undo()) }
    @Test fun noOpAndLimit() { val u = UndoStack<Int>(3); u.record("x", 1, 1); assertFalse(u.canUndo); for (i in 0 until 10) u.record("s", i, i + 1); var n = 0; while (u.undo() != null) n++; assertEquals(3, n) }
    @Test fun undoesRealEdits() {
        val u = UndoStack<WorkspaceDoc>(); val d0 = docOf(note("a")); val d1 = DocOps.deleteNotes(d0, setOf("a"), NOW); u.record("Delete", d0, d1)
        assertEquals(d0, u.undo()!!.second); assertEquals(d1, u.redo()!!.second)
    }
}
