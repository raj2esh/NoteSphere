package app.notesphere.ui.panels

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.notesphere.core.model.NoteType
import app.notesphere.core.search.HitKind
import app.notesphere.core.search.SearchHit
import app.notesphere.ui.*
import app.notesphere.ui.theme.LocalNs

private fun highlighted(text: String, ranges: List<IntRange>, hl: androidx.compose.ui.graphics.Color) = buildAnnotatedString {
    var pos = 0
    for (r in ranges.sortedBy { it.first }) {
        if (r.first < pos || r.last >= text.length) continue
        append(text.substring(pos, r.first)); withStyle(SpanStyle(background = hl.copy(alpha = 0.35f), fontWeight = FontWeight.Bold)) { append(text.substring(r.first, r.last + 1)) }; pos = r.last + 1
    }
    append(text.substring(pos))
}

@Composable
fun SearchOverlay(vm: AppViewModel) {
    val c = LocalNs.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val settings by vm.settings.collectAsState()
    val f = vm.searchFilters
    Column(Modifier.fillMaxSize().consumeTouches().background(c.bg).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            NsIconButton(Ic.Back, "Close search", { vm.overlay = Overlay.None })
            OutlinedTextField(vm.searchQuery, { vm.setQuery(it) }, Modifier.weight(1f).focusRequester(focus), placeholder = { Text("Search notes, tags, workspaces, links") }, singleLine = true, colors = nsFieldColors(),
                shape = RoundedCornerShape(26.dp), leadingIcon = { NsIcon(Ic.Search, c.textMuted, 20.dp) }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                trailingIcon = { if (vm.searchQuery.isNotEmpty()) NsIconButton(Ic.Close, "Clear search", { vm.setQuery("") }) })
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NsChip("This workspace", f.workspaceId != null, { vm.setFilters(f.copy(workspaceId = if (f.workspaceId == null) vm.doc?.workspace?.id else null)) }, icon = Ic.Layers)
            for (t in listOf(NoteType.TEXT, NoteType.CHECKLIST, NoteType.TASK, NoteType.CODE, NoteType.QUOTE, NoteType.IMAGE, NoteType.LINK, NoteType.HEADING)) NsChip(t.label, t in f.types, { vm.setFilters(f.copy(types = if (t in f.types) f.types - t else f.types + t)) }, icon = iconFor(t))
            for (tag in vm.searchTags.take(12)) NsChip("#$tag", f.tag == tag, { vm.setFilters(f.copy(tag = if (f.tag == tag) null else tag)) })
            NsChip("Archived", f.includeArchived, { vm.setFilters(f.copy(includeArchived = !f.includeArchived)) }, icon = Ic.Archive)
        }
        Spacer(Modifier.height(8.dp))
        if (vm.searchQuery.isBlank()) {
            Column(Modifier.padding(16.dp)) {
                if (settings.recentSearches.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) { SectionTitle("Recent searches", Modifier.weight(1f)); TextButton({ vm.clearRecent() }) { Text("Clear") } }
                    for (r in settings.recentSearches) Row(Modifier.fillMaxWidth().clickable { vm.setQuery(r) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) { NsIcon(Ic.Search, c.textMuted, 18.dp); Spacer(Modifier.width(12.dp)); Text(r, color = c.text) }
                } else Text("Type to search across every workspace. Matches are highlighted and tapping one jumps to that note on its canvas.", color = c.textMuted, style = MaterialTheme.typography.bodyMedium)
            }
        } else if (vm.searchResults.isEmpty() && !vm.searching) {
            Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text("No matches", style = MaterialTheme.typography.titleLarge, color = c.text); Text("Try fewer words or clear the filters.", color = c.textMuted) }
        } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
            item { Text("${vm.searchResults.size} result${if (vm.searchResults.size == 1) "" else "s"}", style = MaterialTheme.typography.labelSmall, color = c.textMuted, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)) }
            items(vm.searchResults, key = { it.kind.name + it.workspaceId + (it.noteId ?: "") + (it.connectionId ?: "") }) { h -> HitRow(vm, h) }
        }
    }
}

@Composable
private fun HitRow(vm: AppViewModel, h: SearchHit) {
    val c = LocalNs.current; val shape = RoundedCornerShape(14.dp)
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(shape).background(c.surface).border(1.dp, c.outline.copy(alpha = 0.5f), shape).clickable { vm.openHit(h) }.padding(12.dp)
        .semantics { contentDescription = "${h.kind.name.lowercase()} ${h.title} in ${h.workspaceName}" }, verticalAlignment = Alignment.Top) {
        NsIcon(when (h.kind) { HitKind.WORKSPACE -> Ic.Layers; HitKind.CONNECTION -> Ic.Link; HitKind.NOTE -> h.noteType?.let { iconFor(it) } ?: Ic.Text }, c.accent, 22.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(highlighted(h.title, if (h.field == "title" || h.field == "workspace" || h.field == "connection") h.matches else emptyList(), c.accent), color = c.text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (h.snippet.isNotBlank()) Text(highlighted(h.snippet, if (h.field != "title" && h.field != "workspace" && h.field != "connection") h.matches else emptyList(), c.accent), color = c.textMuted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text("${h.workspaceName} · ${h.field}", style = MaterialTheme.typography.labelSmall, color = c.textMuted, modifier = Modifier.padding(top = 2.dp))
        }
    }
}
