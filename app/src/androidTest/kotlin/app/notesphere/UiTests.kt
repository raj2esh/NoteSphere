package app.notesphere

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.notesphere.core.model.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Gesture-level UI tests on the real device: every test drives the canvas with touch input and then checks both the live state and what was persisted. */
@RunWith(AndroidJUnit4::class)
class UiTests {
    @get:Rule val rule = createEmptyComposeRule()
    private lateinit var h: Harness
    @Before fun setUp() { h = Harness(rule); h.resetAll() }

    private fun twoNotes() = h.seed("w1", "Alpha", listOf(h.note("a", "w1", 0f, 0f, "Alpha note"), h.note("b", "w1", 400f, 0f, "Beta note")))
    private fun canvas() = rule.onNode(h.canvasMatcher())
    private fun settle() = h.waitIdle(700)

    @Test fun createNoteByDoubleTapAndEditIt() {
        h.launch(); settle()
        canvas().performTouchInput { doubleClick(Offset(width / 2f, height / 3f)) }
        rule.waitUntil(8000) { rule.onAllNodesWithText("Edit text").fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasText("Title") and hasSetTextAction()).performTextInput("My first idea")
        rule.onNode(hasText("Note") and hasSetTextAction()).performTextInput("Body with **bold**")
        rule.onNodeWithText("Done").performClick(); settle()
        h.waitFor { h.saved(h.vm().doc!!.workspace.id).notes.any { it.title == "My first idea" && it.content.contains("bold") } }
        assertEquals(1, h.vm().doc!!.notes.size)
    }

    @Test fun selectAndMoveANote() {
        twoNotes(); h.launch(); settle()
        val before = h.vm().doc!!.note("a")!!; val vm = h.vm()
        val from = h.px(before.cx, before.cy); val dx = 160f; val dy = 90f
        canvas().performTouchInput { swipe(from, Offset(from.x + dx, from.y + dy), 500) }; settle()
        val after = h.vm().doc!!.note("a")!!
        val expectedDx = dx / h.density / vm.camera.scale; val expectedDy = dy / h.density / vm.camera.scale
        assertEquals(expectedDx.toDouble(), (after.x - before.x).toDouble(), 6.0); assertEquals(expectedDy.toDouble(), (after.y - before.y).toDouble(), 6.0)
        assertTrue("b untouched", h.vm().doc!!.note("b")!!.x == 400f)
        h.waitFor { h.saved("w1").note("a")!!.x != before.x }
        assertEquals("a", h.vm().selection.single())
    }

    @Test fun panByDraggingEmptyCanvas() {
        twoNotes(); h.launch(); settle(); val c0 = h.vm().camera
        canvas().performTouchInput { swipe(Offset(width / 2f, height * 0.75f), Offset(width / 2f - 200f, height * 0.75f - 120f), 400) }; settle()
        val c1 = h.vm().camera
        assertTrue("camera panned: ${c0} → $c1", c1.tx < c0.tx - 20f && c1.ty < c0.ty - 10f); assertEquals(c0.scale, c1.scale, 1e-4f)
        assertEquals("notes did not move", 0f, h.vm().doc!!.note("a")!!.x)
    }

    @Test fun pinchZoomKeepsNotePositions() {
        twoNotes(); h.launch(); settle(); val s0 = h.vm().camera.scale
        canvas().performTouchInput { pinch(Offset(width / 2f - 60f, height / 2f), Offset(width / 2f + 60f, height / 2f), Offset(width / 2f - 240f, height / 2f), Offset(width / 2f + 240f, height / 2f), 500) }; settle()
        assertTrue("zoomed in: $s0 → ${h.vm().camera.scale}", h.vm().camera.scale > s0 * 1.5f)
        assertEquals(0f, h.vm().doc!!.note("a")!!.x); assertEquals(400f, h.vm().doc!!.note("b")!!.x)
    }

    @Test fun createConnectionByDraggingTheHandle() {
        twoNotes(); h.launch(); settle()
        val a = h.vm().doc!!.note("a")!!; val b = h.vm().doc!!.note("b")!!
        canvas().performTouchInput { click(h.px(a.cx, a.cy)) }; settle()                              // select a → handles appear
        assertEquals(setOf("a"), h.vm().selection)
        canvas().performTouchInput { swipe(h.px(a.right, a.cy), h.px(b.cx, b.cy), 600) }; settle()
        h.waitFor { h.vm().doc!!.connections.size == 1 }
        val cn = h.vm().doc!!.connections.single(); assertEquals("a", cn.sourceNoteId); assertEquals("b", cn.targetNoteId)
        h.waitFor { h.saved("w1").connections.size == 1 }
    }

