package app.notesphere.ui.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.notesphere.core.canvas.*
import app.notesphere.core.model.*
import app.notesphere.data.DoubleTapAction
import app.notesphere.ui.AppViewModel
import app.notesphere.ui.Overlay
import app.notesphere.ui.RadialState
import app.notesphere.ui.canvas.CanvasRenderer.drawWorkspace
import app.notesphere.ui.theme.LocalNs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.runtime.withFrameNanos
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sqrt

private enum class Hit { RESIZE, CONNECT, CHEVRON, NOTE, CONNECTION, EMPTY }

/** The infinite canvas: custom rendering + a hand-written gesture engine (see docs/ARCHITECTURE.md → "Gesture engine"). */
@Composable
fun CanvasView(vm: AppViewModel, modifier: Modifier = Modifier) {
    val density = LocalDensity.current.density
    val colors = LocalNs.current
    val resolver = LocalFontFamilyResolver.current
    val measurer = remember(resolver) { TextMeasurer(resolver, Density(1f), LayoutDirection.Ltr, 768) }
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    vm.themeColors = colors

    var marquee by remember { mutableStateOf<Rect?>(null) }
    var connectPointer by remember { mutableStateOf<Vec?>(null) }
    var connectSource by remember { mutableStateOf<String?>(null) }
    var connectTarget by remember { mutableStateOf<String?>(null) }
    var reparentTarget by remember { mutableStateOf<String?>(null) }
    var flingJob by remember { mutableStateOf<Job?>(null) }
    var lastTapTime by remember { mutableLongStateOf(0L) }
    var lastTapPos by remember { mutableStateOf(Offset.Zero) }

    fun buzz() { if (vm.settings.value.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }

    Canvas(
        modifier.fillMaxSize()
            .onSizeChanged { vm.onViewSize(it.width.toFloat(), it.height.toFloat(), density) }
            .semantics { contentDescription = "Canvas of ${vm.doc?.workspace?.name ?: "workspace"}. ${vm.doc?.notes?.size ?: 0} notes." }
            .pointerInput(vm, density) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    flingJob?.cancel(); vm.panZoom { it }
                    val idx = vm.index ?: return@awaitEachGesture
                    val d = density
                    fun dp(o: Offset) = Vec(o.x / d, o.y / d)
                    val cam0 = vm.camera
                    val w0 = cam0.screenToWorld(dp(down.position))
                    val hs = 24f / cam0.scale                  // 24 dp handle radius → ≥ 48 dp touch target
                    val sel = vm.selection.singleOrNull()?.let { idx.byId[it] }
                    var hit = Hit.EMPTY; var note: Note? = null; var conn: Connection? = null
                    if (sel != null && !vm.multiSelect && vm.explore == null) {
                        if (hypot(w0.x - sel.right, w0.y - sel.bottom) <= hs * 0.9f) { hit = Hit.RESIZE; note = sel }
                        else if (hypot(w0.x - sel.right, w0.y - sel.cy) <= hs) { hit = Hit.CONNECT; note = sel }
                    }
                    if (hit == Hit.EMPTY && idx.doc.workspace.kind == WorkspaceKind.MINDMAP) {
                        val cand = idx.spatial.queryIds(Rect(w0.x - 40f, w0.y - 60f, w0.x + 40f, w0.y + 40f)).mapNotNull { idx.byId[it] }
                        cand.firstOrNull { n -> (idx.childCount[n.id] ?: 0) > 0 && n.id !in idx.hidden && hypot(w0.x - n.cx, w0.y - (n.bottom + 11f)) <= 16f / cam0.scale.coerceAtMost(1f) }?.let { hit = Hit.CHEVRON; note = it }
                    }
                    if (hit == Hit.EMPTY) idx.hitNote(w0.x, w0.y, 3f / cam0.scale)?.let { hit = Hit.NOTE; note = it }
                    if (hit == Hit.EMPTY) vm.hitConnection(w0, 14f / cam0.scale)?.let { hit = Hit.CONNECTION; conn = it }

                    val slop = viewConfiguration.touchSlop
                    var moved = false; var pinching = false; var longPressed = false
                    var last = down.position; var totalDx = 0f; var totalDy = 0f
                    var dragStarted = false; var lastDist = 0f
                    val vt = VelocityTracker(); vt.addPosition(down.uptimeMillis, down.position)
                    val lpTimeout = viewConfiguration.longPressTimeoutMillis
                    val t0 = System.nanoTime()
                    val startSel = vm.selection
                    var resizeStart: Pair<Float, Float>? = null

                    while (true) {
                        val waitingLp = hit == Hit.NOTE && !moved && !longPressed && !pinching
                        val remaining = lpTimeout - (System.nanoTime() - t0) / 1_000_000L
                        val ev = if (waitingLp) withTimeoutOrNull(remaining.coerceAtLeast(1L)) { awaitPointerEvent() } else awaitPointerEvent()
                        if (ev == null) {                                   // long press on a note → radial menu
                            longPressed = true; buzz()
                            val n = note!!
                            if (n.id !in vm.selection) vm.selectNote(n.id)
                            vm.radial = RadialState(n.id, last.x, last.y)
                            continue
                        }
                        val active = ev.changes.filter { it.pressed }
                        if (longPressed) { ev.changes.forEach { it.consume() }; if (active.isEmpty()) break; continue }
                        if (active.size >= 2) {                              // pinch zoom + two-finger pan
                            if (!pinching) { pinching = true; if (dragStarted) { dragStarted = false; vm.finishDrag() }; marquee = null }
                            val a = active[0].position; val b = active[1].position
                            val dist = hypot(a.x - b.x, a.y - b.y); val ctr = Offset((a.x + b.x) / 2, (a.y + b.y) / 2)
                            val pa = active[0].previousPosition; val pb = active[1].previousPosition; val pctr = Offset((pa.x + pb.x) / 2, (pa.y + pb.y) / 2)
                            if (lastDist > 0f && dist > 0f) vm.panZoom { it.panBy((ctr.x - pctr.x) / d, (ctr.y - pctr.y) / d).zoomAround(dp(ctr), dist / lastDist) }
                            lastDist = dist; ev.changes.forEach { it.consume() }; continue
                        }
                        if (pinching) { if (active.isEmpty()) break else continue }
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        vt.addPosition(ch.uptimeMillis, ch.position)
                        val delta = ch.position - last; last = ch.position
                        totalDx += delta.x; totalDy += delta.y
                        if (!moved && (abs(totalDx) > slop || abs(totalDy) > slop)) moved = true
                        if (!moved) { if (active.isEmpty()) break; continue }
                        val cam = vm.camera
                        when (hit) {
                            Hit.NOTE -> {
                                if (!dragStarted) {
                                    dragStarted = true
                                    val n = note!!
                                    if (vm.multiSelect) { if (n.id !in vm.selection) vm.selectNote(n.id) } else if (n.id !in vm.selection) vm.selectNote(n.id)
                                    vm.beginDrag(vm.selection.ifEmpty { setOf(n.id) })
                                }
                                vm.dragBy(totalDx / d / cam.scale, totalDy / d / cam.scale)
                                if (idx.doc.workspace.kind == WorkspaceKind.MINDMAP) {
                                    val p = cam.screenToWorld(dp(ch.position)); val under = idx.hitNote(p.x, p.y)
                                    val newT = under?.takeIf { it.id !in vm.draggedIds }?.id
                                    if (newT != reparentTarget) { reparentTarget = newT; if (newT != null) buzz() }
                                }
                                ch.consume()
                            }
                            Hit.RESIZE -> {
                                val n = note!!
                                if (!dragStarted) { dragStarted = true; resizeStart = n.width to n.height; vm.beginResize(n.id) }
                                val (w, h) = resizeStart!!
                                vm.resizeTo(n.id, w + totalDx / d / cam.scale, h + totalDy / d / cam.scale); ch.consume()
                            }
                            Hit.CONNECT -> {
                                if (!dragStarted) { dragStarted = true; connectSource = note!!.id }
                                val p = cam.screenToWorld(dp(ch.position)); connectPointer = p
                                val under = idx.hitNote(p.x, p.y)?.takeIf { it.id != connectSource }?.id
                                if (under != connectTarget) { connectTarget = under; if (under != null) buzz() }
                                ch.consume()
                            }
                            Hit.CHEVRON, Hit.CONNECTION -> {}
                            Hit.EMPTY -> {
                                if (vm.multiSelect) {
                                    val s0 = down.position; val s1 = ch.position
                                    val r = Rect(minOf(s0.x, s1.x), minOf(s0.y, s1.y), maxOf(s0.x, s1.x), maxOf(s0.y, s1.y)); marquee = r
                                    val wa = cam.screenToWorld(Vec(r.left / d, r.top / d)); val wb = cam.screenToWorld(Vec(r.right / d, r.bottom / d))
                                    val inside = idx.spatial.queryIds(Rect(wa.x, wa.y, wb.x, wb.y)).filter { it !in idx.hidden }.toSet()
                                    vm.select(startSel + inside)
                                } else vm.panZoom { it.panBy(delta.x / d, delta.y / d) }
                                ch.consume()
                            }
                        }
                        if (active.isEmpty()) break
                    }

                    // ---- gesture end
                    val upPos = last
                    if (longPressed) { marquee = null; return@awaitEachGesture }
                    if (dragStarted) {
                        when (hit) {
                            Hit.NOTE -> { val rt = reparentTarget; val moving = vm.draggedIds.singleOrNull() ?: vm.selection.singleOrNull(); vm.finishDrag(); if (rt != null && moving != null) vm.reparentDropped(moving, rt) }
                            Hit.RESIZE -> vm.finishDrag()
                            Hit.CONNECT -> {
                                val src = connectSource; val tgt = connectTarget; val p = connectPointer
                                if (src != null && tgt != null) vm.connect(src, tgt) else if (src != null && p != null) vm.connectToNewNote(src, p)
                            }
                            else -> {}
                        }
                        connectSource = null; connectPointer = null; connectTarget = null; reparentTarget = null; marquee = null
                        return@awaitEachGesture
                    }
                    if (moved) {
                        marquee = null
                        if (hit == Hit.EMPTY && !vm.multiSelect) {            // fling
                            val v = vt.calculateVelocity(); var vx = v.x / d; var vy = v.y / d
                            if (hypot(vx, vy) > 120f) flingJob = scope.launch {
                                var lastT = System.nanoTime()
                                while (hypot(vx, vy) > 12f) {
                                    withFrameNanos { }; val now = System.nanoTime(); val dt = ((now - lastT) / 1e9f).coerceAtMost(0.05f); lastT = now
                                    vm.panZoom { it.panBy(vx * dt, vy * dt) }; val f = 0.0015f.pow(dt); vx *= f; vy *= f
                                }
                            }
                        }
                        return@awaitEachGesture
                    }
                    // ---- tap
                    val now = System.currentTimeMillis()
                    val isDouble = now - lastTapTime < 320 && hypot(upPos.x - lastTapPos.x, upPos.y - lastTapPos.y) < 48f * d
                    lastTapTime = if (isDouble) 0L else now; lastTapPos = upPos
                    val n = note
                    when (hit) {
                        Hit.NOTE -> {
                            n!!
                            if (vm.connectFrom != null && vm.connectFrom != n.id) { vm.connect(vm.connectFrom!!, n.id); vm.connectFrom = null; return@awaitEachGesture }
                            val ex = vm.explore
                            if (ex != null) { if (ex.picking) vm.setExplore { it.copy(pathTo = n.id, picking = false) } else vm.setExplore { it.copy(focusId = n.id, pathTo = null) }; vm.select(setOf(n.id)); buzz(); return@awaitEachGesture }
                            // tapping a checkbox toggles it in place
                            val lx = w0.x - n.x; val ly = w0.y - n.y
                            if (n.type == NoteType.TASK && hypot(lx - 26f, ly - 28f) < 18f) { vm.toggleDone(n.id); buzz(); return@awaitEachGesture }
                            if (n.type == NoteType.CHECKLIST && lx in 6f..34f) {
                                val top = 10f + if (n.title.isNotBlank()) 22f else 0f; val row = ((ly - top) / 19f).toInt()
                                if (ly >= top && row in n.checklist.indices) { vm.toggleCheck(n.id, n.checklist[row].id); buzz(); return@awaitEachGesture }
                            }
                            if (isDouble) { vm.selectNote(n.id); vm.overlay = Overlay.NoteEditor(n.id); return@awaitEachGesture }
                            val wasSel = n.id in vm.selection && vm.selection.size == 1 && !vm.multiSelect
                            vm.selectNote(n.id); buzz()
                            if (wasSel) vm.overlay = Overlay.NoteEditor(n.id)
                        }
                        Hit.CHEVRON -> { vm.toggleCollapse(n!!.id); buzz() }
                        Hit.CONNECTION -> { vm.selectConnection(conn!!.id); vm.overlay = Overlay.ConnectionEditor(conn!!.id); buzz() }
                        Hit.CONNECT -> { vm.connectFrom = n!!.id; vm.messages.tryEmit(app.notesphere.ui.Msg("Tap another note to connect “${n.title.ifBlank { n.type.label }}” to it.")) }
                        Hit.RESIZE -> {}
                        Hit.EMPTY -> {
                            if (vm.connectFrom != null) { vm.connectFrom = null; return@awaitEachGesture }
                            if (isDouble && vm.explore == null) {
                                if (vm.settings.value.doubleTap == DoubleTapAction.ZOOM) vm.animateCamera(vm.camera.doubleTapZoom(dp(upPos)), 260)
                                else { vm.addNote(NoteType.TEXT, w0); buzz() }
                            } else if (!vm.multiSelect) vm.clearSelection()
                        }
                    }
                }
            }
    ) {
        val idx = vm.index ?: return@Canvas
        @Suppress("UNUSED_EXPRESSION") vm.images.version
        val ex = vm.explore; val hood = vm.exploreHood; val path = vm.explorePath
        val doc = idx.doc
        val spotEdges: Set<String> = if (hood == null) emptySet() else doc.connections.filter { it.sourceNoteId in hood && it.targetNoteId in hood }.map { it.id }.toSet()
        drawWorkspace(RenderInput(
            index = idx, camera = vm.camera, density = density, colors = colors, measurer = measurer, images = vm.images,
            selection = vm.selection, selectedConnection = vm.selectedConnection, dragged = vm.draggedIds,
            showHandles = vm.explore == null, connectFrom = connectSource ?: vm.connectFrom, connectPointer = connectPointer, connectTarget = connectTarget ?: vm.connectFrom?.let { null },
            spotlightNotes = hood?.keys, spotlightEdges = spotEdges, pathEdges = path?.let { app.notesphere.core.graph.GraphOps.pathConnections(doc, it) } ?: emptySet(), focusId = ex?.focusId,
            pulseId = vm.pulseId, pulse = vm.pulse, reparentTarget = reparentTarget, marquee = marquee, multiSelect = vm.multiSelect,
        ).let { inp -> if (path != null) RenderInput(idx, vm.camera, density, colors, measurer, vm.images, vm.selection, vm.selectedConnection, vm.draggedIds, inp.showHandles, inp.connectFrom, inp.connectPointer, inp.connectTarget, (hood?.keys ?: emptySet()) + path, spotEdges, inp.pathEdges, ex?.focusId, vm.pulseId, vm.pulse, reparentTarget, marquee, false, vm.multiSelect) else inp })
    }
}
