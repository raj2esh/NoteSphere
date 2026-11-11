package app.notesphere.ui.panels

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.notesphere.BuildConfig
import app.notesphere.core.model.*
import app.notesphere.data.DoubleTapAction
import app.notesphere.data.ThemeMode
import app.notesphere.ui.*
import app.notesphere.ui.theme.LocalNs
import kotlinx.coroutines.launch

// ------------------------------------------------------------------ settings
@Composable
fun SettingsSheet(vm: AppViewModel) {
    val c = LocalNs.current; val s by vm.settings.collectAsState(); val ws = vm.doc?.workspace
    Sheet({ vm.overlay = Overlay.None }) {
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Settings", style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.weight(1f)); NsButton("Done", { vm.overlay = Overlay.None }, icon = Ic.Check) }
        Spacer(Modifier.height(10.dp)); SectionTitle("Theme")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for ((m, l) in listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Light · Paper", ThemeMode.DARK to "Dark · Galaxy")) NsChip(l, s.theme == m, { vm.updateSettings { it.copy(theme = m) } }) }
        if (ws != null) {
            Spacer(Modifier.height(14.dp)); SectionTitle("This workspace · canvas")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (b in BackgroundType.values()) NsChip(b.label, ws.background == b, { vm.setBackground(b) }) }
            Spacer(Modifier.height(8.dp))
            Text("Grid size ${ws.settings.gridSize.toInt()} dp", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            Slider(ws.settings.gridSize, { vm.setGrid((it / 8f).toInt() * 8f) }, valueRange = 16f..96f, modifier = Modifier.semantics { contentDescription = "Grid size" })
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) { Column(Modifier.weight(1f)) { Text("Snap to grid", color = c.text); Text("Notes snap to the grid when created, moved or resized.", style = MaterialTheme.typography.bodySmall, color = c.textMuted) }; Switch(ws.settings.snapToGrid, { vm.setSnap(it) }) }
        }
        Spacer(Modifier.height(14.dp)); SectionTitle("Defaults for new workspaces")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (b in BackgroundType.values()) NsChip(b.label, s.defaultBackground == b, { vm.updateSettings { it.copy(defaultBackground = b) } }) }
        Spacer(Modifier.height(14.dp)); SectionTitle("Gestures & feedback")
        Text("Double-tap on empty canvas", color = c.text, style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) { NsChip("Create a note", s.doubleTap == DoubleTapAction.CREATE_NOTE, { vm.updateSettings { it.copy(doubleTap = DoubleTapAction.CREATE_NOTE) } }); NsChip("Zoom in", s.doubleTap == DoubleTapAction.ZOOM, { vm.updateSettings { it.copy(doubleTap = DoubleTapAction.ZOOM) } }) }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) { Text("Haptic feedback", Modifier.weight(1f), color = c.text); Switch(s.haptics, { vm.updateSettings { st -> st.copy(haptics = it) } }) }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) { Text("Show minimap", Modifier.weight(1f), color = c.text); Switch(s.showMinimap, { vm.updateSettings { st -> st.copy(showMinimap = it) } }) }
        Spacer(Modifier.height(14.dp)); SectionTitle("Help")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { NsButton("Gesture guide", { vm.overlay = Overlay.Help }, primary = false, icon = Ic.Help); NsButton("Recently deleted", { vm.overlay = Overlay.Trash }, primary = false, icon = Ic.Trash) }
        if (BuildConfig.DEBUG) {
            Spacer(Modifier.height(14.dp)); SectionTitle("Developer · performance test data (debug builds only)")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (n in listOf(100, 500, 1000, 2000)) NsChip("$n notes", false, { vm.overlay = Overlay.None; vm.generateStress(n) }) }
        }
        Spacer(Modifier.height(16.dp))
        Text("NoteSphere works entirely offline. It has no account, no ads and no internet permission; your workspaces are JSON files in the app's private storage.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
    }
}

