package pe.blesscker.lector.core.pdf.pdfbox

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import pe.blesscker.lector.core.pdf.PdfPasswordRequiredException
import pe.blesscker.lector.core.reading.PageText
import pe.blesscker.lector.core.reading.TextFlow

/** Saca el texto de un PDF página por página, para el modo lectura y la voz. Solo lee. */
class PdfBoxText(context: Context) {
    private val app = context.applicationContext

    /** Abre el documento; ciérralo al terminar. Lanza [PdfPasswordRequiredException] si falta la contraseña. */
    suspend fun open(uri: Uri, password: String?): TextSource = withContext(Dispatchers.IO) {
        PdfBoxInit.ensure(app)
        val input = app.contentResolver.openInputStream(uri) ?: error("No se pudo leer el archivo.")
        val doc = try {
            input.use { PdfBoxAnnotations.load(it, password) }
        } catch (e: InvalidPasswordException) {
            throw PdfPasswordRequiredException(wasWrongPassword = !password.isNullOrEmpty())
        }
        TextSource(doc)
    }
}

class TextSource internal constructor(private val doc: PDDocument) : AutoCloseable {
    private val lock = Mutex()
    private var closed = false
    val pageCount: Int = doc.numberOfPages

    private val stripper = PDFTextStripper().apply {
        paragraphStart = TextFlow.PARAGRAPH.toString()
        lineSeparator = "\n"
        wordSeparator = " "
        setShouldSeparateByBeads(true)
    }

    /** Texto de la página [page] (desde 0). Las páginas que fallan se devuelven vacías. */
    suspend fun page(page: Int): PageText = lock.withLock {
        withContext(Dispatchers.IO) {
            if (closed) return@withContext PageText(page, emptyList())
            val raw = runCatching {
                stripper.startPage = page + 1
                stripper.endPage = page + 1
                stripper.getText(doc)
            }.getOrDefault("")
            if (closed) runCatching { doc.close() } // se cerró mientras leíamos esta página
            PageText(page, TextFlow.paragraphs(raw))
        }
    }

    override fun close() {
        closed = true
        if (lock.tryLock()) {
            try { runCatching { doc.close() } } finally { lock.unlock() }
        }
    }
}
