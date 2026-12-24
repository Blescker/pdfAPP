package pe.blesscker.lector.core.annot

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/*
 * Modelo de anotaciones de la pantalla Anotar. Todo está en "espacio de pantalla" de la página:
 * puntos PDF (1/72") con el origen arriba a la izquierda, tal como se ve la página (ya girada y
 * recortada). La conversión al espacio del PDF la hace [PageGeometry] al guardar.
 */

data class Pt(val x: Float, val y: Float)

data class PtRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerY: Float get() = (top + bottom) / 2f

    fun union(o: PtRect) = PtRect(min(left, o.left), min(top, o.top), max(right, o.right), max(bottom, o.bottom))
    fun outset(d: Float) = PtRect(left - d, top - d, right + d, bottom + d)
    fun contains(x: Float, y: Float, slop: Float = 0f) =
        x >= left - slop && x <= right + slop && y >= top - slop && y <= bottom + slop

    /** Distancia del punto al rectángulo (0 si está dentro). */
    fun distanceTo(x: Float, y: Float): Float {
        val dx = max(max(left - x, 0f), x - right)
        val dy = max(max(top - y, 0f), y - bottom)
        return hypot(dx, dy)
    }

    companion object {
        fun bounds(points: Iterable<Pt>): PtRect? {
            var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
            var any = false
            for (p in points) { any = true; l = min(l, p.x); t = min(t, p.y); r = max(r, p.x); b = max(b, p.y) }
            return if (any) PtRect(l, t, r, b) else null
        }
    }
}

/** Los 5 colores del mockup. */
enum class AnnotColor(val argb: Int, val label: String) {
    YELLOW(0xFFF5C80A.toInt(), "Amarillo"),
    GREEN(0xFF4CC38A.toInt(), "Verde"),
    BLUE(0xFF4C8DF5.toInt(), "Azul"),
    RED(0xFFE5484D.toInt(), "Rojo"),
    BLACK(0xFF1B1C1E.toInt(), "Negro"),
}

enum class AnnotTool(val label: String) {
    HIGHLIGHT("Resaltar"), UNDERLINE("Subrayar"), PEN("Lápiz"), TEXT("Texto"), EDIT("Editar"), NOTE("Nota"), ERASER("Borrar")
}

/** Medidas comunes para que lo que se ve al anotar sea lo que se guarda. */
object AnnotStyle {
    const val HIGHLIGHT_OPACITY = 0.45f
    const val PEN_WIDTH = 2.5f
    const val UNDERLINE_WIDTH = 1.5f
    const val TEXT_SIZE = 14f
    const val NOTE_SIZE = 22f
    /** Margen alrededor del texto de una caja de texto. */
    const val TEXT_PAD = 2f
    const val MAX_TEXT = 2000
}

/**
 * Una anotación. [source] es su posición en la lista /Annots de la página cuando ya venía en el
 * PDF (para poder borrarla al guardar); null si es nueva.
 */
sealed interface Annot {
    val id: Long
    val page: Int
    val color: Int
    val source: Int?
    fun bounds(): PtRect
    /** true si el toque en (x, y) cae sobre la anotación, con [slop] puntos de tolerancia. */
    fun hit(x: Float, y: Float, slop: Float): Boolean

    data class Markup(
        override val id: Long, override val page: Int, override val color: Int, override val source: Int?,
        val underline: Boolean, val rects: List<PtRect>,
    ) : Annot {
        override fun bounds() = rects.reduce(PtRect::union)
        override fun hit(x: Float, y: Float, slop: Float) = rects.any { it.contains(x, y, slop) }
    }

    data class Ink(
        override val id: Long, override val page: Int, override val color: Int, override val source: Int?,
        val strokes: List<List<Pt>>, val width: Float,
    ) : Annot {
        override fun bounds() = PtRect.bounds(strokes.flatten())!!.outset(width / 2f)
        override fun hit(x: Float, y: Float, slop: Float): Boolean {
            val tol = slop + width / 2f
            return strokes.any { s ->
                if (s.size == 1) hypot(s[0].x - x, s[0].y - y) <= tol
                else s.zipWithNext().any { (a, b) -> Geometry.distanceToSegment(x, y, a, b) <= tol }
            }
        }
    }

