package app.notesphere.core

import app.notesphere.core.canvas.*
import app.notesphere.core.model.*
import kotlin.test.*

class CameraTests {
    @Test fun worldScreenRoundTrip() {
        val c = Camera(120f, -40f, 1.7f)
        for (p in listOf(Vec(0f, 0f), Vec(-500f, 900f), Vec(12.5f, 33.3f))) { val r = c.screenToWorld(c.worldToScreen(p)); assertEquals(p.x, r.x, 1e-3f); assertEquals(p.y, r.y, 1e-3f) }
    }
    @Test fun zoomKeepsTheAnchorWorldPointFixed() {
        var c = Camera(30f, 70f, 1f); val anchor = Vec(400f, 300f); val w0 = c.screenToWorld(anchor)
        repeat(30) { c = c.zoomAround(anchor, 1.1f) }
        val w1 = c.screenToWorld(anchor); assertEquals(w0.x, w1.x, 0.05f); assertEquals(w0.y, w1.y, 0.05f)
    }
    @Test fun zoomIsClamped() {
        var c = Camera(); repeat(100) { c = c.zoomAround(Vec(0f, 0f), 2f) }; assertEquals(Camera.MAX_SCALE, c.scale)
        repeat(200) { c = c.zoomAround(Vec(0f, 0f), 0.5f) }; assertEquals(Camera.MIN_SCALE, c.scale)
    }
    @Test fun noDriftAfterManyZoomCycles() {
        var c = Camera(10f, 20f, 1f); val a = Vec(333f, 222f); val w0 = c.screenToWorld(a)
        repeat(2000) { c = c.zoomAround(a, 1.05f); c = c.zoomAround(a, 1 / 1.05f) }
        val w1 = c.screenToWorld(a); assertEquals(w0.x, w1.x, 0.2f); assertEquals(w0.y, w1.y, 0.2f)
    }
    @Test fun notesKeepWorldPositionsWhileZoomingAndPanning() {
        // positions are world-space; only the camera changes → screen distance between two notes scales exactly with zoom
        var c = Camera(); val a = Vec(100f, 100f); val b = Vec(400f, 250f)
        val d0 = c.worldToScreen(a).dist(c.worldToScreen(b)); c = c.panBy(55f, -80f).zoomAround(Vec(200f, 200f), 1.8f)
        assertEquals(d0 * c.scale, c.worldToScreen(a).dist(c.worldToScreen(b)), 0.01f)
    }
    @Test fun visibleWorldMatchesTransform() {
        val c = Camera(-200f, -100f, 2f); val v = c.visibleWorld(800f, 600f)
        assertEquals(100f, v.left, 1e-3f); assertEquals(50f, v.top, 1e-3f); assertEquals(500f, v.right, 1e-3f); assertEquals(350f, v.bottom, 1e-3f)
    }
    @Test fun fitCentresAndContainsContent() {
        val r = Rect(100f, 100f, 900f, 500f); val c = Camera().fit(r, 1000f, 800f, padding = 50f)
        val tl = c.worldToScreen(Vec(r.left, r.top)); val br = c.worldToScreen(Vec(r.right, r.bottom))
        assertTrue(tl.x >= 49f && tl.y >= 49f && br.x <= 951f && br.y <= 751f, "content inside the padded view")
        assertEquals(500f, (tl.x + br.x) / 2, 1f); assertEquals(400f, (tl.y + br.y) / 2, 1f)
    }
    @Test fun fitOfTinyContentDoesNotOverZoom() = assertTrue(Camera().fit(Rect(0f, 0f, 10f, 10f), 1000f, 800f).scale <= 1.5f)
    @Test fun doubleTapZoomsInThenOut() {
        val c = Camera().doubleTapZoom(Vec(300f, 300f)); assertEquals(2f, c.scale, 1e-4f)
        assertEquals(1f, c.doubleTapZoom(Vec(300f, 300f)).scale, 1e-4f)
        val w = Camera().screenToWorld(Vec(300f, 300f)); val w2 = c.screenToWorld(Vec(300f, 300f)); assertEquals(w.x, w2.x, 1e-3f)
    }
    @Test fun clampKeepsContentReachable() {
        val content = Rect(0f, 0f, 200f, 200f); val far = Camera(5000f, 5000f, 1f).clampToContent(content, 800f, 600f, 100f)
        val tl = far.worldToScreen(Vec(0f, 0f)); assertTrue(tl.x <= 800f - 100f + 0.1f && tl.y <= 600f - 100f + 0.1f)
        val near = Camera(10f, 10f, 1f); assertEquals(near, near.clampToContent(content, 800f, 600f))
    }
    @Test fun centerOn() { val c = Camera(0f, 0f, 2f).centerOn(Vec(100f, 50f), 800f, 600f); val s = c.worldToScreen(Vec(100f, 50f)); assertEquals(400f, s.x, 1e-3f); assertEquals(300f, s.y, 1e-3f) }
}

