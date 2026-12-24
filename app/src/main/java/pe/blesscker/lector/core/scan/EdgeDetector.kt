package pe.blesscker.lector.core.scan

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Imagen en escala de grises: un byte (sin signo) por píxel, fila por fila. */
class Gray(val width: Int, val height: Int, val px: ByteArray) {
    init { require(px.size >= width * height) }
    operator fun get(x: Int, y: Int): Int = px[y * width + x].toInt() and 0xFF

    /** Promedio por bloques hasta que el lado largo quede en [maxSide] o menos. */
    fun downscale(maxSide: Int): Gray {
        val f = (max(width, height) + maxSide - 1) / maxSide
        if (f <= 1) return this
        val w = width / f; val h = height / f
        val out = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0
            for (dy in 0 until f) { val row = (y * f + dy) * width + x * f; for (dx in 0 until f) s += px[row + dx].toInt() and 0xFF }
            out[y * w + x] = (s / (f * f)).toByte()
        }
        return Gray(w, h, out)
    }

    companion object {
        /** Desde píxeles ARGB. */
        fun fromArgb(width: Int, height: Int, argb: IntArray): Gray =
            Gray(width, height, ByteArray(width * height) { ScanFilters.luma(argb[it]).toByte() })
    }
}

/**
 * Busca el documento en la imagen, sin librerías: bordes (Sobel) → lo que no se alcanza desde el
 * marco de la foto sin cruzar un borde es "objeto" → la mancha más grande → su envolvente convexa
 * → el cuadrilátero de mayor área dentro de ella. Si no sale, prueba con la zona clara (papel
 * sobre fondo oscuro). Devuelve esquinas normalizadas (0..1) o null si no hay un documento claro.
 */
object EdgeDetector {
    const val WORK_SIDE = 256
    private const val MIN_AREA = 0.12f
    private const val MIN_FILL = 0.82f
    /** Casi todo el cuadro: no es un documento encontrado, es el cuadro entero. */
    private const val MAX_AREA = 0.96f
    private const val MIN_CONTRAST = 50

    fun detect(src: Gray): Quad? {
        val g = blur(blur(src.downscale(WORK_SIDE)))
        val w = g.width; val h = g.height
        if (w < 16 || h < 16) return null
        return fromMask(edgeObjectMask(g), w, h) ?: brightMask(g)?.let { fromMask(it, w, h) }
    }