// ------------------------------------------------------------------ export
@Composable
fun ExportSheet(vm: AppViewModel, actions: Actions) {
    val c = LocalNs.current; val mind = vm.doc?.workspace?.kind == WorkspaceKind.MINDMAP
    Sheet({ vm.overlay = Overlay.None }) {
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Export “${vm.doc?.workspace?.name ?: ""}”", style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.weight(1f)) }
        Spacer(Modifier.height(10.dp))
        for (k in ExportKind.values()) {
            val label = if (k == ExportKind.PNG && mind) "Mind-map image (PNG)" else k.label
            val sub = when (k) { ExportKind.JSON -> "Complete, re-importable backup: ids, positions, types, tags, connections."; ExportKind.MARKDOWN -> if (mind) "Indented outline of the mind map." else "Readable notes plus a list of relations."; ExportKind.PNG -> "The whole canvas, fitted to its content, in the current theme." }
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(c.surfaceHigh.copy(alpha = 0.5f)).border(1.dp, c.outline.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).padding(14.dp)) {
                Text(label, style = MaterialTheme.typography.titleMedium, color = c.text); Text(sub, style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(vertical = 4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { NsButton("Save to…", { actions.saveExport(k) }, icon = Ic.Export); NsButton("Share", { actions.shareExport(k) }, primary = false) }
            }
        }
    }
}

// ------------------------------------------------------------------ graph explorer (non-modal bottom panel)
@Composable
fun GraphPanel(vm: AppViewModel, modifier: Modifier = Modifier) {
    val c = LocalNs.current; val ex = vm.explore ?: return; val d = vm.doc ?: return
    val focus = d.note(ex.focusId); val hood = vm.exploreHood ?: emptyMap(); val path = vm.explorePath
    var searching by remember { mutableStateOf(false) }; var q by remember { mutableStateOf("") }
    Glass(modifier.padding(horizontal = 10.dp).navigationBarsPadding().padding(bottom = 10.dp), RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(14.dp).heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NsIcon(Ic.Graph, c.accent, 22.dp); Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) { Text("Exploring", style = MaterialTheme.typography.labelSmall, color = c.textMuted); Text(focus?.title?.ifBlank { focus.type.label } ?: "?", style = MaterialTheme.typography.titleMedium, color = c.text, maxLines = 1) }
                NsIconButton(Ic.Search, "Choose focus note by name", { searching = !searching }); NsIconButton(Ic.Close, "Leave graph explorer", { vm.stopExplore() })
            }
            if (searching) {
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), label = { Text("Find a note") }, singleLine = true, colors = nsFieldColors())
                val matches = if (q.isBlank()) emptyList() else d.notes.filter { it.title.contains(q, true) || it.content.contains(q, true) }.take(6)
                for (m in matches) Text(m.title.ifBlank { m.type.label }, Modifier.fillMaxWidth().clickable { vm.setExplore { it.copy(focusId = m.id, pathTo = null) }; vm.jumpToNote(m.id, false); searching = false; q = "" }.padding(vertical = 10.dp), color = c.text)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { NsChip("Direct neighbours", ex.hops == 1, { vm.setExplore { it.copy(hops = 1) } }); NsChip("Two hops", ex.hops == 2, { vm.setExplore { it.copy(hops = 2) } }); NsChip(if (ex.picking) "Tap a target note…" else "Find path", ex.picking || ex.pathTo != null, { vm.setExplore { it.copy(picking = !it.picking, pathTo = if (it.picking) null else it.pathTo) } }) }
            Spacer(Modifier.height(8.dp)); SectionTitle("Filter by relationship")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (t in RelationType.values()) NsChip(t.label, t in ex.types, { vm.setExplore { it.copy(types = if (t in it.types) it.types - t else it.types + t) } }) }
            Spacer(Modifier.height(8.dp))
            val n1 = hood.count { it.value == 1 }; val n2 = hood.count { it.value == 2 }
            Text("$n1 direct neighbour${if (n1 == 1) "" else "s"}" + if (ex.hops == 2) " · $n2 at two hops" else "", style = MaterialTheme.typography.bodyMedium, color = c.text)
            if (ex.pathTo != null) Text(if (path == null) "No path to “${d.note(ex.pathTo)?.title ?: "?"}” with these filters." else "Path: " + path.joinToString(" → ") { d.note(it)?.title?.ifBlank { null } ?: "…" } + "  (${path.size - 1} step${if (path.size == 2) "" else "s"})", style = MaterialTheme.typography.bodySmall, color = if (path == null) c.danger else c.accent, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((id, hop) in hood.entries.filter { it.value > 0 }.sortedBy { it.value }.take(30)) NsChip((if (hop == 2) "· " else "") + (d.note(id)?.title?.ifBlank { null } ?: "…"), id == ex.pathTo, { vm.setExplore { it.copy(focusId = id, pathTo = null) }; vm.jumpToNote(id, false) })
            }
        }
    }
}

