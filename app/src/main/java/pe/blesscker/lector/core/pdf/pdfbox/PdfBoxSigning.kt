package pe.blesscker.lector.core.pdf.pdfbox

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.PointF
import android.net.Uri
import com.tom_roush.pdfbox.contentstream.PDFGraphicsStreamEngine
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pe.blesscker.lector.core.annot.PageGeometry
import pe.blesscker.lector.core.annot.PtRect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Una línea horizontal de la página (en espacio de pantalla): candidata a "línea de firma". */
data class PageLine(val y: Float, val left: Float, val right: Float) {
    val length: Float get() = right - left
}

/** Una firma puesta en la página: [rect] en espacio de pantalla de la página (puntos, origen arriba a la izquierda). */
data class SignaturePlacement(val id: Long, val page: Int, val signatureId: Long, val rect: PtRect)

/** Firmar con PdfBox: lee las líneas de la página y dibuja las firmas dentro del contenido. */
class PdfBoxSigning(context: Context, private val files: PdfBoxAnnotations) {
    private val app = context.applicationContext

    suspend fun openSession(uri: Uri, password: String?): SignSession = withContext(Dispatchers.IO) {
        PdfBoxInit.ensure(app)
        val input = app.contentResolver.openInputStream(uri) ?: error("No se pudo leer el archivo.")
        SignSession(input.use { PdfBoxAnnotations.load(it, password) })
    }

    suspend fun saveCopy(src: Uri, password: String?, placements: List<SignaturePlacement>, images: Map<Long, Bitmap>, dest: Uri) =
        files.editCopy(src, password, dest) { SignatureWriter.apply(it, placements, images) }

    suspend fun overwrite(src: Uri, password: String?, placements: List<SignaturePlacement>, images: Map<Long, Bitmap>) =
        files.editInPlace(src, password) { SignatureWriter.apply(it, placements, images) }
}

class SignSession internal constructor(private val doc: PDDocument) : AutoCloseable {
    private val lock = Any()
    val pageCount: Int get() = synchronized(lock) { doc.numberOfPages }
    fun geometry(page: Int): PageGeometry = synchronized(lock) { geometryOf(doc.getPage(page)) }

    /** Líneas horizontales de la página (trazos, rectángulos finos y "_____"). Vacío si no hay o falla. */
    fun lines(page: Int): List<PageLine> = synchronized(lock) {
        runCatching { LineFinder.find(doc, page) }.getOrDefault(emptyList())
    }

    /** false si el autor del PDF prohibió modificarlo. */
    val canModify: Boolean get() = synchronized(lock) { doc.currentAccessPermission.canModify() }

    override fun close() = synchronized(lock) { doc.close() }
}

internal object LineFinder {
    /** Más cortas que esto no parecen una línea de firma (≈ 1,4 cm). */
    const val MIN_LENGTH = 40f
    private const val MAX_THICKNESS = 2.5f
    private const val MAX_LINES = 150

    fun find(doc: PDDocument, pageIndex: Int): List<PageLine> {
        val page = doc.getPage(pageIndex)
        val g = geometryOf(page)
        val raw = ArrayList<PageLine>()
        // Trazos y rectángulos finos del contenido (coordenadas de usuario ya transformadas).
        val engine = Engine(page) { x1, y1, x2, y2 -> toLine(g, x1, y1, x2, y2)?.let(raw::add) }
        runCatching { engine.processPage(page) }
        // "Firma: ____________" escrito con guiones bajos.
        runCatching { raw += underscores(doc, pageIndex) }
        return merge(raw).take(MAX_LINES)
    }

    /** Convierte un tramo de usuario a pantalla; solo si en pantalla queda horizontal y largo. */
    private fun toLine(g: PageGeometry, x1: Float, y1: Float, x2: Float, y2: Float): PageLine? {
        val a = g.toDisplay(x1, y1); val b = g.toDisplay(x2, y2)
        if (abs(a.y - b.y) > 1f) return null
        val l = min(a.x, b.x).coerceAtLeast(0f); val r = max(a.x, b.x).coerceAtMost(g.displayWidth)
        if (r - l < MIN_LENGTH) return null
        val y = (a.y + b.y) / 2f
        if (y < 0f || y > g.displayHeight) return null
        return PageLine(y, l, r)
    }

    private fun underscores(doc: PDDocument, pageIndex: Int): List<PageLine> {
        val out = ArrayList<PageLine>()
        val stripper = object : PDFTextStripper() {
            override fun writeString(text: String?, positions: MutableList<TextPosition>) {
                var run: PageLine? = null
                for (p in positions) {
                    if (p.unicode == "_") {
                        val y = p.yDirAdj + 0.5f
                        val l = p.xDirAdj; val r = p.xDirAdj + p.widthDirAdj
                        val cur = run
                        run = if (cur != null && abs(cur.y - y) < 1.5f && l - cur.right < 2f) cur.copy(right = r) else {
                            cur?.let(out::add); PageLine(y, l, r)
                        }
                    } else { run?.let(out::add); run = null }
                }
                run?.let(out::add)
            }
        }
        stripper.sortByPosition = true
        stripper.startPage = pageIndex + 1
        stripper.endPage = pageIndex + 1
        stripper.getText(doc)
        return out.filter { it.length >= MIN_LENGTH }
    }

