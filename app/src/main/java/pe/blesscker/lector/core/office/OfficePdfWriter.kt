package pe.blesscker.lector.core.office

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import androidx.core.graphics.withTranslation
import java.io.OutputStream

/**
 * Convierte la vista simple a PDF: el mismo contenido que se ve en pantalla (texto con formato
 * básico, tablas e imágenes; hojas de cálculo como cuadrícula). No imita el diseño original.
 */
class OfficePdfWriter(private val doc: OfficeDocument) {
    private val pdf = PdfDocument()
    private var page: PdfDocument.Page? = null
    private var pageNo = 0

    /** Páginas escritas (después de [write]). */
    val pages: Int get() = pageNo
    private var y = 0f
    private var w = A4_W
    private var h = A4_H
    private var margin = MARGIN

    private val canvas: Canvas get() = page!!.canvas
    private val bottom: Float get() = h - margin
    private val contentWidth: Float get() = w - 2 * margin

    private val line = Paint().apply { color = Color.rgb(0xBB, 0xBB, 0xB6); style = Paint.Style.STROKE; strokeWidth = 0.6f }
    private val headerFill = Paint().apply { color = Color.rgb(0xEC, 0xEC, 0xE8); style = Paint.Style.FILL }

    fun write(out: OutputStream, progress: (Float) -> Unit = {}) {
        try {
            if (doc.format.isSheet) writeSheets(progress) else writeBlocks(progress)
            if (page == null) newPage()
            finishPage()
            pdf.writeTo(out)
        } finally {
            pdf.close()
        }
    }

    // ---------- Páginas ----------

    private fun newPage() {
        finishPage()
        pageNo++
        page = pdf.startPage(PdfDocument.PageInfo.Builder(w.toInt(), h.toInt(), pageNo).create())
        y = margin
    }

    private fun finishPage() {
        page?.let { pdf.finishPage(it) }
        page = null
    }

    private fun ensure(height: Float) {
        if (page == null || (y + height > bottom && y > margin)) newPage()
    }

    // ---------- Documentos de texto ----------

    private fun writeBlocks(progress: (Float) -> Unit) {
        w = A4_W; h = A4_H; margin = MARGIN
        newPage()
        val blocks = doc.blocks
        for ((i, b) in blocks.withIndex()) {
            when (b) {
                is Para -> para(b)
                is Table -> table(b)
                is Picture -> picture(b)
            }
            if (i % 20 == 0) progress(i.toFloat() / blocks.size)
        }
    }

    private fun para(p: Para) {
        if (p.runs.isEmpty()) { y += BODY * 0.8f; return }
        val size = headingSize(p.heading)
        val indent = p.level * INDENT + if (p.marker != null) INDENT else 0f
        val paint = textPaint(size, p.heading > 0)
        val layout = layout(styled(p.runs), paint, contentWidth - indent, alignOf(p.align), justify = p.align == Align.JUSTIFY)
        val before = if (p.heading > 0) size * 0.7f else 0f
        if (page != null && y > margin) y += before
        // El título no se queda solo al pie de la página.
        ensure(if (p.heading > 0) layout.height + BODY * 3 else minOf(layout.height.toFloat(), layout.getLineBottom(0).toFloat()))
        if (p.marker != null) {
            canvas.drawText(p.marker, margin + p.level * INDENT, y + layout.getLineBaseline(0), paint)
        }
        drawSplit(layout, margin + indent)
        y += size * 0.45f
    }

    /** Dibuja un bloque de texto que puede seguir en la página siguiente, cortando entre líneas. */
    private fun drawSplit(layout: StaticLayout, x: Float) {
        var first = 0
        val tops = IntArray(layout.lineCount + 1) { if (it < layout.lineCount) layout.getLineTop(it) else layout.height }
        while (first < layout.lineCount) {
            val last = Pagination.lastLineThatFits(tops, first, bottom - y)
            if (last < first) {
                if (y <= margin) { // ni una línea entra en una página vacía: se dibuja igual
                    drawLines(layout, x, first, first, tops); first++
                } else newPage()
                continue
            }
            drawLines(layout, x, first, last, tops)
            first = last + 1
            if (first < layout.lineCount) newPage()
        }
    }

