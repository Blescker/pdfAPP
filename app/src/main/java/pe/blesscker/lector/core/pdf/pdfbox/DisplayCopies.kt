package pe.blesscker.lector.core.pdf.pdfbox

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * El visor (androidx.pdf) dibuja las páginas sin anotaciones. Para que se vean los resaltados,
 * trazos y notas —los de Lector y los de otras apps— se arma una "copia de lectura": el mismo
 * PDF con las anotaciones dibujadas dentro de la página. Vive en la caché privada de la app, nunca
 * reemplaza al original y solo se usa para mostrar (compartir e imprimir usan el original).
 *
 * Los PDF con contraseña de apertura no se copian, para no dejar una versión sin cifrar en disco.
 */
class DisplayCopies(context: Context) {
    private val app = context.applicationContext
    private val dir: File get() = File(app.cacheDir, "lectura").apply { mkdirs() }

    sealed interface Result {
        /** Ya se revisó: no tiene anotaciones que dibujar. */
        data object NotNeeded : Result
        data class Copy(val file: File) : Result
    }

    /** Lo que ya se sabe de este archivo sin abrirlo con PdfBox, o null si hay que revisarlo. */
    suspend fun cached(uri: Uri): Result? = withContext(Dispatchers.IO) {
        val key = key(uri)
        val pdf = File(dir, "$key.pdf")
        when {
            pdf.isFile && pdf.length() > 0 -> { pdf.setLastModified(System.currentTimeMillis()); Result.Copy(pdf) }
            File(dir, "$key.none").isFile -> Result.NotNeeded
            else -> null
        }
    }

    /** Revisa el PDF y, si tiene anotaciones visibles, arma la copia de lectura. */
    suspend fun build(uri: Uri, password: String?): Result = withContext(Dispatchers.IO) {
        PdfBoxInit.ensure(app)
        val key = key(uri)
        val none = File(dir, "$key.none")
        val result = runCatching {
            val input = app.contentResolver.openInputStream(uri) ?: return@runCatching Result.NotNeeded
            input.use { PdfBoxAnnotations.load(it, password) }.use { doc ->
                if (!password.isNullOrEmpty() || !Flattener.flatten(doc)) return@use Result.NotNeeded
                doc.isAllSecurityToBeRemoved = true
                val tmp = File(dir, "$key.tmp")
                tmp.outputStream().use { doc.save(it) }
                val pdf = File(dir, "$key.pdf")
                if (!tmp.renameTo(pdf)) { tmp.copyTo(pdf, overwrite = true); tmp.delete() }
                Result.Copy(pdf)
            }
        }.getOrDefault(Result.NotNeeded)
        if (result is Result.NotNeeded) runCatching { none.createNewFile() }
        trim()
        result
    }

    /** Olvida lo guardado de [uri] (se llama después de sobrescribirlo). */
    fun invalidate(uri: Uri) {
        val prefix = hash(uri.toString()) + "-"
        dir.listFiles()?.filter { it.name.startsWith(prefix) }?.forEach { it.delete() }
    }

    private fun key(uri: Uri): String {
        var size = -1L
        var modified = -1L
        runCatching {
            app.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val s = c.getColumnIndex(OpenableColumns.SIZE)
                    val m = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    if (s >= 0 && !c.isNull(s)) size = c.getLong(s)
                    if (m >= 0 && !c.isNull(m)) modified = c.getLong(m)
                }
            }
        }
        if (uri.scheme == "file") uri.path?.let { File(it) }?.let { size = it.length(); modified = it.lastModified() }
        return hash(uri.toString()) + "-" + hash("$size/$modified")
    }

    /** Deja como mucho [MAX_COPIES] copias y [MAX_BYTES] en total; borra las más viejas. */
    private fun trim() {
        val copies = dir.listFiles()?.filter { it.name.endsWith(".pdf") }?.sortedByDescending { it.lastModified() } ?: return
        var total = 0L
        copies.forEachIndexed { i, f ->
            total += f.length()
            if (i >= MAX_COPIES || total > MAX_BYTES) f.delete()
        }
        val markers = dir.listFiles()?.filter { it.name.endsWith(".none") }?.sortedByDescending { it.lastModified() } ?: return
        markers.drop(MAX_MARKERS).forEach { it.delete() }
    }

    private companion object {
        const val MAX_COPIES = 12
        const val MAX_BYTES = 300L * 1024 * 1024
        const val MAX_MARKERS = 400
        fun hash(s: String): String =
            MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).take(10).joinToString("") { "%02x".format(it) }
    }
}

/** Dibuja la apariencia de las anotaciones dentro de la página y las quita (salvo enlaces y formularios). */
internal object Flattener {
    /** Devuelve true si dibujó al menos una. */
    fun flatten(doc: PDDocument): Boolean {
        var any = false
        for (page in doc.pages) {
            val annots = runCatching { page.annotations }.getOrNull().orEmpty()
            if (annots.isEmpty()) continue
            val drawable = annots.filter(::shouldDraw)
            if (drawable.isEmpty()) continue
            val drawn = HashSet<PDAnnotation>()
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                for (a in drawable) {
                    // Si otra app no guardó la apariencia, PdfBox la arma (resaltados, trazos, notas...).
                    val ap = runCatching { a.normalAppearanceStream }.getOrNull()
                        ?: runCatching { a.constructAppearances(doc); a.normalAppearanceStream }.getOrNull()
                        ?: continue
                    val rect = a.rectangle ?: continue
                    val bbox = ap.bBox ?: continue
                    if (rect.width <= 0f || rect.height <= 0f || bbox.width <= 0f || bbox.height <= 0f) continue
                    // PDF 12.5.5: la caja de la apariencia, ya transformada por su /Matrix, se ajusta a /Rect.
                    val m = ap.matrix
                    val pts = listOf(bbox.lowerLeftX to bbox.lowerLeftY, bbox.upperRightX to bbox.lowerLeftY,
                        bbox.lowerLeftX to bbox.upperRightY, bbox.upperRightX to bbox.upperRightY)
                        .map { (x, y) -> m.transformPoint(x, y) }
                    val minX = pts.minOf { it.x }; val minY = pts.minOf { it.y }
                    val w = pts.maxOf { it.x } - minX; val h = pts.maxOf { it.y } - minY
                    if (w <= 0f || h <= 0f) continue
                    val fit = Matrix.getTranslateInstance(rect.lowerLeftX, rect.lowerLeftY)
                    fit.concatenate(Matrix.getScaleInstance(rect.width / w, rect.height / h))
                    fit.concatenate(Matrix.getTranslateInstance(-minX, -minY))
                    cs.saveGraphicsState()
                    cs.transform(fit)
                    cs.drawForm(ap)
                    cs.restoreGraphicsState()
                    drawn += a
                }
            }
            if (drawn.isNotEmpty()) {
                any = true
                page.annotations = annots.filter { it !in drawn && it !is PDAnnotationPopup }
            }
        }
        return any
    }

    private fun shouldDraw(a: PDAnnotation): Boolean =
        a !is PDAnnotationLink && a !is PDAnnotationWidget && a !is PDAnnotationPopup && !a.isHidden && !a.isNoView
}
