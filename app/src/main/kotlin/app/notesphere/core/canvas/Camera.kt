package app.notesphere.core.canvas

import kotlin.math.max
import kotlin.math.min

/**
 * Infinite-canvas camera. screen = world * scale + translation. Pure maths, no Android types, fully unit-tested.
 * The translation is kept in *screen pixels* but all edits go through methods that keep the world point under the
 * finger fixed, so zooming never moves notes relative to each other (note positions live in world space only).
 */
data class Camera(val tx: Float = 0f, val ty: Float = 0f, val scale: Float = 1f) {
    fun worldToScreen(w: Vec) = Vec(w.x * scale + tx, w.y * scale + ty)
    fun screenToWorld(s: Vec) = Vec((s.x - tx) / scale, (s.y - ty) / scale)
    fun worldLen(screenPx: Float) = screenPx / scale

    fun panBy(dx: Float, dy: Float) = copy(tx = tx + dx, ty = ty + dy)

    /** Zoom by [factor] keeping the world point currently under [anchor] (screen px) fixed. Scale is clamped. */
    fun zoomAround(anchor: Vec, factor: Float): Camera {
        val newScale = (scale * factor).coerceIn(MIN_SCALE, MAX_SCALE)
        val f = newScale / scale
        return Camera(anchor.x - (anchor.x - tx) * f, anchor.y - (anchor.y - ty) * f, newScale)
    }

    fun withScaleAround(anchor: Vec, newScale: Float) = zoomAround(anchor, newScale.coerceIn(MIN_SCALE, MAX_SCALE) / scale)

    /** The world rectangle visible in a view of [viewW]×[viewH] pixels. */
    fun visibleWorld(viewW: Float, viewH: Float): Rect {
        val a = screenToWorld(Vec(0f, 0f)); val b = screenToWorld(Vec(viewW, viewH))
        return Rect(a.x, a.y, b.x, b.y)
    }

    /** Camera that shows [r] centred with [padding] screen-px margin, scale capped by [maxScale]. */
    fun fit(r: Rect, viewW: Float, viewH: Float, padding: Float = 48f, maxScale: Float = 1.5f): Camera {
        val w = max(r.width, 1f); val h = max(r.height, 1f)
        val s = min((viewW - 2 * padding) / w, (viewH - 2 * padding) / h).coerceIn(MIN_SCALE, min(maxScale, MAX_SCALE))
        val c = r.center
        return Camera(viewW / 2 - c.x * s, viewH / 2 - c.y * s, s)
    }

    /** Centre the camera on a world point at the current scale. */
    fun centerOn(w: Vec, viewW: Float, viewH: Float) = Camera(viewW / 2 - w.x * scale, viewH / 2 - w.y * scale, scale)

    /** Double-tap zoom: zoom into the tapped point, or back out if already zoomed in. */
    fun doubleTapZoom(at: Vec): Camera = if (scale < DOUBLE_TAP_TARGET * 0.9f) withScaleAround(at, DOUBLE_TAP_TARGET) else withScaleAround(at, 1f)

    /** Keeps at least [margin] px of the content rect visible so the user can't fling the canvas into nothing. */
    fun clampToContent(content: Rect?, viewW: Float, viewH: Float, margin: Float = 120f): Camera {
        if (content == null) return this
        val l = content.left * scale + tx; val r = content.right * scale + tx
        val t = content.top * scale + ty; val b = content.bottom * scale + ty
        var nx = tx; var ny = ty
        if (r < margin) nx += margin - r else if (l > viewW - margin) nx -= l - (viewW - margin)
        if (b < margin) ny += margin - b else if (t > viewH - margin) ny -= t - (viewH - margin)
        return copy(tx = nx, ty = ny)
    }

    companion object {
        const val MIN_SCALE = 0.08f
        const val MAX_SCALE = 4f
        const val DOUBLE_TAP_TARGET = 2f
        fun lerp(a: Camera, b: Camera, t: Float) = Camera(a.tx + (b.tx - a.tx) * t, a.ty + (b.ty - a.ty) * t, a.scale + (b.scale - a.scale) * t)
    }
}
