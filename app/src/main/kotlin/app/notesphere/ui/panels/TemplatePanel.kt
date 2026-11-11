package app.notesphere.ui.panels

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.notesphere.core.model.WorkspaceKind
import app.notesphere.core.templates.Template
import app.notesphere.core.templates.Templates
import app.notesphere.ui.*
import app.notesphere.ui.canvas.DocIndex
import app.notesphere.ui.theme.LocalNs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun TemplateGallery(vm: AppViewModel) {
    val c = LocalNs.current
    Column(Modifier.fillMaxSize().consumeTouches().background(c.bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            NsIconButton(Ic.Back, "Close templates", { vm.overlay = Overlay.None })
            Column(Modifier.padding(start = 4.dp)) { Text("Templates", style = MaterialTheme.typography.titleLarge, color = c.text); Text("Each one creates a real, editable workspace.", style = MaterialTheme.typography.bodySmall, color = c.textMuted) }
        }
        LazyVerticalGrid(GridCells.Adaptive(168.dp), contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(Templates.all, key = { it.id }) { t -> TemplateCard(vm, t) }
        }
    }
}

@Composable
private fun TemplateCard(vm: AppViewModel, t: Template) {
    val c = LocalNs.current; val shape = RoundedCornerShape(18.dp)
    val preview by produceState<ImageBitmap?>(null, t.id, c.dark) { value = withContext(Dispatchers.Default) { runCatching { vm.renderBitmap(DocIndex.build(t.build(System.currentTimeMillis())), c, 360, 240, 20f) }.getOrNull() } }
    Column(Modifier.clip(shape).background(c.surface).border(1.dp, c.outline.copy(alpha = 0.6f), shape).clickable { vm.createFromTemplate(t) }.semantics { contentDescription = "Template ${t.name}. ${t.description}" }) {
        Box(Modifier.fillMaxWidth().height(112.dp).background(c.bgTop), contentAlignment = Alignment.Center) {
            preview?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = c.accent)
        }
        Column(Modifier.padding(12.dp)) {
            Text(t.name, style = MaterialTheme.typography.titleMedium, color = c.text, maxLines = 1)
            Text(t.description, style = MaterialTheme.typography.bodySmall, color = c.textMuted, maxLines = 2, modifier = Modifier.padding(vertical = 3.dp))
            Text(t.category + if (t.kind == WorkspaceKind.MINDMAP) " · mind map" else "", style = MaterialTheme.typography.labelSmall, color = c.accent)
        }
    }
}
