package pe.blesscker.lector.core.pdf.pdfbox

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pe.blesscker.lector.core.annot.PageGeometry
import pe.blesscker.lector.core.annot.Pt
import pe.blesscker.lector.core.annot.PtRect
import pe.blesscker.lector.core.sign.SignatureInk
import pe.blesscker.lector.ui.sign.SignViewModel
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PdfBoxSigningTest {
    @get:Rule val tmp = TemporaryFolder()

    @Before fun init() = PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())

    /** A4 con una raya de firma (trazo), un rectángulo fino y "Firma: ______". */
    private fun formPdf(): PDDocument {
        val doc = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            cs.setLineWidth(0.8f)
            cs.moveTo(320f, 140f); cs.lineTo(520f, 140f); cs.stroke() // y pantalla = 841.89 - 140
            cs.addRect(72f, 300f, 180f, 1f); cs.fill()                  // rectángulo fino
            cs.moveTo(72f, 500f); cs.lineTo(90f, 500f); cs.stroke()    // demasiado corta
            cs.moveTo(400f, 400f); cs.lineTo(400f, 600f); cs.stroke()  // vertical: no cuenta
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f)
            cs.newLineAtOffset(72f, 700f); cs.showText("Firma: ____________________"); cs.endText()
        }
        return doc
    }

    @Test fun findsHorizontalLinesInDisplaySpace() {
        formPdf().use { doc ->
            val lines = LineFinder.find(doc, 0)
            val h = PDRectangle.A4.height
            val stroke = lines.single { kotlin.math.abs(it.y - (h - 140f)) < 1f }
            assertEquals(320f, stroke.left, 1f); assertEquals(520f, stroke.right, 1f)
            assertTrue("rectángulo fino", lines.any { kotlin.math.abs(it.y - (h - 300.5f)) < 1f && it.length > 170f })
            assertTrue("guiones bajos", lines.any { kotlin.math.abs(it.y - (h - 700f)) < 4f && it.left > 100f })
            assertTrue("sin la línea corta", lines.none { kotlin.math.abs(it.y - (h - 500f)) < 1f })
            assertEquals(3, lines.size)
        }
    }

    @Test fun linesFollowPageRotation() {
        formPdf().use { doc ->
            doc.getPage(0).rotation = 90
            // Girada 90°, las rayas horizontales pasan a ser verticales en pantalla: no son líneas de firma.
            val lines = LineFinder.find(doc, 0)
            assertTrue(lines.none { it.length > 150f && kotlin.math.abs(it.left - 140f) < 2f })
        }
    }

    @Test fun mergesDuplicates() {
        val m = LineFinder.merge(listOf(PageLine(100f, 10f, 100f), PageLine(100.5f, 90f, 200f), PageLine(300f, 10f, 100f)))
        assertEquals(2, m.size)
        assertEquals(200f, m[0].right, 0.01f)
    }

    @Test fun matrixMapsUnitSquareToDisplayRectForEveryRotation() {
        val r = PtRect(100f, 200f, 260f, 260f)
        for (rot in listOf(0, 90, 180, 270)) {
            val g = PageGeometry(0f, 0f, 595f, 842f, rot)
            val m = SignatureWriter.matrixFor(g, r)
            fun map(x: Float, y: Float): Pt {
                val ux = m.scaleX * x + m.shearX * y + m.translateX
                val uy = m.shearY * x + m.scaleY * y + m.translateY
                return g.toDisplay(ux, uy)
            }
            val bl = map(0f, 0f); val tr = map(1f, 1f)
            assertEquals("rot $rot", 100f, bl.x, 0.01f); assertEquals("rot $rot", 260f, bl.y, 0.01f)
            assertEquals("rot $rot", 260f, tr.x, 0.01f); assertEquals("rot $rot", 200f, tr.y, 0.01f)
        }
    }

    @Test fun embedsSignatureWithTransparencyAndReopens() {
        val bmp = Bitmap.createBitmap(200, 80, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT); setPixel(10, 10, 0xFF1F3A93.toInt())
        }
        val out = ByteArrayOutputStream()
        formPdf().use { doc ->
            SignatureWriter.apply(doc, listOf(
                SignaturePlacement(1, 0, 7, PtRect(320f, 660f, 520f, 700f)),
                SignaturePlacement(2, 0, 7, PtRect(72f, 100f, 172f, 140f)),
                SignaturePlacement(3, 5, 7, PtRect(0f, 0f, 10f, 10f)), // página inexistente: se ignora
            ), mapOf(7L to bmp))
            doc.save(out)
        }
        PDDocument.load(out.toByteArray()).use { doc ->
            val res = doc.getPage(0).resources
            val images = res.xObjectNames.map { res.getXObject(it) }.filterIsInstance<PDImageXObject>()
            assertEquals("la misma firma se guarda una sola vez", 1, images.size)
            assertNotNull("con transparencia (SMask)", images[0].softMask)
            assertEquals(200, images[0].width)
            // Las líneas siguen ahí: la firma no borró el contenido.
            assertTrue(LineFinder.find(doc, 0).isNotEmpty())
        }
    }

    @Test fun defaultPlacementSitsOnTheLowestLine() {
        val g = PageGeometry(0f, 0f, 595f, 842f, 0)
        val r = SignViewModel.defaultRect(g, listOf(PageLine(300f, 50f, 250f), PageLine(700f, 320f, 520f)), aspect = 3f)
        assertEquals(700f, r.bottom, 0.01f)
        assertEquals(420f, (r.left + r.right) / 2f, 0.01f)
        assertEquals(3f, r.width / r.height, 0.01f)
        val none = SignViewModel.defaultRect(g, emptyList(), 3f)
        assertEquals(595f * 0.35f, none.width, 0.01f)
    }

    @Test fun inkLayoutCropsToStrokes() {
        val strokes = listOf(listOf(Pt(100f, 100f), Pt(300f, 160f)))
        val l = SignatureInk.layout(strokes, strokeWidth = 8f)!!
        assertEquals(88f, l.crop.left, 0.01f)
        assertEquals(312f, l.crop.right, 0.01f)
        assertTrue(l.widthPx <= SignatureInk.MAX_SIDE)
        val bmp = SignatureInk.render(strokes, 8f, 0xFF1B1C1E.toInt())!!
        assertEquals(l.widthPx, bmp.width)
        assertTrue(SignatureInk.hasInk(strokes, 20f))
        assertTrue(!SignatureInk.hasInk(listOf(listOf(Pt(1f, 1f))), 20f))
    }
}
