package pe.blesscker.lector.core.pdf.pdfbox

import com.tom_roush.pdfbox.contentstream.PDFStreamEngine
import com.tom_roush.pdfbox.contentstream.operator.DrawObject
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingColor
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingColorN
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingColorSpace
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingDeviceCMYKColor
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingDeviceGrayColor
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingDeviceRGBColor
import com.tom_roush.pdfbox.contentstream.operator.state.Concatenate
import com.tom_roush.pdfbox.contentstream.operator.state.Restore
import com.tom_roush.pdfbox.contentstream.operator.state.Save
import com.tom_roush.pdfbox.contentstream.operator.state.SetGraphicsStateParameters
import com.tom_roush.pdfbox.contentstream.operator.state.SetMatrix
import com.tom_roush.pdfbox.contentstream.operator.text.BeginText
import com.tom_roush.pdfbox.contentstream.operator.text.EndText
import com.tom_roush.pdfbox.contentstream.operator.text.MoveText
import com.tom_roush.pdfbox.contentstream.operator.text.MoveTextSetLeading
import com.tom_roush.pdfbox.contentstream.operator.text.NextLine
import com.tom_roush.pdfbox.contentstream.operator.text.SetCharSpacing
import com.tom_roush.pdfbox.contentstream.operator.text.SetFontAndSize
import com.tom_roush.pdfbox.contentstream.operator.text.SetTextHorizontalScaling
import com.tom_roush.pdfbox.contentstream.operator.text.SetTextLeading
import com.tom_roush.pdfbox.contentstream.operator.text.SetTextRenderingMode
import com.tom_roush.pdfbox.contentstream.operator.text.SetTextRise
import com.tom_roush.pdfbox.contentstream.operator.text.SetWordSpacing
import com.tom_roush.pdfbox.contentstream.operator.text.ShowText
import com.tom_roush.pdfbox.contentstream.operator.text.ShowTextAdjusted
import com.tom_roush.pdfbox.contentstream.operator.text.ShowTextLine
import com.tom_roush.pdfbox.contentstream.operator.text.ShowTextLineAndSpace
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.font.PDVectorFont
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix
import com.tom_roush.pdfbox.util.Vector
import pe.blesscker.lector.core.annot.Annot
import pe.blesscker.lector.core.annot.PageGeometry
import pe.blesscker.lector.core.annot.PtRect
import pe.blesscker.lector.core.annot.TextRuns
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.hypot

/*
 * Editar el texto que ya trae el PDF. Se lee el contenido de la página letra por letra; al guardar,
 * las letras del renglón elegido se QUITAN del contenido (no se tapan) y el texto nuevo se escribe
 * en el mismo sitio con la misma fuente, tamaño y color. Si la fuente incrustada no trae alguna letra
 * nueva (los PDF suelen traer solo las letras que usan), se usa una fuente estándar parecida.
 */

/** Una letra dibujada en la página. [seq] es su orden en el contenido (sirve para volver a encontrarla). */
internal class GlyphRec(
    val seq: Int,
    /** Operador de texto (Tj, TJ, ', ") en el contenido de la página; -1 si está dentro de un bloque (XObject). */
    val op: Int,
    /** Letra número [ord] dentro de ese operador. */
    val ord: Int,
    val unicode: String,
    val font: PDFont,
    /** Matriz de la letra en el espacio de la página (incluye tamaño, escala y giro). */
    val trm: Matrix,
    val charSpacing: Float,
    val fontSize: Float,
    val color: Int,
    val invisible: Boolean,
    /** Caja en coordenadas de la página (sin girar): izquierda, abajo, derecha, arriba. */
    val user: FloatArray,
) {
    /** Altura visible de la letra en puntos (tamaño real, con escalas). */
    val size: Float get() = hypot(trm.shearX, trm.scaleY).coerceAtLeast(0.1f)
}

/** Estado del texto al momento de un operador que muestra texto (para recalcular anchos al quitar letras). */
internal class OpState(val font: PDFont?, val fontSize: Float, val charSpacing: Float, val wordSpacing: Float)

internal class PageScan(val glyphs: List<GlyphRec>, val topOps: Int, val ops: Map<Int, OpState>)

