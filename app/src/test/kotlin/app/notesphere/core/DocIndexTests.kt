package app.notesphere.core

import app.notesphere.core.canvas.Rect
import app.notesphere.core.doc.DocOps
import app.notesphere.core.graph.MindMap
import app.notesphere.core.model.*
import app.notesphere.ui.canvas.DocIndex
import kotlin.test.*

class DocIndexTests {
    @Test fun visibleReturnsOnlyNotesInViewInZOrder() {
        val d = docOf(note("a", 0f, 0f), note("b", 5000f, 5000f), note("c", 50f, 50f))
        val v = DocIndex.build(d).visible(Rect(-100f, -100f, 400f, 400f)); assertEquals(listOf("a", "c"), v.map { it.id })
    }
    @Test fun hitNoteTopmostAndSlop() {
        val d = docOf(note("a", 0f, 0f, 200f, 200f), note("b", 100f, 100f, 200f, 200f)); val i = DocIndex.build(d)
        assertEquals("b", i.hitNote(150f, 150f)?.id); assertEquals("a", i.hitNote(10f, 10f)?.id); assertNull(i.hitNote(900f, 900f)); assertEquals("a", i.hitNote(-5f, 10f, 8f)?.id)
    }
    @Test fun collapsedDescendantsAreInvisibleAndUnhittable() {
        var d = MindMap.create("M", "Root", NOW); val root = d.workspace.rootNoteId!!
        val (d1, kid) = MindMap.addChild(d, root, NOW + 1, "Kid")!!; d = MindMap.toggleCollapse(d1, root, NOW + 2)
        val i = DocIndex.build(d); val k = d.note(kid)!!
        assertTrue(kid in i.hidden); assertNull(i.hitNote(k.cx, k.cy)); assertFalse(i.visible(Rect(-1000f, -1000f, 2000f, 2000f)).any { it.id == kid })
        assertNull(i.contentBounds?.let { b -> if (b.right > k.x) b else null })        // bounds ignore hidden notes
    }
    @Test fun staleSharedIndexStillShowsMovedAndDraggedNotes() {
        val d = docOf(note("a", 0f, 0f), note("b", 3000f, 0f)); val i0 = DocIndex.build(d)
        val moved = DocOps.moveNotes(d, setOf("b"), -2900f, 0f, NOW)                          // b dragged into view; index is stale
        val i1 = DocIndex.withSharedIndex(moved, i0)
        val ids = i1.visible(Rect(0f, 0f, 500f, 300f), extra = setOf("b")).map { it.id }; assertTrue("b" in ids && "a" in ids); assertEquals(1, ids.count { it == "b" })
        // and the note's CURRENT position is used, not the stale one
        assertEquals(100f, i1.visible(Rect(0f, 0f, 500f, 300f), setOf("b")).first { it.id == "b" }.x)
    }
    @Test fun childCountsAndBounds() { var d = MindMap.create("M", "R", NOW); val r = d.workspace.rootNoteId!!; d = MindMap.addChild(d, r, NOW)!!.first; d = MindMap.addChild(d, r, NOW)!!.first; assertEquals(2, DocIndex.build(d).childCount[r]); assertNotNull(DocIndex.build(d).contentBounds) }
    @Test fun emptyDocument() { val i = DocIndex.build(docOf()); assertNull(i.contentBounds); assertTrue(i.visible(Rect(0f, 0f, 10f, 10f)).isEmpty()) }
}
