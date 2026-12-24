package pe.blesscker.lector.core.canvas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.blesscker.lector.core.annot.Pt
import pe.blesscker.lector.core.annot.PtRect
import pe.blesscker.lector.core.canvas.SnapGuides.Axis
import pe.blesscker.lector.core.canvas.SnapGuides.Guide
import pe.blesscker.lector.core.canvas.SnapGuides.Kind

class SnapGuidesTest {
    private val w = 600f
    private val h = 800f
    private val sheet = SnapGuides.sheet(w, h, margin = 30f)

    @Test fun centersWhenCloseToTheMiddle() {
        // Centro en x = 305 (a 5 del centro 300): se pega.
        val r = SnapGuides.snapMove(PtRect(255f, 100f, 355f, 140f), sheet, threshold = 8f)
        assertEquals(250f, r.rect.left, 0.01f)
        assertEquals(350f, r.rect.right, 0.01f)
        assertTrue(r.active.any { it.kind == Kind.CENTER && it.axis == Axis.VERTICAL })
        assertEquals("Centro", r.active.first().label)
    }

    @Test fun doesNotSnapBeyondThreshold() {
        val r = SnapGuides.snapMove(PtRect(270f, 100f, 350f, 140f), sheet, threshold = 8f)
        assertEquals(270f, r.rect.left, 0.01f)
        assertEquals(100f, r.rect.top, 0.01f)
        assertTrue(r.active.isEmpty())
    }

    @Test fun snapsToMarginAndKeepsSize() {
        val r = SnapGuides.snapMove(PtRect(35f, 200f, 135f, 230f), sheet, threshold = 8f)
        assertEquals(30f, r.rect.left, 0.01f)
        assertEquals(100f, r.rect.width, 0.01f)
        assertEquals(30f, r.rect.height, 0.01f)
        assertEquals(Kind.MARGIN, r.active.first().kind)
    }

    @Test fun pdfLineSnapsOnlyTheBottomAndOnlyOverItsSpan() {
        val line = Guide(Axis.HORIZONTAL, 600f, Kind.LINE, from = 80f, to = 280f)
        val guides = sheet + line
        val r = SnapGuides.snapMove(PtRect(100f, 556f, 220f, 596f), guides, threshold = 8f)
        assertEquals(600f, r.rect.bottom, 0.01f)
        assertTrue(r.active.any { it.kind == Kind.LINE })
        assertEquals("Sobre la línea", r.active.first { it.axis == Axis.HORIZONTAL }.label)
        // Lejos del tramo de la línea, no atrae.
        val away = SnapGuides.snapMove(PtRect(400f, 556f, 520f, 596f), listOf(line), threshold = 8f)
        assertEquals(596f, away.rect.bottom, 0.01f)
        // La parte de arriba del objeto no se pega a la línea.
        val top = SnapGuides.snapMove(PtRect(100f, 604f, 220f, 644f), listOf(line), threshold = 8f)
        assertEquals(604f, top.rect.top, 0.01f)
    }

    @Test fun lineWinsTiesOverOtherGuides() {
        val line = Guide(Axis.HORIZONTAL, 400f, Kind.LINE, 0f, 600f)
        // La base está a 3 de la línea y el centro a 3 del centro de la hoja en otro eje irrelevante.
        val r = SnapGuides.snapMove(PtRect(10f, 357f, 110f, 397f), listOf(line, Guide(Axis.HORIZONTAL, 400f, Kind.CENTER)), 8f)
        assertEquals(400f, r.rect.bottom, 0.01f)
        assertEquals(Kind.LINE, r.active.first().kind)
    }

    @Test fun resizeKeepsAspectAndSnapsMovingEdge() {
        // Ancla arriba a la izquierda en (100,100), aspecto 2:1; el dedo deja el borde derecho en 297.
        val r = SnapGuides.snapResize(Pt(100f, 100f), Pt(297f, 150f), aspect = 2f, guides = sheet, threshold = 8f, minWidth = 20f)
        assertEquals(100f, r.rect.left, 0.01f)
        assertEquals(300f, r.rect.right, 0.01f) // pegado al centro
        assertEquals(100f, r.rect.height, 0.01f)
        assertEquals(Kind.CENTER, r.active.first().kind)
    }

    @Test fun resizeRespectsMinimumAndOtherCorners() {
        val tiny = SnapGuides.snapResize(Pt(200f, 200f), Pt(201f, 201f), 2f, emptyList(), 8f, minWidth = 40f)
        assertEquals(40f, tiny.rect.width, 0.01f)
        // Ancla abajo a la derecha: el rectángulo crece hacia arriba a la izquierda.
        val up = SnapGuides.snapResize(Pt(400f, 400f), Pt(200f, 350f), 2f, emptyList(), 8f, 10f)
        assertEquals(PtRect(200f, 300f, 400f, 400f), up.rect)
    }

    @Test fun objectGuidesAlignWithOtherItems() {
        val other = PtRect(50f, 50f, 150f, 90f)
        val r = SnapGuides.snapMove(PtRect(53f, 300f, 153f, 340f), SnapGuides.objects(listOf(other)), 8f)
        assertEquals(50f, r.rect.left, 0.01f)
        assertEquals(Kind.OBJECT, r.active.first().kind)
    }
}
