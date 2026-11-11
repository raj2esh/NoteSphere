package app.notesphere.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.notesphere.NoteSphereApp
import app.notesphere.core.canvas.*
import app.notesphere.core.doc.*
import app.notesphere.core.graph.GraphOps
import app.notesphere.core.graph.MindMap
import app.notesphere.core.history.UndoStack
import app.notesphere.core.model.*
import app.notesphere.core.persist.*
import app.notesphere.core.search.*
import app.notesphere.core.templates.Template
import app.notesphere.core.templates.Templates
import app.notesphere.data.AppSettings
import app.notesphere.ui.canvas.CanvasRenderer
import app.notesphere.ui.canvas.CanvasRenderer.drawFitted
import app.notesphere.ui.canvas.DocIndex
import app.notesphere.ui.theme.NsColors
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.ByteArrayOutputStream
import java.io.File

sealed interface Overlay {
    data object None : Overlay
    data object Switcher : Overlay
    data object Search : Overlay
    data object Templates : Overlay
    data object Settings : Overlay
    data object Export : Overlay
    data object Help : Overlay
    data object Graph : Overlay
    data object Trash : Overlay
    data object WorkspaceInfo : Overlay
    data class NoteEditor(val noteId: String) : Overlay
    data class ConnectionEditor(val connectionId: String) : Overlay
}

