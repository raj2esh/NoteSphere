package app.notesphere.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.notesphere.core.canvas.Rect
import app.notesphere.core.canvas.Vec
import app.notesphere.core.model.*
import app.notesphere.ui.theme.LocalNs
import app.notesphere.ui.theme.NsColors
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// ======================================================================= top bar
@Composable
fun TopBar(vm: AppViewModel, onMenu: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalNs.current
    val ws = vm.doc?.workspace
    var menuOpen by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Glass(Modifier.weight(1f, fill = false), RoundedCornerShape(26.dp)) {
            Row(Modifier.clickable(role = Role.Button) { vm.overlay = Overlay.Switcher }.padding(start = 6.dp, end = 14.dp).heightIn(min = 48.dp).semantics { contentDescription = "Workspace ${ws?.name ?: ""}. Open workspace switcher" }, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) { NsIcon(if (ws?.kind == WorkspaceKind.MINDMAP) Ic.Tree else Ic.Layers, c.accent, 18.dp) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.widthIn(max = 190.dp)) {
                    Text(ws?.name ?: "…", style = MaterialTheme.typography.titleMedium, color = c.text, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    val status = when { vm.saveError != null -> "Not saved!"; vm.dirty -> "Saving…"; else -> "${vm.doc?.notes?.size ?: 0} notes · saved" }
                    Text(status, style = MaterialTheme.typography.labelSmall, color = if (vm.saveError != null) c.danger else c.textMuted, maxLines = 1)
                }
                Spacer(Modifier.width(6.dp)); NsIcon(Ic.Chevron, c.textMuted, 16.dp, Modifier.scale(1f))
            }
        }
        Spacer(Modifier.width(8.dp))
        Glass(shape = RoundedCornerShape(26.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NsIconButton(Ic.Search, "Search", { vm.openSearch() })
                NsIconButton(Ic.Undo, if (vm.canUndo) "Undo ${vm.undoLabel ?: ""}" else "Undo", { vm.performUndo() }, enabled = vm.canUndo)
                NsIconButton(Ic.Redo, "Redo", { vm.performRedo() }, enabled = vm.canRedo)
                Box { NsIconButton(Ic.Menu, "More actions", { menuOpen = true }); OverflowMenu(vm, menuOpen) { menuOpen = false } }
            }
        }
    }
}

@Composable
private fun OverflowMenu(vm: AppViewModel, open: Boolean, onClose: () -> Unit) {
    val c = LocalNs.current; val mind = vm.doc?.workspace?.kind == WorkspaceKind.MINDMAP
    fun item(text: String, ic: Ic, enabled: Boolean = true, f: () -> Unit) = @Composable { DropdownMenuItem(text = { Text(text, color = c.text) }, leadingIcon = { NsIcon(ic, c.textMuted, 20.dp) }, enabled = enabled, onClick = { onClose(); f() }) }
    DropdownMenu(open, onClose, containerColor = c.surface) {
        item(if (vm.multiSelect) "Exit selection mode" else "Select multiple notes", Ic.Select) { vm.toggleMultiSelect() }()
        item("Select all", Ic.Select) { vm.selectAll() }()
        item("Paste", Ic.Paste, vm.clipboard != null) { vm.paste() }()
        item("Fit all", Ic.Fit) { vm.fitAll() }()
        if (mind) { item("Auto-layout mind map", Ic.Tree) { vm.autoLayout() }(); item("Convert to free canvas", Ic.Layers) { vm.convertToCanvas() }() }
        else item("Make mind map from selected note", Ic.Tree, vm.selection.size == 1) { vm.createMindMapFromSelection() }()
        item("Graph explorer", Ic.Graph, vm.selection.size == 1 || vm.explore != null) { vm.selection.firstOrNull()?.let { vm.startExplore(it) } ?: vm.stopExplore() }()
        item("Templates", Ic.Template) { vm.overlay = Overlay.Templates }()
        item("Export…", Ic.Export) { vm.overlay = Overlay.Export }()
        item("Workspace details", Ic.Edit) { vm.overlay = Overlay.WorkspaceInfo }()
        item("Settings", Ic.Sliders) { vm.overlay = Overlay.Settings }()
        item("Help & gestures", Ic.Help) { vm.overlay = Overlay.Help }()
    }
}