    data class FreeText(
        override val id: Long, override val page: Int, override val color: Int, override val source: Int?,
        val rect: PtRect, val text: String, val fontSize: Float,
    ) : Annot {
        override fun bounds() = rect
        override fun hit(x: Float, y: Float, slop: Float) = rect.contains(x, y, slop)
    }

    data class Note(
        override val id: Long, override val page: Int, override val color: Int, override val source: Int?,
        val at: Pt, val text: String,
    ) : Annot {
        override fun bounds() = PtRect(at.x, at.y, at.x + AnnotStyle.NOTE_SIZE, at.y + AnnotStyle.NOTE_SIZE)
        override fun hit(x: Float, y: Float, slop: Float) = bounds().contains(x, y, slop)
    }

    /**
     * Cambio del texto que ya trae el PDF: se quitan las letras [targets] (su orden en el contenido de
     * la página) y se escribe [text] en su lugar con la misma fuente, tamaño y color. Siempre es nueva.
     */
    data class TextEdit(
        override val id: Long, override val page: Int, override val color: Int,
        val box: PtRect, val text: String, val original: String, val targets: List<Int>,
        /** Color del fondo bajo el texto, por si alguna letra no se puede quitar y hay que taparla. */
        val background: Int,
        val fontLabel: String, val sizePt: Float,
    ) : Annot {
        override val source: Int? get() = null
        override fun bounds() = box
        override fun hit(x: Float, y: Float, slop: Float) = box.contains(x, y, slop)
    }
}

/** Arma un renglón editable a partir de las letras de una línea. */
object TextRuns {
    /**
     * [boxes] son las letras de un mismo renglón ordenadas de izquierda a derecha y [chars] su texto.
     * Desde la letra [hit] se extiende a los lados mientras las letras estén cerca (menos de 1,5 veces
     * su altura). Devuelve las letras elegidas y su texto, con espacios donde hay huecos.
     */
    fun expand(boxes: List<PtRect>, chars: List<String>, hit: Int): Pair<List<Int>, String> {
        if (hit !in boxes.indices) return emptyList<Int>() to ""
        val h = boxes[hit].height.coerceAtLeast(0.5f)
        var a = hit
        var b = hit
        var right = boxes[hit].right
        while (b < boxes.lastIndex && boxes[b + 1].left - right < h * 1.5f) { b++; right = max(right, boxes[b].right) }
        var left = boxes[hit].left
        while (a > 0) {
            // La letra anterior termina antes del borde izquierdo del grupo.
            if (left - boxes[a - 1].right >= h * 1.5f) break
            a--; left = min(left, boxes[a].left)
        }
        val sb = StringBuilder()
        var prev: PtRect? = null
        var prevChar = ""
        for (i in a..b) {
            val box = boxes[i]
            val ch = chars[i]
            val p = prev
            // Letra repetida encima de otra (negrita falsa): se quita pero no se escribe dos veces.
            if (p != null && ch == prevChar && abs(box.left - p.left) < h * 0.1f) continue
            if (p != null && box.left - p.right > h * 0.25f && !sb.endsWith(" ") && ch.isNotBlank()) sb.append(' ')
            if (ch.isBlank()) { if (sb.isNotEmpty() && !sb.endsWith(" ")) sb.append(' ') } else sb.append(ch)
            prev = box; prevChar = ch
        }
        return (a..b).toList() to sb.toString().trim()
    }
}

/** Clave de una anotación que ya venía en el PDF: página y posición en su /Annots. */
data class SourceRef(val page: Int, val index: Int)

/**
 * Lista de anotaciones con deshacer y rehacer. Cada acción del usuario es un cambio que quita y
 * agrega anotaciones a la vez (editar una nota = quitar la vieja y poner la nueva).
 */
class AnnotationHistory {
    private data class Change(val removed: List<Annot>, val added: List<Annot>) {
        val page: Int get() = (added.firstOrNull() ?: removed.first()).page
    }

    private val items = LinkedHashMap<Long, Annot>()
    private val undoStack = ArrayDeque<Change>()
    private val redoStack = ArrayDeque<Change>()
    private val baseline = HashMap<Long, Annot>()
    private val loadedPages = HashSet<Int>()
    private var nextId = 1L