/** Recorre el contenido de una página y anota cada letra con su operador. No dibuja nada. */
internal class GlyphScanner private constructor() : PDFStreamEngine() {
    private val out = ArrayList<GlyphRec>()
    private val ops = HashMap<Int, OpState>()
    private var depth = 0
    private var topOps = 0
    private var curOp = -1
    private var ord = 0

    init {
        listOf(
            BeginText(), EndText(), SetFontAndSize(), SetCharSpacing(), SetWordSpacing(), SetTextHorizontalScaling(),
            SetTextLeading(), SetTextRise(), SetTextRenderingMode(), MoveText(), MoveTextSetLeading(), NextLine(),
            ShowText(), ShowTextAdjusted(), ShowTextLine(),
            ShowTextLineAndSpace(), Save(), Restore(), Concatenate(), SetMatrix(), SetGraphicsStateParameters(),
            SetNonStrokingColor(), SetNonStrokingColorN(), SetNonStrokingColorSpace(), SetNonStrokingDeviceRGBColor(),
            SetNonStrokingDeviceGrayColor(), SetNonStrokingDeviceCMYKColor(), DrawObject(),
        ).forEach { addOperator(it) }
    }

    override fun processOperator(operator: Operator, operands: MutableList<COSBase>) {
        if (depth == 0) {
            curOp = topOps++
            ord = 0
            val name = operator.name
            if (name == "Tj" || name == "TJ" || name == "'" || name == "\"") {
                val ts = graphicsState.textState
                var tw = ts.wordSpacing
                var tc = ts.characterSpacing
                if (name == "\"" && operands.size >= 3) {
                    (operands[0] as? COSNumber)?.let { tw = it.floatValue() }
                    (operands[1] as? COSNumber)?.let { tc = it.floatValue() }
                }
                ops[curOp] = OpState(ts.font, ts.fontSize, tc, tw)
            }
        }
        super.processOperator(operator, operands)
    }

    override fun showForm(form: PDFormXObject) {
        depth++
        try { super.showForm(form) } finally { depth-- }
    }

    // No se llama a super: así no se procesan las letras Type3 como contenido aparte.
    override fun showGlyph(textRenderingMatrix: Matrix, font: PDFont, code: Int, displacement: Vector) {
        val gs = graphicsState
        val ts = gs.textState
        val w0 = displacement.x
        val corners = floatArrayOf(0f, -0.22f, w0, -0.22f, w0, 0.78f, 0f, 0.78f)
        var l = Float.MAX_VALUE; var b = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var t = -Float.MAX_VALUE
        for (i in 0 until 4) {
            val p = textRenderingMatrix.transformPoint(corners[i * 2], corners[i * 2 + 1])
            l = minOf(l, p.x); r = maxOf(r, p.x); b = minOf(b, p.y); t = maxOf(t, p.y)
        }
        val color = runCatching { 0xFF000000.toInt() or gs.nonStrokingColor.toRGB() }.getOrDefault(0xFF000000.toInt())
        val mode = ts.renderingMode
        val unicode = runCatching { font.toUnicode(code) }.getOrNull().orEmpty()
        out += GlyphRec(
            seq = out.size, op = if (depth == 0) curOp else -1, ord = ord++, unicode = unicode, font = font,
            trm = textRenderingMatrix.clone(), charSpacing = ts.characterSpacing, fontSize = ts.fontSize, color = color,
            invisible = mode == RenderingMode.NEITHER || mode == RenderingMode.NEITHER_CLIP,
            user = floatArrayOf(l, b, r, t),
        )
    }

    companion object {
        fun scan(page: PDPage): PageScan {
            val s = GlyphScanner()
            s.processPage(page)
            return PageScan(s.out, s.topOps, s.ops)
        }
    }
}

/** Un renglón (o trozo de renglón) del PDF con la misma fuente, tamaño y color. */
data class TextRun(
    val targets: List<Int>,
    val text: String,
    /** Caja en pantalla (espacio de pantalla de la página). */
    val box: PtRect,
    val color: Int,
    val fontLabel: String,
    val sizePt: Float,
    val serif: Boolean,
    val bold: Boolean,
    val italic: Boolean,
    val mono: Boolean,
)

/** Respuesta al tocar el texto con la herramienta Editar. */
sealed interface RunPick {
    data class Found(val run: TextRun) : RunPick
    data class Refused(val message: String) : RunPick
}

