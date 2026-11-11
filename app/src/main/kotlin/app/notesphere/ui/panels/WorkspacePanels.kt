package app.notesphere.ui.panels

import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.notesphere.core.model.*
import app.notesphere.ui.*
import app.notesphere.ui.theme.LocalNs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SwitcherSheet(vm: AppViewModel, actions: Actions) {
    val c = LocalNs.current
    var tab by remember { mutableIntStateOf(0) }
    var newDialog by remember { mutableStateOf(false) }
    var renameFor by remember { mutableStateOf<WorkspaceSummary?>(null) }
    var deleteFor by remember { mutableStateOf<WorkspaceSummary?>(null) }
    val all = vm.summaries; val active = all.filter { !it.archived }; val archived = all.filter { it.archived }
    val shown = if (tab == 0) active else archived
    Sheet({ vm.overlay = Overlay.None }) {
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Workspaces", style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.weight(1f)); NsButton("New", { newDialog = true }, icon = Ic.Plus) }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NsChip("From template", false, { vm.overlay = Overlay.Templates }, icon = Ic.Template); NsChip("Import…", false, actions.importWorkspace, icon = Ic.Import); NsChip("Recently deleted", false, { vm.overlay = Overlay.Trash }, icon = Ic.Trash)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { NsChip("Active (${active.size})", tab == 0, { tab = 0 }); NsChip("Archived (${archived.size})", tab == 1, { tab = 1 }) }
        Spacer(Modifier.height(12.dp))
        if (shown.isEmpty()) Text(if (tab == 0) "No workspaces yet — create one above." else "Nothing archived. Archive a workspace to tuck it away without deleting it.", color = c.textMuted, modifier = Modifier.padding(vertical = 20.dp))
        for (s in shown) WorkspaceCard(vm, s, current = vm.doc?.workspace?.id == s.id, onOpen = { vm.openWorkspaceAsync(s.id) }, onRename = { renameFor = s }, onDelete = { deleteFor = s })
    }
    if (newDialog) NewWorkspaceDialog({ newDialog = false }) { name, kind -> newDialog = false; vm.createBlank(name, kind) }
    renameFor?.let { s -> RenameDialog(s.name, s.description, { renameFor = null }) { n, d -> renameFor = null; vm.renameWorkspaceById(s.id, n, d) } }
    deleteFor?.let { s -> AlertDialog({ deleteFor = null }, containerColor = c.surface, title = { Text("Delete “${s.name}”?", color = c.text) },
        text = { Text("It moves to “Recently deleted” and is erased for good after 30 days. You can restore it from there (or tap Undo right after).", color = c.textMuted) },
        confirmButton = { TextButton({ deleteFor = null; vm.deleteWorkspace(s.id) }) { Text("Delete", color = c.danger) } }, dismissButton = { TextButton({ deleteFor = null }) { Text("Cancel") } }) }
}

