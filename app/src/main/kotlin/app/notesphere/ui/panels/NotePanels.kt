package app.notesphere.ui.panels

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.notesphere.core.graph.GraphOps
import app.notesphere.core.model.*
import app.notesphere.core.text.RichText
import app.notesphere.ui.*
import app.notesphere.ui.theme.LocalNs

@Composable
fun NoteEditorSheet(vm: AppViewModel, noteId: String, actions: Actions) {
    val c = LocalNs.current
    val note = vm.doc?.note(noteId)
    if (note == null) { LaunchedEffect(Unit) { vm.overlay = Overlay.None }; return }
    val close = { vm.sealTyping(); vm.overlay = Overlay.None }
    Sheet(close) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Edit ${note.type.label.lowercase()}", style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.weight(1f))
            NsButton("Done", close, icon = Ic.Check)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (t in NoteType.values()) NsChip(t.label, note.type == t, { vm.convertType(noteId, t) }, icon = iconFor(t))
        }
        Spacer(Modifier.height(12.dp))
        var title by remember(noteId) { mutableStateOf(TextFieldValue(note.title)) }
        OutlinedTextField(title, { title = it; vm.updateNote(noteId) { n -> n.copy(title = it.text) } }, Modifier.fillMaxWidth(), label = { Text(if (note.type == NoteType.QUOTE) "Author / source" else "Title") }, colors = nsFieldColors(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), singleLine = note.type == NoteType.HEADING, minLines = 1, maxLines = 3)
        Spacer(Modifier.height(10.dp))
        when (note.type) {
            NoteType.HEADING -> Text("Headings show just their title. Resize the note to change how much space it takes.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            NoteType.CHECKLIST -> ChecklistEditor(vm, note)
            NoteType.IMAGE -> ImageSection(vm, note, actions)
            NoteType.LINK -> LinkSection(vm, note, actions)
            else -> {
                if (note.type == NoteType.TASK) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) { Text("Completed", Modifier.weight(1f), color = c.text); Switch(note.done, { vm.toggleDone(noteId) }) }
                var content by remember(noteId) { mutableStateOf(TextFieldValue(note.content)) }
                val code = note.type == NoteType.CODE
                if (note.type == NoteType.TEXT || note.type == NoteType.QUOTE) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                    for ((label, mark) in listOf("B" to "**", "I" to "*", "S" to "~~", "</>" to "`")) NsChip(label, false, {
                        val (t, s, e) = RichText.toggle(content.text, content.selection.min, content.selection.max, mark); content = TextFieldValue(t, TextRange(s, e)); vm.updateNote(noteId) { n -> n.copy(content = t) } })
                    Text("Format selected text", style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.align(Alignment.CenterVertically))
                }
                if (code) OutlinedTextField(note.language.orEmpty(), { l -> vm.updateNote(noteId, key = "lang:$noteId") { n -> n.copy(language = l.take(16)) } }, Modifier.fillMaxWidth().padding(bottom = 8.dp), label = { Text("Language") }, singleLine = true, colors = nsFieldColors())
                OutlinedTextField(content, { content = it; vm.updateNote(noteId) { n -> n.copy(content = it.text) } }, Modifier.fillMaxWidth().heightIn(min = 140.dp),
                    label = { Text(if (code) "Code" else if (note.type == NoteType.QUOTE) "Quote" else if (note.type == NoteType.TASK) "Details (optional)" else "Note") }, colors = nsFieldColors(), textStyle = if (code) androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, color = c.text) else androidx.compose.ui.text.TextStyle(color = c.text),
                    keyboardOptions = KeyboardOptions(capitalization = if (code) KeyboardCapitalization.None else KeyboardCapitalization.Sentences), minLines = 4)
            }
        }
        Spacer(Modifier.height(14.dp)); SectionTitle("Tags")
        TagsEditor(vm, note)
        Spacer(Modifier.height(10.dp)); SectionTitle("Colour")
        Swatches(note.color, { col -> vm.updateNote(noteId, "Change colour", null) { it.copy(color = col) } })
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) { Text("Pin to top", Modifier.weight(1f), color = c.text); Switch(note.pinned, { vm.updateNote(noteId, "Pin", null) { n -> n.copy(pinned = it) } }) }
        Spacer(Modifier.height(8.dp))
        Text("Created ${fullTime(note.createdAt)} · edited ${fullTime(note.updatedAt)}", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NsButton("Duplicate", { vm.select(setOf(noteId)); vm.duplicateSelected(); close() }, primary = false, icon = Ic.Copy)
            NsButton("Delete note", { vm.select(setOf(noteId)); vm.deleteSelected(); vm.overlay = Overlay.None }, primary = false, icon = Ic.Trash, danger = true)
        }
    }
}