// ------------------------------------------------------------------ onboarding / help
private data class HelpPage(val title: String, val body: String, val ic: Ic, val tips: List<String>)
private val pages = listOf(
    HelpPage("Move through space", "Your workspace is infinite. Move around it like a map.", Ic.Fit, listOf("Drag empty canvas with one finger to pan", "Pinch with two fingers to zoom", "Use the − % + and fit buttons any time", "The minimap shows where you are in a large workspace")),
    HelpPage("Capture ideas", "Notes are free-floating cards you can place anywhere.", Ic.Plus, listOf("Double-tap empty canvas to drop a note", "The round ＋ button chooses a note type", "Tap a note to select it; tap it again to edit", "Drag a selected note to move it; drag its corner to resize")),
    HelpPage("Connect ideas", "Relationships turn notes into a knowledge graph.", Ic.Link, listOf("Select a note, then drag from its ＋ handle to another note", "Drop on empty space to create a new connected note", "Tap a line to set its type, label and style", "Open the Graph explorer to see neighbours and paths")),
    HelpPage("Long-press for actions", "A radial menu puts every action under your thumb.", Ic.Palette, listOf("Long-press a note: add, connect, colour, duplicate, delete, task, image", "The same actions are always visible in the bar above the controls", "Use ⋮ for selection mode, mind maps, templates and export")),
    HelpPage("Your work is safe", "Everything stays on your device.", Ic.Check, listOf("Changes save automatically and survive the app being closed", "Undo and redo cover every edit", "Export a JSON backup any time; deleted workspaces wait 30 days in the trash")),
)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HelpOverlay(onFinish: () -> Unit, firstRun: Boolean) {
    val c = LocalNs.current; val pager = rememberPagerState { pages.size }; val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().consumeTouches().background(c.bg).statusBarsPadding().navigationBarsPadding().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Text(if (firstRun) "Welcome to NoteSphere" else "Gesture guide", style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.weight(1f)); TextButton(onFinish) { Text(if (firstRun) "Skip" else "Close") } }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { i ->
            val p = pages[i]
            Column(Modifier.fillMaxSize().padding(vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(96.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) { NsIcon(p.ic, c.accent, 44.dp) }
                Spacer(Modifier.height(20.dp)); Text(p.title, style = MaterialTheme.typography.headlineMedium, color = c.text, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.height(6.dp)); Text(p.body, style = MaterialTheme.typography.bodyLarge, color = c.textMuted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.height(22.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.surface).border(1.dp, c.outline.copy(alpha = 0.6f), RoundedCornerShape(18.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (t in p.tips) Row(verticalAlignment = Alignment.Top) { Box(Modifier.padding(top = 7.dp).size(7.dp).clip(CircleShape).background(c.accent)); Spacer(Modifier.width(12.dp)); Text(t, color = c.text, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { repeat(pages.size) { i -> Box(Modifier.padding(4.dp).size(if (i == pager.currentPage) 22.dp else 8.dp, 8.dp).clip(CircleShape).background(if (i == pager.currentPage) c.accent else c.outline)) } }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            if (pager.currentPage > 0) NsButton("Back", { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }, primary = false, modifier = Modifier.weight(1f))
            NsButton(if (pager.currentPage == pages.lastIndex) (if (firstRun) "Start creating" else "Done") else "Next", { if (pager.currentPage == pages.lastIndex) onFinish() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, modifier = Modifier.weight(1f))
        }
    }
}