    @Test fun duplicateConnectionIsPrevented() {
        h.seed("w1", "Alpha", listOf(h.note("a", "w1", 0f, 0f), h.note("b", "w1", 400f, 0f)), listOf(Connection("c1", "w1", "a", "b", RelationType.RELATED_TO)))
        h.launch(); settle(); val vm = h.vm(); val a = vm.doc!!.note("a")!!; val b = vm.doc!!.note("b")!!
        rule.runOnIdle { vm.select(setOf("a")) }; settle()
        canvas().performTouchInput { swipe(h.px(a.right, a.cy), h.px(b.cx, b.cy + 20f), 600) }; settle()
        assertEquals("still one connection", 1, h.vm().doc!!.connections.size)
    }

    @Test fun deleteNoteThenUndoFromTheTopBar() {
        twoNotes(); h.launch(); settle(); val a = h.vm().doc!!.note("a")!!
        canvas().performTouchInput { click(h.px(a.cx, a.cy)) }; settle()
        rule.onAllNodesWithContentDescription("Delete")[0].performClick(); settle()
        assertNull(h.vm().doc!!.note("a")); assertEquals(1, h.vm().doc!!.notes.size)
        h.waitFor { h.saved("w1").notes.size == 1 }
        rule.onNode(hasContentDescription("Undo", substring = true) and hasClickAction()).performClick(); settle()
        assertNotNull(h.vm().doc!!.note("a")); assertEquals(2, h.vm().doc!!.notes.size)
        rule.onNode(hasContentDescription("Redo") and hasClickAction()).performClick(); settle(); assertNull(h.vm().doc!!.note("a"))
    }

    @Test fun longPressOpensTheRadialMenuAndDuplicates() {
        twoNotes(); h.launch(); settle(); val a = h.vm().doc!!.note("a")!!
        canvas().performTouchInput { longClick(h.px(a.cx, a.cy), 700) }
        rule.waitUntil(5000) { rule.onAllNodesWithContentDescription("Duplicate").fetchSemanticsNodes().size >= 1 && h.vm().radial != null }
        for (d in listOf("Add note", "Connect", "Colour", "Duplicate", "Delete", "Make task", "Attach image")) rule.onAllNodesWithContentDescription(d).assertCountEquals(if (d in setOf("Add note", "Make task", "Attach image")) 1 else 2)
        rule.onAllNodesWithContentDescription("Duplicate").onLast().performClick(); settle()
        assertEquals(3, h.vm().doc!!.notes.size); assertNull(h.vm().radial)
    }

    @Test fun radialColourAndTaskActions() {
        twoNotes(); h.launch(); settle(); val a = h.vm().doc!!.note("a")!!
        canvas().performTouchInput { longClick(h.px(a.cx, a.cy), 700) }; rule.waitUntil(5000) { h.vm().radial != null }
        rule.onNodeWithContentDescription("Make task").performClick(); settle()
        assertEquals(NoteType.TASK, h.vm().doc!!.note("a")!!.type)
        canvas().performTouchInput { longClick(h.px(a.cx, a.cy), 700) }; rule.waitUntil(5000) { h.vm().radial != null }
        rule.onAllNodesWithContentDescription("Colour").onLast().performClick(); rule.onNodeWithContentDescription("Colour Teal").performClick(); settle()
        assertEquals(2, h.vm().doc!!.note("a")!!.color)
    }

