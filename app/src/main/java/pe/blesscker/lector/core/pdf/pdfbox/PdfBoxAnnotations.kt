package pe.blesscker.lector.core.pdf.pdfbox

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationMarkup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationTextMarkup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pe.blesscker.lector.core.annot.Annot
import pe.blesscker.lector.core.annot.AnnotStyle
import pe.blesscker.lector.core.annot.Glyph
import pe.blesscker.lector.core.annot.PageGeometry
import pe.blesscker.lector.core.annot.Pt
import pe.blesscker.lector.core.annot.PtRect
import pe.blesscker.lector.core.annot.SourceRef
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.Calendar
import java.util.UUID
import kotlin.math.max

/**
 * Lectura y escritura de anotaciones con PdfBox-Android. Las anotaciones se guardan como
 * anotaciones PDF estándar (Highlight, Underline, Ink, FreeText, Text) con su apariencia (/AP),
 * para que se vean igual en otros lectores.
 */
class PdfBoxAnnotations(context: Context) {
    private val app = context.applicationContext

    private fun init() = PdfBoxInit.ensure(app)

    /** Abre el PDF para leer letras y anotaciones mientras dura la pantalla Anotar. */
    suspend fun openSession(uri: Uri, password: String?): AnnotSession = withContext(Dispatchers.IO) {
        init()
        val input = app.contentResolver.openInputStream(uri) ?: error("No se pudo leer el archivo.")
        AnnotSession(input.use { load(it, password) })
    }

    /**
     * Imagen de la página [page] con los cambios de texto [edits] ya hechos, de [widthPx] de ancho.
     * Se escribe la página en un PDF temporal y se dibuja con el PdfRenderer del sistema: lo que se
     * ve es lo que se va a guardar.
     */
    suspend fun renderEdited(session: AnnotSession, page: Int, edits: List<Annot.TextEdit>, widthPx: Int): android.graphics.Bitmap =
        withContext(Dispatchers.IO) {
            init()
            val file = tempFile(app, "edit")
            try {
                session.previewPage(page, edits, file)
                android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    android.graphics.pdf.PdfRenderer(fd).use { r ->
                        r.openPage(0).use { p ->
                            val h = (widthPx.toFloat() * p.height / p.width.coerceAtLeast(1)).toInt().coerceAtLeast(1)
                            val bmp = android.graphics.Bitmap.createBitmap(widthPx, h, android.graphics.Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            p.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bmp
                        }
                    }
                }
            } finally {
                file.delete()
            }
        }

    /** Guarda el PDF con los cambios en [dest] (un archivo nuevo elegido con "Guardar copia"). */
    suspend fun saveCopy(src: Uri, password: String?, added: List<Annot>, removed: Set<SourceRef>, dest: Uri) =
        editCopy(src, password, dest) { AnnotWriter.apply(it, added, removed) }

    /** Sobrescribe el original con las anotaciones (solo después de que el usuario lo confirma). */
    suspend fun overwrite(src: Uri, password: String?, added: List<Annot>, removed: Set<SourceRef>) =
        editInPlace(src, password) { AnnotWriter.apply(it, added, removed) }

    /**
     * Abre [uri], aplica [edit] y escribe el resultado en [out]. Un PDF con contraseña conserva su
     * protección. No toca el original: quien llama decide adónde va [out].
     */
    suspend fun writeEdited(uri: Uri, password: String?, out: OutputStream, edit: (PDDocument) -> Unit) =
        withContext(Dispatchers.IO) {
            init()
            val input = app.contentResolver.openInputStream(uri) ?: error("No se pudo leer el archivo.")
            input.use { load(it, password) }.use { doc ->
                edit(doc)
                keepProtection(doc, password)
                doc.save(out)
            }
        }

    /** "Guardar copia": escribe el PDF editado en [dest], un archivo nuevo. */
    suspend fun editCopy(src: Uri, password: String?, dest: Uri, edit: (PDDocument) -> Unit) =
        withContext(Dispatchers.IO) {
            val tmp = tempFile(app, "editado")
            try {
                tmp.outputStream().use { writeEdited(src, password, it, edit) }
                copyInto(tmp, dest)
            } finally { tmp.delete() }
        }

