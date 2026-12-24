package pe.blesscker.lector.core.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImagePdfWriterTest {

    @Test fun a4PortraitCentersImageWithinMargins() {
        val l = PdfPageLayouts.forImage(1000, 2000, SheetSize.A4)
        assertEquals(PdfPageLayouts.A4_SHORT, l.pageWidth, 0.01f)
        assertEquals(PdfPageLayouts.A4_LONG, l.pageHeight, 0.01f)
        assertEquals(l.pageHeight - 2 * PdfPageLayouts.MARGIN, l.imageHeight, 0.01f)
        assertEquals(0.5f, l.imageWidth / l.imageHeight, 0.001f)
        assertEquals((l.pageWidth - l.imageWidth) / 2f, l.imageX, 0.01f)
    }

    @Test fun a4FollowsLandscapeImages() {
        val l = PdfPageLayouts.forImage(4000, 3000, SheetSize.A4)
        assertEquals(PdfPageLayouts.A4_LONG, l.pageWidth, 0.01f)
        assertEquals(PdfPageLayouts.A4_SHORT, l.pageHeight, 0.01f)
    }

    @Test fun fitImageHasNoBorders() {
        val l = PdfPageLayouts.forImage(3000, 4000, SheetSize.FIT_IMAGE)
        assertEquals(l.pageWidth, l.imageWidth, 0.01f)
        assertEquals(l.pageHeight, l.imageHeight, 0.01f)
        assertEquals(PdfPageLayouts.A4_LONG, l.pageHeight, 0.01f)
        assertEquals(0f, l.imageX, 0f)
    }

    @Test fun writesValidStructureWithCorrectXref() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 0xFF.toByte(), 0xD9.toByte())
        val page = ImagePdfWriter.Page(jpeg, 10, 20, PdfPageLayouts.forImage(10, 20, SheetSize.A4))
        val bytes = ImagePdfWriter.toBytes(listOf(page))
        val text = String(bytes, Charsets.ISO_8859_1)
        assertTrue(text.startsWith("%PDF-1.4"))
        assertTrue(text.trimEnd().endsWith("%%EOF"))
        assertTrue(text.contains("/Filter /DCTDecode"))
        // startxref apunta a la tabla xref.
        val startXref = text.substringAfter("startxref\n").substringBefore("\n").trim().toInt()
        assertTrue(text.startsWith("xref", startXref))
        // Cada entrada apunta al inicio de "N 0 obj".
        val entries = text.substring(startXref).lines().drop(3).take(5)
        entries.forEachIndexed { i, e ->
            val off = e.substring(0, 10).toInt()
            assertTrue("objeto ${i + 1}", text.startsWith("${i + 1} 0 obj", off))
        }
        // Longitud declarada del flujo de contenido coincide.
        val content = text.substringAfter("/Length ").substringBefore(" >>").toInt()
        val stream = text.substringAfter("stream\n").substringBefore("\nendstream")
        assertEquals(content, stream.length)
    }
}
