package app.notesphere.core.canvas

import app.notesphere.core.model.LineStyle
import app.notesphere.core.model.Note
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class Vec(val x: Float, val y: Float) {
    operator fun plus(o: Vec) = Vec(x + o.x, y + o.y)
    operator fun minus(o: Vec) = Vec(x - o.x, y - o.y)
    operator fun times(k: Float) = Vec(x * k, y * k)
    fun dist(o: Vec) = hypot(x - o.x, y - o.y)
}

data class Rect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    val center get() = Vec((left + right) / 2, (top + bottom) / 2)
    fun contains(x: Float, y: Float) = x >= left && x <= right && y >= top && y <= bottom
    fun intersects(o: Rect) = left <= o.right && right >= o.left && top <= o.bottom && bottom >= o.top
    fun inflate(d: Float) = Rect(left - d, top - d, right + d, bottom + d)
    fun union(o: Rect) = Rect(min(left, o.left), min(top, o.top), max(right, o.right), max(bottom, o.bottom))
    companion object {
        fun of(n: Note) = Rect(n.x, n.y, n.x + n.width, n.y + n.height)
        fun ofAll(ns: Collection<Note>): Rect? = ns.map { of(it) }.reduceOrNull { a, b -> a.union(b) }
    }
}

/** Connection geometry shared by rendering, hit-testing and export, so what you see is what you can tap. */
object ConnectionGeometry {
    /** Point on the border of [r] in the direction of [toward] (from the centre). */
    fun anchor(r: Rect, toward: Vec): Vec {
        val c = r.center
        val dx = toward.x - c.x; val dy = toward.y - c.y
        if (dx == 0f && dy == 0f) return c
        val hw = r.width / 2; val hh = r.height / 2
        val sx = if (dx != 0f) hw / abs(dx) else Float.MAX_VALUE
        val sy = if (dy != 0f) hh / abs(dy) else Float.MAX_VALUE
        val s = min(sx, sy)
        return Vec(c.x + dx * s, c.y + dy * s)
    }

    /** Polyline (world coordinates) approximating the connection between two note rectangles. */
    fun polyline(a: Rect, b: Rect, style: LineStyle, curveSteps: Int = 20): List<Vec> {
        val p0 = anchor(a, b.center); val p3 = anchor(b, a.center)
        return when (style) {
            LineStyle.STRAIGHT, LineStyle.DASHED -> listOf(p0, p3)
            LineStyle.ELBOW -> {
                val horizontal = abs(p3.x - p0.x) >= abs(p3.y - p0.y)
                if (horizontal) { val mx = (p0.x + p3.x) / 2; listOf(p0, Vec(mx, p0.y), Vec(mx, p3.y), p3) }
                else { val my = (p0.y + p3.y) / 2; listOf(p0, Vec(p0.x, my), Vec(p3.x, my), p3) }
            }
            LineStyle.CURVED -> {
                val horizontal = abs(p3.x - p0.x) >= abs(p3.y - p0.y)
                val k = 0.5f
                val c1 = if (horizontal) Vec(p0.x + (p3.x - p0.x) * k, p0.y) else Vec(p0.x, p0.y + (p3.y - p0.y) * k)
                val c2 = if (horizontal) Vec(p3.x - (p3.x - p0.x) * k, p3.y) else Vec(p3.x, p3.y - (p3.y - p0.y) * k)
                (0..curveSteps).map { i -> val t = i / curveSteps.toFloat(); cubic(p0, c1, c2, p3, t) }
            }
        }
    }

    fun cubic(p0: Vec, p1: Vec, p2: Vec, p3: Vec, t: Float): Vec {
        val u = 1 - t
        val a = u * u * u; val b = 3 * u * u * t; val c = 3 * u * t * t; val d = t * t * t
        return Vec(a * p0.x + b * p1.x + c * p2.x + d * p3.x, a * p0.y + b * p1.y + c * p2.y + d * p3.y)
    }

    fun midpoint(line: List<Vec>): Vec {
        var total = 0f; for (i in 1 until line.size) total += line[i].dist(line[i - 1])
        var acc = 0f; val half = total / 2
        for (i in 1 until line.size) { val seg = line[i].dist(line[i - 1]); if (acc + seg >= half && seg > 0) { val t = (half - acc) / seg; return line[i - 1] + (line[i] - line[i - 1]) * t }; acc += seg }
        return line.first()
    }

    fun distanceToPolyline(p: Vec, line: List<Vec>): Float {
        var best = Float.MAX_VALUE
        for (i in 1 until line.size) best = min(best, distToSegment(p, line[i - 1], line[i]))
        return best
    }

    fun distToSegment(p: Vec, a: Vec, b: Vec): Float {
        val dx = b.x - a.x; val dy = b.y - a.y
        val len2 = dx * dx + dy * dy
        if (len2 == 0f) return p.dist(a)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / len2).coerceIn(0f, 1f)
        return p.dist(Vec(a.x + t * dx, a.y + t * dy))
    }

    fun bounds(line: List<Vec>): Rect = Rect(line.minOf { it.x }, line.minOf { it.y }, line.maxOf { it.x }, line.maxOf { it.y })
}
