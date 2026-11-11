package app.notesphere.ui.panels

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.notesphere.ui.theme.LocalNs

/** Callbacks into the Activity (system pickers, share sheet, VIEW intents) so panels stay free of Android plumbing. */
class Actions(
    val pickImageFor: (noteId: String?) -> Unit, val pickFileFor: (noteId: String) -> Unit, val importWorkspace: () -> Unit,
    val saveExport: (kind: ExportKind) -> Unit, val shareExport: (kind: ExportKind) -> Unit, val openUrl: (String) -> Unit,
)
enum class ExportKind(val label: String, val ext: String, val mime: String) {
    JSON("Workspace file (JSON)", "json", "application/json"), MARKDOWN("Text / Markdown", "md", "text/markdown"), PNG("Image (PNG)", "png", "image/png")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalNs.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface, contentColor = c.text,
        dragHandle = { BottomSheetDefaults.DragHandle(color = c.outline) }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 18.dp).imePadding().navigationBarsPadding().verticalScroll(rememberScrollState()), content = content)
    }
}

@Composable
fun nsFieldColors() = LocalNs.current.let { c ->
    OutlinedTextFieldDefaults.colors(focusedTextColor = c.text, unfocusedTextColor = c.text, focusedBorderColor = c.accent, unfocusedBorderColor = c.outline, focusedLabelColor = c.accent, unfocusedLabelColor = c.textMuted,
        cursorColor = c.accent, focusedContainerColor = c.surfaceHigh.copy(alpha = 0.35f), unfocusedContainerColor = c.surfaceHigh.copy(alpha = 0.2f), focusedPlaceholderColor = c.textMuted, unfocusedPlaceholderColor = c.textMuted)
}

fun relativeTime(ts: Long, now: Long = System.currentTimeMillis()): String {
    if (ts <= 0) return "never"
    val d = now - ts
    return when { d < 60_000 -> "just now"; d < 3_600_000 -> "${d / 60_000} min ago"; d < 86_400_000 -> "${d / 3_600_000} h ago"; d < 7 * 86_400_000L -> "${d / 86_400_000} d ago"
        else -> java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(ts)) }
}
fun fullTime(ts: Long): String = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(ts))
