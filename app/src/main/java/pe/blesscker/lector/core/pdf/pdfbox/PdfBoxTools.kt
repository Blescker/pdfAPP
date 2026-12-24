package pe.blesscker.lector.core.pdf.pdfbox

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.graphics.Bitmap
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.multipdf.Splitter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import pe.blesscker.lector.core.pdf.PdfPasswordRequiredException
import pe.blesscker.lector.core.tools.CompressLevel
import pe.blesscker.lector.core.tools.PageItem
import pe.blesscker.lector.core.tools.PageRanges
import java.io.File
import java.util.IdentityHashMap

/** Un PDF de entrada con su contraseña, si la tiene (no se guarda en ningún lado). */
data class PdfSource(val uri: Uri, val password: String? = null)

/** El autor del PDF no permite esta operación. */
class ToolRefusedException(message: String) : Exception(message)

data class CompressResult(val before: Long, val after: Long, val imagesRecoded: Int)

/**
 * Herramientas de PDF con PdfBox: unir, dividir, organizar páginas y comprimir. Siempre escriben
 * archivos nuevos (elegidos con el selector); el original nunca se toca. Todas se pueden cancelar:
 * revisan la cancelación entre páginas.
 */
class PdfBoxTools(context: Context) {
    private val app = context.applicationContext

    private fun open(src: PdfSource): PDDocument {
        PdfBoxInit.ensure(app)
        val input = app.contentResolver.openInputStream(src.uri) ?: error("No se pudo leer el archivo.")
        return try {
            input.use { PdfBoxAnnotations.load(it, src.password) }
        } catch (e: InvalidPasswordException) {
            throw PdfPasswordRequiredException(wasWrongPassword = !src.password.isNullOrEmpty())
        }
    }

    /** Número de páginas; lanza [PdfPasswordRequiredException] si hace falta la contraseña. */
    suspend fun pageCount(src: PdfSource): Int = withContext(Dispatchers.IO) { open(src).use { it.numberOfPages } }