    /**
     * "Guardar": sobrescribe el original (solo después de que el usuario lo confirma). Primero arma el
     * PDF completo aparte y guarda un respaldo; si la escritura falla a medias, restaura el respaldo.
     * Lanza [SecurityException] si el archivo no se puede escribir (por ejemplo, llegó con
     * "Abrir con" y solo trae permiso de lectura).
     */
    suspend fun editInPlace(src: Uri, password: String?, edit: (PDDocument) -> Unit) =
        withContext(Dispatchers.IO) {
            val tmp = tempFile(app, "editado")
            val backup = tempFile(app, "respaldo")
            try {
                tmp.outputStream().use { writeEdited(src, password, it, edit) }
                (app.contentResolver.openInputStream(src) ?: error("No se pudo leer el archivo.")).use { input ->
                    backup.outputStream().use { input.copyTo(it) }
                }
                try {
                    copyInto(tmp, src)
                } catch (e: SecurityException) {
                    throw e
                } catch (e: Exception) {
                    runCatching { copyInto(backup, src) }
                    throw e
                }
            } finally { tmp.delete(); backup.delete() }
        }

    private fun copyInto(file: File, dest: Uri) {
        val out = app.contentResolver.openOutputStream(dest, "wt") ?: error("No se pudo escribir el archivo.")
        out.use { o -> file.inputStream().use { it.copyTo(o) } }
    }

    companion object {
        /**
         * Un PDF con contraseña se guarda con la misma protección: abre con la contraseña que el
         * usuario escribió y conserva sus permisos. Si se abrió con la del dueño, esa pasa a ser
         * también la de apertura (la de usuario original no se puede recuperar).
         */
        internal fun keepProtection(doc: PDDocument, password: String?) {
            if (!doc.isEncrypted) return
            val perm = doc.currentAccessPermission
            val typed = password.orEmpty()
            val owner = if (perm.isOwnerPermission && typed.isNotEmpty()) typed else UUID.randomUUID().toString()
            val keep = AccessPermission(perm.permissionBytes)
            val bits = doc.encryption?.length?.takeIf { it == 40 || it == 128 || it == 256 } ?: 128
            doc.protect(StandardProtectionPolicy(owner, typed, keep).apply { encryptionKeyLength = bits })
        }

        fun load(input: InputStream, password: String?): PDDocument =
            PDDocument.load(input, password.orEmpty(), MemoryUsageSetting.setupTempFileOnly())
    }
}

internal object PdfBoxInit {
    @Volatile private var done = false
    fun ensure(context: Context) {
        if (done) return
        synchronized(this) { if (!done) { PDFBoxResourceLoader.init(context.applicationContext); done = true } }
    }
}

/** Un documento abierto con PdfBox para la pantalla Anotar. Solo lee. */
class AnnotSession internal constructor(private val doc: PDDocument) : AutoCloseable {
    private val lock = Any()
    val pageCount: Int get() = synchronized(lock) { doc.numberOfPages }

    fun geometry(page: Int): PageGeometry = synchronized(lock) { geometryOf(doc.getPage(page)) }

    /** Letras de la página en orden de lectura. Vacío si es un escaneo. */
    fun glyphs(page: Int): List<Glyph> = synchronized(lock) {
        val out = ArrayList<Glyph>()
        val stripper = object : PDFTextStripper() {
            override fun writeString(text: String?, positions: MutableList<TextPosition>) {
                for (p in positions) {
                    if (p.unicode.isNullOrBlank()) continue
                    out += Glyph(glyphBox(p))
                }
            }
        }
        stripper.sortByPosition = true
        stripper.startPage = page + 1
        stripper.endPage = page + 1
        runCatching { stripper.getText(doc) }
        out
    }

    /** Anotaciones que la pantalla Anotar sabe mostrar y borrar; el resto se deja tal cual. */
    fun existing(page: Int, newId: () -> Long): List<Annot> = synchronized(lock) {
        val p = doc.getPage(page)
        val g = geometryOf(p)
        val list = runCatching { p.annotations }.getOrDefault(emptyList())
        list.mapIndexedNotNull { i, a -> runCatching { AnnotReader.read(a, page, i, g, newId) }.getOrNull() }
    }

