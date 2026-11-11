package app.notesphere

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.hasContentDescription
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import app.notesphere.core.model.*
import app.notesphere.ui.AppViewModel
import kotlinx.coroutines.runBlocking
import java.io.File

const val NOW = 1_700_000_000_000L

/** Shared helpers for on-device tests: clean state, seeding workspaces, reading the live ViewModel, world↔pixel maths. */
class Harness(val rule: ComposeTestRule) {
    val inst = InstrumentationRegistry.getInstrumentation()
    val napp get() = inst.targetContext.applicationContext as NoteSphereApp
    val container get() = napp.container
    lateinit var scenario: ActivityScenario<MainActivity>
    val density get() = inst.targetContext.resources.displayMetrics.density

    fun resetAll(onboardingDone: Boolean = true) {
        container.store.list().forEach { container.store.delete(it.id) }
        container.store.trashed().forEach { it.file.delete() }
        runBlocking { container.settings.update { it.copy(onboardingDone = onboardingDone, lastWorkspaceId = null, recentSearches = emptyList(), theme = app.notesphere.data.ThemeMode.LIGHT) } }
    }

    fun note(id: String, ws: String, x: Float, y: Float, title: String = id, type: NoteType = NoteType.TEXT, content: String = "", w: Float = 190f, h: Float = 110f, tags: List<String> = emptyList()) =
        Note(id, ws, type, title, content, x, y, w, h, 0, tags, createdAt = NOW, updatedAt = NOW)

    fun seed(id: String, name: String, notes: List<Note>, conns: List<Connection> = emptyList(), kind: WorkspaceKind = WorkspaceKind.CANVAS, open: Boolean = true): WorkspaceDoc {
        val d = WorkspaceDoc(workspace = Workspace(id, name, createdAt = NOW, updatedAt = NOW, lastOpenedAt = NOW + (if (open) 10 else 0), kind = kind), notes = notes, connections = conns)
        container.store.save(d)
        if (open) runBlocking { container.settings.update { it.copy(lastWorkspaceId = id) } }
        return d
    }

    fun launch(): ActivityScenario<MainActivity> { scenario = ActivityScenario.launch(MainActivity::class.java); return scenario }
    fun vm(): AppViewModel { var v: AppViewModel? = null; scenario.onActivity { v = ViewModelProvider(it)[AppViewModel::class.java] }; return v!! }

    fun waitIdle(ms: Long = 400) { rule.waitForIdle(); Thread.sleep(ms) }
    fun waitFor(timeoutMs: Long = 10_000, cond: () -> Boolean) { val end = System.currentTimeMillis() + timeoutMs; while (System.currentTimeMillis() < end) { if (cond()) return; Thread.sleep(50) }; throw AssertionError("condition not met in $timeoutMs ms") }

    /** Pixel position inside the canvas node for a world point (camera is in dp). */
    fun px(wx: Float, wy: Float): Offset { val c = vm().camera; return Offset((wx * c.scale + c.tx) * density, (wy * c.scale + c.ty) * density) }
    fun canvasMatcher() = hasContentDescription("Canvas of", substring = true)

    /** The saved copy on disk (what a restart would see). */
    fun saved(id: String): WorkspaceDoc = (container.store.load(id) as app.notesphere.core.persist.WorkspaceStore.Loaded.Ok).doc
}