internal object TextEditing {
    /** Busca el renglón del PDF que hay en (x, y) (espacio de pantalla). */
    fun pick(scan: PageScan, g: PageGeometry, x: Float, y: Float): RunPick {
        val boxes = scan.glyphs.map { displayBox(it, g) }
        val visible = scan.glyphs.indices.filter { scan.glyphs[it].unicode.isNotBlank() }
        if (visible.isEmpty()) return RunPick.Refused("Esta página no tiene texto que se pueda editar.")
        var hit = visible.firstOrNull { boxes[it].contains(x, y, 2f) } ?: -1
        if (hit < 0) {
            val near = visible.minByOrNull { boxes[it].distanceTo(x, y) }
            if (near != null && boxes[near].distanceTo(x, y) <= 8f) hit = near
        }
        if (hit < 0) return RunPick.Refused("Toca justo encima del texto que quieres cambiar.")
        val first = scan.glyphs[hit]
        if (first.invisible) {
            return RunPick.Refused("Este texto viene de un escaneo (está escondido bajo la imagen): no se puede editar.")
        }
        val members = scan.glyphs.indices.filter { i ->
            val o = scan.glyphs[i]
            !o.invisible && o.color == first.color && fontName(o.font) == fontName(first.font) &&
                abs(o.size - first.size) <= first.size * 0.06f && sameLine(boxes[i], boxes[hit])
        }.sortedBy { boxes[it].left }
        val (runIdx, text) = TextRuns.expand(members.map { boxes[it] }, members.map { scan.glyphs[it].unicode }, members.indexOf(hit))
        val targets = runIdx.map { members[it] }
        if (targets.isEmpty() || text.isBlank()) return RunPick.Refused("Toca justo encima del texto que quieres cambiar.")
        val box = targets.map { boxes[it] }.reduce(PtRect::union)
        val st = style(first.font)
        return RunPick.Found(
            TextRun(
                targets = targets, text = text, box = box, color = first.color,
                fontLabel = cleanName(first.font), sizePt = first.size,
                serif = st.serif, bold = st.bold, italic = st.italic, mono = st.mono,
            ),
        )
    }

    private fun sameLine(a: PtRect, b: PtRect): Boolean {
        val overlap = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
        return overlap >= minOf(a.height, b.height) * 0.6f
    }

    fun displayBox(rec: GlyphRec, g: PageGeometry): PtRect = g.rectToDisplay(rec.user[0], rec.user[1], rec.user[2], rec.user[3])

    fun fontName(f: PDFont): String = f.name.orEmpty()

    /** Nombre para mostrar: sin el prefijo de subconjunto ("ABCDEF+Calibri" → "Calibri"). */
    fun cleanName(f: PDFont): String {
        val n = f.name.orEmpty()
        val base = if (n.length > 7 && n[6] == '+') n.substring(7) else n
        return base.replace(',', ' ').replace('-', ' ').trim().ifEmpty { "Fuente del PDF" }
    }

    data class Style(val serif: Boolean, val bold: Boolean, val italic: Boolean, val mono: Boolean)

    fun style(f: PDFont): Style {
        val name = cleanName(f).lowercase()
        val d = runCatching { f.fontDescriptor }.getOrNull()
        val bold = listOf("bold", "black", "heavy", "semibold", "demi").any { it in name } ||
            (d?.fontWeight ?: 0f) >= 600f || d?.isForceBold == true
        val italic = "italic" in name || "oblique" in name || d?.isItalic == true || abs(d?.italicAngle ?: 0f) > 0.5f
        val mono = listOf("courier", "mono", "consol", "menlo", "typewriter").any { it in name } || d?.isFixedPitch == true
        val sansHint = listOf("sans", "arial", "helvet", "calibri", "verdana", "tahoma", "segoe", "roboto", "inter", "open", "lato", "gothic")
            .any { it in name }
        val serifHint = listOf("times", "serif", "georgia", "garamond", "cambria", "book", "roman", "minion", "palatino", "baskerville", "caslon")
            .any { it in name }
        val serif = !mono && !sansHint && (serifHint || d?.isSerif == true)
        return Style(serif, bold, italic, mono)
    }

