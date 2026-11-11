package app.notesphere.ui.canvas

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import app.notesphere.core.canvas.*
import app.notesphere.core.graph.MindMap
import app.notesphere.core.model.*
import app.notesphere.core.text.RichText
import app.notesphere.core.text.SpanStyle as RtStyle
import app.notesphere.ui.theme.NsColors
import app.notesphere.ui.theme.NsFonts
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Everything the renderer needs for one frame. Units: the camera is in dp; world units are dp at scale 1. */
class RenderInput(
    val index: DocIndex, val camera: Camera, val density: Float, val colors: NsColors, val measurer: TextMeasurer, val images: ImageStore?,
    val selection: Set<String> = emptySet(), val selectedConnection: String? = null, val dragged: Set<String> = emptySet(),
    val showHandles: Boolean = true, val connectFrom: String? = null, val connectPointer: Vec? = null, val connectTarget: String? = null,
    /** Graph explorer: notes/edges to keep bright (null = no dimming). */
    val spotlightNotes: Set<String>? = null, val spotlightEdges: Set<String> = emptySet(), val pathEdges: Set<String> = emptySet(), val focusId: String? = null,
    val pulseId: String? = null, val pulse: Float = 0f, val reparentTarget: String? = null, val marquee: Rect? = null, val exporting: Boolean = false,
    val multiSelect: Boolean = false,
)

object CanvasRenderer {
    // ---------------------------------------------------------------- frame
    fun DrawScope.drawWorkspace(inp: RenderInput) {
        val c = inp.colors; val cam = inp.camera; val d = inp.density; val doc = inp.index.doc
        val w = size.width; val h = size.height
        drawRect(Brush.verticalGradient(listOf(c.bgTop, c.bg)), size = size)
        drawGrid(doc.workspace.background, doc.workspace.settings.gridSize, cam, d, c)
        val s = cam.scale * d
        val view = Rect(-cam.tx * d / s, -cam.ty * d / s, (w - cam.tx * d) / s, (h - cam.ty * d) / s)
        withTransform({ translate(cam.tx * d, cam.ty * d); scale(s, s, Offset.Zero) }) {
            val dpw = 1f / cam.scale          // one dp in world units
            val visible = inp.index.visible(view, inp.dragged)
            drawGroups(inp, visible, dpw)
            drawConnections(inp, view, dpw)
            for (n in visible) drawNote(inp, n, dpw)
            if (!inp.exporting) drawOverlays(inp, dpw)
        }
        inp.marquee?.let { m ->
            drawRect(c.accent.copy(alpha = 0.12f), Offset(m.left, m.top), Size(m.width, m.height))
            drawRect(c.accent, Offset(m.left, m.top), Size(m.width, m.height), style = Stroke(1.5f * d, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
        }
    }

    private fun DrawScope.drawGrid(bg: BackgroundType, grid: Float, cam: Camera, d: Float, c: NsColors) {
        if (bg == BackgroundType.PLAIN) return
        var step = grid * cam.scale * d
        if (step < 6f) return
        while (step < 14f * d) step *= 2f
        val ox = ((cam.tx * d) % step + step) % step; val oy = ((cam.ty * d) % step + step) % step
        val big = step * 4
        val bx = ((cam.tx * d) % big + big) % big; val by = ((cam.ty * d) % big + big) % big
        when (bg) {
            BackgroundType.DOTS -> {
                val pts = ArrayList<Offset>(); var x = ox
                while (x <= size.width) { var y = oy; while (y <= size.height) { pts.add(Offset(x, y)); y += step }; x += step }
                if (pts.size < 20_000) drawPoints(pts, PointMode.Points, c.grid.copy(alpha = c.grid.alpha * 1.6f), strokeWidth = max(1.6f, 1.4f * d), cap = StrokeCap.Round)
            }
            BackgroundType.LINES -> {
                var y = oy; while (y <= size.height) { drawLine(c.grid, Offset(0f, y), Offset(size.width, y), 1f); y += step }
                y = by; while (y <= size.height) { drawLine(c.gridStrong, Offset(0f, y), Offset(size.width, y), 1.2f); y += big }
            }
            BackgroundType.SQUARES -> {
                var x = ox; while (x <= size.width) { drawLine(c.grid, Offset(x, 0f), Offset(x, size.height), 1f); x += step }
                var y = oy; while (y <= size.height) { drawLine(c.grid, Offset(0f, y), Offset(size.width, y), 1f); y += step }
                x = bx; while (x <= size.width) { drawLine(c.gridStrong, Offset(x, 0f), Offset(x, size.height), 1.3f); x += big }
                y = by; while (y <= size.height) { drawLine(c.gridStrong, Offset(0f, y), Offset(size.width, y), 1.3f); y += big }
            }
            else -> {}
        }
    }

    // ---------------------------------------------------------------- groups
    private fun DrawScope.drawGroups(inp: RenderInput, visible: List<Note>, dpw: Float) {
        if (!inp.index.doc.workspace.settings.showGroups) return
        val groups = visible.filter { it.groupId != null }.groupBy { it.groupId!! }
        if (groups.isEmpty()) return
        val c = inp.colors
        for ((gid, _) in groups) {
            val all = inp.index.doc.notes.filter { it.groupId == gid && it.id !in inp.index.hidden }
            val r = Rect.ofAll(all)?.inflate(14f) ?: continue
            val sel = all.any { it in inp.selection.let { s -> all.filter { n -> n.id in s } } }
            drawRoundRect(c.accent.copy(alpha = if (c.dark) 0.06f else 0.05f), Offset(r.left, r.top), Size(r.width, r.height), CornerRadius(22f))
            drawRoundRect(c.accent.copy(alpha = if (sel) 0.8f else 0.35f), Offset(r.left, r.top), Size(r.width, r.height), CornerRadius(22f), style = Stroke(1.5f * dpw, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f * dpw, 7f * dpw))))
        }
    }