class SpatialIndexTests {
    private fun grid(n: Int) = (0 until n).map { note("n$it", (it % 50) * 140f, (it / 50) * 90f, 120f, 70f) }
    @Test fun rectQueryMatchesBruteForce() {
        val notes = grid(1000); val idx = SpatialIndex().also { it.rebuild(notes) }
        val rnd = java.util.Random(3)
        repeat(300) {
            val x = rnd.nextFloat() * 7000; val y = rnd.nextFloat() * 1800; val q = Rect(x, y, x + rnd.nextFloat() * 900, y + rnd.nextFloat() * 700)
            val expected = notes.filter { Rect.of(it).intersects(q) }.map { it.id }.toSet()
            assertEquals(expected, idx.queryIds(q).toSet())
        }
    }
    @Test fun hitReturnsTopmostByZOrder() {
        val notes = listOf(note("a", 0f, 0f, 200f, 200f), note("b", 100f, 100f, 200f, 200f)); val idx = SpatialIndex().also { it.rebuild(notes) }
        assertEquals("b", idx.hit(150f, 150f)); assertEquals("a", idx.hit(50f, 50f)); assertNull(idx.hit(900f, 900f))
    }
    @Test fun hitSlopWidensTargets() { val idx = SpatialIndex().also { it.rebuild(listOf(note("a", 0f, 0f, 100f, 100f))) }; assertNull(idx.hit(108f, 50f)); assertEquals("a", idx.hit(108f, 50f, 10f)) }
    @Test fun negativeCoordinatesWork() { val idx = SpatialIndex().also { it.rebuild(listOf(note("a", -500f, -300f, 100f, 100f))) }; assertEquals("a", idx.hit(-450f, -250f)); assertEquals(listOf("a"), idx.queryIds(Rect(-600f, -400f, -400f, -200f))) }
    @Test fun largeNotesSpanningManyCellsAreFoundOnce() { val idx = SpatialIndex().also { it.rebuild(listOf(note("big", 0f, 0f, 3000f, 3000f))) }; assertEquals(1, idx.queryIds(Rect(0f, 0f, 3000f, 3000f)).size) }
    @Test fun twoThousandNotesQueryIsFast() {
        val notes = grid(2000); val idx = SpatialIndex(); val t0 = System.nanoTime(); idx.rebuild(notes); val build = (System.nanoTime() - t0) / 1e6
        val t1 = System.nanoTime(); repeat(1000) { idx.queryIds(Rect(1000f, 300f, 1900f, 900f)) }; val per = (System.nanoTime() - t1) / 1e6 / 1000
        println("PERF index: build 2000 notes = ${"%.2f".format(build)} ms, viewport query = ${"%.4f".format(per)} ms")
        assertTrue(per < 2.0, "query $per ms")
    }
}

class GeometryTests {
    @Test fun anchorLiesOnTheBorderTowardsTheTarget() {
        val r = Rect(0f, 0f, 200f, 100f); val a = ConnectionGeometry.anchor(r, Vec(1000f, 50f)); assertEquals(200f, a.x, 1e-3f); assertEquals(50f, a.y, 1e-3f)
        val b = ConnectionGeometry.anchor(r, Vec(100f, -500f)); assertEquals(0f, b.y, 1e-3f); assertEquals(100f, b.x, 1e-3f)
    }
    @Test fun curveStartsAndEndsAtAnchors() {
        val a = Rect(0f, 0f, 100f, 60f); val b = Rect(300f, 100f, 400f, 160f)
        for (s in LineStyle.values()) { val line = ConnectionGeometry.polyline(a, b, s); assertTrue(line.size >= 2)
            assertEquals(ConnectionGeometry.anchor(a, b.center).x, line.first().x, 1e-3f); assertEquals(ConnectionGeometry.anchor(b, a.center).x, line.last().x, 1e-3f) }
    }
    @Test fun distanceAndMidpoint() {
        val line = listOf(Vec(0f, 0f), Vec(100f, 0f)); assertEquals(30f, ConnectionGeometry.distanceToPolyline(Vec(50f, 30f), line), 1e-3f)
        assertEquals(50f, ConnectionGeometry.midpoint(line).x, 1e-3f); assertEquals(5f, ConnectionGeometry.distanceToPolyline(Vec(-5f, 0f), line), 1e-3f)
    }
    @Test fun curveHitTestTolerance() {
        val line = ConnectionGeometry.polyline(Rect(0f, 0f, 100f, 60f), Rect(400f, 200f, 500f, 260f), LineStyle.CURVED)
        val onCurve = line[10]; assertTrue(ConnectionGeometry.distanceToPolyline(onCurve, line) < 0.01f); assertTrue(ConnectionGeometry.distanceToPolyline(Vec(onCurve.x + 80f, onCurve.y - 80f), line) > 20f)
    }
    @Test fun rectOps() {
        val a = Rect(0f, 0f, 10f, 10f); val b = Rect(5f, 5f, 20f, 20f); assertTrue(a.intersects(b)); assertFalse(a.intersects(Rect(11f, 11f, 12f, 12f)))
        assertEquals(Rect(0f, 0f, 20f, 20f), a.union(b)); assertNull(Rect.ofAll(emptyList()))
    }
}
