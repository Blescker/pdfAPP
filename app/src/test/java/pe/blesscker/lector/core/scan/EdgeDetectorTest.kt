package pe.blesscker.lector.core.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class EdgeDetectorTest {
    /** Dibuja un cuadrilátero claro (con "texto" oscuro dentro) sobre un fondo con ruido. */
    private fun scene(w: Int, h: Int, q: Quad, paper: Int, background: Int, noise: Int = 12, seed: Int = 1): Gray {
        val rnd = Random(seed)
        val px = ByteArray(w * h)
        val qp = q.scale(w.toFloat(), h.toFloat())
        for (y in 0 until h) for (x in 0 until w) {
            val inside = inside(qp, x + 0.5f, y + 0.5f)
            var v = if (inside) paper else background
            // Renglones de texto dentro de la hoja.
            if (inside && (y / 6) % 3 == 0 && (x / 4) % 5 != 0) v = 40
            v += rnd.nextInt(-noise, noise + 1)
            px[y * w + x] = v.coerceIn(0, 255).toByte()
        }
        return Gray(w, h, px)
    }

    private fun inside(q: Quad, x: Float, y: Float): Boolean {
        val p = q.points
        var sign = 0
        for (i in 0 until 4) {
            val a = p[i]; val b = p[(i + 1) % 4]
            val c = (b.x - a.x) * (y - a.y) - (b.y - a.y) * (x - a.x)
            val s = if (c >= 0) 1 else -1
            if (sign == 0) sign = s else if (s != sign) return false
        }
        return true
    }

    private fun assertNear(expected: Quad, actual: Quad?, tol: Float = 0.03f) {
        assertNotNull("no detectó el documento", actual)
        expected.points.zip(actual!!.points).forEach { (e, a) ->
            assertTrue("esperado $e, salió $a", e.dist(a) <= tol)
        }
    }

    private val tilted = Quad(P(0.22f, 0.12f), P(0.80f, 0.18f), P(0.75f, 0.88f), P(0.15f, 0.82f))

    @Test fun findsATiltedPageOnADarkTable() {
        val q = EdgeDetector.detect(scene(480, 640, tilted, paper = 225, background = 70))
        assertNear(tilted, q)
    }

    @Test fun findsAPageOnALightBackgroundByItsEdges() {
        val q = EdgeDetector.detect(scene(480, 640, tilted, paper = 235, background = 170, noise = 6))
        assertNear(tilted, q)
    }

    @Test fun worksWithLandscapeFramesAndPerspective() {
        val trap = Quad(P(0.30f, 0.15f), P(0.70f, 0.15f), P(0.88f, 0.85f), P(0.12f, 0.85f))
        assertNear(trap, EdgeDetector.detect(scene(640, 480, trap, paper = 220, background = 60, seed = 4)))
    }

    @Test fun nothingOnAnEmptyTable() {
        val empty = Quad(P(0f, 0f), P(0f, 0f), P(0f, 0f), P(0f, 0f))
        assertNull(EdgeDetector.detect(scene(480, 640, empty, paper = 220, background = 90)))
    }

    @Test fun ignoresATinyCard() {
        val small = Quad(P(0.45f, 0.45f), P(0.55f, 0.45f), P(0.55f, 0.55f), P(0.45f, 0.55f))
        assertNull(EdgeDetector.detect(scene(480, 640, small, paper = 230, background = 60)))
    }

    @Test fun orderedPutsCornersClockwiseFromTopLeft() {
        val q = Quad.ordered(listOf(P(1f, 1f), P(0f, 0f), P(0f, 1f), P(1f, 0f)))
        assertEquals(Quad.FULL, q)
        assertTrue(q.isConvex())
        assertEquals(1f, q.area, 1e-4f)
    }

    @Test fun hullAndMaxQuadOfASquareWithExtraPoints() {
        val pts = listOf(P(0f, 0f), P(10f, 0f), P(10f, 10f), P(0f, 10f), P(5f, 5f), P(5f, 0f), P(0.2f, 9.9f))
        val hull = EdgeDetector.convexHull(pts)
        val q = Quad.ordered(EdgeDetector.maxAreaQuad(hull))
        assertEquals(100f, q.area, 0.01f)
    }

    @Test fun otsuSplitsTwoGroups() {
        val v = IntArray(200) { if (it < 100) 40 else 200 }
        val t = EdgeDetector.otsu(v)
        assertTrue(t in 40 until 200)
    }

    @Test fun rotateUprightTurnsSensorCoordinates() {
        // Esquina arriba-izquierda del sensor; girar 90° horario la lleva arriba a la derecha.
        val q = Quad(P(0.1f, 0.1f), P(0.5f, 0.1f), P(0.5f, 0.3f), P(0.1f, 0.3f))
        val r = ScanGeometry.rotateUpright(q, 90)
        assertEquals(0.7f, r.tl.x, 1e-4f); assertEquals(0.1f, r.tl.y, 1e-4f)
        assertEquals(0.9f, r.tr.x, 1e-4f)
        assertEquals(0.5f, r.br.y, 1e-4f)
        assertTrue(q.maxCornerDistance(ScanGeometry.rotateUpright(ScanGeometry.rotateUpright(q, 180), 180)) < 1e-5f)
        assertTrue(q.maxCornerDistance(ScanGeometry.rotateUpright(ScanGeometry.rotateUpright(q, 90), 270)) < 1e-5f)
    }

    @Test fun outputSizeAveragesOppositeSides() {
        val q = Quad(P(0f, 0f), P(1000f, 0f), P(1100f, 1400f), P(-100f, 1400f))
        val (w, h) = ScanGeometry.outputSize(q, maxSide = 4000)
        assertEquals(1100, w)
        assertEquals(1404, h, )
        val (w2, h2) = ScanGeometry.outputSize(q, maxSide = 702)
        assertEquals(702, h2); assertEquals(550, w2)
    }
}