    /** true = objeto (no alcanzable desde el marco sin cruzar bordes). */
    private fun edgeObjectMask(g: Gray): BooleanArray {
        val w = g.width; val h = g.height
        val mag = IntArray(w * h)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val gx = (g[x + 1, y - 1] + 2 * g[x + 1, y] + g[x + 1, y + 1]) - (g[x - 1, y - 1] + 2 * g[x - 1, y] + g[x - 1, y + 1])
            val gy = (g[x - 1, y + 1] + 2 * g[x, y + 1] + g[x + 1, y + 1]) - (g[x - 1, y - 1] + 2 * g[x, y - 1] + g[x + 1, y - 1])
            mag[y * w + x] = abs(gx) + abs(gy)
        }
        val thr = max(40, otsu(IntArray(mag.size) { min(255, mag[it] / 4) }) * 4)
        val edge = BooleanArray(w * h) { mag[it] >= thr }
        val thick = dilate(edge, w, h)
        // Relleno desde el marco por donde no hay borde.
        val bg = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var head = 0; var tail = 0
        fun push(i: Int) { if (!bg[i] && !thick[i]) { bg[i] = true; queue[tail++] = i } }
        for (x in 0 until w) { push(x); push((h - 1) * w + x) }
        for (y in 0 until h) { push(y * w); push(y * w + w - 1) }
        while (head < tail) {
            val i = queue[head++]; val x = i % w; val y = i / w
            if (x > 0) push(i - 1); if (x < w - 1) push(i + 1)
            if (y > 0) push(i - w); if (y < h - 1) push(i + w)
        }
        return BooleanArray(w * h) { !bg[it] }
    }

    /** Zona clara; null si no hay contraste suficiente entre claro y oscuro (no hay papel sobre un fondo). */
    private fun brightMask(g: Gray): BooleanArray? {
        val v = IntArray(g.width * g.height) { g.px[it].toInt() and 0xFF }
        val t = otsu(v)
        var lo = 0L; var nLo = 0; var hi = 0L; var nHi = 0
        for (x in v) if (x > t) { hi += x; nHi++ } else { lo += x; nLo++ }
        if (nLo == 0 || nHi == 0 || hi / nHi - lo / nLo < MIN_CONTRAST) return null
        return BooleanArray(v.size) { v[it] > t }
    }

    private fun fromMask(mask: BooleanArray, w: Int, h: Int): Quad? {
        val (comp, area) = largestComponent(mask, w, h) ?: return null
        if (area < MIN_AREA * w * h) return null
        // Extremos de cada fila: bastan para la envolvente convexa.
        val pts = ArrayList<P>()
        for (y in 0 until h) {
            var lo = -1; var hi = -1
            for (x in 0 until w) if (comp[y * w + x]) { if (lo < 0) lo = x; hi = x }
            if (lo >= 0) { pts.add(P(lo.toFloat(), y.toFloat())); pts.add(P(hi + 1f, y.toFloat())); pts.add(P(lo.toFloat(), y + 1f)); pts.add(P(hi + 1f, y + 1f)) }
        }
        val hull = convexHull(pts)
        if (hull.size < 4) return null
        val q = Quad.ordered(maxAreaQuad(hull))
        if (q.area < MIN_AREA * w * h || q.area > MAX_AREA * w * h || !q.isConvex()) return null
        if (area / q.area < MIN_FILL) return null
        if (q.angles().any { it < 45f || it > 135f }) return null
        return q.scale(1f / w, 1f / h).map { P(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }
    }

    private fun largestComponent(mask: BooleanArray, w: Int, h: Int): Pair<BooleanArray, Int>? {
        val label = IntArray(w * h)
        val queue = IntArray(w * h)
        var best = 0; var bestArea = 0; var next = 0
        for (s in mask.indices) {
            if (!mask[s] || label[s] != 0) continue
            next++
            var head = 0; var tail = 0
            label[s] = next; queue[tail++] = s
            while (head < tail) {
                val i = queue[head++]; val x = i % w; val y = i / w
                fun visit(j: Int) { if (mask[j] && label[j] == 0) { label[j] = next; queue[tail++] = j } }
                if (x > 0) visit(i - 1); if (x < w - 1) visit(i + 1)
                if (y > 0) visit(i - w); if (y < h - 1) visit(i + w)
            }
            if (tail > bestArea) { bestArea = tail; best = next }
        }
        if (best == 0) return null
        return BooleanArray(w * h) { label[it] == best } to bestArea
    }

    /** Cadena monótona; devuelve la envolvente en orden antihorario (matemático). */
    fun convexHull(points: List<P>): List<P> {
        val p = points.distinct().sortedWith(compareBy({ it.x }, { it.y }))
        if (p.size < 3) return p
        fun cross(o: P, a: P, b: P) = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)
        val lower = ArrayList<P>()
        for (pt in p) { while (lower.size >= 2 && cross(lower[lower.size - 2], lower.last(), pt) <= 0) lower.removeAt(lower.lastIndex); lower.add(pt) }
        val upper = ArrayList<P>()
        for (pt in p.asReversed()) { while (upper.size >= 2 && cross(upper[upper.size - 2], upper.last(), pt) <= 0) upper.removeAt(upper.lastIndex); upper.add(pt) }
        lower.removeAt(lower.lastIndex); upper.removeAt(upper.lastIndex)
        return lower + upper
    }

    /** Las 4 esquinas de la envolvente que encierran el mayor área. */
    fun maxAreaQuad(hull: List<P>): List<P> {
        val n = hull.size
        if (n <= 4) return (hull + hull).take(4)
        fun tri(a: P, b: P, c: P) = abs((b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x))
        var best = -1f
        var res = hull.take(4)
        for (i in 0 until n) for (j in i + 2 until n) {
            var bk = -1; var ak = -1f
            for (k in i + 1 until j) { val a = tri(hull[i], hull[k], hull[j]); if (a > ak) { ak = a; bk = k } }
            var bl = -1; var al = -1f
            var l = (j + 1) % n
            while (l != i) { val a = tri(hull[j], hull[l], hull[i]); if (a > al) { al = a; bl = l }; l = (l + 1) % n }
            if (bk < 0 || bl < 0) continue
            if (ak + al > best) { best = ak + al; res = listOf(hull[i], hull[bk], hull[j], hull[bl]) }
        }
        return res
    }

    private fun blur(g: Gray): Gray {
        val w = g.width; val h = g.height
        val out = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0; var n = 0
            for (dy in -1..1) { val yy = y + dy; if (yy < 0 || yy >= h) continue
                for (dx in -1..1) { val xx = x + dx; if (xx < 0 || xx >= w) continue; s += g[xx, yy]; n++ } }
            out[y * w + x] = (s / n).toByte()
        }
        return Gray(w, h, out)
    }

    private fun dilate(m: BooleanArray, w: Int, h: Int): BooleanArray = BooleanArray(w * h) { i ->
        val x = i % w; val y = i / w
        var on = false
        for (dy in -1..1) { val yy = y + dy; if (yy < 0 || yy >= h || on) continue
            for (dx in -1..1) { val xx = x + dx; if (xx in 0 until w && m[yy * w + xx]) { on = true; break } } }
        on
    }

    /** Umbral de Otsu para valores 0..255. */
    fun otsu(v: IntArray): Int {
        val hist = IntArray(256)
        for (x in v) hist[x.coerceIn(0, 255)]++
        val total = v.size.toDouble()
        var sum = 0.0
        for (i in 0..255) sum += i * hist[i].toDouble()
        var sumB = 0.0; var wB = 0.0; var best = 0.0; var t = 0
        for (i in 0..255) {
            wB += hist[i]; if (wB == 0.0) continue
            val wF = total - wB; if (wF == 0.0) break
            sumB += i * hist[i].toDouble()
            val mB = sumB / wB; val mF = (sum - sumB) / wF
            val between = wB * wF * (mB - mF) * (mB - mF)
            if (between > best) { best = between; t = i }
        }
        return t
    }
}

/**
 * Captura sola: el documento tiene que estar quieto [holdMs]. Después de capturar no vuelve a
 * disparar hasta que el documento se mueva bastante o desaparezca (cambio de hoja).
 */
class StillnessDetector(
    private val holdMs: Long = 1200,
    private val tolerance: Float = 0.015f,
    private val rearm: Float = 0.10f,
) {
    private var since: Long = -1
    private var anchor: Quad? = null
    private var captured: Quad? = null

    /** Progreso de 0 a 1 hacia la captura (para mostrarlo); 1 = capturar ahora. */
    fun update(q: Quad?, nowMs: Long): Float {
        if (q == null) { since = -1; anchor = null; captured = null; return 0f }
        val c = captured
        if (c != null) {
            if (q.maxCornerDistance(c) > rearm) captured = null else return 0f
        }
        val a = anchor
        if (a == null || q.maxCornerDistance(a) > tolerance) { anchor = q; since = nowMs; return 0f }
        return ((nowMs - since).toFloat() / holdMs).coerceIn(0f, 1f)
    }

    fun markCaptured(q: Quad) { captured = q; anchor = null; since = -1 }
}