    /** Ancho del texto en Helvetica, la fuente con la que se guarda la caja de texto. */
    fun textWidth(text: String, fontSize: Float): Float = synchronized(lock) { AnnotWriter.textWidth(text, fontSize) }

    val isEncrypted: Boolean get() = doc.isEncrypted

    private val scans = HashMap<Int, PageScan>()

    private fun scan(page: Int): PageScan = scans.getOrPut(page) { GlyphScanner.scan(doc.getPage(page)) }

    /** El renglón del PDF que hay en (x, y) (espacio de pantalla), para la herramienta Editar. */
    fun pickRun(page: Int, x: Float, y: Float): RunPick = synchronized(lock) {
        if (!doc.currentAccessPermission.canModify()) {
            return RunPick.Refused("El dueño del PDF no permite cambiar su contenido.")
        }
        runCatching { TextEditing.pick(scan(page), geometryOf(doc.getPage(page)), x, y) }
            .getOrElse { RunPick.Refused("No se pudo leer el texto de esta página.") }
    }

    /** true si [text] se puede escribir con la misma fuente que la letra [first] de la página. */
    fun sameFont(page: Int, first: Int, text: String): Boolean = synchronized(lock) {
        val rec = scan(page).glyphs.getOrNull(first) ?: return false
        TextEditing.canWrite(rec.font, text)
    }

    fun similarFontLabel(page: Int, first: Int): String = synchronized(lock) {
        scan(page).glyphs.getOrNull(first)?.let { TextEditing.similarLabel(it.font) } ?: "Helvetica"
    }

    /**
     * Vista previa: copia la página con las ediciones de texto aplicadas en un PDF
     * de una página dentro de [out]. Así lo que se ve es lo que se guarda.
     */
    fun previewPage(page: Int, edits: List<Annot.TextEdit>, out: java.io.File) = synchronized(lock) {
        PDDocument().use { tmp ->
            val copy = tmp.importPage(doc.getPage(page))
            // importPage copia el diccionario de la página: el contenido nuevo se escribe aparte y no toca el original.
            // Sin /Annots: cada anotación apunta a su página (/P) y arrastraría todo el documento al guardar.
            copy.cosObject.removeItem(COSName.ANNOTS)
            TextEditing.apply(tmp, copy, edits.sortedBy { it.id })
            tmp.save(out)
        }
    }

    /** false si el PDF tiene contraseña de dueño que prohíbe agregar o cambiar anotaciones. */
    val canAnnotate: Boolean get() = synchronized(lock) { doc.currentAccessPermission.canModifyAnnotations() }

    override fun close() = synchronized(lock) { doc.close() }

    private companion object {
        fun glyphBox(p: TextPosition): PtRect {
            val size = max(p.fontSizeInPt, p.heightDir)
            val h = max(p.heightDir, size * 0.72f)
            val baseline = p.yDirAdj
            return PtRect(p.xDirAdj, baseline - h, p.xDirAdj + p.widthDirAdj, baseline + size * 0.22f)
        }
    }
}

internal fun geometryOf(page: PDPage): PageGeometry {
    val box = page.cropBox
    return PageGeometry(box.lowerLeftX, box.lowerLeftY, box.width, box.height, page.rotation)
}

internal object AnnotReader {
    private val fontSizeRe = Regex("""([0-9.]+)\s+Tf""")
    private val rgbRe = Regex("""([0-9.]+)\s+([0-9.]+)\s+([0-9.]+)\s+rg""")