@Composable
private fun TagsEditor(vm: AppViewModel, note: Note) {
    val c = LocalNs.current
    var input by remember(note.id) { mutableStateOf("") }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (t in note.tags) NsChip("#$t  ✕", true, { vm.removeTag(note.id, t) }) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
        OutlinedTextField(input, { input = it.replace(",", "").replace(" ", "") }, Modifier.weight(1f), label = { Text("Add tag") }, singleLine = true, colors = nsFieldColors(), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None))
        Spacer(Modifier.width(8.dp)); NsButton("Add", { vm.addTag(note.id, input); input = "" }, primary = false, enabled = input.isNotBlank())
    }
}

@Composable
private fun ChecklistEditor(vm: AppViewModel, note: Note) {
    val c = LocalNs.current
    SectionTitle("Items")
    for (item in note.checklist) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(item.done, { vm.toggleCheck(note.id, item.id) })
            var t by remember(item.id) { mutableStateOf(item.text) }
            OutlinedTextField(t, { t = it; vm.updateNote(note.id) { n -> n.copy(checklist = n.checklist.map { x -> if (x.id == item.id) x.copy(text = it) else x }) } }, Modifier.weight(1f), singleLine = true, colors = nsFieldColors())
            NsIconButton(Ic.Close, "Remove item ${item.text}", { vm.updateNote(note.id, "Remove item", null) { n -> n.copy(checklist = n.checklist.filterNot { x -> x.id == item.id }) } })
        }
    }
    NsButton("Add item", { vm.updateNote(note.id, "Add item", null) { n -> n.copy(checklist = n.checklist + CheckItem(newId(), ""), height = maxOf(n.height, 70f + (n.checklist.size + 1) * 22f)) } }, primary = false, icon = Ic.Plus, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun ImageSection(vm: AppViewModel, note: Note, actions: Actions) {
    val c = LocalNs.current
    SectionTitle("Image")
    Text(note.attachmentName ?: if (note.attachmentUri == null) "No image attached." else "Attached image", style = MaterialTheme.typography.bodyMedium, color = c.text)
    Text("Images are referenced from where they are (no copy) whenever the picker allows lasting access.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
        NsButton(if (note.attachmentUri == null) "Choose image" else "Replace image", { actions.pickImageFor(note.id) }, icon = Ic.Image)
        if (note.attachmentUri != null) NsButton("Remove", { vm.updateNote(note.id, "Remove image", null) { n -> n.copy(attachmentUri = null, attachmentName = null) } }, primary = false, danger = true, icon = Ic.Trash)
    }
    var cap by remember(note.id) { mutableStateOf(note.content) }
    OutlinedTextField(cap, { cap = it; vm.updateNote(note.id) { n -> n.copy(content = it) } }, Modifier.fillMaxWidth().padding(top = 10.dp), label = { Text("Description (searchable)") }, colors = nsFieldColors(), minLines = 2)
}

@Composable
private fun LinkSection(vm: AppViewModel, note: Note, actions: Actions) {
    val c = LocalNs.current
    SectionTitle("Link or file")
    var url by remember(note.id) { mutableStateOf(note.attachmentUri.orEmpty()) }
    OutlinedTextField(url, { url = it.trim(); vm.updateNote(note.id) { n -> n.copy(attachmentUri = url.ifBlank { null }) } }, Modifier.fillMaxWidth(), label = { Text("Web address (https://…)") }, singleLine = true, colors = nsFieldColors(), keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri))
    val bad = url.isNotBlank() && !(url.startsWith("http://") || url.startsWith("https://") || url.startsWith("content://") || url.startsWith("file://"))
    if (bad) Text("Start with https:// or choose a file below.", style = MaterialTheme.typography.bodySmall, color = c.danger, modifier = Modifier.padding(top = 4.dp))
    note.attachmentName?.let { Text("File: $it", style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(top = 4.dp)) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
        NsButton("Open", { actions.openUrl(url) }, primary = false, enabled = url.isNotBlank() && !bad, icon = Ic.LinkNote)
        NsButton("Attach file", { actions.pickFileFor(note.id) }, primary = false, icon = Ic.Folder)
    }
    var cap by remember(note.id) { mutableStateOf(note.content) }
    OutlinedTextField(cap, { cap = it; vm.updateNote(note.id) { n -> n.copy(content = it) } }, Modifier.fillMaxWidth().padding(top = 10.dp), label = { Text("Notes about this link") }, colors = nsFieldColors(), minLines = 2)
}