    // ---------------------------------------------------------------- connections
    private fun relColor(c: NsColors, t: RelationType): Color = when (t) {
        RelationType.CONTRADICTS -> if (c.dark) Color(0xFFFF7A8A) else Color(0xFFC0392B)
        RelationType.SUPPORTS -> if (c.dark) Color(0xFF52D68A) else Color(0xFF2E7D4F)
        RelationType.DEPENDS_ON -> if (c.dark) Color(0xFFFFC857) else Color(0xFFB4700F)
        RelationType.REFERENCE_TO -> if (c.dark) Color(0xFFA78BFA) else Color(0xFF6B4FB0)
        else -> c.link
    }

    private fun DrawScope.drawConnections(inp: RenderInput, view: Rect, dpw: Float) {
        val doc = inp.index.doc; val c = inp.colors; val sc = 1f / dpw
        val steps = (6 + 12 * sc).toInt().coerceIn(6, 36)
        val spot = inp.spotlightNotes
        for (cn in doc.connections) {
            val a = inp.index.byId[cn.sourceNoteId] ?: continue; val b = inp.index.byId[cn.targetNoteId] ?: continue
            if (a.id in inp.index.hidden || b.id in inp.index.hidden) continue
            val ra = Rect.of(a); val rb = Rect.of(b)
            if (!ra.union(rb).intersects(view)) continue
            val line = ConnectionGeometry.polyline(ra, rb, cn.style, steps)
            val selected = cn.id == inp.selectedConnection
            val onPath = cn.id in inp.pathEdges
            val inSpot = spot == null || (cn.id in inp.spotlightEdges)
            val col0 = relColor(c, cn.relationType)
            val col = if (selected || onPath) c.accent else col0
            val alpha = if (inSpot) 1f else 0.12f
            val wpx = (if (selected || onPath) 3.6f else 2.2f) * dpw
            val path = Path().apply { moveTo(line[0].x, line[0].y); for (i in 1 until line.size) lineTo(line[i].x, line[i].y) }
            if (c.dark && (selected || onPath)) drawPath(path, col.copy(alpha = 0.25f * alpha), style = Stroke(wpx * 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            val dash = if (cn.style == LineStyle.DASHED) PathEffect.dashPathEffect(floatArrayOf(9f * dpw, 6f * dpw)) else null
            drawPath(path, col.copy(alpha = alpha), style = Stroke(wpx, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))
            if (cn.directed && line.size >= 2) arrow(line[line.size - 2], line.last(), col.copy(alpha = alpha), 11f * dpw)
            if (sc > 0.45f) {
                val label = cn.label.ifBlank { if (cn.relationType != RelationType.RELATED_TO && cn.relationType != RelationType.CUSTOM && sc > 0.7f) cn.relationType.label else "" }
                if (label.isNotBlank() && inSpot) {
                    val mid = ConnectionGeometry.midpoint(line)
                    val tl = txt(inp.measurer, label, 11f, c.text, FontWeight.Medium, NsFonts.body, 160f, 1)
                    val pw = tl.size.width + 14f; val ph = tl.size.height + 6f
                    drawRoundRect(c.surface.copy(alpha = 0.95f * alpha), Offset(mid.x - pw / 2, mid.y - ph / 2), Size(pw, ph), CornerRadius(ph / 2))
                    drawRoundRect(col.copy(alpha = alpha), Offset(mid.x - pw / 2, mid.y - ph / 2), Size(pw, ph), CornerRadius(ph / 2), style = Stroke(1.2f * dpw))
                    drawText(tl, topLeft = Offset(mid.x - tl.size.width / 2f, mid.y - tl.size.height / 2f))
                }
            }
        }
    }

    private fun DrawScope.arrow(from: Vec, to: Vec, color: Color, size: Float) {
        val ang = atan2(to.y - from.y, to.x - from.x)
        val p = Path().apply {
            moveTo(to.x, to.y)
            lineTo(to.x - size * cos(ang - 0.42f), to.y - size * sin(ang - 0.42f)); lineTo(to.x - size * cos(ang + 0.42f), to.y - size * sin(ang + 0.42f)); close()
        }
        drawPath(p, color)
    }

    // ---------------------------------------------------------------- text helpers
    private fun txt(tm: TextMeasurer, s: String, size: Float, color: Color, weight: FontWeight = FontWeight.Normal, family: FontFamily = NsFonts.body, maxW: Float, maxLines: Int,
                    italic: Boolean = false, deco: TextDecoration? = null): TextLayoutResult =
        tm.measure(AnnotatedString(s), TextStyle(color = color, fontSize = size.sp, fontWeight = weight, fontFamily = family, fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal, textDecoration = deco, lineHeight = (size * 1.28f).sp),
            overflow = TextOverflow.Ellipsis, maxLines = max(1, maxLines), constraints = Constraints(maxWidth = max(1, maxW.toInt())))

    private fun richString(src: String, color: Color, codeBg: Color): AnnotatedString {
        val p = RichText.parse(src)
        return buildAnnotatedString {
            append(p.text)
            for (sp in p.spans) addStyle(when (sp.style) {
                RtStyle.BOLD -> SpanStyle(fontWeight = FontWeight.Bold); RtStyle.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                RtStyle.STRIKE -> SpanStyle(textDecoration = TextDecoration.LineThrough); RtStyle.CODE -> SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg.copy(alpha = 0.25f))
            }, sp.start, sp.end)
        }
    }

    private fun DrawScope.drawLayout(tl: TextLayoutResult, x: Float, y: Float) = drawText(tl, topLeft = Offset(x, y))

    // ---------------------------------------------------------------- notes
    private fun cornerFor(n: Note, dark: Boolean): Float = when (n.type) {
        NoteType.HEADING -> min(n.height / 2f, if (dark) 30f else 14f)
        NoteType.CODE -> 6f; NoteType.QUOTE -> 10f; NoteType.LINK -> min(n.height / 2f, 26f)
        NoteType.TASK -> if (dark) 20f else 12f; else -> if (dark) 18f else 10f
    }

    private fun DrawScope.drawNote(inp: RenderInput, n: Note, dpw: Float) {
        val c = inp.colors; val sc = 1f / dpw
        val dim = inp.spotlightNotes != null && n.id !in inp.spotlightNotes
        val alpha = if (dim) 0.18f else 1f
        val sel = n.id in inp.selection
        val r = cornerFor(n, c.dark); val tl = Offset(n.x, n.y); val sz = Size(n.width, n.height)
        val stroke = if (n.type == NoteType.CODE) c.outline else c.stroke(n.color)
        val fill = if (n.type == NoteType.CODE) c.codeFill else c.fill(n.color)
        // far LOD: a plain block
        if (sc < 0.2f) { drawRoundRect(c.stroke(n.color).copy(alpha = 0.55f * alpha), tl, sz, CornerRadius(r)); return }
        // shadow / glow
        if (!c.dark && !dim && sc >= 0.3f) drawRoundRect(c.shadow.copy(alpha = 0.16f), Offset(n.x + 2.2f, n.y + 3.2f), sz, CornerRadius(r + 1f))
        if (c.dark && (sel || n.id == inp.focusId || n.id == inp.reparentTarget || n.id == inp.connectTarget)) for (i in 3 downTo 1) drawRoundRect(stroke.copy(alpha = 0.12f), Offset(n.x - i * 3f, n.y - i * 3f), Size(n.width + i * 6f, n.height + i * 6f), CornerRadius(r + i * 3f))
        drawRoundRect(fill.copy(alpha = alpha), tl, sz, CornerRadius(r))
        drawRoundRect(stroke.copy(alpha = alpha), tl, sz, CornerRadius(r), style = Stroke((if (c.dark) 1.6f else 1.3f) * dpw))
        val pulse = if (n.id == inp.pulseId) inp.pulse else 0f
        if (pulse > 0f) drawRoundRect(c.accent.copy(alpha = pulse * 0.9f), Offset(n.x - 6f * pulse, n.y - 6f * pulse), Size(n.width + 12f * pulse, n.height + 12f * pulse), CornerRadius(r + 6f), style = Stroke(4f * dpw))
        if (sc >= 0.4f) {
            if (n.type == NoteType.IMAGE) clipPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(n.x, n.y, n.right, n.bottom, CornerRadius(r))) }) { drawContent(inp, n, c, stroke, alpha, dpw) }
            else drawContent(inp, n, c, stroke, alpha, dpw)
        }
        if (n.id == inp.reparentTarget || n.id == inp.connectTarget) drawRoundRect(c.accent, tl, sz, CornerRadius(r), style = Stroke(3.5f * dpw))
        if (n.pinned && sc >= 0.3f) { val px = n.right - 12f; val py = n.y + 12f; drawCircle(c.accent.copy(alpha = alpha), 5f, Offset(px, py)); drawCircle(c.fill(0), 2f, Offset(px, py)) }
        // mind-map collapse badge
        val kids = inp.index.childCount[n.id] ?: 0
        if (kids > 0 && inp.index.doc.workspace.kind == WorkspaceKind.MINDMAP && sc >= 0.3f) {
            val bx = n.cx; val by = n.bottom + 11f
            drawCircle(c.surface, 10f, Offset(bx, by)); drawCircle(stroke, 10f, Offset(bx, by), style = Stroke(1.3f * dpw))
            val p = Path().apply { if (n.collapsed) { moveTo(bx - 3.5f, by - 4f); lineTo(bx + 4f, by); lineTo(bx - 3.5f, by + 4f) } else { moveTo(bx - 4f, by - 3f); lineTo(bx, by + 4f); lineTo(bx + 4f, by - 3f) } }
            drawPath(p, c.text, style = Stroke(1.8f * dpw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (n.collapsed) { val t = txt(inp.measurer, "$kids", 9f, c.textMuted, FontWeight.Bold, NsFonts.mono, 30f, 1); drawLayout(t, bx + 13f, by - t.size.height / 2f) }
        }
    }

    private fun DrawScope.drawContent(inp: RenderInput, n: Note, c: NsColors, stroke: Color, alpha: Float, dpw: Float) {
        val pad = 12f; val iw = n.width - pad * 2
        val ink = (if (n.type == NoteType.CODE) c.codeInk else c.noteInk).copy(alpha = alpha); val muted = (if (n.type == NoteType.CODE) c.codeInk else c.noteInkMuted).copy(alpha = alpha * 0.85f)
        val tm = inp.measurer
        when (n.type) {
            NoteType.HEADING -> {
                drawRect(stroke.copy(alpha = alpha), Offset(n.x, n.y), Size(7f, n.height))
                val t = txt(tm, n.title.ifBlank { "Heading" }, 21f, if (n.title.isBlank()) muted else ink, FontWeight.Bold, NsFonts.title, iw - 8f, max(1, ((n.height - 14f) / 27f).toInt()))
                drawLayout(t, n.x + pad + 8f, n.y + (n.height - t.size.height) / 2f)
            }
            NoteType.TASK -> {
                val cy = n.y + 28f; val cx = n.x + 26f
                drawCircle(if (n.done) c.ok.copy(alpha = alpha) else Color.Transparent, 11f, Offset(cx, cy))
                drawCircle(if (n.done) c.ok.copy(alpha = alpha) else stroke.copy(alpha = alpha), 11f, Offset(cx, cy), style = Stroke(2f * dpw))
                if (n.done) drawPath(Path().apply { moveTo(cx - 5f, cy); lineTo(cx - 1.5f, cy + 4f); lineTo(cx + 5.5f, cy - 4f) }, Color.White, style = Stroke(2.4f * dpw, cap = StrokeCap.Round, join = StrokeJoin.Round))
                val title = n.title.ifBlank { "Task" }
                val t = txt(tm, title, 15f, if (n.done) muted else ink, FontWeight.SemiBold, NsFonts.body, iw - 36f, 2, deco = if (n.done) TextDecoration.LineThrough else null)
                drawLayout(t, n.x + pad + 30f, n.y + 28f - min(t.size.height / 2f, 20f))
                var y = n.y + 28f + max(t.size.height / 2f, 12f) + 6f
                if (n.content.isNotBlank() && y < n.bottom - 14f) { val ct = txt(tm, RichText.strip(n.content), 12f, muted, maxW = iw, maxLines = max(1, ((n.bottom - y - 14f) / 15f).toInt())); drawLayout(ct, n.x + pad, y) }
                drawLayout(txt(tm, "TASK", 9f, muted, FontWeight.Bold, NsFonts.mono, 60f, 1), n.x + pad, n.bottom - 16f)
            }
            NoteType.CHECKLIST -> {
                var y = n.y + 10f
                if (n.title.isNotBlank()) { val t = txt(tm, n.title, 14.5f, ink, FontWeight.Bold, NsFonts.title, iw, 1); drawLayout(t, n.x + pad, y); y += t.size.height + 6f }
                val done = n.checklist.count { it.done }
                for (it in n.checklist) {
                    if (y + 16f > n.bottom - 4f) break
                    val bx = n.x + pad; drawRoundRect((if (it.done) c.ok else stroke).copy(alpha = alpha), Offset(bx, y + 1.5f), Size(13f, 13f), CornerRadius(3f), style = if (it.done) Fill else Stroke(1.6f * dpw))
                    if (it.done) drawPath(Path().apply { moveTo(bx + 3f, y + 8f); lineTo(bx + 5.8f, y + 11f); lineTo(bx + 10.5f, y + 5f) }, Color.White, style = Stroke(1.8f * dpw, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    val t = txt(tm, it.text.ifBlank { "…" }, 12.5f, if (it.done) muted else ink, maxW = iw - 22f, maxLines = 1, deco = if (it.done) TextDecoration.LineThrough else null)
                    drawLayout(t, bx + 20f, y); y += 19f
                }
                if (n.checklist.isNotEmpty()) { val t = txt(tm, "$done/${n.checklist.size}", 9f, muted, FontWeight.Bold, NsFonts.mono, 60f, 1); drawLayout(t, n.right - pad - t.size.width, n.bottom - 15f) }
            }
            NoteType.CODE -> {
                drawRect(Color.White.copy(alpha = 0.06f), Offset(n.x, n.y), Size(n.width, 20f))
                for (i in 0..2) drawCircle(listOf(Color(0xFFFF6B6B), Color(0xFFFFC857), Color(0xFF52D68A))[i].copy(alpha = 0.8f), 3.2f, Offset(n.x + 12f + i * 10f, n.y + 10f))
                val lang = (n.language ?: "code") + if (n.title.isNotBlank()) " · ${n.title}" else ""
                val lt = txt(tm, lang, 9.5f, muted, FontWeight.Medium, NsFonts.mono, iw - 40f, 1); drawLayout(lt, n.right - pad - lt.size.width, n.y + 10f - lt.size.height / 2f)
                val t = txt(tm, n.content.ifBlank { "// code…" }, 12f, if (n.content.isBlank()) muted else ink, family = NsFonts.mono, maxW = iw, maxLines = max(1, ((n.height - 34f) / 15.4f).toInt()))
                drawLayout(t, n.x + pad, n.y + 28f)
            }
            NoteType.QUOTE -> {
                drawRect(stroke.copy(alpha = alpha), Offset(n.x, n.y), Size(5f, n.height))
                drawLayout(txt(tm, "“", 54f, stroke.copy(alpha = alpha * 0.45f), FontWeight.Bold, NsFonts.title, 60f, 1), n.x + 12f, n.y - 8f)
                val hasAuthor = n.title.isNotBlank()
                val body = txt(tm, n.content.ifBlank { "A quote worth keeping…" }, 14f, if (n.content.isBlank()) muted else ink, family = NsFonts.title, maxW = iw - 14f, maxLines = max(1, ((n.height - 34f - if (hasAuthor) 18f else 0f) / 18f).toInt()), italic = true)
                drawLayout(body, n.x + pad + 8f, n.y + 26f)
                if (hasAuthor) drawLayout(txt(tm, "— ${n.title}", 11f, muted, FontWeight.Medium, maxW = iw - 14f, maxLines = 1), n.x + pad + 8f, n.bottom - 20f)
            }
            NoteType.IMAGE -> {
                val uri = n.attachmentUri; val img = uri?.let { inp.images?.peek(it) }
                val capH = if (n.title.isNotBlank()) 26f else 0f
                if (img != null) {
                    val boxW = n.width; val boxH = n.height - capH
                    val sc2 = max(boxW / img.width, boxH / img.height); val dw = img.width * sc2; val dh = img.height * sc2
                    clipPath(Path().apply { addRect(androidx.compose.ui.geometry.Rect(n.x, n.y, n.x + boxW, n.y + boxH)) }) {
                        drawImage(img, srcOffset = IntOffset.Zero, srcSize = IntSize(img.width, img.height), dstOffset = IntOffset((n.x + (boxW - dw) / 2).toInt(), (n.y + (boxH - dh) / 2).toInt()), dstSize = IntSize(dw.toInt(), dh.toInt()), alpha = alpha)
                    }
                } else {
                    if (uri != null) inp.images?.request(uri)
                    val cx = n.cx; val cy = n.y + (n.height - capH) / 2f
                    drawPath(Path().apply { moveTo(cx - 26f, cy + 16f); lineTo(cx - 8f, cy - 6f); lineTo(cx + 4f, cy + 8f); lineTo(cx + 12f, cy - 2f); lineTo(cx + 28f, cy + 16f); close() }, stroke.copy(alpha = alpha * 0.55f))
                    drawCircle(stroke.copy(alpha = alpha * 0.55f), 5f, Offset(cx + 14f, cy - 14f))
                    val msg = if (uri == null) "No image yet" else if (inp.images?.hasFailed(uri) == true) "Image unavailable" else "Loading…"
                    val t = txt(tm, msg, 11f, muted, maxW = iw, maxLines = 1); drawLayout(t, cx - t.size.width / 2f, cy + 24f)
                }
                if (capH > 0f) {
                    drawRect(c.fill(0).copy(alpha = 0.92f * alpha), Offset(n.x, n.bottom - capH), Size(n.width, capH))
                    drawLayout(txt(tm, n.title, 12.5f, ink, FontWeight.Medium, maxW = iw, maxLines = 1), n.x + pad, n.bottom - capH + 5f)
                }
            }
            NoteType.LINK -> {
                val cy = n.cy; val cx = n.x + 28f
                drawCircle(stroke.copy(alpha = alpha * 0.25f), 17f, Offset(cx, cy))
                drawRoundRect(stroke.copy(alpha = alpha), Offset(cx - 11f, cy - 4f), Size(12f, 8f), CornerRadius(4f), style = Stroke(2f * dpw)); drawRoundRect(stroke.copy(alpha = alpha), Offset(cx - 1f, cy - 4f), Size(12f, 8f), CornerRadius(4f), style = Stroke(2f * dpw))
                val url = n.attachmentUri.orEmpty(); val host = runCatching { android.net.Uri.parse(url).host }.getOrNull()?.removePrefix("www.") ?: url
                val t = txt(tm, n.title.ifBlank { host?.ifBlank { null } ?: "Link" }, 14.5f, ink, FontWeight.SemiBold, maxW = n.width - 66f, maxLines = 1)
                val hostT = txt(tm, if (url.isBlank()) "Tap to add a link" else host.orEmpty(), 10.5f, muted, family = NsFonts.mono, maxW = n.width - 66f, maxLines = 1)
                val total = t.size.height + hostT.size.height + 2f; drawLayout(t, n.x + 54f, cy - total / 2f); drawLayout(hostT, n.x + 54f, cy - total / 2f + t.size.height + 2f)
            }
            NoteType.TEXT -> {
                var y = n.y + 10f
                if (n.title.isNotBlank()) { val t = txt(tm, n.title, 15f, ink, FontWeight.Bold, NsFonts.title, iw, 2); drawLayout(t, n.x + pad, y); y += t.size.height + 4f }
                val avail = n.bottom - y - (if (n.tags.isNotEmpty() && n.height > 90f) 20f else 8f)
                if (n.content.isNotBlank() && avail > 12f) {
                    val rs = richString(n.content, ink, c.codeFill)
                    val t = inp.measurer.measure(rs, TextStyle(color = ink, fontSize = 13.sp, fontFamily = NsFonts.body, lineHeight = 17.sp), overflow = TextOverflow.Ellipsis, maxLines = max(1, (avail / 17f).toInt()), constraints = Constraints(maxWidth = max(1, iw.toInt())))
                    drawLayout(t, n.x + pad, y)
                } else if (n.title.isBlank() && n.content.isBlank()) drawLayout(txt(tm, "Empty note — tap to edit", 12.5f, muted, maxW = iw, maxLines = 1, italic = true), n.x + pad, n.y + 12f)
            }
        }
        if (n.tags.isNotEmpty() && n.height > 80f && n.type != NoteType.IMAGE && n.type != NoteType.HEADING && n.type != NoteType.TASK && n.type != NoteType.CHECKLIST) {
            val t = txt(tm, n.tags.take(3).joinToString("  ") { "#$it" }, 9.5f, stroke.copy(alpha = alpha), FontWeight.Medium, NsFonts.mono, iw, 1); drawLayout(t, n.x + pad, n.bottom - 17f)
        }
    }

    // ---------------------------------------------------------------- overlays (handles, connect preview, bounding box)
    private fun DrawScope.drawOverlays(inp: RenderInput, dpw: Float) {
        val c = inp.colors; val idx = inp.index
        val sel = inp.selection.mapNotNull { idx.byId[it] }
        if (sel.isNotEmpty()) {
            val colour = c.accent
            for (n in sel) drawRoundRect(colour, Offset(n.x - 3f * dpw, n.y - 3f * dpw), Size(n.width + 6f * dpw, n.height + 6f * dpw), CornerRadius(cornerFor(n, c.dark) + 3f * dpw), style = Stroke(2.6f * dpw))
            if (sel.size > 1) { val r = Rect.ofAll(sel)!!.inflate(10f * dpw); drawRoundRect(colour.copy(alpha = 0.7f), Offset(r.left, r.top), Size(r.width, r.height), CornerRadius(10f * dpw), style = Stroke(1.4f * dpw, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f * dpw, 6f * dpw)))) }
            if (inp.showHandles && sel.size == 1 && !inp.multiSelect) {
                val n = sel[0]; val hr = 11f * dpw
                // connection handle (right edge) and resize handle (bottom-right corner): always visible, ≥ 44dp touch target is applied in hit-testing
                drawCircle(colour, hr, Offset(n.right, n.cy)); drawCircle(c.surface, hr - 3f * dpw, Offset(n.right, n.cy))
                drawLine(colour, Offset(n.right - 4.5f * dpw, n.cy), Offset(n.right + 4.5f * dpw, n.cy), 2f * dpw, StrokeCap.Round); drawLine(colour, Offset(n.right, n.cy - 4.5f * dpw), Offset(n.right, n.cy + 4.5f * dpw), 2f * dpw, StrokeCap.Round)
                drawRoundRect(colour, Offset(n.right - 2f * dpw, n.bottom - 2f * dpw), Size(14f * dpw, 14f * dpw), CornerRadius(4f * dpw)); drawRoundRect(c.surface, Offset(n.right + 1.5f * dpw, n.bottom + 1.5f * dpw), Size(7f * dpw, 7f * dpw), CornerRadius(2f * dpw))
            }
        }
        val from = inp.connectFrom?.let { idx.byId[it] }; val p = inp.connectPointer
        if (from != null && p != null) {
            val a = ConnectionGeometry.anchor(Rect.of(from), p)
            val path = Path().apply { moveTo(a.x, a.y); lineTo(p.x, p.y) }
            drawPath(path, c.accent, style = Stroke(3f * dpw, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f * dpw, 8f * dpw))))
            drawCircle(c.accent, 7f * dpw, Offset(p.x, p.y))
        }
    }

    // ---------------------------------------------------------------- export
    /** Draw the whole workspace (fit to content) into [scope] for PNG / thumbnail export. */
    fun DrawScope.drawFitted(index: DocIndex, colors: NsColors, measurer: TextMeasurer, images: ImageStore?, padding: Float = 40f, onlyIds: Set<String>? = null) {
        val bounds = index.contentBounds ?: Rect(0f, 0f, 400f, 300f)
        val cam = Camera().fit(bounds, size.width, size.height, padding, maxScale = 2f)
        drawWorkspace(RenderInput(index, cam, 1f, colors, measurer, images, showHandles = false, exporting = true))
    }
}