// ======================================================================= bottom controls
@Composable
fun BottomControls(vm: AppViewModel, modifier: Modifier = Modifier) {
    val c = LocalNs.current
    Column(modifier.navigationBarsPadding().padding(bottom = 12.dp, start = 10.dp, end = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedVisibility(vm.addTypeOpen, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) {
            Glass(Modifier.padding(bottom = 10.dp), RoundedCornerShape(22.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (t in NoteType.values()) {
                        if (t == NoteType.IMAGE) continue
                        NsChip(t.label, false, { vm.addTypeOpen = false; vm.addNote(t) }, icon = iconFor(t))
                    }
                    NsChip("Image", false, { vm.addTypeOpen = false; vm.overlay = Overlay.None; vm.pendingImagePick = true }, icon = Ic.Image)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glass(shape = RoundedCornerShape(26.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NsIconButton(Ic.Minus, "Zoom out", { vm.zoomBy(0.8f) })
                    ZoomLabel(vm)
                    NsIconButton(Ic.Plus, "Zoom in", { vm.zoomBy(1.25f) })
                    NsIconButton(Ic.Fit, "Fit all notes", { vm.fitAll() })
                    if (vm.doc?.workspace?.kind == WorkspaceKind.MINDMAP) NsIconButton(Ic.Tree, "Auto-layout", { vm.autoLayout() })
                    if (vm.multiSelect) NsIconButton(Ic.Select, "Selection mode on. Tap to turn off", { vm.toggleMultiSelect() }, tint = c.accent)
                }
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(58.dp).clip(CircleShape).background(c.accent).clickable(role = Role.Button) { vm.addTypeOpen = !vm.addTypeOpen }.semantics { contentDescription = "Add note. Choose a note type" }, contentAlignment = Alignment.Center) {
                val rot by animateFloatAsState(if (vm.addTypeOpen) 45f else 0f, label = "fab")
                NsIcon(Ic.Plus, c.onAccent, 28.dp, Modifier.rotate(rot))
            }
        }
    }
}


fun iconFor(t: NoteType) = when (t) { NoteType.TEXT -> Ic.Text; NoteType.HEADING -> Ic.Heading; NoteType.CHECKLIST -> Ic.List; NoteType.TASK -> Ic.Task; NoteType.CODE -> Ic.Code; NoteType.QUOTE -> Ic.Quote; NoteType.IMAGE -> Ic.Image; NoteType.LINK -> Ic.LinkNote }

// ======================================================================= contextual action bar (visible twin of the radial menu)
@Composable
fun ContextBar(vm: AppViewModel, onAttachImage: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = LocalNs.current; val d = vm.doc ?: return
    val ids = vm.selection; val one = ids.singleOrNull()
    val mind = d.workspace.kind == WorkspaceKind.MINDMAP
    var colorOpen by remember { mutableStateOf(false) }
    AnimatedVisibility(ids.isNotEmpty() && vm.explore == null, enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }, modifier = modifier) {
        Column(Modifier.padding(horizontal = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedVisibility(colorOpen) { Glass(Modifier.padding(bottom = 8.dp), RoundedCornerShape(24.dp)) { Swatches(d.note(ids.first())?.color ?: 0, { vm.setColor(it); colorOpen = false }, Modifier.padding(10.dp)) } }
            Glass(shape = RoundedCornerShape(26.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.clickable(role = Role.Button) { vm.clearSelection() }.padding(horizontal = 10.dp, vertical = 14.dp).semantics { contentDescription = "Deselect. ${ids.size} selected" }) { Text(if (ids.size == 1) "✕ 1" else "✕ ${ids.size}", style = MaterialTheme.typography.labelSmall, color = c.textMuted) }
                    if (one != null) Act(Ic.Edit, "Edit") { vm.overlay = Overlay.NoteEditor(one) }
                    if (one != null) Act(Ic.Link, "Connect") { vm.connectFrom = one; vm.messages.tryEmit(Msg("Tap another note to connect.")) }
                    Act(Ic.Palette, "Colour") { colorOpen = !colorOpen }
                    Act(Ic.Copy, "Duplicate") { vm.duplicateSelected() }
                    Act(Ic.Trash, "Delete", danger = true) { vm.deleteSelected() }
                    if (mind && one != null) { Act(Ic.Plus, "Child") { vm.addChild(one) }; Act(Ic.Text, "Sibling") { vm.addSibling(one) } }
                    Act(Ic.Paste, "Copy") { vm.copySelection() }
                    Act(Ic.Task, "Task") { vm.convertToTask() }
                    if (one != null) Act(Ic.Image, "Image") { onAttachImage(one) }
                    if (ids.size > 1) Act(Ic.Group, "Group") { vm.groupSelected() } else if (one != null && d.note(one)?.groupId != null) Act(Ic.Group, "Ungroup") { vm.ungroupSelected() }
                    Act(Ic.Pin, if (ids.all { d.note(it)?.pinned == true }) "Unpin" else "Pin") { vm.togglePinned() }
                    if (one != null) Act(Ic.Graph, "Explore") { vm.startExplore(one) }
                }
            }
        }
    }
}

@Composable
private fun Act(ic: Ic, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val c = LocalNs.current
    Column(Modifier.widthIn(min = 52.dp).heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label }.padding(horizontal = 6.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        NsIcon(ic, if (danger) c.danger else c.text, 22.dp); Spacer(Modifier.height(2.dp)); Text(label, style = MaterialTheme.typography.labelSmall, color = if (danger) c.danger else c.textMuted, maxLines = 1)
    }
}

// ======================================================================= radial menu
private class RadialItem(val ic: Ic, val label: String, val danger: Boolean = false, val action: () -> Unit)

@Composable
fun RadialMenu(vm: AppViewModel, state: RadialState, onAttachImage: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = LocalNs.current; val density = LocalDensity.current
    var colorRing by remember(state) { mutableStateOf(false) }
    val appear = remember(state) { Animatable(0f) }
    LaunchedEffect(state) { appear.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 420f)) }
    val close = { vm.radial = null }
    val items = listOf(
        RadialItem(Ic.Plus, "Add note") { close(); vm.addConnectedNote(state.noteId) },
        RadialItem(Ic.Link, "Connect") { close(); vm.connectFrom = state.noteId; vm.messages.tryEmit(Msg("Tap another note to connect.")) },
        RadialItem(Ic.Palette, "Colour") { colorRing = true },
        RadialItem(Ic.Copy, "Duplicate") { close(); vm.duplicateSelected() },
        RadialItem(Ic.Trash, "Delete", danger = true) { close(); vm.deleteSelected() },
        RadialItem(Ic.Task, "Make task") { close(); vm.convertToTask() },
        RadialItem(Ic.Image, "Attach image") { close(); onAttachImage(state.noteId) },
    )
    val radius = with(density) { 96.dp.toPx() }
    // keep the ring on screen
    val cx = state.ax.coerceIn(radius + 40f, (vm.viewW - radius - 40f).coerceAtLeast(radius + 40f)); val cy = state.ay.coerceIn(radius + 120f, (vm.viewH - radius - 160f).coerceAtLeast(radius + 120f))
    Box(modifier.fillMaxSize().pointerInput(state) { detectTapGestures { close() } }.background(Color.Black.copy(alpha = 0.28f * appear.value))) {
        val n = if (colorRing) 8 else items.size
        for (i in 0 until n) {
            val ang = -Math.PI / 2 + i * 2 * Math.PI / n
            val p = appear.value
            val x = cx + (cos(ang) * radius * p).toFloat(); val y = cy + (sin(ang) * radius * p).toFloat()
            Box(Modifier.offset { IntOffset((x - 30.dp.toPx()).roundToInt(), (y - 30.dp.toPx()).roundToInt()) }.size(60.dp).scale(0.4f + 0.6f * p), contentAlignment = Alignment.Center) {
                if (colorRing) {
                    Box(Modifier.size(54.dp).clip(CircleShape).background(c.fill(i)).border(3.dp, c.stroke(i), CircleShape).clickable(role = Role.Button) { vm.setColor(i); close() }.semantics { contentDescription = "Colour ${NsColors.colorNames[i]}" })
                } else {
                    val it = items[i]
                    Column(Modifier.clip(CircleShape).background(c.surface).border(1.5.dp, if (it.danger) c.danger else c.accent.copy(alpha = 0.8f), CircleShape).size(60.dp).clickable(role = Role.Button, onClick = it.action).semantics { contentDescription = it.label },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        NsIcon(it.ic, if (it.danger) c.danger else c.accent, 22.dp); Text(it.label.substringBefore(' '), style = MaterialTheme.typography.labelSmall, color = c.text, maxLines = 1, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        Box(Modifier.offset { IntOffset((cx - 26.dp.toPx()).roundToInt(), (cy - 26.dp.toPx()).roundToInt()) }.size(52.dp).clip(CircleShape).background(c.surfaceHigh).border(1.dp, c.outline, CircleShape).clickable(role = Role.Button) { if (colorRing) colorRing = false else close() }.semantics { contentDescription = "Close menu" }, contentAlignment = Alignment.Center) {
            NsIcon(if (colorRing) Ic.Back else Ic.Close, c.text, 20.dp)
        }
    }
}

// ======================================================================= minimap
@Composable
fun Minimap(vm: AppViewModel, modifier: Modifier = Modifier) {
    val c = LocalNs.current; val idx = vm.index ?: return
    val bounds = idx.contentBounds ?: return
    var size by remember { mutableStateOf(Size.Zero) }
    val density = LocalDensity.current.density
    Glass(modifier.size(width = 132.dp, height = 88.dp), RoundedCornerShape(14.dp)) {
        Canvas(Modifier.fillMaxSize().onSizeChanged { size = Size(it.width.toFloat(), it.height.toFloat()) }.semantics { contentDescription = "Minimap. Drag to move the view" }
            .pointerInput(idx.doc.workspace.id) {
                fun move(o: Offset) {
                    val v = vm.camera.visibleWorld(vm.viewW / vm.density, vm.viewH / vm.density)
                    val all = bounds.union(v).inflate(40f); val s = minOf(size.width / all.width, size.height / all.height)
                    val ox = (size.width - all.width * s) / 2f; val oy = (size.height - all.height * s) / 2f
                    val wx = all.left + (o.x - ox) / s; val wy = all.top + (o.y - oy) / s
                    vm.panZoom { it.centerOn(Vec(wx, wy), vm.viewW / vm.density, vm.viewH / vm.density) }
                }
                detectTapGestures { move(it) }
            }
            .pointerInput(idx.doc.workspace.id) {
                detectDragGestures { ch, _ ->
                    ch.consume(); val o = ch.position
                    val v = vm.camera.visibleWorld(vm.viewW / vm.density, vm.viewH / vm.density)
                    val all = bounds.union(v).inflate(40f); val s = minOf(size.width / all.width, size.height / all.height)
                    val ox = (size.width - all.width * s) / 2f; val oy = (size.height - all.height * s) / 2f
                    vm.panZoom { it.centerOn(Vec(all.left + (o.x - ox) / s, all.top + (o.y - oy) / s), vm.viewW / vm.density, vm.viewH / vm.density) }
                }
            }) {
            val v = vm.camera.visibleWorld(vm.viewW / vm.density, vm.viewH / vm.density)
            val all = bounds.union(v).inflate(40f); val s = minOf(size.width / all.width, size.height / all.height)
            val ox = (size.width - all.width * s) / 2f; val oy = (size.height - all.height * s) / 2f
            val notes = idx.doc.notes; val step = if (notes.size > 300) notes.size / 300 + 1 else 1
            var i = 0
            while (i < notes.size) { val n = notes[i]; if (n.id !in idx.hidden) drawRect(c.stroke(n.color), Offset(ox + (n.x - all.left) * s, oy + (n.y - all.top) * s), Size(maxOf(2f, n.width * s), maxOf(2f, n.height * s))); i += step }
            val vr = Rect(ox + (v.left - all.left) * s, oy + (v.top - all.top) * s, ox + (v.right - all.left) * s, oy + (v.bottom - all.top) * s)
            drawRect(c.accent.copy(alpha = 0.14f), Offset(vr.left, vr.top), Size(vr.width, vr.height)); drawRect(c.accent, Offset(vr.left, vr.top), Size(vr.width, vr.height), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f * density))
        }
    }
}

// ======================================================================= banners & empty state
@Composable
fun ModeBanner(vm: AppViewModel, modifier: Modifier = Modifier) {
    val c = LocalNs.current
    val from = vm.connectFrom?.let { vm.index?.byId?.get(it) }
    AnimatedVisibility(from != null || vm.multiSelect, modifier = modifier, enter = fadeIn() + slideInVertically { -it }, exit = fadeOut()) {
        Glass(Modifier.padding(horizontal = 12.dp), RoundedCornerShape(22.dp)) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (from != null) "Connecting from “${from.title.ifBlank { from.type.label }}” — tap another note" else "Selection mode — tap notes to add or remove; drag empty space to box-select", style = MaterialTheme.typography.bodySmall, color = c.text, modifier = Modifier.weight(1f, fill = false))
                NsIconButton(Ic.Close, "Cancel", { if (from != null) vm.connectFrom = null else vm.toggleMultiSelect() })
            }
        }
    }
}

@Composable
fun EmptyGuide(vm: AppViewModel, modifier: Modifier = Modifier) {
    val c = LocalNs.current; val d = vm.doc ?: return
    if (d.notes.isNotEmpty()) return
    Column(modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(120.dp, 84.dp)) {
            val s = size.width / 120f
            drawRoundRect(c.stroke(1), Offset(4f * s, 8f * s), Size(40f * s, 26f * s), androidx.compose.ui.geometry.CornerRadius(8f * s), style = androidx.compose.ui.graphics.drawscope.Stroke(2f * s))
            drawRoundRect(c.stroke(2), Offset(70f * s, 4f * s), Size(40f * s, 26f * s), androidx.compose.ui.geometry.CornerRadius(8f * s), style = androidx.compose.ui.graphics.drawscope.Stroke(2f * s))
            drawRoundRect(c.stroke(6), Offset(40f * s, 52f * s), Size(40f * s, 26f * s), androidx.compose.ui.geometry.CornerRadius(8f * s), style = androidx.compose.ui.graphics.drawscope.Stroke(2f * s))
            for ((a, b) in listOf(Offset(44f, 21f) to Offset(70f, 17f), Offset(24f, 34f) to Offset(50f, 52f), Offset(90f, 30f) to Offset(66f, 52f))) drawLine(c.link, a * s, b * s, 2f * s, androidx.compose.ui.graphics.StrokeCap.Round)
        }
        Spacer(Modifier.height(14.dp))
        Text(if (d.workspace.kind == WorkspaceKind.MINDMAP) "An empty mind map" else "A blank canvas", style = MaterialTheme.typography.titleLarge, color = c.text)
        Spacer(Modifier.height(6.dp))
        Text("Double-tap anywhere to drop a note.\nDrag from a note's ＋ handle to link ideas.", style = MaterialTheme.typography.bodyMedium, color = c.textMuted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { NsButton("Add a note", { vm.addNote(NoteType.TEXT) }, icon = Ic.Plus); NsButton("Templates", { vm.overlay = Overlay.Templates }, primary = false, icon = Ic.Template) }
    }
}

/** Isolated so that only this label recomposes while the camera moves (the rest of the controls stay stable). */
@Composable
private fun ZoomLabel(vm: AppViewModel) {
    val pct by remember { derivedStateOf { (vm.camera.scale * 100).roundToInt() } }
    Text("$pct%", style = MaterialTheme.typography.labelSmall, color = LocalNs.current.text, modifier = Modifier.widthIn(min = 44.dp).semantics { contentDescription = "Zoom $pct percent" }, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}