@Composable
fun ConnectionEditorSheet(vm: AppViewModel, connId: String) {
    val c = LocalNs.current; val d = vm.doc
    val cn = d?.connection(connId)
    if (cn == null || d == null) { LaunchedEffect(Unit) { vm.overlay = Overlay.None }; return }
    val a = d.note(cn.sourceNoteId); val b = d.note(cn.targetNoteId)
    val close = { vm.sealTyping(); vm.overlay = Overlay.None }
    Sheet(close) {
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Connection", style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.weight(1f)); NsButton("Done", close, icon = Ic.Check) }
        Text("${a?.title?.ifBlank { a.type.label } ?: "?"}  ${if (cn.directed) "→" else "—"}  ${b?.title?.ifBlank { b.type.label } ?: "?"}", style = MaterialTheme.typography.bodyLarge, color = c.textMuted, modifier = Modifier.padding(vertical = 6.dp))
        SectionTitle("Relationship")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (t in RelationType.values()) NsChip(t.label, cn.relationType == t, {
                if (t == RelationType.PARENT_OF && cn.relationType != t) { val ok = GraphOps.canConnect(d.copy(connections = d.connections.filterNot { it.id == connId }), cn.sourceNoteId, cn.targetNoteId, t); if (ok is app.notesphere.core.graph.ConnectCheck.Rejected) { vm.messages.tryEmit(Msg(ok.reason)); return@NsChip } }
                if (t != cn.relationType && d.connections.any { it.id != connId && it.sourceNoteId == cn.sourceNoteId && it.targetNoteId == cn.targetNoteId && it.relationType == t }) { vm.messages.tryEmit(Msg("These notes already have a “${t.label}” connection.")); return@NsChip }
                vm.updateConnection(connId) { it.copy(relationType = t, directed = t.directedByDefault) } })
        }
        Spacer(Modifier.height(10.dp))
        var label by remember(connId) { mutableStateOf(cn.label) }
        OutlinedTextField(label, { label = it; vm.updateConnection(connId, "label:$connId") { c2 -> c2.copy(label = it) } }, Modifier.fillMaxWidth(), label = { Text(if (cn.relationType == RelationType.CUSTOM) "Custom relationship label" else "Label (optional)") }, singleLine = true, colors = nsFieldColors())
        Spacer(Modifier.height(10.dp)); SectionTitle("Line style")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (s in LineStyle.values()) NsChip(s.label, cn.style == s, { vm.updateConnection(connId) { it.copy(style = s) } }) }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) { Text("Directional (arrowhead)", Modifier.weight(1f), color = c.text); Switch(cn.directed, { vm.updateConnection(connId) { x -> x.copy(directed = it) } }) }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NsButton("Reverse", { vm.reverseConnection(connId) }, primary = false, icon = Ic.Reverse)
            NsButton("Delete", { vm.deleteConnection(connId); vm.overlay = Overlay.None }, primary = false, icon = Ic.Trash, danger = true)
        }
    }
}
