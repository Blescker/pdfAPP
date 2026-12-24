package pe.blesscker.lector.core.pdf.pdfbox

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import pe.blesscker.lector.core.pdf.OutlineItem
import kotlin.coroutines.coroutineContext

/**
 * Lee el índice (outline) con PdfBox-Android, porque androidx.pdf no lo expone. Solo lee; nunca
 * escribe en el archivo. Se usa al abrir la pestaña Índice, no al abrir el documento.
 */
class PdfBoxOutline(context: Context) {
    private val app = context.applicationContext
    @Volatile private var initialized = false

    suspend fun read(uri: Uri, password: String?): List<OutlineItem> = withContext(Dispatchers.IO) {
        if (!initialized) { PDFBoxResourceLoader.init(app); initialized = true }
        val input = app.contentResolver.openInputStream(uri) ?: return@withContext emptyList()
        input.use { stream ->
            PDDocument.load(stream, password.orEmpty(), MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                val root = doc.documentCatalog.documentOutline ?: return@use emptyList()
                val out = ArrayList<OutlineItem>()
                collect(doc, root, 0, out)
                out
            }
        }
    }

    private suspend fun collect(doc: PDDocument, node: PDOutlineNode, level: Int, out: MutableList<OutlineItem>) {
        if (level > 6) return
        for (item: PDOutlineItem in node.children()) {
            coroutineContext.ensureActive()
            if (out.size >= MAX_ITEMS) return
            val page = runCatching { item.findDestinationPage(doc)?.let { doc.pages.indexOf(it) } }.getOrNull() ?: -1
            val title = item.title?.trim().orEmpty()
            if (title.isNotEmpty()) out += OutlineItem(title, page, level)
            collect(doc, item, level + 1, out)
        }
    }

    private companion object { const val MAX_ITEMS = 3000 }
}