    /** Tamaño del archivo en bytes, o null si el proveedor no lo dice. */
    suspend fun sizeOf(uri: Uri): Long? = withContext(Dispatchers.IO) {
        runCatching {
            app.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length.takeIf { l -> l >= 0 } }
        }.getOrNull()
    }

    suspend fun merge(sources: List<PdfSource>, dest: Uri, progress: (Float) -> Unit) = cleaningUp(dest) {
        val ctx = currentCoroutineContext()
        val docs = ArrayList<PDDocument>()
        try {
            sources.forEachIndexed { i, s ->
                ctx.ensureActive()
                docs += open(s).also { PdfOps.requireAssemble(it) }
                progress((i + 1f) / sources.size * 0.5f)
            }
            PdfOps.merge(docs, check = { ctx.ensureActive() }) { progress(0.5f + it * 0.4f) }.use { out ->
                writeNew(out, dest)
            }
            progress(1f)
        } finally {
            docs.forEach { runCatching { it.close() } }
        }
    }

    /** Un archivo por rango dentro de [folder] (carpeta elegida con el selector). Devuelve los creados. */
    suspend fun split(
        src: PdfSource,
        ranges: List<IntRange>,
        folder: Uri,
        baseName: String,
        progress: (Float) -> Unit,
    ): List<Uri> = withContext(Dispatchers.IO) {
        val ctx = currentCoroutineContext()
        val created = ArrayList<Uri>()
        try {
            open(src).use { doc ->
                PdfOps.requireAssemble(doc)
                ranges.forEachIndexed { i, r ->
                    ctx.ensureActive()
                    PdfOps.extract(doc, r).use { part ->
                        val name = "$baseName (${PageRanges.named(r)}).pdf"
                        val uri = TreeFiles.create(app, folder, "application/pdf", name)
                        created += uri
                        writeNew(part, uri)
                    }
                    progress((i + 1f) / ranges.size)
                }
            }
            created
        } catch (e: Throwable) {
            created.forEach { TreeFiles.delete(app, it) }
            throw e
        }
    }

    /** Copia con las páginas en el orden de [pages], giradas según cada una; las que no están se borran. */
    suspend fun organize(src: PdfSource, pages: List<PageItem>, dest: Uri, progress: (Float) -> Unit) =
        cleaningUp(dest) {
            open(src).use { doc ->
                PdfOps.requireAssemble(doc)
                PdfOps.organize(doc, pages)
                progress(0.5f)
                PdfBoxAnnotations.keepProtection(doc, src.password)
                writeNew(doc, dest)
                progress(1f)
            }
        }

    suspend fun compress(src: PdfSource, level: CompressLevel, dest: Uri, progress: (Float) -> Unit): CompressResult =
        cleaningUp(dest) {
            val ctx = currentCoroutineContext()
            val before = sizeOf(src.uri) ?: -1L
            open(src).use { doc ->
                if (!doc.currentAccessPermission.canModify()) {
                    throw ToolRefusedException("El autor de este PDF no permite modificarlo, así que no se puede comprimir.")
                }
                val n = PdfOps.compress(doc, level, check = { ctx.ensureActive() }) { progress(it * 0.9f) }
                PdfBoxAnnotations.keepProtection(doc, src.password)
                val after = writeNew(doc, dest)
                progress(1f)
                CompressResult(before, after, n)
            }
        }

    /**
     * Corre [block] en segundo plano; si falla o se cancela, borra [dest] (el archivo vacío que
     * creó el selector), para no dejar archivos a medias.
     */
    private suspend fun <T> cleaningUp(dest: Uri, block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: Throwable) {
            TreeFiles.delete(app, dest)
            throw e
        }
    }

    /** Escribe [doc] en [dest] pasando por un archivo temporal. Devuelve los bytes escritos. */
    private fun writeNew(doc: PDDocument, dest: Uri): Long {
        val tmp: File = tempFile(app, "herramienta")
        try {
            doc.save(tmp)
            val out = app.contentResolver.openOutputStream(dest, "wt") ?: error("No se pudo escribir el archivo.")
            out.use { o -> tmp.inputStream().use { it.copyTo(o) } }
            return tmp.length()
        } finally {
            tmp.delete()
        }
    }
}

/** Crear y borrar archivos dentro de una carpeta elegida con ACTION_OPEN_DOCUMENT_TREE. */
object TreeFiles {
    fun create(context: Context, tree: Uri, mime: String, name: String): Uri {
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        return DocumentsContract.createDocument(context.contentResolver, parent, mime, name)
            ?: error("No se pudo crear «$name» en esa carpeta.")
    }

    /** Borra un archivo creado por la app (al cancelar o fallar). Si no se puede, lo deja. */
    fun delete(context: Context, uri: Uri) {
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
    }
}

/** Operaciones sobre documentos ya abiertos, separadas para probarlas. */
internal object PdfOps {

    fun requireAssemble(doc: PDDocument) {
        if (!doc.currentAccessPermission.canAssembleDocument()) {
            throw ToolRefusedException("El autor de este PDF no permite separar ni juntar sus páginas.")
        }
    }

    /** Une [docs] en orden. Los originales deben seguir abiertos hasta guardar el resultado. */
    fun merge(docs: List<PDDocument>, check: () -> Unit = {}, progress: (Float) -> Unit = {}): PDDocument {
        val out = PDDocument(MemoryUsageSetting.setupTempFileOnly())
        val merger = PDFMergerUtility().apply { isIgnoreAcroFormErrors = true }
        try {
            docs.forEachIndexed { i, d ->
                check()
                // Ya se abrió con su contraseña: el resultado va sin protección.
                d.isAllSecurityToBeRemoved = true
                merger.appendDocument(out, d)
                progress((i + 1f) / docs.size)
            }
        } catch (e: Throwable) {
            out.close()
            throw e
        }
        return out
    }

