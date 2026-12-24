package pe.blesscker.lector.core.pdf.pdfbox

import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pe.blesscker.lector.core.annot.Annot
import pe.blesscker.lector.core.annot.PtRect
import pe.blesscker.lector.core.annot.TextRuns
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PdfTextEditTest {
    @get:Rule val tmp = TemporaryFolder()

    @Before fun init() = PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())

    /** A4: "Hola mundo" (y=760), una línea roja+azul (y=700) y un texto invisible de escaneo (y=640). */
    private fun pdf(): File {
        val f = tmp.newFile()
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 14f)
                cs.newLineAtOffset(72f, 760f); cs.showText("Hola mundo"); cs.endText()

                cs.beginText(); cs.setFont(PDType1Font.TIMES_ROMAN, 12f)
                cs.setNonStrokingColor(0.8f, 0f, 0f)
                cs.newLineAtOffset(72f, 700f); cs.showText("Rojo")
                cs.setNonStrokingColor(0f, 0f, 0.8f)
                cs.showTextWithPositioning(arrayOf<Any>(" a", -20f, "zul"))
                cs.endText()

                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.setRenderingMode(RenderingMode.NEITHER)
                cs.newLineAtOffset(72f, 640f); cs.showText("Oculto"); cs.endText()
            }
            doc.save(f)
        }
        return f
    }

    private fun positions(doc: PDDocument): List<TextPosition> {
        val out = ArrayList<TextPosition>()
        object : PDFTextStripper() {
            override fun writeString(text: String?, textPositions: MutableList<TextPosition>) { out += textPositions }
        }.apply { sortByPosition = true }.getText(doc)
        return out
    }

    private fun text(doc: PDDocument) = PDFTextStripper().getText(doc)

    private fun pick(doc: PDDocument, x: Float, y: Float): RunPick =
        TextEditing.pick(GlyphScanner.scan(doc.getPage(0)), geometryOf(doc.getPage(0)), x, y)

    private fun edit(run: TextRun, text: String) = Annot.TextEdit(
        id = 1, page = 0, color = run.color, box = run.box, text = text, original = run.text,
        targets = run.targets, background = -1, fontLabel = run.fontLabel, sizePt = run.sizePt,
    )

    @Test fun picksTheWholeLineWithItsFont() {
        PDDocument.load(pdf()).use { doc ->
            // y en pantalla: 842 - 760 = 82 es la línea base; un poco arriba cae sobre las letras.
            val r = (pick(doc, 80f, 78f) as RunPick.Found).run
            assertEquals("Hola mundo", r.text)
            assertEquals("Helvetica", r.fontLabel)
            assertEquals(14f, r.sizePt, 0.01f)
            assertFalse(r.serif)
        }
    }

    @Test fun replacesTheTextInPlaceAndRemovesTheOld() {
        val out = tmp.newFile()
        PDDocument.load(pdf()).use { doc ->
            val r = (pick(doc, 80f, 78f) as RunPick.Found).run
            TextEditing.apply(doc, doc.getPage(0), listOf(edit(r, "Chao mundo")))
            doc.save(out)
        }
        PDDocument.load(out).use { doc ->
            val t = text(doc)
            assertTrue(t, "Chao mundo" in t)
            assertFalse(t, "Hola" in t)
            assertTrue(t, "Rojo" in t)
            val c = positions(doc).first { it.unicode == "C" }
            assertEquals(72f, c.xDirAdj, 0.5f)
            assertEquals(14f, c.fontSizeInPt, 0.1f)
            assertTrue(c.font.name.contains("Helvetica"))
        }
    }

    @Test fun keepsTheOtherColorOnTheSameLineInItsPlace() {
        val out = tmp.newFile()
        val before: Float
        PDDocument.load(pdf()).use { doc ->
            before = positions(doc).first { it.unicode == "z" }.xDirAdj
            val r = (pick(doc, 76f, 138f) as RunPick.Found).run
            assertEquals("Rojo", r.text)
            assertTrue(r.serif)
            TextEditing.apply(doc, doc.getPage(0), listOf(edit(r, "Verde")))
            doc.save(out)
        }
        PDDocument.load(out).use { doc ->
            val t = text(doc)
            assertTrue(t, "Verde" in t)
            assertFalse(t, "Rojo" in t)
            assertTrue(t, "zul" in t)
            assertEquals(before, positions(doc).first { it.unicode == "z" }.xDirAdj, 0.3f)
        }
    }

    @Test fun emptyTextJustDeletes() {
        val out = tmp.newFile()
        PDDocument.load(pdf()).use { doc ->
            val r = (pick(doc, 80f, 78f) as RunPick.Found).run
            TextEditing.apply(doc, doc.getPage(0), listOf(edit(r, "")))
            doc.save(out)
        }
        PDDocument.load(out).use { doc -> assertFalse("mundo" in text(doc)) }
    }

    @Test fun refusesScannedInvisibleText() {
        PDDocument.load(pdf()).use { doc ->
            val r = pick(doc, 80f, 198f)
            assertTrue(r.toString(), r is RunPick.Refused)
        }
    }

    @Test fun refusesFarFromText() {
        PDDocument.load(pdf()).use { doc -> assertTrue(pick(doc, 400f, 500f) is RunPick.Refused) }
    }

    @Test fun similarFontKeepsFamilyAndWeight() {
        assertEquals(PDType1Font.TIMES_BOLD, TextEditing.similar(PDType1Font.TIMES_BOLD))
        assertEquals(PDType1Font.COURIER, TextEditing.similar(PDType1Font.COURIER))
        assertEquals(PDType1Font.HELVETICA_OBLIQUE, TextEditing.similar(PDType1Font.HELVETICA_OBLIQUE))
        assertTrue(TextEditing.canWrite(PDType1Font.HELVETICA, "Año señal"))
        assertFalse(TextEditing.canWrite(PDType1Font.HELVETICA, "日本"))
    }

    @Test fun expandJoinsNearLettersAndAddsSpaces() {
        fun box(l: Float) = PtRect(l, 0f, l + 6f, 10f)
        val boxes = listOf(box(0f), box(6f), box(15f), box(21f), box(60f))
        val (idx, text) = TextRuns.expand(boxes, listOf("H", "o", "l", "a", "X"), 1)
        assertEquals(listOf(0, 1, 2, 3), idx)
        assertEquals("Ho la", text)
    }
}