    /** Une líneas repetidas o pegadas a la misma altura (un trazo dibujado dos veces, una tabla...). */
    fun merge(lines: List<PageLine>): List<PageLine> {
        val sorted = lines.sortedWith(compareBy({ it.y }, { it.left }))
        val out = ArrayList<PageLine>()
        for (l in sorted) {
            val last = out.lastOrNull()
            if (last != null && abs(last.y - l.y) < 1.5f && l.left <= last.right + 1f) {
                out[out.lastIndex] = PageLine(last.y, last.left, max(last.right, l.right))
            } else out += l
        }
        return out
    }

    private class Engine(page: PDPage, val emit: (Float, Float, Float, Float) -> Unit) : PDFGraphicsStreamEngine(page) {
        private val segments = ArrayList<FloatArray>()
        private val rects = ArrayList<Array<PointF>>()
        private var cur = PointF(0f, 0f)
        private var start = PointF(0f, 0f)

        override fun moveTo(x: Float, y: Float) { cur = PointF(x, y); start = PointF(x, y) }
        override fun lineTo(x: Float, y: Float) { segments += floatArrayOf(cur.x, cur.y, x, y); cur = PointF(x, y) }
        override fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) { cur = PointF(x3, y3) }
        override fun closePath() { segments += floatArrayOf(cur.x, cur.y, start.x, start.y); cur = PointF(start.x, start.y) }
        override fun getCurrentPoint(): PointF = cur
        override fun appendRectangle(p0: PointF, p1: PointF, p2: PointF, p3: PointF) {
            rects += arrayOf(p0, p1, p2, p3)
            segments += floatArrayOf(p0.x, p0.y, p1.x, p1.y); segments += floatArrayOf(p2.x, p2.y, p3.x, p3.y)
            cur = PointF(p0.x, p0.y); start = PointF(p0.x, p0.y)
        }

        override fun strokePath() { segments.forEach { emit(it[0], it[1], it[2], it[3]) }; clear() }
        override fun fillPath(windingRule: Path.FillType) { thinRects(); clear() }
        override fun fillAndStrokePath(windingRule: Path.FillType) { segments.forEach { emit(it[0], it[1], it[2], it[3]) }; clear() }
        override fun endPath() = clear()
        override fun clip(windingRule: Path.FillType) {}
        override fun drawImage(pdImage: PDImage) {}
        override fun shadingFill(shadingName: COSName) {}

        /** Un rectángulo relleno muy fino (subrayado o raya de firma) cuenta como línea. */
        private fun thinRects() {
            for (r in rects) {
                val xs = r.map { it.x }; val ys = r.map { it.y }
                val w = xs.max() - xs.min(); val h = ys.max() - ys.min()
                if (h <= MAX_THICKNESS && w >= MIN_LENGTH) { val y = (ys.max() + ys.min()) / 2f; emit(xs.min(), y, xs.max(), y) }
                else if (w <= MAX_THICKNESS && h >= MIN_LENGTH) { val x = (xs.max() + xs.min()) / 2f; emit(x, ys.min(), x, ys.max()) }
            }
        }

        private fun clear() { segments.clear(); rects.clear() }
    }
}

internal object SignatureWriter {
    /** Dibuja cada firma dentro del contenido de su página (queda como parte del PDF, no como anotación). */
    fun apply(doc: PDDocument, placements: List<SignaturePlacement>, images: Map<Long, Bitmap>) {
        val xobjects = HashMap<Long, PDImageXObject>()
        for ((pageIndex, list) in placements.groupBy { it.page }) {
            if (pageIndex !in 0 until doc.numberOfPages) continue
            val page = doc.getPage(pageIndex)
            val g = geometryOf(page)
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                for (p in list) {
                    val bmp = images[p.signatureId] ?: continue
                    val img = xobjects.getOrPut(p.signatureId) { LosslessFactory.createFromImage(doc, bmp) }
                    cs.drawImage(img, matrixFor(g, p.rect))
                }
            }
        }
    }

    /**
     * Matriz que lleva el cuadrado unidad de la imagen al rectángulo de pantalla [r], también en
     * páginas giradas: (0,0) → abajo a la izquierda, (1,0) → abajo a la derecha, (0,1) → arriba a la izquierda.
     */
    fun matrixFor(g: PageGeometry, r: PtRect): Matrix {
        val bl = g.toUser(r.left, r.bottom)
        val br = g.toUser(r.right, r.bottom)
        val tl = g.toUser(r.left, r.top)
        return Matrix(br.x - bl.x, br.y - bl.y, tl.x - bl.x, tl.y - bl.y, bl.x, bl.y)
    }
}