class StillnessDetectorTest {
    private val q = Quad(P(0.2f, 0.2f), P(0.8f, 0.2f), P(0.8f, 0.8f), P(0.2f, 0.8f))
    private fun shift(d: Float) = q.map { P(it.x + d, it.y) }

    @Test fun firesAfterHoldingStill() {
        val s = StillnessDetector(holdMs = 1000)
        assertEquals(0f, s.update(q, 0), 0f)
        assertEquals(0.5f, s.update(shift(0.005f), 500), 0.01f)
        assertEquals(1f, s.update(q, 1000), 0f)
    }

    @Test fun movingRestartsTheCount() {
        val s = StillnessDetector(holdMs = 1000)
        s.update(q, 0)
        s.update(q, 800)
        assertEquals(0f, s.update(shift(0.05f), 900), 0f)
        assertTrue(s.update(shift(0.05f), 1500) < 1f)
    }

    @Test fun doesNotFireTwiceOnTheSamePage() {
        val s = StillnessDetector(holdMs = 1000)
        s.update(q, 0); assertEquals(1f, s.update(q, 1000), 0f)
        s.markCaptured(q)
        assertEquals(0f, s.update(q, 2500), 0f)
        assertEquals(0f, s.update(q, 4000), 0f)
        // Otra hoja (o se movió bastante): vuelve a contar.
        s.update(shift(0.2f), 4100)
        assertEquals(1f, s.update(shift(0.2f), 5100), 0f)
    }

    @Test fun losingTheDocumentRearms() {
        val s = StillnessDetector(holdMs = 1000)
        s.update(q, 0); s.update(q, 1000); s.markCaptured(q)
        s.update(null, 1100)
        s.update(q, 1200)
        assertEquals(1f, s.update(q, 2200), 0f)
    }
}

class ScanFiltersTest {
    @Test fun grayUsesLuma() {
        val px = intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFFFFFFFF.toInt())
        ScanFilters.apply(ScanFilter.GRAY, 3, 1, px)
        assertEquals(76, px[0] and 0xFF)
        assertEquals(149, px[1] and 0xFF)
        assertEquals(255, px[2] and 0xFF)
    }

    @Test fun documentWhitensShadowedPaperAndKeepsInkBlack() {
        val w = 200; val h = 100
        // Papel con sombra de izquierda (brillo 120) a derecha (230), y una raya de tinta.
        val px = IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            val paper = 120 + 110 * x / w
            val v = if (y in 48..51) paper / 4 else paper
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        ScanFilters.document(w, h, px)
        fun at(x: Int, y: Int) = px[y * w + x] and 0xFF
        assertTrue("papel en sombra blanco: ${at(10, 10)}", at(10, 10) >= 240)
        assertTrue("papel claro blanco: ${at(190, 10)}", at(190, 10) >= 240)
        assertTrue("tinta negra: ${at(10, 50)}", at(10, 50) <= 20)
        assertTrue("tinta negra: ${at(190, 50)}", at(190, 50) <= 20)
    }
}
