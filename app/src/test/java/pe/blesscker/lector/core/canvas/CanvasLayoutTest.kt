package pe.blesscker.lector.core.canvas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.blesscker.lector.core.annot.Pt

class CanvasLayoutTest {
    private val sheet = Sheet(Paper.A4)
    private val a4 = CanvasLayout.pageSize(sheet, CanvasPage())
    private fun photo(w: Int = 4000, h: Int = 3000) = CanvasLayout.place(1, "x", w, h, a4, sheet)

    @Test fun a4AndLetterSizesFollowOrientation() {
        assertEquals(210f, a4.width, 0.01f); assertEquals(297f, a4.height, 0.01f)
        val l = CanvasLayout.pageSize(Sheet(Paper.LETTER, landscape = true), CanvasPage())
        assertEquals(279.4f, l.width, 0.01f); assertEquals(215.9f, l.height, 0.01f)
    }

    @Test fun fitPaperTakesTheShapeOfTheFirstImage() {
        val s = Sheet(Paper.FIT)
        val p = CanvasPage(listOf(photo(4000, 3000)))
        val size = CanvasLayout.pageSize(s, p)
        assertEquals(297f, size.width, 0.01f)
        assertEquals(222.75f, size.height, 0.01f)
        val rotated = CanvasPage(listOf(photo(4000, 3000).copy(angle = 90f)))
        assertEquals(297f, CanvasLayout.pageSize(s, rotated).height, 0.01f)
        assertEquals(0f, s.effectiveMargin, 0f)
    }

    @Test fun newImageFitsInsideMarginsWithoutStretching() {
        val it = photo()
        assertEquals(190f, it.width, 0.01f)
        assertEquals(142.5f, it.height, 0.01f)
        assertEquals(105f, it.cx, 0.01f); assertEquals(148.5f, it.cy, 0.01f)
        val tall = photo(1000, 4000)
        assertEquals(277f, tall.height, 0.01f)
        assertEquals(69.25f, tall.width, 0.01f)
    }

    @Test fun angleSnapsToRightAnglesWithinFiveDegrees() {
        assertEquals(AngleSnap(0f, true), CanvasLayout.snapAngle(4f))
        assertEquals(AngleSnap(0f, true), CanvasLayout.snapAngle(-3f))
        assertEquals(AngleSnap(90f, true), CanvasLayout.snapAngle(94.5f))
        assertEquals(AngleSnap(180f, true), CanvasLayout.snapAngle(-176f))
        val free = CanvasLayout.snapAngle(30f)
        assertFalse(free.snapped); assertEquals(30f, free.angle, 0.01f)
        assertFalse(CanvasLayout.snapAngle(84f).snapped)
    }

    @Test fun rotate90GoesFromTheNearestRightAngle() {
        assertEquals(90f, CanvasLayout.rotate90(photo()).angle, 0.01f)
        assertEquals(180f, CanvasLayout.rotate90(photo().copy(angle = 92f)).angle, 0.01f)
        assertEquals(0f, CanvasLayout.rotate90(photo().copy(angle = 270f)).angle, 0.01f)
    }

    @Test fun boundsOfARotatedImageSwapSides() {
        val b = CanvasLayout.bounds(photo().copy(angle = 90f))
        assertEquals(142.5f, b.width, 0.01f); assertEquals(190f, b.height, 0.01f)
    }

    @Test fun fillSheetCoversTheWholePage() {
        val f = CanvasLayout.fillSheet(photo(), a4)
        assertEquals(297f, f.height, 0.01f)
        assertTrue(f.width >= 210f)
        assertEquals(f.width / f.height, 4f / 3f, 0.001f)
    }

    @Test fun moveSnapsTheCenterAndReportsTheGuide() {
        val small = photo().copy(width = 40f, height = 30f)
        val guides = CanvasLayout.guides(a4, sheet, emptyList())
        val (moved, r) = CanvasLayout.move(small, 108f, 60f, guides, threshold = 4f)
        assertEquals(105f, moved.cx, 0.01f)
        assertEquals("Centro", r.active.first().label)
        // Borde izquierdo a 2 mm del margen: se pega al margen.
        val (m2, r2) = CanvasLayout.move(small, 32f, 60f, guides, threshold = 4f)
        assertEquals(30f, m2.cx, 0.01f)
        assertTrue(r2.active.any { it.kind == SnapGuides.Kind.MARGIN })
    }

    @Test fun moveSnapsToOtherImages() {
        val other = photo().copy(id = 2, cx = 60f, cy = 60f, width = 40f, height = 30f)
        val guides = CanvasLayout.guides(a4, sheet, listOf(other))
        val me = photo().copy(cx = 150f, cy = 200f, width = 40f, height = 30f)
        val (moved, r) = CanvasLayout.move(me, 150f, 62f, guides, threshold = 4f)
        assertEquals(60f, moved.cy, 0.01f)
        assertTrue(r.active.any { it.kind == SnapGuides.Kind.OBJECT })
    }

    @Test fun cornerResizeKeepsAspectAndOppositeCorner() {
        val it = photo().copy(cx = 100f, cy = 100f, width = 80f, height = 60f)
        val anchor = CanvasLayout.corner(it, Corner.TOP_LEFT)
        val (r, _) = CanvasLayout.resizeCorner(it, Corner.BOTTOM_RIGHT, Pt(170f, 150f), emptyList(), 4f)
        assertEquals(r.width / r.height, 4f / 3f, 0.001f)
        val a2 = CanvasLayout.corner(r, Corner.TOP_LEFT)
        assertEquals(anchor.x, a2.x, 0.01f); assertEquals(anchor.y, a2.y, 0.01f)
        assertEquals(110f, r.width, 0.01f)
    }