    fun read(a: PDAnnotation, page: Int, index: Int, g: PageGeometry, newId: () -> Long): Annot? {
        if (a.isHidden || a.isNoView) return null
        val color = a.color?.let { runCatching { 0xFF000000.toInt() or it.toRGB() }.getOrNull() } ?: 0xFF1B1C1E.toInt()
        val r = a.rectangle ?: return null
        return when {
            a is PDAnnotationTextMarkup && (a.subtype == PDAnnotationTextMarkup.SUB_TYPE_HIGHLIGHT || a.subtype == PDAnnotationTextMarkup.SUB_TYPE_UNDERLINE) -> {
                val q = a.quadPoints
                val rects = if (q != null && q.size >= 8) {
                    (0 until q.size / 8).mapNotNull { k ->
                        PtRect.bounds((0 until 4).map { j -> g.toDisplay(q[k * 8 + j * 2], q[k * 8 + j * 2 + 1]) })
                    }
                } else listOf(g.rectToDisplay(r.lowerLeftX, r.lowerLeftY, r.upperRightX, r.upperRightY))
                Annot.Markup(newId(), page, color, index, a.subtype == PDAnnotationTextMarkup.SUB_TYPE_UNDERLINE, rects)
            }
            a is PDAnnotationText -> {
                val d = g.rectToDisplay(r.lowerLeftX, r.lowerLeftY, r.upperRightX, r.upperRightY)
                Annot.Note(newId(), page, color, index, Pt(d.left, d.top), a.contents.orEmpty())
            }
            a is PDAnnotationMarkup && a.subtype == PDAnnotationMarkup.SUB_TYPE_INK -> {
                val ink = a.inkList ?: return null
                val strokes = ink.map { arr -> (0 until arr.size / 2).map { j -> g.toDisplay(arr[j * 2], arr[j * 2 + 1]) } }
                    .filter { it.isNotEmpty() }
                if (strokes.isEmpty()) return null
                Annot.Ink(newId(), page, color, index, strokes, a.borderStyle?.width?.takeIf { it > 0f } ?: 1f)
            }
            a is PDAnnotationMarkup && a.subtype == PDAnnotationMarkup.SUB_TYPE_FREETEXT -> {
                val da = a.defaultAppearance.orEmpty()
                val size = fontSizeRe.find(da)?.groupValues?.get(1)?.toFloatOrNull()?.takeIf { it > 0f } ?: 12f
                val textColor = rgbRe.find(da)?.let { m ->
                    val (cr, cg, cb) = m.destructured
                    rgb(cr.toFloat(), cg.toFloat(), cb.toFloat())
                } ?: 0xFF1B1C1E.toInt()
                Annot.FreeText(newId(), page, textColor, index, g.rectToDisplay(r.lowerLeftX, r.lowerLeftY, r.upperRightX, r.upperRightY), a.contents.orEmpty(), size)
            }
            else -> null
        }
    }

    private fun rgb(r: Float, g: Float, b: Float): Int =
        0xFF000000.toInt() or ((r.coerceIn(0f, 1f) * 255).toInt() shl 16) or ((g.coerceIn(0f, 1f) * 255).toInt() shl 8) or (b.coerceIn(0f, 1f) * 255).toInt()
}

internal object AnnotWriter {
    fun textWidth(text: String, fontSize: Float): Float = text.lines().maxOfOrNull { line ->
        runCatching { PDType1Font.HELVETICA.getStringWidth(sanitize(line)) / 1000f * fontSize }
            .getOrDefault(line.length * fontSize * 0.55f)
    } ?: 0f

    /** Helvetica (WinAnsi) no tiene todos los caracteres: lo que no se puede escribir se cambia por "?". */
    fun sanitize(text: String): String = buildString {
        for (ch in text) {
            val ok = ch == '\n' || runCatching { PDType1Font.HELVETICA.encode(ch.toString()); true }.getOrDefault(false)
            append(if (ok) ch else '?')
        }
    }

    fun apply(doc: PDDocument, all: List<Annot>, removed: Set<SourceRef>) {
        val edits = all.filterIsInstance<Annot.TextEdit>()
        val added = all.filter { it !is Annot.TextEdit }
        // Primero el texto del PDF (las letras se buscan por su orden en el contenido original).
        for ((pageIndex, list) in edits.groupBy { it.page }) {
            if (pageIndex !in 0 until doc.numberOfPages) continue
            TextEditing.apply(doc, doc.getPage(pageIndex), list.sortedBy { it.id })
        }
        val pages = (added.map { it.page } + removed.map { it.page }).toSortedSet()
        for (pageIndex in pages) {
            if (pageIndex !in 0 until doc.numberOfPages) continue
            val page = doc.getPage(pageIndex)
            val g = geometryOf(page)
            val current = page.annotations.toList()
            val gone = removed.filter { it.page == pageIndex }.map { it.index }.toSet()
            val goneDicts = current.filterIndexed { i, _ -> i in gone }.map { it.cosObject }.toSet()
            val kept = current.filterIndexed { i, a ->
                i !in gone && !(a.subtype == "Popup" && a.cosObject.getCOSDictionary(COSName.PARENT) in goneDicts)
            }
            val fresh = added.filter { it.page == pageIndex }.map { build(doc, it, g) }
            page.annotations = kept + fresh
        }
    }