    val annotations: List<Annot> get() = items.values.toList()
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun newId(): Long = nextId++

    fun isPageLoaded(page: Int) = page in loadedPages

    /** Agrega las anotaciones que ya traía la página. No entra en el historial. */
    fun loadExisting(page: Int, existing: List<Annot>) {
        if (!loadedPages.add(page)) return
        existing.forEach { items[it.id] = it; baseline[it.id] = it }
    }

    fun add(a: Annot) = apply(Change(emptyList(), listOf(a)))

    fun remove(list: List<Annot>) {
        val present = list.filter { it.id in items }
        if (present.isNotEmpty()) apply(Change(present, emptyList()))
    }

    fun replace(old: Annot, new: Annot) {
        if (old.id in items) apply(Change(listOf(old), listOf(new)))
    }

    private fun apply(c: Change) {
        c.removed.forEach { items.remove(it.id) }
        c.added.forEach { items[it.id] = it }
        undoStack.addLast(c)
        redoStack.clear()
    }

    /** Deshace el último cambio. Devuelve la página donde ocurrió, o null si no había nada. */
    fun undo(): Int? {
        val c = undoStack.removeLastOrNull() ?: return null
        c.added.forEach { items.remove(it.id) }
        c.removed.forEach { items[it.id] = it }
        redoStack.addLast(c)
        return c.page
    }

    /** Rehace el último cambio deshecho. Devuelve su página, o null si no había nada. */
    fun redo(): Int? {
        val c = redoStack.removeLastOrNull() ?: return null
        c.removed.forEach { items.remove(it.id) }
        c.added.forEach { items[it.id] = it }
        undoStack.addLast(c)
        return c.page
    }

    /** Anotaciones nuevas que hay que escribir en el PDF. */
    val added: List<Annot> get() = items.values.filter { it.source == null }

    /** Anotaciones que venían en el PDF y el usuario borró. */
    val removedSources: Set<SourceRef>
        get() = baseline.values.filter { it.id !in items }.mapNotNull { a -> a.source?.let { SourceRef(a.page, it) } }.toSet()

    val hasChanges: Boolean get() = added.isNotEmpty() || removedSources.isNotEmpty()

    fun clear() {
        items.clear(); undoStack.clear(); redoStack.clear(); baseline.clear(); loadedPages.clear()
    }
}

/** Una letra de la página con su caja (espacio de pantalla), en orden de lectura. */
data class Glyph(val box: PtRect)

/** "Se pega al texto": de las letras de la página saca los renglones que cubre un arrastre. */
object TextSnap {
    /** Índice de la letra más cercana a (x, y), o -1 si ninguna está a menos de [maxDist]. */
    fun nearest(glyphs: List<Glyph>, x: Float, y: Float, maxDist: Float): Int {
        var best = -1
        var bestD = maxDist
        glyphs.forEachIndexed { i, g ->
            val d = g.box.distanceTo(x, y)
            if (d < bestD || (d == 0f && best == -1)) { best = i; bestD = d }
            if (d == 0f) return i
        }
        return best
    }

    /** Renglones (un rectángulo por línea) entre las letras [from] y [to], en cualquier orden. */
    fun select(glyphs: List<Glyph>, from: Int, to: Int): List<PtRect> {
        if (glyphs.isEmpty() || from < 0 || to < 0) return emptyList()
        val a = min(from, to).coerceAtMost(glyphs.lastIndex)
        val b = max(from, to).coerceAtMost(glyphs.lastIndex)
        return lines(glyphs.subList(a, b + 1).map { it.box })
    }

    /** La palabra que contiene la letra [i] (letras seguidas sin espacio entre ellas). */
    fun word(glyphs: List<Glyph>, i: Int): IntRange {
        if (i !in glyphs.indices) return IntRange.EMPTY
        var a = i
        var b = i
        while (a > 0 && adjacent(glyphs[a - 1].box, glyphs[a].box)) a--
        while (b < glyphs.lastIndex && adjacent(glyphs[b].box, glyphs[b + 1].box)) b++
        return a..b
    }

