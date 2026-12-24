package pe.blesscker.lector.core.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageRangesTest {
    private fun ok(text: String, count: Int = 10): List<IntRange> {
        val r = PageRanges.parse(text, count)
        assertTrue("«$text» debería valer: $r", r is PageRanges.Parsed.Ok)
        return (r as PageRanges.Parsed.Ok).ranges
    }

    private fun error(text: String, count: Int = 10): String {
        val r = PageRanges.parse(text, count)
        assertTrue("«$text» debería fallar", r is PageRanges.Parsed.Error)
        return (r as PageRanges.Parsed.Error).message
    }

    @Test fun parsesSinglesAndRanges() {
        assertEquals(listOf(0..2, 4..4), ok("1-3, 5"))
        assertEquals(listOf(0..2, 4..4), ok("1-3;5"))
        assertEquals(listOf(0..2, 4..4), ok("1-3 5"))
    }

    @Test fun openEndsAndWords() {
        assertEquals(listOf(7..9), ok("8-"))
        assertEquals(listOf(0..2), ok("-3"))
        assertEquals(listOf(2..7), ok("3 a 8"))
        assertEquals(listOf(2..7), ok("3 – 8"))
        assertEquals(listOf(2..7), ok("3—8"))
    }

    @Test fun errorsInSpanish() {
        assertEquals("Las páginas van de 1 a 10.", error("0-3"))
        assertEquals("Las páginas van de 1 a 10.", error("11"))
        assertEquals("El documento tiene 1 página.", error("2", count = 1))
        assertTrue(error("5-2").contains("el inicio va antes"))
        assertTrue(error("abc").startsWith("No entiendo «abc»"))
        assertTrue(error("   ").startsWith("Escribe las páginas"))
        assertEquals("El documento no tiene páginas.", error("1", count = 0))
    }

    @Test fun everyN() {
        assertEquals(listOf(0..2, 3..5, 6..6), PageRanges.everyN(3, 7))
        assertEquals(listOf(0..0, 1..1), PageRanges.everyN(1, 2))
        assertEquals(emptyList<IntRange>(), PageRanges.everyN(0, 5))
    }

    @Test fun pagesAndLabels() {
        assertEquals(listOf(0, 1, 2, 5), PageRanges.pages(listOf(0..2, 1..1, 5..5)))
        assertEquals("3-8", PageRanges.label(2..7))
        assertEquals("5", PageRanges.label(4..4))
    }

    @Test fun movedReorders() {
        assertEquals(listOf("b", "c", "a"), listOf("a", "b", "c").moved(0, 2))
        assertEquals(listOf("c", "a", "b"), listOf("a", "b", "c").moved(2, 0))
        assertEquals(listOf("a", "b"), listOf("a", "b").moved(0, 5))
    }

    @Test fun pageItemRotationWraps() {
        assertEquals(270, PageItem(0).rotated(-90).rotation)
        assertEquals(0, PageItem(0, 270).rotated(90).rotation)
        assertEquals(180, PageItem(0, 90).rotated(90).rotation)
    }

    @Test fun compressTargets() {
        assertNull(CompressLevel.MEDIUM.target(1600, 900))
        assertEquals(1600 to 800, CompressLevel.MEDIUM.target(3200, 1600))
        assertEquals(550 to 1100, CompressLevel.HIGH.target(1000, 2000))
        assertTrue(CompressLevel.HIGH.maxSide < CompressLevel.MEDIUM.maxSide && CompressLevel.MEDIUM.maxSide < CompressLevel.LOW.maxSide)
    }

    @Test fun exportSizeIsCapped() {
        assertEquals(1240 to 1754, ExportMath.pixelSize(595, 842, 150))
        val (w, h) = ExportMath.pixelSize(5000, 5000, 300)
        assertTrue(w.toLong() * h <= ExportMath.MAX_PIXELS + w + h)
    }

    @Test fun namedUsesSingularForOnePage() {
        assertEquals("pág 5", PageRanges.named(4..4))
        assertEquals("págs 1-3", PageRanges.named(0..2))
    }
}