    private fun pdColor(argb: Int) = PDColor(
        floatArrayOf(((argb shr 16) and 0xFF) / 255f, ((argb shr 8) and 0xFF) / 255f, (argb and 0xFF) / 255f),
        PDDeviceRGB.INSTANCE,
    )

    private fun userRect(r: PtRect, g: PageGeometry): PDRectangle {
        val a = g.toUser(r.left, r.top); val b = g.toUser(r.right, r.bottom)
        val l = minOf(a.x, b.x); val bot = minOf(a.y, b.y)
        return PDRectangle(l, bot, maxOf(a.x, b.x) - l, maxOf(a.y, b.y) - bot)
    }

    private fun build(doc: PDDocument, a: Annot, g: PageGeometry): PDAnnotation {
        val annot: PDAnnotation = when (a) {
            is Annot.Markup -> PDAnnotationTextMarkup(
                if (a.underline) PDAnnotationTextMarkup.SUB_TYPE_UNDERLINE else PDAnnotationTextMarkup.SUB_TYPE_HIGHLIGHT,
            ).apply {
                // Orden de QuadPoints que usan Acrobat y PdfBox: arriba-izq, arriba-der, abajo-izq, abajo-der.
                quadPoints = a.rects.flatMap { r ->
                    listOf(g.toUser(r.left, r.top), g.toUser(r.right, r.top), g.toUser(r.left, r.bottom), g.toUser(r.right, r.bottom))
                        .flatMap { listOf(it.x, it.y) }
                }.toFloatArray()
                rectangle = userRect(a.bounds().outset(1f), g)
                color = pdColor(a.color)
                if (a.underline) borderStyle = PDBorderStyleDictionary().apply { width = AnnotStyle.UNDERLINE_WIDTH }
                else constantOpacity = AnnotStyle.HIGHLIGHT_OPACITY
            }
            is Annot.Ink -> PDAnnotationMarkup().apply {
                cosObject.setName(COSName.SUBTYPE, PDAnnotationMarkup.SUB_TYPE_INK)
                inkList = a.strokes.map { s -> s.flatMap { p -> g.toUser(p.x, p.y).let { listOf(it.x, it.y) } }.toFloatArray() }.toTypedArray()
                borderStyle = PDBorderStyleDictionary().apply { width = a.width }
                rectangle = userRect(a.bounds().outset(1f), g)
                color = pdColor(a.color)
            }
            is Annot.FreeText -> PDAnnotationMarkup().apply {
                cosObject.setName(COSName.SUBTYPE, PDAnnotationMarkup.SUB_TYPE_FREETEXT)
                val c = pdColor(a.color).components
                defaultAppearance = "/Helv %.1f Tf %.3f %.3f %.3f rg".format(java.util.Locale.ROOT, a.fontSize, c[0], c[1], c[2])
                contents = sanitize(a.text)
                borderStyle = PDBorderStyleDictionary().apply { width = 0f }
                rectangle = userRect(a.rect, g)
                // Sin /C: en FreeText es el color de fondo de la caja.
            }
            is Annot.Note -> PDAnnotationText().apply {
                name = PDAnnotationText.NAME_NOTE
                contents = a.text
                rectangle = userRect(a.bounds(), g)
                color = pdColor(a.color)
                isNoZoom = true
                isNoRotate = true
            }
            is Annot.TextEdit -> error("El texto del PDF se cambia en el contenido, no como anotación")
        }
        annot.isPrinted = true
        annot.annotationName = UUID.randomUUID().toString()
        annot.setModifiedDate(Calendar.getInstance())
        if (annot is PDAnnotationMarkup) annot.creationDate = Calendar.getInstance()
        annot.constructAppearances(doc)
        return annot
    }
}

/** Archivo temporal dentro de la caché de la app (se borra al terminar). */
internal fun tempFile(context: Context, prefix: String): File =
    File.createTempFile(prefix, ".pdf", context.cacheDir)