data class Msg(val text: String, val action: String? = null, val onAction: (() -> Unit)? = null)
data class RadialState(val noteId: String, val ax: Float, val ay: Float)
data class ExploreState(val focusId: String, val hops: Int = 1, val types: Set<RelationType> = emptySet(), val pathTo: String? = null, val picking: Boolean = false)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as NoteSphereApp).container
    private val clock = Clock.System
    val images get() = c.images

    // ---- document state
    var doc by mutableStateOf<WorkspaceDoc?>(null); private set
    var index by mutableStateOf<DocIndex?>(null); private set
    var camera by mutableStateOf(Camera()); private set
    var selection by mutableStateOf<Set<String>>(emptySet()); private set
    var selectedConnection by mutableStateOf<String?>(null); private set
    var multiSelect by mutableStateOf(false)
    var connectFrom by mutableStateOf<String?>(null)          // "tap a target" connect mode
    var overlay by mutableStateOf<Overlay>(Overlay.None)
    var radial by mutableStateOf<RadialState?>(null)
    var explore by mutableStateOf<ExploreState?>(null)
    var loading by mutableStateOf(true); private set
    var saveError by mutableStateOf<String?>(null); private set
    var dirty by mutableStateOf(false); private set
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set
    var undoLabel by mutableStateOf<String?>(null); private set
    var pulseId by mutableStateOf<String?>(null); private set
    var pulse by mutableFloatStateOf(0f); private set
    var viewW = 0f; var viewH = 0f; var density = 1f
    var themeColors: NsColors = NsColors.Dark
    private var needsFit = false
    private var cameraMoved = false
    var addTypeOpen by mutableStateOf(false)
    var clipboard: ClipData? = null; private set
    var draggedIds by mutableStateOf<Set<String>>(emptySet()); private set
    /** Set by the add menu; the activity launches the system photo picker and clears it. */
    var pendingImagePick by mutableStateOf(false)

    val settings: StateFlow<AppSettings> = c.settings.flow.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    var summaries by mutableStateOf<List<WorkspaceSummary>>(emptyList()); private set
    var thumbVersion by mutableIntStateOf(0); private set
    val messages = MutableSharedFlow<Msg>(extraBufferCapacity = 16)
    private val undo = UndoStack<WorkspaceDoc>(200)
    private var saveJob: Job? = null
    private var cameraJob: Job? = null
    private var gestureOriginals: List<Note> = emptyList()
    private var thumbJob: Job? = null

    /** Suspends until the next display frame (viewModelScope has no Compose frame clock, so use Choreographer directly). */
    private suspend fun nextFrame(): Long = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        val cb = android.view.Choreographer.FrameCallback { t -> if (cont.isActive) cont.resumeWith(Result.success(t)) }
        android.view.Choreographer.getInstance().postFrameCallback(cb); cont.invokeOnCancellation { android.view.Choreographer.getInstance().removeFrameCallback(cb) }
    }

    private fun say(t: String, action: String? = null, f: (() -> Unit)? = null) { messages.tryEmit(Msg(t, action, f)) }

    init {
        viewModelScope.launch {
            val s = settings.first { true }
            refreshSummaries()
            val last = s.lastWorkspaceId?.takeIf { c.store.exists(it) }
            val target = last ?: summaries.firstOrNull { !it.archived }?.id
            if (target != null) openWorkspace(target) else createBlank("My first workspace", open = true)
            loading = false
        }
    }

    // ================================================================ workspace lifecycle
    fun refreshSummaries() { summaries = c.store.list() }
    fun openWorkspaceAsync(id: String) { viewModelScope.launch { openWorkspace(id) } }

    suspend fun openWorkspace(id: String) {
        flushNow()
        when (val l = withContext(Dispatchers.IO) { c.store.load(id) }) {
            is WorkspaceStore.Loaded.Ok -> {
                if (l.recoveredFromBackup) say("This workspace file was damaged — restored from the last good backup.")
                val d = l.doc.copy(workspace = l.doc.workspace.copy(lastOpenedAt = clock.now()))
                setDoc(d, resetHistory = true)
                val ws = d.workspace
                val hasSaved = ws.camScale > 0f && (ws.camX != 0f || ws.camY != 0f || ws.camScale != 1f)
                if (hasSaved) camera = Camera(ws.camX, ws.camY, ws.camScale) else if (viewW > 0f) camera = fitCamera(d) else { needsFit = true; camera = Camera() }
                selection = emptySet(); selectedConnection = null; explore = null; connectFrom = null; multiSelect = false; overlay = Overlay.None
                c.settings.update { it.copy(lastWorkspaceId = id) }
                markDirty(true); refreshSummaries()
            }
            is WorkspaceStore.Loaded.Missing -> say("That workspace no longer exists.")
            is WorkspaceStore.Loaded.Corrupt -> say("That workspace file is damaged and no backup could be restored.")
        }
    }

    private fun setDoc(d: WorkspaceDoc, resetHistory: Boolean = false, reuseIndex: Boolean = false) {
        doc = d
        index = if (reuseIndex && index != null) DocIndex.withSharedIndex(d, index!!) else DocIndex.build(d)
        if (resetHistory) { undo.clear(); syncUndo() }
    }
    private fun syncUndo() { canUndo = undo.canUndo; canRedo = undo.canRedo; undoLabel = undo.undoLabel }

    fun createBlank(name: String, kind: WorkspaceKind = WorkspaceKind.CANVAS, open: Boolean = true) {
        viewModelScope.launch {
            val now = clock.now()
            val d = if (kind == WorkspaceKind.MINDMAP) MindMap.create(name, "Central idea", now).let { it.copy(workspace = it.workspace.copy(background = settings.value.defaultBackground)) }
            else WorkspaceDoc(workspace = Workspace(newId(), name, createdAt = now, updatedAt = now, lastOpenedAt = now, background = settings.value.defaultBackground))
            withContext(Dispatchers.IO) { c.store.save(d) }
            refreshSummaries(); if (open) openWorkspace(d.workspace.id)
        }
    }

    fun createFromTemplate(t: Template) {
        viewModelScope.launch {
            val d0 = t.build(clock.now()); val d = d0.copy(workspace = d0.workspace.copy(background = settings.value.defaultBackground))
            withContext(Dispatchers.IO) { c.store.save(d) }
            refreshSummaries(); openWorkspace(d.workspace.id)
        }
    }

    fun duplicateWorkspace(id: String) = viewModelScope.launch { flushNow(); val d = withContext(Dispatchers.IO) { c.store.duplicate(id) }; refreshSummaries(); if (d != null) say("Duplicated as “${d.workspace.name}”") }
    fun setArchived(id: String, archived: Boolean) = viewModelScope.launch {
        flushNow()
        val l = withContext(Dispatchers.IO) { c.store.load(id) as? WorkspaceStore.Loaded.Ok } ?: return@launch
        withContext(Dispatchers.IO) { c.store.save(l.doc.copy(workspace = l.doc.workspace.copy(archived = archived, updatedAt = clock.now()))) }
        if (doc?.workspace?.id == id) { setDoc(doc!!.copy(workspace = doc!!.workspace.copy(archived = archived))) }
        refreshSummaries(); say(if (archived) "Archived “${l.doc.workspace.name}”" else "Restored “${l.doc.workspace.name}”")
    }
    fun renameWorkspaceById(id: String, name: String, description: String) = viewModelScope.launch {
        if (doc?.workspace?.id == id) { edit("Rename workspace") { DocOps.renameWorkspace(it, name, description, clock.now()) } } else {
            val l = withContext(Dispatchers.IO) { c.store.load(id) as? WorkspaceStore.Loaded.Ok } ?: return@launch
            withContext(Dispatchers.IO) { c.store.save(DocOps.renameWorkspace(l.doc, name, description, clock.now())) }; refreshSummaries()
        }
    }

    fun deleteWorkspace(id: String) = viewModelScope.launch {
        val name = summaries.firstOrNull { it.id == id }?.name ?: "workspace"
        val wasCurrent = doc?.workspace?.id == id
        if (wasCurrent) { saveJob?.cancel(); dirty = false }
        withContext(Dispatchers.IO) { c.store.delete(id) }
        refreshSummaries()
        if (wasCurrent) { doc = null; index = null; val next = summaries.firstOrNull { !it.archived }?.id; if (next != null) openWorkspace(next) else createBlank("My first workspace") }
        say("Deleted “$name”", "Undo") { restoreFromTrash(id) }
    }
    private fun restoreFromTrash(id: String) = viewModelScope.launch { withContext(Dispatchers.IO) { c.store.trashed().firstOrNull { it.id == id }?.let { c.store.restore(it) } }; refreshSummaries() }
    fun trashed() = c.store.trashed()
    fun restore(item: WorkspaceStore.TrashItem) = viewModelScope.launch { withContext(Dispatchers.IO) { c.store.restore(item) }; refreshSummaries(); say("Restored “${item.name}”") }

    // ================================================================ persistence (atomic, debounced, never silent)
    private fun markDirty(immediate: Boolean) {
        dirty = true; saveJob?.cancel()
        saveJob = viewModelScope.launch { delay(if (immediate) 60 else 450); saveNow() }
    }

    /** Write the current document. On failure the doc stays dirty and the user is told (never a silent discard). */
    suspend fun saveNow() {
        val d = doc ?: return
        if (!dirty) return
        val toSave = d.copy(workspace = d.workspace.copy(camX = camera.tx, camY = camera.ty, camScale = camera.scale))
        try {
            withContext(Dispatchers.IO + NonCancellable) { c.store.save(toSave) }
            dirty = false; saveError = null; refreshSummaries(); scheduleThumb()
        } catch (e: Exception) {
            saveError = "Couldn't save: ${e.message ?: "storage error"}"; say("Couldn't save your changes (${e.message ?: "storage error"}). Retrying…")
            saveJob = viewModelScope.launch { delay(3000); saveNow() }
        }
    }
    suspend fun flushNow() { saveJob?.cancel(); if (cameraMoved && doc != null) { dirty = true; cameraMoved = false }; if (dirty) saveNow() }
    fun flush() { viewModelScope.launch(NonCancellable) { flushNow() } }

    fun thumbFile(id: String) = File(getApplication<Application>().filesDir, "thumbs/$id.png")
    private fun scheduleThumb() {
        val d = doc ?: return; val colors = themeColors
        thumbJob?.cancel()
        thumbJob = viewModelScope.launch(Dispatchers.Default) {
            delay(1500)
            runCatching {
                val bmp = renderBitmap(DocIndex.build(d), colors, 420, 280, padding = 24f, transparent = false)
                val f = thumbFile(d.workspace.id); f.parentFile?.mkdirs()
                f.outputStream().use { bmp.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 90, it) }
                withContext(Dispatchers.Main) { thumbVersion++ }
            }
        }
    }

    // ================================================================ editing core
    /** Apply [f] as one undoable step. Discrete edits save quickly; [key]ed edits (typing/sliders/drags) coalesce into one step. */
    fun edit(label: String, key: String? = null, f: (WorkspaceDoc) -> WorkspaceDoc) {
        val before = doc ?: return
        val after = f(before)
        if (after == before) return
        undo.record(label, before, after, key)
        setDoc(after, reuseIndex = key?.startsWith("drag") == true && after.notes.map { it.id } == before.notes.map { it.id } && index != null)
        syncUndo(); markDirty(immediate = key == null)
        selection = selection.filter { id -> after.note(id) != null }.toSet()
        if (selectedConnection != null && after.connection(selectedConnection!!) == null) selectedConnection = null
    }

    /** Rebuild the spatial index after a drag/resize gesture ended (it was shared/stale during the gesture). */
    fun endGesture() { undo.seal(); syncUndo(); draggedIds = emptySet(); doc?.let { index = DocIndex.build(it) }; markDirty(false) }

    fun performUndo() { undo.undo()?.let { (label, d) -> setDoc(d); syncUndo(); markDirty(true); say("Undid: $label", "Redo") { performRedo() }; prune() } }
    fun performRedo() { undo.redo()?.let { (label, d) -> setDoc(d); syncUndo(); markDirty(true); say("Redid: $label"); prune() } }
    private fun prune() { val d = doc ?: return; selection = selection.filter { d.note(it) != null }.toSet(); if (selectedConnection != null && d.connection(selectedConnection!!) == null) selectedConnection = null }

    // ================================================================ camera
    fun setCameraDirect(c: Camera) { camera = c; if (!dirty) { /* camera alone doesn't dirty the doc; saved with next edit/stop */ } }
    fun panZoom(f: (Camera) -> Camera) { cameraJob?.cancel(); camera = f(camera); cameraMoved = true }

    fun animateCamera(target: Camera, ms: Int = 320) {
        cameraJob?.cancel(); val start = camera
        cameraJob = viewModelScope.launch {
            val t0 = System.nanoTime()
            while (true) {
                nextFrame()
                val t = ((System.nanoTime() - t0) / 1e6 / ms).toFloat().coerceIn(0f, 1f); val e = 1f - (1f - t) * (1f - t) * (1f - t)
                camera = Camera.lerp(start, target, e); cameraMoved = true; if (t >= 1f) break
            }
        }
    }
    private fun fitCamera(d: WorkspaceDoc): Camera {
        val b = Rect.ofAll(d.notes.filter { it.id !in MindMap.hiddenIds(d) }) ?: return Camera(viewW / 2f / density.coerceAtLeast(1f), viewH / 2f / density.coerceAtLeast(1f), 1f)
        return Camera().fit(b, viewW / density.coerceAtLeast(1f), viewH / density.coerceAtLeast(1f), 56f)
    }
    fun fitAll(animated: Boolean = true) { val d = doc ?: return; val t = fitCamera(d); if (animated) animateCamera(t) else camera = t }
    fun zoomBy(f: Float) { val a = Vec(viewW / density / 2f, viewH / density / 2f); animateCamera(camera.zoomAround(a, f), 180) }
    fun onViewSize(w: Float, h: Float, d: Float) { viewW = w; viewH = h; density = d; if (needsFit && w > 0f) { needsFit = false; doc?.let { camera = fitCamera(it) } } }

    fun jumpToNote(id: String, pulseIt: Boolean = true) {
        val n = index?.byId?.get(id) ?: return
        // expand collapsed ancestors so the note is visible
        val d = doc ?: return; var cur = MindMap.parentOf(d, id); val toOpen = ArrayList<String>()
        while (cur != null) { d.note(cur)?.let { if (it.collapsed) toOpen += it.id }; cur = MindMap.parentOf(d, cur) }
        if (toOpen.isNotEmpty()) edit("Expand branch") { dd -> dd.copy(notes = dd.notes.map { if (it.id in toOpen) it.copy(collapsed = false) else it }) }
        val nn = index?.byId?.get(id) ?: n
        val sc = camera.scale.coerceIn(0.8f, 1.6f)
        animateCamera(Camera(0f, 0f, sc).centerOn(Vec(nn.cx, nn.cy), viewW / density, viewH / density), 380)
        selection = setOf(id); selectedConnection = null
        if (pulseIt) viewModelScope.launch { pulseId = id; val t0 = System.nanoTime(); while (true) { nextFrame(); val t = ((System.nanoTime() - t0) / 1e6 / 1300f).toFloat(); pulse = (1f - t).coerceIn(0f, 1f) * (if (t < 0.5f) 1f else 1f); if (t >= 1f) break }; pulseId = null; pulse = 0f }
    }

    // ================================================================ selection
    fun select(ids: Set<String>) { selection = ids; selectedConnection = null }
    fun selectNote(id: String, additive: Boolean = false) { selection = if (additive || multiSelect) (if (id in selection) selection - id else selection + id) else setOf(id); selectedConnection = null }
    fun clearSelection() { selection = emptySet(); selectedConnection = null }
    fun selectAll() { index?.let { i -> selection = i.doc.notes.filter { it.id !in i.hidden }.map { it.id }.toSet() } }
    fun selectConnection(id: String?) { selectedConnection = id; if (id != null) selection = emptySet() }
    fun toggleMultiSelect() { multiSelect = !multiSelect; if (!multiSelect && selection.size > 1) selection = selection.take(1).toSet() }

    // ================================================================ notes
    private fun centerWorld() = camera.screenToWorld(Vec(viewW / density / 2f, viewH / density / 2f))

    fun addNote(type: NoteType = NoteType.TEXT, at: Vec? = null, edit: Boolean = true): String? {
        val p = at ?: centerWorld().let { Vec(it.x + (Math.random().toFloat() - .5f) * 40f, it.y + (Math.random().toFloat() - .5f) * 40f) }
        var newId: String? = null
        edit("Add ${type.label.lowercase()}") { d -> DocOps.addNote(d, type, p.x, p.y, clock.now(), color = if (d.workspace.kind == WorkspaceKind.MINDMAP) 0 else 0).let { newId = it.second; it.first } }
        newId?.let { selection = setOf(it); selectedConnection = null; if (edit && type != NoteType.IMAGE) overlay = Overlay.NoteEditor(it) }
        return newId
    }

    /** Add a note next to [fromId] and connect them (radial "Add note"). */
    fun addConnectedNote(fromId: String) {
        val src = index?.byId?.get(fromId) ?: return
        var nid: String? = null
        edit("Add connected note") { d ->
            val (d1, id) = DocOps.addNote(d, NoteType.TEXT, src.right + 150f, src.cy + (Math.random().toFloat() - .5f) * 120f, clock.now(), color = src.color); nid = id
            (DocOps.connect(d1, fromId, id, RelationType.RELATED_TO, clock.now()) as? ConnectResult.Added)?.doc ?: d1
        }
        nid?.let { selection = setOf(it); overlay = Overlay.NoteEditor(it) }
    }

    fun updateNote(id: String, label: String = "Edit note", key: String? = "edit:$id", f: (Note) -> Note) = edit(label, key) { DocOps.updateNote(it, id, clock.now(), f) }
    fun sealTyping() { undo.seal(); syncUndo() }

    fun deleteSelected() {
        val ids = selection; if (ids.isEmpty()) return
        val d = doc ?: return
        val mind = d.workspace.kind == WorkspaceKind.MINDMAP
        edit(if (ids.size > 1) "Delete ${ids.size} notes" else "Delete note") { dd ->
            if (mind) ids.fold(dd) { acc, id -> if (acc.note(id) != null) MindMap.deleteBranch(acc, id) else acc }.let { it.copy(workspace = it.workspace.copy(updatedAt = clock.now())) } else DocOps.deleteNotes(dd, ids, clock.now())
        }
        selection = emptySet()
        say(if (ids.size > 1) "Deleted ${ids.size} notes" else "Deleted note", "Undo") { performUndo() }
    }
    fun duplicateSelected() { val ids = selection; if (ids.isEmpty()) return; var out: Set<String> = emptySet(); edit("Duplicate") { d -> DocOps.duplicate(d, ids, clock.now()).let { out = it.second; it.first } }; if (out.isNotEmpty()) selection = out }
    fun copySelection() { val ids = selection; val d = doc ?: return; if (ids.isEmpty()) return; clipboard = DocOps.extract(d, DocOps.expandGroups(d, ids)); say("Copied ${clipboard!!.notes.size} note${if (clipboard!!.notes.size > 1) "s" else ""}") }
    fun paste() {
        val clip = clipboard ?: return say("Nothing to paste — copy some notes first.")
        val ctr = centerWorld(); val b = Rect.ofAll(clip.notes)!!; var out: Set<String> = emptySet()
        edit("Paste") { d -> DocOps.paste(d, clip, ctr.x - b.center.x, ctr.y - b.center.y, clock.now()).let { out = it.second; it.first } }; if (out.isNotEmpty()) selection = out
    }
    fun setColor(color: Int) { val ids = selection; if (ids.isNotEmpty()) edit("Change colour") { DocOps.setColor(it, ids, color, clock.now()) } }
    fun convertToTask() { val ids = selection; if (ids.isNotEmpty()) edit("Convert to task") { DocOps.convertToTask(it, ids, clock.now()) } }
    fun toggleDone(id: String) = edit("Toggle task") { DocOps.toggleDone(it, id, clock.now()) }
    fun toggleCheck(noteId: String, itemId: String) = edit("Toggle item") { DocOps.toggleCheck(it, noteId, itemId, clock.now()) }
    fun togglePinned() { val ids = selection; val d = doc ?: return; if (ids.isEmpty()) return; val allPinned = ids.all { d.note(it)?.pinned == true }; edit(if (allPinned) "Unpin" else "Pin") { DocOps.setPinned(it, ids, !allPinned, clock.now()) } }
    fun groupSelected() { val ids = selection; if (ids.size < 2) return say("Select at least two notes to group them."); edit("Group notes") { DocOps.group(it, ids, clock.now()) }; say("Grouped ${ids.size} notes — they now move together.") }
    fun ungroupSelected() { val ids = selection; if (ids.isNotEmpty()) edit("Ungroup") { DocOps.ungroup(it, ids, clock.now()) } }
    fun addTag(id: String, tag: String) = edit("Add tag") { DocOps.addTag(it, setOf(id), tag, clock.now()) }
    fun removeTag(id: String, tag: String) = edit("Remove tag") { DocOps.removeTag(it, setOf(id), tag, clock.now()) }
    fun convertType(id: String, type: NoteType) = edit("Change type") { DocOps.convertType(it, id, type, clock.now()) }
    fun bringToFront(ids: Set<String>) { val d = doc ?: return; val n = DocOps.bringToFront(d, ids); if (n !== d) { setDoc(n) } }

    // ---- gestures: drag / resize (one undo step per gesture, original positions captured at start)
    fun beginDrag(ids: Set<String>) {
        val d = doc ?: return
        val all = DocOps.expandGroups(d, ids)
        gestureOriginals = d.notes.filter { it.id in all }; draggedIds = all
        bringToFront(all)
    }
    fun dragBy(dxWorld: Float, dyWorld: Float) {
        if (gestureOriginals.isEmpty()) return
        val snap = doc?.workspace?.settings?.snapToGrid == true
        edit("Move", key = "drag:move") { DocOps.moveNotesTo(it, gestureOriginals, dxWorld, dyWorld, clock.now(), snap) }
    }
    fun beginResize(id: String) { gestureOriginals = listOfNotNull(doc?.note(id)); draggedIds = setOf(id) }
    fun resizeTo(id: String, w: Float, h: Float) {
        val snap = doc?.workspace?.settings?.snapToGrid == true; val g = doc?.workspace?.settings?.gridSize ?: 32f
        edit("Resize", key = "drag:resize") { DocOps.resizeNote(it, id, if (snap) DocOps.snap(w, g / 2) else w, if (snap) DocOps.snap(h, g / 2) else h, clock.now()) }
    }
    fun finishDrag() { gestureOriginals = emptyList(); endGesture() }
    /** Mind-map: dropping a dragged node onto another re-parents it (with its subtree). Returns true if a re-parent happened. */
    fun reparentDropped(id: String, targetId: String): Boolean {
        val d = doc ?: return false
        val r = MindMap.reparent(d, id, targetId)
        if (r == null) { say("Can't move a branch under itself."); return false }
        edit("Move branch") { MindMap.autoLayout(r, clock.now()) }; return true
    }

    // ================================================================ connections
    fun connect(src: String, tgt: String, type: RelationType = RelationType.RELATED_TO, openEditor: Boolean = true): Boolean {
        val d = doc ?: return false
        return when (val r = DocOps.connect(d, src, tgt, type, clock.now())) {
            is ConnectResult.Added -> { edit("Add connection") { r.doc }; selectedConnection = r.id; selection = emptySet(); if (openEditor) say("Connected", "Edit") { overlay = Overlay.ConnectionEditor(r.id) }; true }
            is ConnectResult.Rejected -> { say(r.reason); false }
        }
    }
    /** Dragging a connection handle onto empty canvas creates a new note there and links it. */
    fun connectToNewNote(src: String, at: Vec) {
        var nid: String? = null
        edit("Add connected note") { d -> val (d1, id) = DocOps.addNote(d, NoteType.TEXT, at.x, at.y, clock.now(), color = d.note(src)?.color ?: 0); nid = id; (DocOps.connect(d1, src, id, RelationType.RELATED_TO, clock.now()) as? ConnectResult.Added)?.doc ?: d1 }
        nid?.let { selection = setOf(it) }
    }
    fun updateConnection(id: String, key: String? = null, f: (Connection) -> Connection) = edit("Edit connection", key) { DocOps.updateConnection(it, id, clock.now(), f) }
    fun deleteConnection(id: String) { edit("Delete connection") { DocOps.deleteConnection(it, id, clock.now()) }; say("Connection deleted", "Undo") { performUndo() } }
    fun reverseConnection(id: String) = edit("Reverse connection") { DocOps.reverseConnection(it, id, clock.now()) }
    fun hitConnection(world: Vec, tolWorld: Float): Connection? {
        val i = index ?: return null; var best: Connection? = null; var bd = tolWorld
        val view = camera.visibleWorld(viewW / density, viewH / density).inflate(tolWorld)
        for (cn in i.doc.connections) {
            val a = i.byId[cn.sourceNoteId] ?: continue; val b = i.byId[cn.targetNoteId] ?: continue
            if (a.id in i.hidden || b.id in i.hidden) continue
            val ra = Rect.of(a); val rb = Rect.of(b); if (!ra.union(rb).intersects(view)) continue
            val dist = ConnectionGeometry.distanceToPolyline(world, ConnectionGeometry.polyline(ra, rb, cn.style, 16)); if (dist < bd) { bd = dist; best = cn }
        }
        return best
    }

    // ================================================================ mind map
    fun addChild(parentId: String) {
        val d = doc ?: return; var nid: String? = null
        edit("Add child") { dd -> MindMap.addChild(dd, parentId, clock.now())?.let { nid = it.second; it.first } ?: dd }
        if (nid == null) say("Expand the branch before adding a child.")
        nid?.let { selection = setOf(it); overlay = Overlay.NoteEditor(it); jumpIntoView(it) }
    }
    fun addSibling(id: String) { var nid: String? = null; edit("Add sibling") { dd -> MindMap.addSibling(dd, id, clock.now())?.let { nid = it.second; it.first } ?: dd }; if (nid == null) say("The root has no siblings — add a child instead."); nid?.let { selection = setOf(it); overlay = Overlay.NoteEditor(it) } }
    fun autoLayout() { edit("Auto-layout") { MindMap.recolorBranches(MindMap.autoLayout(it, clock.now()), clock.now()) }; fitAll() }
    fun toggleCollapse(id: String) = edit("Collapse/expand branch") { MindMap.toggleCollapse(it, id, clock.now()) }
    fun convertToCanvas() { edit("Convert to canvas") { MindMap.toCanvas(it, clock.now()) }; say("Converted to a free canvas — the hierarchy is kept as “Parent of” connections.") }
    fun createMindMapFromSelection() {
        val d = doc ?: return; val id = selection.firstOrNull() ?: return
        edit("Make mind map") { dd -> dd.copy(workspace = dd.workspace.copy(kind = WorkspaceKind.MINDMAP, rootNoteId = id, updatedAt = clock.now())) }
    }
    private fun jumpIntoView(id: String) { val n = index?.byId?.get(id) ?: return; val v = camera.visibleWorld(viewW / density, viewH / density); if (!v.contains(n.cx, n.cy)) animateCamera(camera.centerOn(Vec(n.cx, n.cy), viewW / density, viewH / density), 260) }

    // ================================================================ workspace settings
    fun setBackground(bg: BackgroundType) = edit("Change background") { DocOps.setBackground(it, bg, clock.now()) }
    fun setSnap(on: Boolean) = edit("Snap to grid") { it.copy(workspace = it.workspace.copy(settings = it.workspace.settings.copy(snapToGrid = on), updatedAt = clock.now())) }
    fun setGrid(size: Float) = edit("Grid size", "grid") { it.copy(workspace = it.workspace.copy(settings = it.workspace.settings.copy(gridSize = size), updatedAt = clock.now())) }
    fun updateSettings(f: (AppSettings) -> AppSettings) { viewModelScope.launch { c.settings.update(f) } }

    // ================================================================ attachments (no needless copying)
    /** Keep a persistent read grant on [uri]; only if the provider refuses do we fall back to a private copy (reported to the user). */
    suspend fun persistOrCopy(uri: Uri, nameHint: String): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        val ctx = getApplication<Application>()
        if (uri.scheme == "file") return@withContext uri.toString() to false
        val ok = try { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); true } catch (_: Exception) { false }
        if (ok) return@withContext uri.toString() to false
        val dst = File(c.attachments, "${System.currentTimeMillis()}_${nameHint.replace(Regex("[^A-Za-z0-9._-]"), "_")}")
        ctx.contentResolver.openInputStream(uri)?.use { i -> dst.outputStream().use { i.copyTo(it) } } ?: error("Can't read the file")
        Uri.fromFile(dst).toString() to true
    }
    fun displayName(uri: Uri): String = runCatching { getApplication<Application>().contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: uri.lastPathSegment ?: "file"

    fun attachImage(noteId: String, uri: Uri) = viewModelScope.launch {
        try {
            val name = displayName(uri); val (stored, copied) = persistOrCopy(uri, name)
            edit("Attach image") { DocOps.updateNote(it, noteId, clock.now()) { n -> n.copy(type = NoteType.IMAGE, attachmentUri = stored, attachmentName = name, width = if (n.type == NoteType.IMAGE) n.width else maxOf(n.width, 220f), height = if (n.type == NoteType.IMAGE) n.height else maxOf(n.height, 170f)) } }
            images.forget(stored); if (copied) say("The picker didn't allow lasting access, so a private copy of the image was stored inside NoteSphere.")
        } catch (e: Exception) { say("Couldn't attach the image: ${e.message}") }
    }
    fun attachFile(noteId: String, uri: Uri) = viewModelScope.launch {
        try {
            val name = displayName(uri); val (stored, copied) = persistOrCopy(uri, name)
            edit("Attach file") { DocOps.updateNote(it, noteId, clock.now()) { n -> n.copy(attachmentUri = stored, attachmentName = name, type = if (n.type == NoteType.IMAGE) n.type else NoteType.LINK, title = n.title.ifBlank { name }) } }
            if (copied) say("A private copy of the file was stored inside NoteSphere.")
        } catch (e: Exception) { say("Couldn't attach the file: ${e.message}") }
    }
    fun addImageNoteFromUri(uri: Uri) { val id = addNote(NoteType.IMAGE, edit = false) ?: return; attachImage(id, uri) }

    // ================================================================ search
    var searchQuery by mutableStateOf(""); private set
    var searchFilters by mutableStateOf(SearchFilters()); private set
    var searchResults by mutableStateOf<List<SearchHit>>(emptyList()); private set
    var searching by mutableStateOf(false); private set
    private var corpus: List<WorkspaceDoc> = emptyList()
    private var searchJob: Job? = null
    fun openSearch() { overlay = Overlay.Search; viewModelScope.launch { corpus = withContext(Dispatchers.IO) { c.store.allDocs() }; runSearch() } }
    fun setQuery(q: String) { searchQuery = q; runSearch() }
    fun setFilters(f: SearchFilters) { searchFilters = f; runSearch() }
    private fun runSearch() {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(80); searching = true
            val cur = doc; val docs = corpus.map { if (cur != null && it.workspace.id == cur.workspace.id) cur else it }
            val q = searchQuery; val f = searchFilters
            searchResults = withContext(Dispatchers.Default) { SearchEngine.search(docs, q, f) }; searching = false
        }
    }
    val searchTags: List<String> get() = (corpus.flatMap { it.allTags } + (doc?.allTags ?: emptyList())).distinct().sorted()
    fun openHit(h: SearchHit) {
        viewModelScope.launch {
            if (searchQuery.isNotBlank()) c.settings.update { s -> s.copy(recentSearches = (listOf(searchQuery.trim()) + s.recentSearches).distinct().take(8)) }
            overlay = Overlay.None
            if (doc?.workspace?.id != h.workspaceId) openWorkspace(h.workspaceId)
            delay(60)
            if (h.noteId != null) jumpToNote(h.noteId) else fitAll()
            if (h.connectionId != null) selectedConnection = h.connectionId
        }
    }
    fun clearRecent() { updateSettings { it.copy(recentSearches = emptyList()) } }

    // ================================================================ graph explorer
    fun startExplore(focusId: String) { explore = ExploreState(focusId); overlay = Overlay.None; selection = setOf(focusId) }
    fun stopExplore() { explore = null }
    fun setExplore(f: (ExploreState) -> ExploreState) { explore = explore?.let(f) }
    val exploreHood: Map<String, Int>? get() = explore?.let { e -> doc?.let { GraphOps.neighborhood(it, e.focusId, e.hops, e.types) } }
    val explorePath: List<String>? get() = explore?.let { e -> e.pathTo?.let { t -> doc?.let { GraphOps.shortestPath(it, e.focusId, t, e.types) } } }

    // ================================================================ import / export
    suspend fun importFrom(uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        try {
            val ctx = getApplication<Application>()
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { s -> val buf = ByteArrayOutputStream(); val tmp = ByteArray(64 * 1024); var total = 0L
                while (true) { val n = s.read(tmp); if (n < 0) break; total += n; if (total > WorkspaceCodec.MAX_BYTES) return@withContext ImportResult.Error("File is too large to import."); buf.write(tmp, 0, n) }; buf.toByteArray() }
                ?: return@withContext ImportResult.Error("Can't open that file.")
            val text = try { bytes.toString(Charsets.UTF_8) } catch (e: Exception) { return@withContext ImportResult.Error("The file isn't readable text.") }
            val existing = c.store.list().map { it.id }.toSet()
            val res = WorkspaceCodec.import(text, existing, clock.now())
            if (res is ImportResult.Ok) { c.store.save(res.doc.copy(workspace = res.doc.workspace.copy(lastOpenedAt = clock.now()))) }
            res
        } catch (e: Exception) { ImportResult.Error("Import failed: ${e.message}") }
    }
    fun afterImport(r: ImportResult.Ok) = viewModelScope.launch { refreshSummaries(); openWorkspace(r.doc.workspace.id) }

    fun exportJson(): String? = doc?.let { WorkspaceCodec.export(it, clock.now()) }
    fun exportMarkdown(): String? = doc?.let { MarkdownExport.render(it) }
    fun suggestedName(ext: String) = (doc?.workspace?.name ?: "workspace").replace(Regex("[^A-Za-z0-9 _-]"), "_").trim().ifBlank { "workspace" } + "." + ext

    /** Render the whole workspace to a bitmap (fit-to-content). */
    fun renderBitmap(idx: DocIndex, colors: NsColors, wPx: Int, hPx: Int, padding: Float = 40f, transparent: Boolean = false): ImageBitmap {
        val bmp = ImageBitmap(wPx, hPx)
        val tm = TextMeasurer(createFontFamilyResolver(getApplication()), Density(1f), LayoutDirection.Ltr, 256)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bmp), Size(wPx.toFloat(), hPx.toFloat())) {
            with(CanvasRenderer) { drawFitted(idx, colors, tm, images, padding) }
        }
        return bmp
    }
    /** PNG export sized to the content (long side ≤ [maxSide]). */
    suspend fun exportPng(maxSide: Int = 2400): ByteArray? = withContext(Dispatchers.Default) {
        val d = doc ?: return@withContext null; val idx = DocIndex.build(d); val b = idx.contentBounds ?: return@withContext null
        val pad = 48f; val w = b.width + pad * 2; val h = b.height + pad * 2; val k = (maxSide / maxOf(w, h)).coerceAtMost(2f).coerceAtLeast(0.2f)
        val bmp = renderBitmap(idx, themeColors, (w * k).toInt().coerceAtLeast(64), (h * k).toInt().coerceAtLeast(64), pad)
        ByteArrayOutputStream().also { bmp.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    // ================================================================ debug helpers (performance testing)
    /** Scripted camera sweep (pan + zoom) for [seconds]; logs frame-interval statistics under tag NSPERF. Debug builds only (triggered by an intent extra). */
    fun perfScript(label: String, seconds: Int = 8) {
        viewModelScope.launch {
            val d = doc ?: return@launch; val b = Rect.ofAll(d.notes) ?: return@launch
            val times = ArrayList<Long>(); val t0 = System.nanoTime(); var prev = 0L
            val vw = viewW / density; val vh = viewH / density
            while (true) {
                val ts = nextFrame(); if (prev != 0L) times.add(ts - prev); prev = ts
                val el = (System.nanoTime() - t0) / 1e9f; if (el > seconds) break
                val zoom = 0.25f + 0.65f * (0.5f + 0.5f * kotlin.math.sin(el * 1.3f))        // 0.25 … 0.9 : many notes visible
                val cx = b.left + (b.width) * (0.5f + 0.45f * kotlin.math.sin(el * 0.55f)); val cy = b.top + b.height * (0.5f + 0.45f * kotlin.math.cos(el * 0.37f))
                camera = Camera(0f, 0f, zoom).centerOn(Vec(cx, cy), vw, vh)
            }
            val ms = times.map { it / 1e6 }.sorted(); fun pct(p: Double) = ms[((ms.size - 1) * p).toInt()]
            android.util.Log.i("NSPERF", "$label notes=${d.notes.size} conns=${d.connections.size} frames=${ms.size} avg=${"%.1f".format(ms.average())}ms p50=${"%.1f".format(pct(.5))} p95=${"%.1f".format(pct(.95))} p99=${"%.1f".format(pct(.99))} max=${"%.1f".format(ms.last())} over16.7=${ms.count { it > 16.8 }} over33=${ms.count { it > 33.4 }} over100=${ms.count { it > 100 }}")
        }
    }

    fun generateStress(n: Int) {
        viewModelScope.launch(Dispatchers.Default) {
            val now = clock.now(); val id = newId(); val cols = 50
            val notes = (0 until n).map { i -> Note(newId(), id, NoteType.values()[i % 5].let { if (it == NoteType.IMAGE) NoteType.TEXT else it }, "Note $i", "Stress test content for note number $i. **Bold** text, some words to lay out.", (i % cols) * 230f, (i / cols) * 150f, 190f, 110f, i % 8, createdAt = now, updatedAt = now,
                checklist = if (i % 5 == 2) listOf(CheckItem(newId(), "first"), CheckItem(newId(), "second", true)) else emptyList()) }
            val conns = (1 until n step 2).map { i -> Connection(newId(), id, notes[i - 1].id, notes[i].id, RelationType.values()[i % 4]) } + (cols until n step 7).map { i -> Connection(newId(), id, notes[i - cols].id, notes[i].id, RelationType.RELATED_TO) }
            val d = WorkspaceDoc(workspace = Workspace(id, "Stress $n notes", "Generated for performance testing", now, now, now), notes = notes, connections = conns)
            c.store.save(d); withContext(Dispatchers.Main) { refreshSummaries(); openWorkspace(id) }
        }
    }

    override fun onCleared() { runBlocking { if (dirty) saveNow() }; super.onCleared() }
}
