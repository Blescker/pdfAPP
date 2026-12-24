package pe.blesscker.lector.core.annot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnotationsTest {
    private fun note(id: Long, page: Int = 0, source: Int? = null) =
        Annot.Note(id, page, AnnotColor.entries.first().argb, source, Pt(10f, 10f), "n$id")

    @Test fun historyUndoRedoReturnsPage() {
        val h = AnnotationHistory()
        assertFalse(h.canUndo); assertNull(h.undo())
        h.add(note(h.newId(), page = 3))
        assertTrue(h.hasChanges)
        assertEquals(3, h.undo())
        assertFalse(h.hasChanges); assertTrue(h.canRedo)
        assertEquals(3, h.redo())
        assertEquals(1, h.added.size)
    }

    @Test fun newActionClearsRedo() {
        val h = AnnotationHistory()
        h.add(note(h.newId())); h.undo()
        h.add(note(h.newId()))
        assertFalse(h.canRedo)
    }

    @Test fun removingExistingIsReportedAndUndoable() {
        val h = AnnotationHistory()
        val old = note(h.newId(), page = 1, source = 4)
        h.loadExisting(1, listOf(old))
        assertFalse(h.hasChanges)
        h.remove(listOf(old))
        assertEquals(setOf(SourceRef(1, 4)), h.removedSources)
        h.undo()
        assertTrue(h.removedSources.isEmpty())
        assertFalse(h.hasChanges)
    }

    @Test fun replaceIsOneStep() {
        val h = AnnotationHistory()
        val a = note(h.newId()); h.add(a)
        h.replace(a, a.copy(text = "nuevo"))
        assertEquals("nuevo", (h.annotations.single() as Annot.Note).text)
        h.undo()
        assertEquals("n${a.id}", (h.annotations.single() as Annot.Note).text)
    }

    @Test fun loadExistingOnlyOnce() {
        val h = AnnotationHistory()
        h.loadExisting(0, listOf(note(h.newId(), source = 0)))
        h.loadExisting(0, listOf(note(h.newId(), source = 0)))
        assertEquals(1, h.annotations.size)
    }

    // Dos palabras en un renglón ("abc de") y una en el siguiente ("fg").
    private val glyphs = listOf(
        PtRect(0f, 0f, 5f, 10f), PtRect(5f, 0f, 10f, 10f), PtRect(10f, 0f, 15f, 10f),
        PtRect(20f, 0f, 25f, 10f), PtRect(25f, 0f, 30f, 10f),
        PtRect(0f, 14f, 5f, 24f), PtRect(5f, 14f, 10f, 24f),
    ).map(::Glyph)

    @Test fun wordStopsAtSpaces() {
        assertEquals(0..2, TextSnap.word(glyphs, 1))
        assertEquals(3..4, TextSnap.word(glyphs, 3))
        assertEquals(5..6, TextSnap.word(glyphs, 6))
        assertTrue(TextSnap.word(glyphs, 99).isEmpty())
    }

    @Test fun selectMakesOneRectPerLine() {
        val r = TextSnap.select(glyphs, 6, 1)
        assertEquals(2, r.size)
        assertEquals(PtRect(5f, 0f, 30f, 10f), r[0])
        assertEquals(PtRect(0f, 14f, 10f, 24f), r[1])
    }

    @Test fun nearestRespectsMaxDistance() {
        assertEquals(3, TextSnap.nearest(glyphs, 22f, 5f, 18f))
        assertEquals(-1, TextSnap.nearest(glyphs, 200f, 200f, 18f))
    }

    @Test fun simplifyDropsCollinearPoints() {
        val line = (0..100).map { Pt(it.toFloat(), it.toFloat()) }
        assertEquals(listOf(Pt(0f, 0f), Pt(100f, 100f)), Geometry.simplify(line, 0.5f))
        val corner = listOf(Pt(0f, 0f), Pt(5f, 0f), Pt(10f, 0f), Pt(10f, 10f))
        assertEquals(3, Geometry.simplify(corner, 0.5f).size)
    }

    @Test fun pageGeometryRoundTripsAllRotations() {
        for (rot in listOf(0, 90, 180, 270)) {
            val g = PageGeometry(10f, 20f, 200f, 300f, rot)
            val p = g.toUser(30f, 40f)
            val back = g.toDisplay(p.x, p.y)
            assertEquals("rot $rot x", 30f, back.x, 0.001f)
            assertEquals("rot $rot y", 40f, back.y, 0.001f)
        }
        val g0 = PageGeometry(10f, 20f, 200f, 300f, 0)
        assertEquals(Pt(10f, 320f), g0.toUser(0f, 0f))
        assertEquals(300f, PageGeometry(0f, 0f, 200f, 300f, 90).displayWidth)
        // Girada 90°: la esquina de arriba a la izquierda en pantalla es la de abajo a la izquierda del PDF.
        assertEquals(Pt(0f, 0f), PageGeometry(0f, 0f, 200f, 300f, 90).toUser(0f, 0f))
    }
}
