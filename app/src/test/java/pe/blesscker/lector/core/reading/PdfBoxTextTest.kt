package pe.blesscker.lector.core.reading

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pe.blesscker.lector.core.pdf.pdfbox.PdfBoxText
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PdfBoxTextTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before fun init() = PDFBoxResourceLoader.init(context)

    private fun pdf(): File {
        val f = File.createTempFile("texto", ".pdf")
        PDDocument().use { doc ->
            val page = PDPage()
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 18f)
                cs.newLineAtOffset(72f, 720f)
                cs.showText("Control diario")
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(0f, -40f)
                cs.showText("Antes de abrir la linea, el operador enciende los equipos y")
                cs.newLineAtOffset(0f, -16f)
                cs.showText("prueba cada sensor. Si algo falla, avisa al jefe.")
                cs.endText()
            }
            doc.addPage(PDPage()) // página sin texto
            doc.save(f)
        }
        return f
    }

    @Test fun extractsFlowingTextPerPage() = runBlocking {
        PdfBoxText(context).open(Uri.fromFile(pdf()), null).use { src ->
            assertEquals(2, src.pageCount)
            val first = src.page(0)
            val all = first.paragraphs.joinToString(" ") { it.text }
            assertTrue(all, all.contains("Control diario"))
            assertTrue(all, all.contains("enciende los equipos y prueba cada sensor."))
            // La línea cortada quedó unida en un mismo párrafo.
            assertTrue(first.paragraphs.any { it.text.contains("equipos y prueba") })
            assertTrue(src.page(1).isEmpty)
        }
    }
}