    private fun adjacent(prev: PtRect, next: PtRect): Boolean {
        val h = min(prev.height, next.height).coerceAtLeast(0.1f)
        return sameLine(prev, next) && next.left - prev.right < h * 0.2f
    }

    /** Une cajas consecutivas que están en el mismo renglón. */
    fun lines(boxes: List<PtRect>): List<PtRect> {
        val out = ArrayList<PtRect>()
        var cur: PtRect? = null
        for (box in boxes) {
            val c = cur
            cur = if (c != null && sameLine(c, box)) c.union(box) else { c?.let(out::add); box }
        }
        cur?.let(out::add)
        return out
    }

    private fun sameLine(line: PtRect, g: PtRect): Boolean {
        val overlap = min(line.bottom, g.bottom) - max(line.top, g.top)
        val h = min(line.height, g.height).coerceAtLeast(0.1f)
        return overlap >= h * 0.5f && g.left >= line.left - h
    }
}

object Geometry {
    fun distanceToSegment(x: Float, y: Float, a: Pt, b: Pt): Float {
        val dx = b.x - a.x; val dy = b.y - a.y
        val len2 = dx * dx + dy * dy
        if (len2 == 0f) return hypot(x - a.x, y - a.y)
        val t = (((x - a.x) * dx + (y - a.y) * dy) / len2).coerceIn(0f, 1f)
        return hypot(x - (a.x + t * dx), y - (a.y + t * dy))
    }

    /** Simplifica un trazo (Ramer–Douglas–Peucker) para no guardar miles de puntos. */
    fun simplify(points: List<Pt>, epsilon: Float): List<Pt> {
        if (points.size < 3) return points
        val keep = BooleanArray(points.size)
        keep[0] = true; keep[points.lastIndex] = true
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to points.lastIndex)
        while (stack.isNotEmpty()) {
            val (s, e) = stack.removeLast()
            var maxD = 0f; var idx = -1
            for (i in s + 1 until e) {
                val d = distanceToSegment(points[i].x, points[i].y, points[s], points[e])
                if (d > maxD) { maxD = d; idx = i }
            }
            if (idx >= 0 && maxD > epsilon) {
                keep[idx] = true
                stack.addLast(s to idx); stack.addLast(idx to e)
            }
        }
        return points.filterIndexed { i, _ -> keep[i] }
    }
}

/**
 * Pasa del espacio de pantalla de la página (origen arriba a la izquierda, ya girada) al espacio del
 * PDF (origen abajo a la izquierda del MediaBox, sin girar) y al revés. [rotation] es /Rotate
 * (0, 90, 180 o 270, en sentido horario) y el recuadro es el CropBox.
 */
data class PageGeometry(
    val cropLeft: Float, val cropBottom: Float, val cropWidth: Float, val cropHeight: Float, val rotation: Int,
) {
    private val rot = ((rotation % 360) + 360) % 360
    val displayWidth: Float get() = if (rot == 90 || rot == 270) cropHeight else cropWidth
    val displayHeight: Float get() = if (rot == 90 || rot == 270) cropWidth else cropHeight

    fun toUser(x: Float, y: Float): Pt {
        // (u, v): coordenadas sin girar con origen arriba a la izquierda del CropBox.
        val (u, v) = when (rot) {
            90 -> y to cropHeight - x
            180 -> cropWidth - x to cropHeight - y
            270 -> cropWidth - y to x
            else -> x to y
        }
        return Pt(cropLeft + u, cropBottom + cropHeight - v)
    }

    fun toDisplay(ux: Float, uy: Float): Pt {
        val u = ux - cropLeft
        val v = cropBottom + cropHeight - uy
        return when (rot) {
            90 -> Pt(cropHeight - v, u)
            180 -> Pt(cropWidth - u, cropHeight - v)
            270 -> Pt(v, cropWidth - u)
            else -> Pt(u, v)
        }
    }

    fun rectToDisplay(l: Float, b: Float, r: Float, t: Float): PtRect {
        val p1 = toDisplay(l, b); val p2 = toDisplay(r, t)
        return PtRect(min(p1.x, p2.x), min(p1.y, p2.y), max(p1.x, p2.x), max(p1.y, p2.y))
    }
}
