package app.notesphere.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class Ic { Plus, Minus, Link, Palette, Copy, Trash, Task, Image, Search, Undo, Redo, Fit, Menu, Select, Group, Pin, Graph, Edit, Close, Check, Back, Help, Template, Sliders, Export,
    Layers, Tree, Chevron, Tag, Paste, Import, Folder, Warning, Text, Heading, List, Code, Quote, LinkNote, Archive, Reverse, Eye, Star }

/** Self-drawn 24-unit icon set (no icon-library dependency). */
@Composable
fun NsIcon(ic: Ic, tint: Color, size: Dp = 22.dp, modifier: Modifier = Modifier) { Canvas(modifier.size(size)) { draw(ic, tint) } }

private fun DrawScope.draw(ic: Ic, c: Color) {
    val u = size.minDimension / 24f
    val sw = 2f * u
    val st = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun p(x: Float, y: Float) = Offset(x * u, y * u)
    fun line(ax: Float, ay: Float, bx: Float, by: Float) = drawLine(c, p(ax, ay), p(bx, by), sw, StrokeCap.Round)
    fun rr(x: Float, y: Float, w: Float, h: Float, r: Float = 2.5f, fill: Boolean = false) = drawRoundRect(c, p(x, y), Size(w * u, h * u), CornerRadius(r * u), style = if (fill) Fill else st)
    fun path(fill: Boolean = false, f: Path.() -> Unit) = drawPath(Path().apply(f), c, style = if (fill) Fill else st)
    fun Path.m(x: Float, y: Float) = moveTo(x * u, y * u)
    fun Path.l(x: Float, y: Float) = lineTo(x * u, y * u)
    fun dot(x: Float, y: Float, r: Float = 1.6f) = drawCircle(c, r * u, p(x, y))
    fun ring(x: Float, y: Float, r: Float) = drawCircle(c, r * u, p(x, y), style = st)
    when (ic) {
        Ic.Plus -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
        Ic.Minus -> line(5f, 12f, 19f, 12f)
        Ic.Link -> { rr(3f, 9f, 11f, 6f, 3f); rr(10f, 9f, 11f, 6f, 3f) }
        Ic.Palette -> { path { m(12f, 3f); cubicTo(5f * u, 3f * u, 3f * u, 9f * u, 4f * u, 13f * u); cubicTo(5f * u, 18f * u, 9f * u, 21f * u, 13f * u, 21f * u); cubicTo(15f * u, 21f * u, 16f * u, 19f * u, 15f * u, 17f * u); cubicTo(14f * u, 15f * u, 16f * u, 14f * u, 18f * u, 14f * u); cubicTo(21f * u, 14f * u, 21f * u, 11f * u, 20f * u, 9f * u); cubicTo(18f * u, 5f * u, 15f * u, 3f * u, 12f * u, 3f * u) }; dot(8f, 10f); dot(12f, 7f); dot(16f, 9f) }
        Ic.Copy -> { rr(8f, 8f, 12f, 12f); path { m(16f, 8f); l(16f, 5f); l(5f, 5f); l(5f, 16f); l(8f, 16f) } }
        Ic.Trash -> { line(4f, 7f, 20f, 7f); path { m(6f, 7f); l(7f, 20f); l(17f, 20f); l(18f, 7f) }; path { m(9f, 7f); l(9f, 4f); l(15f, 4f); l(15f, 7f) } }
        Ic.Task -> { ring(12f, 12f, 8.5f); path { m(8f, 12f); l(11f, 15f); l(16.5f, 9f) } }
        Ic.Image -> { rr(3f, 4f, 18f, 16f); path { m(3f, 17f); l(9f, 11f); l(14f, 16f); l(17f, 13f); l(21f, 17f) }; dot(16f, 8f) }
        Ic.Search -> { ring(10.5f, 10.5f, 6.5f); line(15.5f, 15.5f, 21f, 21f) }
        Ic.Undo -> { path { m(9f, 7f); l(4f, 12f); l(9f, 17f) }; path { m(5f, 12f); l(14f, 12f); cubicTo(18f * u, 12f * u, 20f * u, 14f * u, 20f * u, 17f * u) } }
        Ic.Redo -> { path { m(15f, 7f); l(20f, 12f); l(15f, 17f) }; path { m(19f, 12f); l(10f, 12f); cubicTo(6f * u, 12f * u, 4f * u, 14f * u, 4f * u, 17f * u) } }
        Ic.Fit -> { path { m(4f, 9f); l(4f, 4f); l(9f, 4f) }; path { m(15f, 4f); l(20f, 4f); l(20f, 9f) }; path { m(20f, 15f); l(20f, 20f); l(15f, 20f) }; path { m(9f, 20f); l(4f, 20f); l(4f, 15f) }; rr(9f, 9f, 6f, 6f, 1.5f) }
        Ic.Menu -> { dot(12f, 5f, 2f); dot(12f, 12f, 2f); dot(12f, 19f, 2f) }
        Ic.Select -> { rr(4f, 4f, 16f, 16f, 3f); path { m(8f, 12f); l(11f, 15f); l(16f, 9f) } }
        Ic.Group -> { drawRoundRect(c, p(3f, 3f), Size(18f * u, 18f * u), CornerRadius(4f * u), style = Stroke(sw, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3f * u, 3f * u)))); rr(7f, 7f, 4f, 4f, 1f, true); rr(13f, 13f, 4f, 4f, 1f, true) }
        Ic.Pin -> { path { m(9f, 4f); l(15f, 4f); l(14f, 10f); l(17f, 13f); l(7f, 13f); l(10f, 10f); close() }; line(12f, 13f, 12f, 20f) }
        Ic.Graph -> { ring(6f, 12f, 2.6f); ring(18f, 6f, 2.6f); ring(18f, 18f, 2.6f); line(8.4f, 11f, 15.6f, 7f); line(8.4f, 13f, 15.6f, 17f) }
        Ic.Edit -> { path { m(4f, 20f); l(5f, 15f); l(16f, 4f); l(20f, 8f); l(9f, 19f); close() }; line(14f, 6f, 18f, 10f) }
        Ic.Close -> { line(5f, 5f, 19f, 19f); line(19f, 5f, 5f, 19f) }
        Ic.Check -> path { m(4f, 12f); l(10f, 18f); l(20f, 6f) }
        Ic.Back -> { line(20f, 12f, 5f, 12f); path { m(11f, 5f); l(4f, 12f); l(11f, 19f) } }
        Ic.Help -> { ring(12f, 12f, 9f); path { m(9.5f, 9.5f); cubicTo(9.5f * u, 6f * u, 14.5f * u, 6f * u, 14.5f * u, 9.5f * u); cubicTo(14.5f * u, 12f * u, 12f * u, 12f * u, 12f * u, 14.5f * u) }; dot(12f, 17.5f, 1.1f) }
        Ic.Template -> { rr(4f, 4f, 7f, 7f); rr(13f, 4f, 7f, 7f); rr(4f, 13f, 7f, 7f); rr(13f, 13f, 7f, 7f) }
        Ic.Sliders -> { line(4f, 7f, 20f, 7f); line(4f, 17f, 20f, 17f); drawCircle(c, 2.6f * u, p(9f, 7f)); drawCircle(c, 2.6f * u, p(15f, 17f)) }
        Ic.Export -> { line(12f, 15f, 12f, 3f); path { m(7f, 8f); l(12f, 3f); l(17f, 8f) }; path { m(4f, 15f); l(4f, 20f); l(20f, 20f); l(20f, 15f) } }
        Ic.Import -> { line(12f, 3f, 12f, 15f); path { m(7f, 10f); l(12f, 15f); l(17f, 10f) }; path { m(4f, 15f); l(4f, 20f); l(20f, 20f); l(20f, 15f) } }
        Ic.Layers -> { path { m(12f, 3f); l(21f, 8f); l(12f, 13f); l(3f, 8f); close() }; path { m(3f, 13f); l(12f, 18f); l(21f, 13f) } }
        Ic.Tree -> { rr(3f, 9f, 6f, 6f, 1.5f); rr(15f, 3f, 6f, 5f, 1.5f); rr(15f, 16f, 6f, 5f, 1.5f); path { m(9f, 12f); l(12f, 12f); l(12f, 5.5f); l(15f, 5.5f) }; path { m(12f, 12f); l(12f, 18.5f); l(15f, 18.5f) } }
        Ic.Chevron -> path { m(8f, 5f); l(16f, 12f); l(8f, 19f) }
        Ic.Tag -> { path { m(3f, 12f); l(12f, 3f); l(21f, 3f); l(21f, 12f); l(12f, 21f); close() }; dot(16.5f, 7.5f) }
        Ic.Paste -> { rr(5f, 5f, 14f, 16f); rr(9f, 3f, 6f, 4f, 1.5f) }
        Ic.Folder -> path { m(3f, 6f); l(10f, 6f); l(12f, 8f); l(21f, 8f); l(21f, 19f); l(3f, 19f); close() }
        Ic.Warning -> { path { m(12f, 3f); l(22f, 20f); l(2f, 20f); close() }; line(12f, 9f, 12f, 14f); dot(12f, 17f, 1.1f) }
        Ic.Text -> { line(4f, 7f, 20f, 7f); line(4f, 12f, 20f, 12f); line(4f, 17f, 13f, 17f) }
        Ic.Heading -> { line(5f, 5f, 5f, 19f); line(19f, 5f, 19f, 19f); line(5f, 12f, 19f, 12f) }
        Ic.List -> { line(10f, 7f, 20f, 7f); line(10f, 12f, 20f, 12f); line(10f, 17f, 20f, 17f); dot(5f, 7f); dot(5f, 12f); dot(5f, 17f) }
        Ic.Code -> { path { m(8f, 7f); l(3f, 12f); l(8f, 17f) }; path { m(16f, 7f); l(21f, 12f); l(16f, 17f) }; line(14f, 5f, 10f, 19f) }
        Ic.Quote -> { path { m(4f, 17f); l(4f, 11f); cubicTo(4f * u, 7f * u, 7f * u, 6f * u, 9f * u, 6f * u) }; path { m(13f, 17f); l(13f, 11f); cubicTo(13f * u, 7f * u, 16f * u, 6f * u, 18f * u, 6f * u) }; dot(4f, 17f, 1.6f); dot(13f, 17f, 1.6f) }
        Ic.LinkNote -> { path { m(10f, 14f); cubicTo(8f * u, 16f * u, 5f * u, 16f * u, 4f * u, 14f * u); cubicTo(3f * u, 12f * u, 4f * u, 10f * u, 6f * u, 9f * u); l(9f, 6f) }; path { m(14f, 10f); cubicTo(16f * u, 8f * u, 19f * u, 8f * u, 20f * u, 10f * u); cubicTo(21f * u, 12f * u, 20f * u, 14f * u, 18f * u, 15f * u); l(15f, 18f) }; line(9f, 15f, 15f, 9f) }
        Ic.Archive -> { rr(3f, 4f, 18f, 5f, 1.5f); path { m(5f, 9f); l(5f, 20f); l(19f, 20f); l(19f, 9f) }; line(10f, 13f, 14f, 13f) }
        Ic.Reverse -> { path { m(7f, 4f); l(3f, 8f); l(7f, 12f) }; line(3f, 8f, 20f, 8f); path { m(17f, 12f); l(21f, 16f); l(17f, 20f) }; line(21f, 16f, 4f, 16f) }
        Ic.Eye -> { path { m(2f, 12f); cubicTo(6f * u, 5f * u, 18f * u, 5f * u, 22f * u, 12f * u); cubicTo(18f * u, 19f * u, 6f * u, 19f * u, 2f * u, 12f * u) }; ring(12f, 12f, 3f) }
        Ic.Star -> path(true) { m(12f, 3f); l(14.5f, 9f); l(21f, 9.5f); l(16f, 14f); l(17.5f, 21f); l(12f, 17.5f); l(6.5f, 21f); l(8f, 14f); l(3f, 9.5f); l(9.5f, 9f); close() }
    }
}