    /** Fuente estándar parecida, para cuando la del PDF no trae todas las letras. */
    fun similar(f: PDFont): PDType1Font {
        val s = style(f)
        return when {
            s.mono -> when { s.bold && s.italic -> PDType1Font.COURIER_BOLD_OBLIQUE; s.bold -> PDType1Font.COURIER_BOLD; s.italic -> PDType1Font.COURIER_OBLIQUE; else -> PDType1Font.COURIER }
            s.serif -> when { s.bold && s.italic -> PDType1Font.TIMES_BOLD_ITALIC; s.bold -> PDType1Font.TIMES_BOLD; s.italic -> PDType1Font.TIMES_ITALIC; else -> PDType1Font.TIMES_ROMAN }
            else -> when { s.bold && s.italic -> PDType1Font.HELVETICA_BOLD_OBLIQUE; s.bold -> PDType1Font.HELVETICA_BOLD; s.italic -> PDType1Font.HELVETICA_OBLIQUE; else -> PDType1Font.HELVETICA }
        }
    }

    fun similarLabel(f: PDFont): String {
        val s = style(f)
        return when { s.mono -> "Courier"; s.serif -> "Times"; else -> "Helvetica" }
    }

    /** true si la fuente del PDF puede escribir todas las letras de [text] (los espacios se hacen moviendo el texto). */
    fun canWrite(font: PDFont, text: String): Boolean = text.split('\n', ' ').filter { it.isNotEmpty() }.all { word ->
        runCatching {
            val bytes = font.encode(word)
            val input = ByteArrayInputStream(bytes)
            var ok = bytes.isNotEmpty()
            while (ok && input.available() > 0) {
                val code = font.readCode(input)
                if (font is PDVectorFont && !font.hasGlyph(code)) ok = false
            }
            ok
        }.getOrDefault(false)
    }