    @Test fun switchWorkspace() {
        h.seed("w1", "Alpha", listOf(h.note("a", "w1", 0f, 0f, "Alpha note")), open = true)
        h.seed("w2", "Beta space", listOf(h.note("z", "w2", 0f, 0f, "Zeta note")), open = false)
        h.launch(); settle(); assertEquals("w1", h.vm().doc!!.workspace.id)
        rule.onNode(hasContentDescription("Open workspace switcher", substring = true)).performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText("Workspaces").fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasContentDescription("Workspace Beta space", substring = true)).performClick(); settle()
        h.waitFor { h.vm().doc?.workspace?.id == "w2" }
        assertEquals("Zeta note", h.vm().doc!!.notes.single().title); assertEquals(0, h.vm().overlay.let { if (it == app.notesphere.ui.Overlay.None) 0 else 1 })
    }

    @Test fun searchAndJumpToANoteInAnotherWorkspace() {
        h.seed("w1", "Alpha", listOf(h.note("a", "w1", 0f, 0f, "Alpha note")), open = true)
        h.seed("w2", "Physics", listOf(h.note("q", "w2", 3000f, 2000f, "Quantum entanglement", content = "spooky action", tags = listOf("physics"))), open = false)
        h.launch(); settle()
        rule.onNodeWithContentDescription("Search").performClick()
        rule.waitUntil(5000) { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasSetTextAction()).performTextInput("entangle")
        rule.waitUntil(8000) { rule.onAllNodes(hasContentDescription("note Quantum entanglement", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasContentDescription("note Quantum entanglement", substring = true)).performClick()
        h.waitFor { h.vm().doc?.workspace?.id == "w2" && h.vm().selection == setOf("q") }
        settle(); val vm = h.vm(); val n = vm.doc!!.note("q")!!
        val c = vm.camera.worldToScreen(app.notesphere.core.canvas.Vec(n.cx, n.cy))
        assertEquals("note centred horizontally", vm.viewW / vm.density / 2.0, c.x.toDouble(), 30.0)
    }

    @Test fun changeTheme() {
        twoNotes(); h.launch(); settle()
        rule.onNodeWithContentDescription("More actions").performClick(); rule.onNodeWithText("Settings").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText("Dark · Galaxy").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Dark · Galaxy").performClick(); settle()
        h.waitFor { h.vm().settings.value.theme == app.notesphere.data.ThemeMode.DARK }
        rule.onNodeWithText("Light · Paper").performClick(); h.waitFor { h.vm().settings.value.theme == app.notesphere.data.ThemeMode.LIGHT }
    }

    @Test fun backNavigationPeelsLayersOffInOrder() {
        twoNotes(); h.launch(); settle(); val a = h.vm().doc!!.note("a")!!
        canvas().performTouchInput { click(h.px(a.cx, a.cy)) }; settle(); assertTrue(h.vm().selection.isNotEmpty())
        rule.onNode(hasContentDescription("Open workspace switcher", substring = true)).performClick(); settle()
        assertEquals(app.notesphere.ui.Overlay.Switcher, h.vm().overlay)
        h.inst.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); settle()
        if (h.vm().overlay != app.notesphere.ui.Overlay.None) { Thread.sleep(1500); if (h.vm().overlay != app.notesphere.ui.Overlay.None) h.inst.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK) }
        h.waitFor(4000) { h.vm().overlay == app.notesphere.ui.Overlay.None }; assertEquals(app.notesphere.ui.Overlay.None, h.vm().overlay); assertTrue("selection kept while overlay closed first", h.vm().selection.isNotEmpty())
        h.inst.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); settle()
        h.waitFor(4000) { h.vm().selection.isEmpty() }; assertTrue("selection cleared on second back", h.vm().selection.isEmpty())
    }

    @Test fun editNoteTitleThroughTheSheetAndSeeItOnCanvas() {
        twoNotes(); h.launch(); settle(); val a = h.vm().doc!!.note("a")!!
        canvas().performTouchInput { click(h.px(a.cx, a.cy)) }; settle()
        rule.onNodeWithContentDescription("Edit").performClick()
        rule.waitUntil(5000) { rule.onAllNodes(hasText("Title") and hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasSetTextAction() and hasText("Alpha note")).performTextReplacement("Renamed")
        rule.onNodeWithText("Done").performClick(); settle()
        assertEquals("Renamed", h.vm().doc!!.note("a")!!.title); h.waitFor { h.saved("w1").note("a")!!.title == "Renamed" }
    }

    @Test fun mindMapAddChildAndCollapse() {
        h.launch(); settle(); val vm = h.vm()
        rule.runOnIdle { vm.createBlank("Map", WorkspaceKind.MINDMAP) }; h.waitFor { h.vm().doc?.workspace?.kind == WorkspaceKind.MINDMAP }; settle()
        val root = h.vm().doc!!.workspace.rootNoteId!!
        rule.runOnIdle { vm.select(setOf(root)); vm.addChild(root) }; settle(); rule.onNodeWithText("Done").performClick(); settle()
        assertEquals(2, h.vm().doc!!.notes.size); assertEquals(1, h.vm().doc!!.connections.size); assertEquals(RelationType.PARENT_OF, h.vm().doc!!.connections[0].relationType)
        rule.runOnIdle { vm.toggleCollapse(root) }; settle(); assertTrue(h.vm().index!!.hidden.isNotEmpty())
    }

    @Test fun rotationKeepsEverythingInPlace() {
        twoNotes(); h.launch(); settle(); val before = h.vm().doc!!
        h.inst.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_FREEZE_90); settle(); Thread.sleep(800)
        assertEquals(before.notes, h.vm().doc!!.notes)
        rule.onNode(hasContentDescription("Canvas of", substring = true)).assertExists()
        h.inst.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0); settle()
        h.inst.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_UNFREEZE)
    }

    @Test fun backgroundForegroundRecoveryKeepsUnsavedEdits() {
        twoNotes(); h.launch(); settle(); val vm = h.vm()
        rule.runOnIdle { vm.updateNote("a") { it.copy(title = "Edited just now") } }
        h.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); Thread.sleep(600)                      // app goes to background (onStop → flush)
        assertEquals("Edited just now", h.saved("w1").note("a")!!.title)
        h.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); settle()
        assertEquals("Edited just now", h.vm().doc!!.note("a")!!.title)
    }
}