    /** Las páginas de [range] (índices desde 0) como un documento nuevo. */
    fun extract(doc: PDDocument, range: IntRange): PDDocument {
        val splitter = Splitter().apply {
            setStartPage(range.first + 1)
            setEndPage(range.last + 1)
            setSplitAtPage(range.last - range.first + 1)
            memoryUsageSetting = MemoryUsageSetting.setupTempFileOnly()
        }
        val parts = splitter.split(doc)
        parts.drop(1).forEach { it.close() }
        return parts.first().also { it.isAllSecurityToBeRemoved = true }
    }

    /** Deja en [doc] solo las páginas de [items], en ese orden y con su giro sumado. */
    fun organize(doc: PDDocument, items: List<PageItem>) {
        require(items.isNotEmpty()) { "Tiene que quedar al menos una página." }
        val all = (0 until doc.numberOfPages).map { doc.getPage(it) }
        require(items.all { it.source in all.indices }) { "Página fuera del documento." }
        require(items.map { it.source }.toSet().size == items.size) { "Página repetida." }
        val pages = items.map { item ->
            all[item.source].also { p -> p.rotation = Math.floorMod(p.rotation + item.rotation, 360) }
        }
        val tree = doc.pages
        while (doc.numberOfPages > 0) tree.remove(0)
        pages.forEach { tree.add(it) }
    }

    /**
     * Recodifica en JPEG las imágenes grandes o pesadas (la transparencia suave se conserva). Deja
     * como están las de 1 bit (texto escaneado), las de máscara por colores, las pequeñas y las que
     * no bajarían al menos un 10 %.
     * Devuelve cuántas cambió.
     */
    fun compress(doc: PDDocument, level: CompressLevel, check: () -> Unit = {}, progress: (Float) -> Unit = {}): Int {
        val done = IdentityHashMap<COSBase, PDImageXObject?>()
        val visited = IdentityHashMap<COSBase, Unit>()
        var count = 0
        fun walk(res: PDResources?) {
            if (res == null || visited.put(res.cosObject, Unit) != null) return
            for (name in res.xObjectNames.toList()) {
                check()
                val x = runCatching { res.getXObject(name) }.getOrNull() ?: continue
                when (x) {
                    is PDImageXObject -> {
                        val key = x.cosObject
                        val replacement = if (done.containsKey(key)) done[key] else recode(doc, x, level).also {
                            done[key] = it
                            if (it != null) count++
                        }
                        if (replacement != null) res.put(name, replacement)
                    }
                    is PDFormXObject -> walk(x.resources)
                }
            }
        }
        val n = doc.numberOfPages
        for (i in 0 until n) {
            check()
            walk(doc.getPage(i).resources)
            progress((i + 1f) / n)
        }
        return count
    }

    private fun recode(doc: PDDocument, img: PDImageXObject, level: CompressLevel): PDImageXObject? {
        val cos = img.cosObject
        if (img.isStencil || img.bitsPerComponent <= 1) return null
        // Máscara por colores o por imagen de 1 bit: el JPEG la rompería.
        if (cos.containsKey(COSName.MASK)) return null
        if (img.width * img.height < 128 * 128) return null
        val oldLength = cos.length
        val target = level.target(img.width, img.height)
        // Ya es JPEG y no hay que achicarla: recomprimirla solo perdería calidad.
        if (target == null && img.suffix == "jpg" && level != CompressLevel.HIGH) return null
        // Sin la transparencia: la máscara suave (SMask) se conserva aparte, tal cual.
        val decoded = runCatching { img.opaqueImage }.getOrNull() ?: return null
        val scaled = target?.let { (w, h) -> Bitmap.createScaledBitmap(decoded, w, h, true) } ?: decoded
        return try {
            val out = JPEGFactory.createFromImage(doc, scaled, level.quality)
            if (out.cosObject.length >= oldLength * 0.9) return null
            cos.getDictionaryObject(COSName.SMASK)?.let { out.cosObject.setItem(COSName.SMASK, it) }
            out
        } catch (_: Exception) {
            null
        } finally {
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
        }
    }
}
