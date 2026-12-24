package pe.blesscker.lector.core.pdf.pdfbox

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pe.blesscker.lector.core.pdf.OutlineItem
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PdfBoxOutlineTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun item(doc: PDDocument, title: String, page: Int) = PDOutlineItem().apply {
        this.title = title
        destination = PDPageFitDestination().apply { setPage(doc.getPage(page)) }
    }

    private fun pdf(withOutline: Boolean): File {
        PDFBoxResourceLoader.init(context)
        val f = tmp.newFile("t.pdf")
        PDDocument().use { doc ->
            repeat(5) { doc.addPage(PDPage()) }
            if (withOutline) {
                val outline = PDDocumentOutline()
                val cap1 = item(doc, "Capítulo 1", 0)
                cap1.addLast(item(doc, "1.1 Inicio", 1))
                outline.addLast(cap1)
                outline.addLast(item(doc, "Capítulo 2", 3))
                doc.documentCatalog.documentOutline = outline
            }
            doc.save(f)
        }
        return f
    }

    @Test fun readsNestedOutlineWithPages() = runBlocking {
        val items = PdfBoxOutline(context).read(Uri.fromFile(pdf(true)), null)
        assertEquals(
            listOf(OutlineItem("Capítulo 1", 0, 0), OutlineItem("1.1 Inicio", 1, 1), OutlineItem("Capítulo 2", 3, 0)),
            items,
        )
    }

    @Test fun noOutlineGivesEmptyList() = runBlocking {
        assertEquals(emptyList<OutlineItem>(), PdfBoxOutline(context).read(Uri.fromFile(pdf(false)), null))
    }
}
