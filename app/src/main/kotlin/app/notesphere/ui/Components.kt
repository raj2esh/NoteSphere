package app.notesphere.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.notesphere.ui.theme.LocalNs

/** Floating glass surface used by every control that sits on the canvas (keeps the canvas visually dominant). */
@Composable
fun Glass(modifier: Modifier = Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(24.dp), content: @Composable () -> Unit) {
    val c = LocalNs.current
    Box(modifier.shadow(if (c.dark) 0.dp else 6.dp, shape, clip = false, ambientColor = c.shadow, spotColor = c.shadow).clip(shape).background(c.surface.copy(alpha = 0.94f)).border(1.dp, c.outline.copy(alpha = if (c.dark) 0.9f else 0.7f), shape)) { content() }
}

@Composable
fun NsIconButton(ic: Ic, desc: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, tint: Color = LocalNs.current.text, size: Int = 22) {
    Box(modifier.size(48.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = desc }, contentAlignment = Alignment.Center) {
        NsIcon(ic, if (enabled) tint else tint.copy(alpha = 0.35f), size.dp)
    }
}

@Composable
fun NsChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: Ic? = null, enabled: Boolean = true) {
    val c = LocalNs.current; val shape = RoundedCornerShape(20.dp)
    Row(modifier.heightIn(min = 40.dp).clip(shape).background(if (selected) c.accent.copy(alpha = 0.18f) else c.surfaceHigh.copy(alpha = 0.7f)).border(1.dp, if (selected) c.accent else c.outline.copy(alpha = 0.6f), shape)
        .alpha(if (enabled) 1f else 0.4f).clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { this.selected = selected }.padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { NsIcon(icon, if (selected) c.accent else c.text, 18.dp); Spacer(Modifier.width(6.dp)) }
        Text(text, style = MaterialTheme.typography.labelMedium, color = if (selected) c.accent else c.text, maxLines = 1)
    }
}

@Composable
fun NsButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = true, icon: Ic? = null, enabled: Boolean = true, danger: Boolean = false) {
    val c = LocalNs.current; val shape = RoundedCornerShape(24.dp)
    val bg = if (danger) c.danger.copy(alpha = 0.15f) else if (primary) c.accent else c.surfaceHigh; val fg = if (danger) c.danger else if (primary) c.onAccent else c.text
    Row(modifier.heightIn(min = 48.dp).clip(shape).background(bg).then(if (!primary) Modifier.border(1.dp, c.outline, shape) else Modifier).alpha(if (enabled) 1f else 0.4f)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        if (icon != null) { NsIcon(icon, fg, 18.dp); Spacer(Modifier.width(8.dp)) }
        Text(text, color = fg, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) = Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = LocalNs.current.textMuted, modifier = modifier.padding(horizontal = 4.dp, vertical = 6.dp))

@Composable
fun Swatches(selected: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = LocalNs.current
    Row(modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (i in 0 until 8) {
            val sel = i == selected
            Box(Modifier.size(44.dp).clip(CircleShape).background(c.fill(i)).border(if (sel) 3.dp else 2.dp, if (sel) c.accent else c.stroke(i), CircleShape)
                .clickable(role = Role.RadioButton) { onPick(i) }.semantics { contentDescription = "Colour ${app.notesphere.ui.theme.NsColors.colorNames[i]}${if (sel) ", selected" else ""}" }, contentAlignment = Alignment.Center) {
                if (sel) NsIcon(Ic.Check, c.accent, 18.dp) else if (i == 0) Box(Modifier.size(2.dp).background(c.stroke(i), CircleShape))
            }
        }
    }
}

/** Full-screen overlays must swallow touches so they don't reach the canvas underneath. */
fun Modifier.consumeTouches(): Modifier = this.then(Modifier.pointerInput(Unit) { awaitPointerEventScope { while (true) { awaitPointerEvent().changes.forEach { it.consume() } } } })