    @Test fun cornerResizeSnapsToTheMargin() {
        val it = photo().copy(cx = 100f, cy = 100f, width = 80f, height = 60f)
        val guides = CanvasLayout.guides(a4, sheet, emptyList())
        val (r, res) = CanvasLayout.resizeCorner(it, Corner.BOTTOM_RIGHT, Pt(198f, 150f), guides, 4f)
        assertEquals(200f, CanvasLayout.corner(r, Corner.BOTTOM_RIGHT).x, 0.01f)
        assertTrue(res!!.active.isNotEmpty())
    }

    @Test fun cornerResizeOfRotatedImageKeepsAnchor() {
        val it = photo().copy(cx = 100f, cy = 100f, width = 80f, height = 60f, angle = 30f)
        val anchor = CanvasLayout.corner(it, Corner.TOP_LEFT)
        val far = CanvasLayout.toWorld(it, 60f, 45f)
        val (r, _) = CanvasLayout.resizeCorner(it, Corner.BOTTOM_RIGHT, far, emptyList(), 4f)
        val a2 = CanvasLayout.corner(r, Corner.TOP_LEFT)
        assertEquals(anchor.x, a2.x, 0.01f); assertEquals(anchor.y, a2.y, 0.01f)
        assertEquals(100f, r.width, 0.05f)
    }

    @Test fun edgeResizeStretchesOneSide() {
        val it = photo().copy(cx = 100f, cy = 100f, width = 80f, height = 60f)
        val r = CanvasLayout.resizeEdge(it, Edge.RIGHT, Pt(160f, 100f))
        assertEquals(100f, r.width, 0.01f); assertEquals(60f, r.height, 0.01f)
        assertEquals(110f, r.cx, 0.01f)
    }

    @Test fun cropKeepsTheRestInPlace() {
        val it = photo().copy(cx = 100f, cy = 100f, width = 80f, height = 60f)
        val c = CanvasLayout.applyCrop(it, Crop(0.5f, 0f, 1f, 1f))
        assertEquals(40f, c.width, 0.01f); assertEquals(60f, c.height, 0.01f)
        assertEquals(120f, c.cx, 0.01f)
        assertEquals(2000f / 3000f, c.aspect, 0.001f)
        // Volver a recortar sobre lo ya recortado conserva la escala.
        val full = CanvasLayout.applyCrop(c, Crop.FULL)
        assertEquals(80f, full.width, 0.01f); assertEquals(100f, full.cx, 0.01f)
    }

    @Test fun hitTestFollowsRotation() {
        val it = photo().copy(cx = 100f, cy = 100f, width = 100f, height = 10f, angle = 90f)
        assertTrue(CanvasLayout.hit(it, 100f, 140f))
        assertFalse(CanvasLayout.hit(it, 140f, 100f))
    }

    @Test fun fingerAngleIsClockwiseFromUp() {
        val it = photo().copy(cx = 100f, cy = 100f)
        assertEquals(0f, CanvasLayout.fingerAngle(it, Pt(100f, 50f)), 0.01f)
        assertEquals(90f, CanvasLayout.fingerAngle(it, Pt(150f, 100f)), 0.01f)
    }

    @Test fun pdfMatrixMapsUnitSquareToMillimeterBox() {
        val it = photo().copy(cx = 105f, cy = 148.5f, width = 190f, height = 142.5f)
        val m = CanvasLayout.pdfMatrix(it, 297f)
        val pt = 72f / 25.4f
        assertEquals(190f * pt, m[0], 0.01f); assertEquals(0f, m[1], 0.01f)
        assertEquals(142.5f * pt, m[3], 0.01f)
        assertEquals(10f * pt, m[4], 0.01f)
        assertEquals((148.5f - 71.25f) * pt, m[5], 0.01f)
        // Girada 90° horario: el lado de abajo de la imagen (0,0)->(1,0) va hacia abajo en la hoja.
        val r = CanvasLayout.pdfMatrix(it.copy(angle = 90f), 297f)
        assertEquals(0f, r[0], 0.01f); assertEquals(-190f * pt, r[1], 0.01f)
    }

    @Test fun resheetScalesDownWhenThePageShrinks() {
        val p = CanvasPage(listOf(photo()))
        val land = CanvasLayout.pageSize(Sheet(Paper.A4, landscape = true), p)
        val r = CanvasLayout.resheet(p, a4, land).items.first()
        assertEquals(148.5f, r.cx, 0.01f)
        assertTrue(r.height <= 210f)
    }
}

class CanvasExportTest {
    @Test fun decodeScaleMatchesTheDpiAndNeverEnlarges() {
        // 190 mm a 200 ppp = 1496 px; la foto tiene 4000.
        val it = CanvasItem(1, "x", 4000, 3000, 105f, 148f, 190f, 142.5f)
        assertEquals(1496.06f / 4000f, CanvasExport.decodeScale(it, CanvasQuality.MEDIUM), 0.001f)
        assertEquals(1f, CanvasExport.decodeScale(it.copy(pixelWidth = 800, pixelHeight = 600), CanvasQuality.HIGH), 0f)
        // Recortada a la mitad necesita el doble de escala.
        val half = it.copy(crop = Crop(0f, 0f, 0.5f, 1f), width = 95f)
        assertEquals(748.03f / 2000f, CanvasExport.decodeScale(half, CanvasQuality.MEDIUM), 0.001f)
    }
}