    private fun drawLines(layout: StaticLayout, x: Float, first: Int, last: Int, tops: IntArray) {
        val top = tops[first].toFloat()
        val height = tops[last + 1] - top
        canvas.withTranslation(x, y - top) {
            clipRect(0f, top, layout.width.toFloat(), top + height)
            layout.draw(this)
        }
        y += height
    }

    /** Texto de una celda en (x, y), recortado al borde de la celda. */
    private fun drawCell(layout: StaticLayout, x: Float, width: Float, height: Float) {
        canvas.withTranslation(x + PAD, y + PAD) {
            clipRect(0f, 0f, width - 2 * PAD, height - 2 * PAD)
            layout.draw(this)
        }
    }

    private fun table(t: Table) {
        val cols = t.columns
        if (cols == 0) return
        val paint = textPaint(TABLE, false)
        val weights = FloatArray(cols)
        for (row in t.rows) {
            var c = 0
            for (cell in row) {
                if (cell.span == 1 && c < cols) {
                    val longest = cell.text.split('\n').maxOfOrNull { paint.measureText(it) } ?: 0f
                    weights[c] = maxOf(weights[c], longest)
                }
                c += cell.span
            }
        }
        val widths = Pagination.columnWidths(weights, contentWidth, minWidth = 36f)
        y += 4f
        for (row in t.rows) {
            val layouts = ArrayList<Pair<Float, StaticLayout>>()
            var x = margin
            var c = 0
            for (cell in row) {
                val span = cell.span.coerceAtMost(cols - c).coerceAtLeast(1)
                val cw = (c until c + span).sumOf { widths.getOrElse(it) { 0f }.toDouble() }.toFloat()
                val text = SpannableStringBuilder()
                cell.paras.forEachIndexed { i, p -> if (i > 0) text.append('\n'); text.append(styled(p.runs)) }
                layouts += x to layout(text, paint, (cw - 2 * PAD).coerceAtLeast(8f), alignOf(cell.paras.firstOrNull()?.align ?: Align.START), false)
                x += cw; c += span
            }
            val maxH = (bottom - margin) - 2 * PAD
            val rowH = (layouts.maxOfOrNull { it.second.height.toFloat() } ?: 0f).coerceAtMost(maxH) + 2 * PAD
            ensure(rowH)
            var cx = margin
            c = 0
            for ((i, cell) in row.withIndex()) {
                val span = cell.span.coerceAtMost(cols - c).coerceAtLeast(1)
                val cw = (c until c + span).sumOf { widths.getOrElse(it) { 0f }.toDouble() }.toFloat()
                canvas.drawRect(RectF(cx, y, cx + cw, y + rowH), line)
                drawCell(layouts[i].second, cx, cw, rowH)
                cx += cw; c += span
            }
            if (cx < margin + contentWidth - 0.5f) canvas.drawRect(RectF(cx, y, margin + contentWidth, y + rowH), line)
            y += rowH
        }
        y += 10f
    }

    private fun picture(p: Picture) {
        val bytes = doc.images[p.path] ?: return
        val bmp = OfficeImages.decode(bytes, 1400) ?: return
        try {
            val natural = OfficeImages.naturalSize(bytes)
            var pw = p.widthPt ?: (natural?.first ?: bmp.width) * 0.75f
            var ph = p.heightPt ?: (natural?.second ?: bmp.height) * 0.75f
            if (pw <= 0f || ph <= 0f) { pw = bmp.width.toFloat(); ph = bmp.height.toFloat() }
            val scale = minOf(1f, contentWidth / pw, (bottom - margin) / ph)
            pw *= scale; ph *= scale
            ensure(ph)
            canvas.drawBitmap(bmp, null, RectF(margin, y, margin + pw, y + ph), Paint(Paint.FILTER_BITMAP_FLAG))
            y += ph + 8f
        } finally {
            bmp.recycle()
        }
    }

    // ---------- Hojas de cálculo ----------

