package app.notesphere

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.notesphere.core.templates.Templates
import app.notesphere.data.ThemeMode
import app.notesphere.ui.Overlay
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Saves screenshots (files/shots/tour_*.png) of the main screens in both themes for visual inspection. */
@RunWith(AndroidJUnit4::class)
class VisualTour {
    @get:Rule val rule = createEmptyComposeRule()
    private val h by lazy { Harness(rule) }
    private val dir by lazy { File(h.inst.targetContext.filesDir, "shots").also { it.mkdirs(); it.listFiles()?.forEach { f -> f.delete() } } }
    private fun shot(n: String) { rule.waitForIdle(); Thread.sleep(900); h.inst.uiAutomation.takeScreenshot()?.let { b -> File(dir, "tour_$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
    private fun theme(t: ThemeMode) = runBlocking { h.container.settings.update { it.copy(theme = t) } }

    @Test fun tour() {
        h.resetAll()
        val arch = Templates.byId("software-architecture")!!.build(NOW); h.container.store.save(arch)
        val mind = Templates.byId("brainstorm")!!.build(NOW + 1); h.container.store.save(mind)
        val plan = Templates.byId("project-planning")!!.build(NOW + 2); h.container.store.save(plan.copy(workspace = plan.workspace.copy(lastOpenedAt = NOW + 99)))
        runBlocking { h.container.settings.update { it.copy(lastWorkspaceId = plan.workspace.id) } }
        h.launch(); h.waitIdle(1500); shot("01_paper_planning")
        val vm = h.vm()
        val first = vm.doc!!.notes.first(); rule.runOnIdle { vm.select(setOf(first.id)) }; shot("02_selected_handles")
        rule.runOnIdle { vm.overlay = Overlay.NoteEditor(first.id) }; shot("03_editor")
        rule.runOnIdle { vm.overlay = Overlay.None; vm.sealTyping() }
        rule.onNode(h.canvasMatcher()).performTouchInput { longClick(h.px(first.cx, first.cy), 700) }; shot("04_radial")
        rule.runOnIdle { vm.radial = null; vm.select(setOf(first.id)); vm.startExplore(first.id) }; shot("05_explore")
        rule.runOnIdle { vm.stopExplore() }
        rule.runOnIdle { vm.overlay = Overlay.Switcher }; shot("06_switcher"); rule.runOnIdle { vm.overlay = Overlay.None }
        theme(ThemeMode.DARK); h.waitIdle(800); shot("07_galaxy_planning")
        rule.runOnIdle { vm.openWorkspaceAsync(arch.workspace.id) }; h.waitIdle(1500); shot("08_galaxy_architecture")
        rule.runOnIdle { vm.openWorkspaceAsync(mind.workspace.id) }; h.waitIdle(1500); shot("09_galaxy_mindmap")
        rule.runOnIdle { vm.overlay = Overlay.Templates }; h.waitIdle(2500); shot("10_templates"); rule.runOnIdle { vm.overlay = Overlay.None }
        rule.runOnIdle { vm.openSearch() }; h.waitIdle(800); rule.onNode(hasSetTextAction()).performTextInput("idea"); h.waitIdle(1200); shot("11_search"); rule.runOnIdle { vm.overlay = Overlay.None }
        rule.runOnIdle { vm.overlay = Overlay.Settings }; shot("12_settings")
    }
}