@Composable
private fun WorkspaceCard(vm: AppViewModel, s: WorkspaceSummary, current: Boolean, onOpen: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    val c = LocalNs.current; var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(shape).background(if (current) c.accent.copy(alpha = 0.12f) else c.surfaceHigh.copy(alpha = 0.5f)).border(1.dp, if (current) c.accent else c.outline.copy(alpha = 0.6f), shape)
        .clickable { onOpen() }.semantics { contentDescription = "Workspace ${s.name}, ${s.noteCount} notes${if (current) ", current" else ""}" }, verticalAlignment = Alignment.CenterVertically) {
        Thumb(vm, s, Modifier.size(width = 112.dp, height = 78.dp).clip(RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(s.name, style = MaterialTheme.typography.titleMedium, color = c.text, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text("${s.noteCount} notes · ${s.connectionCount} links${if (s.kind == WorkspaceKind.MINDMAP) " · mind map" else ""}", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
            Text("opened ${relativeTime(s.lastOpenedAt)}", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
            if (s.description.isNotBlank()) Text(s.description, style = MaterialTheme.typography.bodySmall, color = c.textMuted, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Box { NsIconButton(Ic.Menu, "Actions for ${s.name}", { menu = true })
            DropdownMenu(menu, { menu = false }, containerColor = c.surface) {
                DropdownMenuItem({ Text("Rename / describe", color = c.text) }, { menu = false; onRename() })
                DropdownMenuItem({ Text("Duplicate", color = c.text) }, { menu = false; vm.duplicateWorkspace(s.id) })
                DropdownMenuItem({ Text(if (s.archived) "Unarchive" else "Archive", color = c.text) }, { menu = false; vm.setArchived(s.id, !s.archived) })
                DropdownMenuItem({ Text("Delete…", color = c.danger) }, { menu = false; onDelete() })
            } }
    }
}

@Composable
private fun Thumb(vm: AppViewModel, s: WorkspaceSummary, modifier: Modifier) {
    val c = LocalNs.current
    val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, s.id, s.updatedAt, vm.thumbVersion) {
        value = withContext(Dispatchers.IO) { vm.thumbFile(s.id).takeIf { it.exists() }?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath)?.asImageBitmap() }.getOrNull() } }
    }
    Box(modifier.background(c.bgTop), contentAlignment = Alignment.Center) {
        bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: NsIcon(if (s.kind == WorkspaceKind.MINDMAP) Ic.Tree else Ic.Layers, c.textMuted, 28.dp)
    }
}

@Composable
fun NewWorkspaceDialog(onDismiss: () -> Unit, onCreate: (String, WorkspaceKind) -> Unit) {
    val c = LocalNs.current
    var name by remember { mutableStateOf("") }; var kind by remember { mutableStateOf(WorkspaceKind.CANVAS) }
    AlertDialog(onDismiss, containerColor = c.surface, title = { Text("New workspace", color = c.text) }, text = {
        Column {
            OutlinedTextField(name, { name = it.take(60) }, label = { Text("Name") }, singleLine = true, colors = nsFieldColors(), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { NsChip("Free canvas", kind == WorkspaceKind.CANVAS, { kind = WorkspaceKind.CANVAS }, icon = Ic.Layers); NsChip("Mind map", kind == WorkspaceKind.MINDMAP, { kind = WorkspaceKind.MINDMAP }, icon = Ic.Tree) }
            Text(if (kind == WorkspaceKind.MINDMAP) "Starts with a central idea; add branches and let auto-layout arrange them." else "An empty infinite canvas for notes and connections.", style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(top = 8.dp))
        }
    }, confirmButton = { TextButton({ onCreate(name.trim().ifBlank { if (kind == WorkspaceKind.MINDMAP) "New mind map" else "New workspace" }, kind) }) { Text("Create") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}

@Composable
fun RenameDialog(name: String, description: String, onDismiss: () -> Unit, onOk: (String, String) -> Unit) {
    val c = LocalNs.current; var n by remember { mutableStateOf(name) }; var d by remember { mutableStateOf(description) }
    AlertDialog(onDismiss, containerColor = c.surface, title = { Text("Rename workspace", color = c.text) }, text = {
        Column { OutlinedTextField(n, { n = it.take(60) }, label = { Text("Name") }, singleLine = true, colors = nsFieldColors(), modifier = Modifier.fillMaxWidth()); Spacer(Modifier.height(10.dp))
            OutlinedTextField(d, { d = it.take(300) }, label = { Text("Description") }, colors = nsFieldColors(), minLines = 2, modifier = Modifier.fillMaxWidth()) }
    }, confirmButton = { TextButton({ onOk(n, d) }, enabled = n.isNotBlank()) { Text("Save") } }, dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}

@Composable
fun TrashSheet(vm: AppViewModel) {
    val c = LocalNs.current
    var items by remember { mutableStateOf(vm.trashed()) }
    Sheet({ vm.overlay = Overlay.Switcher }) {
        Text("Recently deleted", style = MaterialTheme.typography.titleLarge, color = c.text)
        Text("Workspaces stay here for 30 days before being erased.", style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(vertical = 6.dp))
        if (items.isEmpty()) Text("Nothing here.", color = c.textMuted, modifier = Modifier.padding(vertical = 24.dp))
        for (t in items) Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(t.name, color = c.text, style = MaterialTheme.typography.titleMedium); Text("${t.noteCount} notes · deleted ${relativeTime(t.deletedAt)}", style = MaterialTheme.typography.labelSmall, color = c.textMuted) }
            NsButton("Restore", { vm.restore(t); items = items - t }, primary = false)
        }
    }
}

@Composable
fun WorkspaceInfoSheet(vm: AppViewModel) {
    val c = LocalNs.current; val d = vm.doc ?: return; val ws = d.workspace
    Sheet({ vm.sealTyping(); vm.overlay = Overlay.None }) {
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Workspace", style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.weight(1f)); NsButton("Done", { vm.sealTyping(); vm.overlay = Overlay.None }, icon = Ic.Check) }
        Spacer(Modifier.height(10.dp))
        var name by remember(ws.id) { mutableStateOf(ws.name) }; var desc by remember(ws.id) { mutableStateOf(ws.description) }
        OutlinedTextField(name, { name = it.take(60); vm.edit("Rename workspace", "ws-name") { dd -> app.notesphere.core.doc.DocOps.renameWorkspace(dd, name, desc, System.currentTimeMillis()) } }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true, colors = nsFieldColors())
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(desc, { desc = it.take(300); vm.edit("Edit description", "ws-name") { dd -> app.notesphere.core.doc.DocOps.renameWorkspace(dd, name.ifBlank { dd.workspace.name }, desc, System.currentTimeMillis()) } }, Modifier.fillMaxWidth(), label = { Text("Description") }, colors = nsFieldColors(), minLines = 2)
        Spacer(Modifier.height(12.dp)); SectionTitle("Canvas background")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (b in BackgroundType.values()) NsChip(b.label, ws.background == b, { vm.setBackground(b) }) }
        Spacer(Modifier.height(12.dp)); SectionTitle("Tags in this workspace")
        if (d.allTags.isEmpty()) Text("None yet — add tags to notes from the note editor.", style = MaterialTheme.typography.bodySmall, color = c.textMuted) else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (t in d.allTags) NsChip("#$t", false, { vm.overlay = Overlay.None; vm.openSearch(); vm.setQuery(t) }) }
        Spacer(Modifier.height(12.dp))
        Text("${d.notes.size} notes · ${d.connections.size} connections · ${if (ws.kind == WorkspaceKind.MINDMAP) "mind map" else "free canvas"}", style = MaterialTheme.typography.bodyMedium, color = c.text)
        Text("Created ${fullTime(ws.createdAt)} · edited ${fullTime(ws.updatedAt)} · opened ${relativeTime(ws.lastOpenedAt)}", style = MaterialTheme.typography.labelSmall, color = c.textMuted, modifier = Modifier.padding(top = 4.dp))
    }
}