    private fun writeSheets(progress: (Float) -> Unit) {
        w = A4_H; h = A4_W; margin = SHEET_MARGIN
        val sheets = doc.sheets.filter { it.rows.isNotEmpty() }
        val paint = textPaint(CELL, false)
        val bold = textPaint(CELL, true)
        for ((si, sheet) in sheets.withIndex()) {
            val cols = sheet.columns
            val headW = maxOf(24f, bold.measureText(sheet.rows.size.toString()) + 2 * PAD)
            val widths = FloatArray(cols) { c ->
                val longest = sheet.rows.asSequence().take(400).map { r -> r.getOrNull(c).orEmpty() }
                    .maxOfOrNull { t -> t.split('\n').maxOf { paint.measureText(it) } } ?: 0f
                (longest + 2 * PAD).coerceIn(30f, 170f)
            }
            val groups = Pagination.groupColumns(widths, contentWidth - headW)
            for (g in groups) {
                newPage()
                fun title() {
                    val tp = textPaint(13f, true)
                    val label = sheet.name + if (groups.size > 1) "  ·  columnas ${CellValues.columnName(g.first)}–${CellValues.columnName(g.last)}" else ""
                    canvas.drawText(label, margin, y - tp.ascent(), tp)
                    y += 22f
                    header(g, widths, headW, bold)
                }
                title()
                for ((r, row) in sheet.rows.withIndex()) {
                    val ls = g.map { c ->
                        layout(row.getOrNull(c).orEmpty(), paint, widths[c] - 2 * PAD, if (isNumber(row.getOrNull(c))) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL, false, maxLines = 4)
                    }
                    val rowH = (ls.maxOfOrNull { it.height.toFloat() } ?: 0f).coerceAtLeast(CELL * 1.2f) + 2 * PAD
                    if (y + rowH > bottom) { newPage(); title() }
                    var x = margin
                    canvas.drawRect(RectF(x, y, x + headW, y + rowH), headerFill)
                    canvas.drawRect(RectF(x, y, x + headW, y + rowH), line)
                    canvas.drawText((r + 1).toString(), x + PAD, y + PAD - bold.ascent(), bold)
                    x += headW
                    for ((i, c) in g.withIndex()) {
                        canvas.drawRect(RectF(x, y, x + widths[c], y + rowH), line)
                        drawCell(ls[i], x, widths[c], rowH)
                        x += widths[c]
                    }
                    y += rowH
                }
            }
            progress((si + 1f) / sheets.size)
        }
    }

    private fun header(g: IntRange, widths: FloatArray, headW: Float, bold: TextPaint) {
        val hh = CELL * 1.2f + 2 * PAD
        var x = margin
        canvas.drawRect(RectF(x, y, x + headW, y + hh), headerFill)
        canvas.drawRect(RectF(x, y, x + headW, y + hh), line)
        x += headW
        for (c in g) {
            canvas.drawRect(RectF(x, y, x + widths[c], y + hh), headerFill)
            canvas.drawRect(RectF(x, y, x + widths[c], y + hh), line)
            val name = CellValues.columnName(c)
            canvas.drawText(name, x + (widths[c] - bold.measureText(name)) / 2, y + PAD - bold.ascent(), bold)
            x += widths[c]
        }
        y += hh
    }

    private fun isNumber(s: String?): Boolean = !s.isNullOrBlank() && s.trim().let { t -> t.any { it.isDigit() } && t.all { it.isDigit() || it in "-+.,% " } }

    // ---------- Texto ----------