    /**
     * Aplica las ediciones [edits] a [page]: quita las letras originales del contenido y escribe el texto
     * nuevo. Las letras que no se pueden quitar (dentro de un bloque XObject) se tapan con el color de fondo.
     */
    fun apply(doc: PDDocument, page: PDPage, edits: List<Annot.TextEdit>) {
        if (edits.isEmpty()) return
        val scan = GlyphScanner.scan(page)
        val wanted = edits.flatMap { it.targets }.toSet()
        val removals = HashMap<Int, MutableSet<Int>>()
        for (i in wanted) {
            val rec = scan.glyphs.getOrNull(i) ?: continue
            if (rec.op >= 0) removals.getOrPut(rec.op) { HashSet() } += rec.ord
        }
        val removed = HashSet<Int>()
        if (removals.isNotEmpty()) {
            val tokens = runCatching { PDFStreamParser(page).also { it.parse() }.tokens }.getOrNull()
            if (tokens != null && tokens.count { it is Operator } == scan.topOps) {
                val doable = removals.filterKeys { op -> scan.ops[op]?.let { it.font != null && !it.font.isVertical && it.fontSize != 0f } == true }
                val rewritten = if (doable.isEmpty()) null else runCatching { rewrite(tokens, doable, scan.ops) }.getOrNull()
                if (rewritten != null) {
                    val stream = PDStream(doc)
                    stream.createOutputStream(COSName.FLATE_DECODE).use { ContentStreamWriter(it).writeTokens(rewritten) }
                    page.setContents(stream)
                    for (i in wanted) {
                        val rec = scan.glyphs.getOrNull(i) ?: continue
                        if (rec.op >= 0 && doable[rec.op]?.contains(rec.ord) == true) removed += i
                    }
                }
            }
        }
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
            for (e in edits) {
                val recs = e.targets.mapNotNull { scan.glyphs.getOrNull(it) }
                if (recs.isEmpty()) continue
                // Lo que no se pudo quitar se tapa con el fondo.
                val left = recs.filter { it.seq !in removed }
                if (left.isNotEmpty()) {
                    val bg = e.background
                    cs.setNonStrokingColor(((bg shr 16) and 0xFF) / 255f, ((bg shr 8) and 0xFF) / 255f, (bg and 0xFF) / 255f)
                    val l = left.minOf { it.user[0] } - 0.5f; val b = left.minOf { it.user[1] } - 0.5f
                    val r = left.maxOf { it.user[2] } + 0.5f; val t = left.maxOf { it.user[3] } + 0.5f
                    cs.addRect(l, b, r - l, t - b)
                    cs.fill()
                }
                writeText(cs, recs.first(), e.text)
            }
        }
    }

    private fun writeText(cs: PDPageContentStream, first: GlyphRec, text: String) {
        if (text.isBlank()) return
        val same = canWrite(first.font, text)
        val font: PDFont = if (same) first.font else similar(first.font)
        val clean = if (same) text else AnnotWriter.sanitize(text)
        val c = first.color
        cs.beginText()
        cs.setFont(font, 1f)
        cs.setNonStrokingColor(((c shr 16) and 0xFF) / 255f, ((c shr 8) and 0xFF) / 255f, (c and 0xFF) / 255f)
        if (first.charSpacing != 0f && first.fontSize != 0f) cs.setCharacterSpacing(first.charSpacing / first.fontSize)
        val space = runCatching { font.spaceWidth }.getOrDefault(0f).takeIf { it > 0f } ?: 250f
        clean.split('\n').forEachIndexed { i, line ->
            cs.setTextMatrix(Matrix(1f, 0f, 0f, 1f, 0f, -1.2f * i).multiply(first.trm))
            val parts = ArrayList<Any>()
            line.split(' ').forEachIndexed { k, word ->
                if (k > 0) parts += -space
                if (word.isNotEmpty()) parts += word
            }
            if (parts.isNotEmpty()) cs.showTextWithPositioning(parts.toTypedArray())
        }
        cs.endText()
    }

    /** Cambia los operadores de texto para quitar las letras [removals] (operador → letras) sin mover las demás. */
    fun rewrite(tokens: List<Any>, removals: Map<Int, Set<Int>>, states: Map<Int, OpState>): List<Any> {
        val out = ArrayList<Any>(tokens.size + 16)
        val pending = ArrayList<Any>()
        val tj = Operator.getOperator("TJ")
        var op = 0
        for (t in tokens) {
            if (t !is Operator) { pending.add(t); continue }
            val rem = removals[op]
            val st = states[op]
            if (rem == null || st?.font == null) {
                out.addAll(pending); out.add(t)
            } else {
                when (t.name) {
                    "Tj" -> {
                        out.addAll(pending.dropLast(1))
                        out.add(rebuild(listOf(pending.last() as COSBase), st, rem)); out.add(tj)
                    }
                    "TJ" -> {
                        out.addAll(pending.dropLast(1))
                        val arr = pending.last() as COSArray
                        out.add(rebuild((0 until arr.size()).map { arr.getObject(it) }, st, rem)); out.add(tj)
                    }
                    "'" -> {
                        out.addAll(pending.dropLast(1)); out.add(Operator.getOperator("T*"))
                        out.add(rebuild(listOf(pending.last() as COSBase), st, rem)); out.add(tj)
                    }
                    "\"" -> {
                        out.add(pending[0]); out.add(Operator.getOperator("Tw"))
                        out.add(pending[1]); out.add(Operator.getOperator("Tc"))
                        out.add(Operator.getOperator("T*"))
                        out.add(rebuild(listOf(pending[2] as COSBase), st, rem)); out.add(tj)
                    }
                    else -> { out.addAll(pending); out.add(t) }
                }
            }
            pending.clear()
            op++
        }
        out.addAll(pending)
        return out
    }

    private fun rebuild(items: List<COSBase>, st: OpState, rem: Set<Int>): COSArray {
        val font = st.font!!
        val arr = COSArray()
        val buf = ByteArrayOutputStream()
        var adj = 0f
        var ord = 0
        fun flush() {
            if (buf.size() > 0) { arr.add(COSString(buf.toByteArray())); buf.reset() }
        }
        for (item in items) {
            when (item) {
                is COSNumber -> { flush(); adj += item.floatValue() }
                is COSString -> {
                    val bytes = item.bytes
                    val input = ByteArrayInputStream(bytes)
                    while (input.available() > 0) {
                        val start = bytes.size - input.available()
                        val code = font.readCode(input)
                        val end = bytes.size - input.available()
                        if (ord in rem) {
                            flush()
                            val w0 = runCatching { font.getDisplacement(code).x }.getOrDefault(0f)
                            val tw = if (end - start == 1 && code == 32) st.wordSpacing else 0f
                            adj -= w0 * 1000f + (st.charSpacing + tw) * 1000f / st.fontSize
                        } else {
                            if (adj != 0f) { flush(); arr.add(COSFloat(adj)); adj = 0f }
                            buf.write(bytes, start, end - start)
                        }
                        ord++
                    }
                }
                else -> Unit
            }
        }
        flush()
        if (adj != 0f) arr.add(COSFloat(adj))
        return arr
    }
}
