package pe.blesscker.lector.core.pdf.pdfbox

import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pe.blesscker.lector.core.annot.Annot
import pe.blesscker.lector.core.annot.AnnotColor
import pe.blesscker.lector.core.annot.AnnotStyle
import pe.blesscker.lector.core.annot.Pt
import pe.blesscker.lector.core.annot.PtRect
import pe.blesscker.lector.core.annot.SourceRef
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PdfBoxAnnotationsTest {
    @get:Rule val tmp = TemporaryFolder()
    private var ids = 1L

    @Before fun init() = PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())

    private fun pdf(): File {
        val f = tmp.newFile()
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 14f)
                cs.newLineAtOffset(72f, 760f); cs.showText("Texto de prueba"); cs.endText()
            }
            page.annotations = listOf(PDAnnotationLink().apply { rectangle = PDRectangle(10f, 10f, 50f, 20f) })
            doc.save(f)
        }
        return f
    }

    private val yellow = AnnotColor.entries.first().argb
    private fun sample() = listOf(
        Annot.Markup(ids++, 0, yellow, null, underline = false, rects = listOf(PtRect(72f, 70f, 180f, 86f))),
        Annot.Markup(ids++, 0, yellow, null, underline = true, rects = listOf(PtRect(72f, 70f, 180f, 86f))),
        Annot.Ink(ids++, 0, yellow, null, listOf(listOf(Pt(100f, 300f), Pt(200f, 350f), Pt(250f, 320f))), AnnotStyle.PEN_WIDTH),
        Annot.FreeText(ids++, 0, yellow, null, PtRect(100f, 400f, 260f, 420f), "Año señal", AnnotStyle.TEXT_SIZE),
        Annot.Note(ids++, 0, yellow, null, Pt(300f, 500f), "Una nota"),
    )

    private fun write(src: File, added: List<Annot>, removed: Set<SourceRef> = emptySet()): File {
        val out = tmp.newFile()
        PDDocument.load(src).use { doc -> AnnotWriter.apply(doc, added, removed); doc.save(out) }
        return out
    }

    @Test fun writesStandardAnnotationsAndReadsThemBack() {
        val out = write(pdf(), sample())
        PDDocument.load(out).use { doc ->
            val annots = doc.getPage(0).annotations
            val subtypes = annots.map { it.subtype }
            for (s in listOf("Link", "Highlight", "Underline", "Ink", "FreeText", "Text")) assertTrue("$s en $subtypes", s in subtypes)
            annots.filter { it.subtype != "Link" && it.subtype != "Popup" }
                .forEach { assertNotNull("${it.subtype} sin /AP", it.normalAppearanceStream) }
            val g = geometryOf(doc.getPage(0))
            val read = annots.mapIndexedNotNull { i, a -> AnnotReader.read(a, 0, i, g) { ids++ } }
            assertEquals("Año señal", read.filterIsInstance<Annot.FreeText>().single().text)
            assertEquals("Una nota", read.filterIsInstance<Annot.Note>().single().text)
            val hl = read.filterIsInstance<Annot.Markup>().first { !it.underline }.rects.single()
            assertEquals(72f, hl.left, 0.5f); assertEquals(70f, hl.top, 0.5f)
            assertEquals(180f, hl.right, 0.5f); assertEquals(86f, hl.bottom, 0.5f)
            val ink = read.filterIsInstance<Annot.Ink>().single().strokes.single()
            assertEquals(Pt(100f, 300f).x, ink.first().x, 0.5f); assertEquals(300f, ink.first().y, 0.5f)
        }
    }

    @Test fun removesExistingAnnotationAndItsPopup() {
        val once = write(pdf(), sample())
        val (noteIndex, count) = PDDocument.load(once).use { doc ->
            val a = doc.getPage(0).annotations
            a.indexOfFirst { it.subtype == "Text" } to a.size
        }
        val twice = write(once, emptyList(), setOf(SourceRef(0, noteIndex)))
        PDDocument.load(twice).use { doc ->
            val subtypes = doc.getPage(0).annotations.map { it.subtype }
            assertFalse("Text" in subtypes)
            assertTrue("Link" in subtypes)
            assertTrue(subtypes.size < count)
        }
    }

    @Test fun flattenerDrawsAnnotationsAndKeepsLinks() {
        val out = write(pdf(), sample())
        PDDocument.load(out).use { doc ->
            assertTrue(Flattener.flatten(doc))
            assertEquals(listOf("Link"), doc.getPage(0).annotations.map { it.subtype })
        }
        PDDocument.load(pdf()).use { doc ->
            assertFalse(Flattener.flatten(doc)) // solo un enlace: nada que dibujar
        }
    }

    @Test fun encryptedPdfKeepsPasswordAfterSaving() {
        val enc = tmp.newFile()
        PDDocument.load(pdf()).use { doc ->
            doc.protect(StandardProtectionPolicy("dueño", "1234", AccessPermission().apply { setCanPrint(false) }).apply { encryptionKeyLength = 128 })
            doc.save(enc)
        }
        val out = tmp.newFile()
        enc.inputStream().use { PdfBoxAnnotations.load(it, "1234") }.use { doc ->
            AnnotWriter.apply(doc, sample(), emptySet()); PdfBoxAnnotations.keepProtection(doc, "1234"); doc.save(out)
        }
        PDDocument.load(out, "1234").use { doc ->
            assertTrue(doc.isEncrypted)
            assertFalse("conserva el permiso quitado", doc.currentAccessPermission.canPrint())
            assertTrue("Ink" in doc.getPage(0).annotations.map { it.subtype })
        }
    }
}