    private fun textPaint(size: Float, bold: Boolean) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        color = Color.rgb(0x1B, 0x1C, 0x1E)
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    @SuppressLint("WrongConstant") // JUSTIFY_*: valores de LineBreaker, ver arriba
    private fun layout(
        text: CharSequence,
        paint: TextPaint,
        width: Float,
        align: Layout.Alignment,
        justify: Boolean,
        maxLines: Int = Int.MAX_VALUE,
    ): StaticLayout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt().coerceAtLeast(1))
        .setAlignment(align)
        .setLineSpacing(0f, 1.15f)
        .setIncludePad(false)
        .setMaxLines(maxLines)
        .setEllipsize(if (maxLines != Int.MAX_VALUE) TextUtils.TruncateAt.END else null)
        .setJustificationMode(if (justify) JUSTIFY_INTER_WORD else JUSTIFY_NONE)
        .build()

    companion object {
        // Mismos valores que LineBreaker.JUSTIFICATION_MODE_* (esa clase es de Android 10; minSdk es 9).
        private const val JUSTIFY_NONE = 0
        private const val JUSTIFY_INTER_WORD = 1
        const val A4_W = 595f
        const val A4_H = 842f
        private const val MARGIN = 56f
        private const val SHEET_MARGIN = 32f
        private const val BODY = 11f
        private const val TABLE = 9.5f
        private const val CELL = 8.5f
        private const val INDENT = 18f
        private const val PAD = 4f

        fun headingSize(level: Int): Float = when (level) {
            1 -> 20f; 2 -> 16.5f; 3 -> 14f; 4, 5, 6 -> 12f
            else -> BODY
        }

        fun alignOf(a: Align): Layout.Alignment = when (a) {
            Align.CENTER -> Layout.Alignment.ALIGN_CENTER
            Align.END -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_NORMAL
        }

        fun styled(runs: List<TextRun>): SpannableStringBuilder {
            val sb = SpannableStringBuilder()
            for (r in runs) {
                val start = sb.length
                sb.append(r.text)
                val end = sb.length
                if (start == end) continue
                val style = (if (r.bold) Typeface.BOLD else 0) or (if (r.italic) Typeface.ITALIC else 0)
                if (style != 0) sb.setSpan(StyleSpan(style), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (r.underline) sb.setSpan(UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (r.strike) sb.setSpan(StrikethroughSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            return sb
        }
    }
}

/** Cálculos de reparto en página, separados para poder probarlos. */
object Pagination {
    /**
     * [tops] = borde superior de cada línea y, al final, el alto total. Devuelve la última línea
     * desde [first] que entra en [available] puntos, o first − 1 si ninguna entra.
     */
    fun lastLineThatFits(tops: IntArray, first: Int, available: Float): Int {
        var last = first - 1
        val lines = tops.size - 1
        while (last + 1 < lines && tops[last + 2] - tops[first] <= available) last++
        return last
    }

    /** Reparte [total] entre columnas según su texto más largo, sin que ninguna baje de [minWidth]. */
    fun columnWidths(natural: FloatArray, total: Float, minWidth: Float): FloatArray {
        val n = natural.size
        if (n == 0) return natural
        val min = minOf(minWidth, total / n)
        val want = FloatArray(n) { maxOf(natural[it] + 8f, min) }
        val sum = want.sum()
        if (sum <= total) {
            // Sobra espacio: se reparte en proporción para llenar el ancho.
            return FloatArray(n) { want[it] * total / sum }
        }
        // Falta espacio: las columnas angostas se quedan, las anchas se encogen.
        val out = FloatArray(n)
        var fixed = 0f
        var flexible = 0f
        val capped = BooleanArray(n)
        var changed = true
        while (changed) {
            changed = false
            fixed = 0f; flexible = 0f
            for (i in 0 until n) if (capped[i]) fixed += min else flexible += want[i]
            val scale = (total - fixed) / flexible
            for (i in 0 until n) if (!capped[i] && want[i] * scale < min) { capped[i] = true; changed = true }
        }
        val scale = (total - fixed) / flexible.coerceAtLeast(1f)
        for (i in 0 until n) out[i] = if (capped[i]) min else want[i] * scale
        return out
    }

    /** Agrupa columnas consecutivas que entran en [width] (cada grupo, al menos una). */
    fun groupColumns(widths: FloatArray, width: Float): List<IntRange> {
        if (widths.isEmpty()) return listOf(0 until 0)
        val out = ArrayList<IntRange>()
        var start = 0
        var used = 0f
        for (i in widths.indices) {
            if (i > start && used + widths[i] > width) {
                out += start until i
                start = i; used = 0f
            }
            used += widths[i]
        }
        out += start until widths.size
        return out
    }
}

/** Imágenes del documento, reducidas para no gastar memoria. */
object OfficeImages {
    fun naturalSize(bytes: ByteArray): Pair<Int, Int>? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        return if (o.outWidth > 0 && o.outHeight > 0) o.outWidth to o.outHeight else null
    }

    fun decode(bytes: ByteArray, maxPx: Int): Bitmap? {
        val (w, h) = naturalSize(bytes) ?: return null
        var sample = 1
        while (w / (sample * 2) >= maxPx || h / (sample * 2) >= maxPx) sample *= 2
        return runCatching {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull()
    }
}
