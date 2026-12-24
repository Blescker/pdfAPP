package pe.blesscker.lector.core.scan

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Punto con coordenadas normalizadas (0..1) o en píxeles, según quién lo use. */
data class P(val x: Float, val y: Float) {
    fun dist(o: P) = hypot(x - o.x, y - o.y)
}

/** Cuadrilátero del documento: arriba-izq, arriba-der, abajo-der, abajo-izq (sentido horario en pantalla). */
data class Quad(val tl: P, val tr: P, val br: P, val bl: P) {
    val points: List<P> get() = listOf(tl, tr, br, bl)

    fun map(f: (P) -> P) = Quad(f(tl), f(tr), f(br), f(bl))
    fun scale(sx: Float, sy: Float) = map { P(it.x * sx, it.y * sy) }

    /** Área (fórmula del cordón). */
    val area: Float get() {
        val p = points
        var s = 0f
        for (i in 0 until 4) { val a = p[i]; val b = p[(i + 1) % 4]; s += a.x * b.y - b.x * a.y }
        return abs(s) / 2f
    }

    /** Mayor distancia entre esquinas correspondientes. */
    fun maxCornerDistance(o: Quad): Float = points.zip(o.points).maxOf { (a, b) -> a.dist(b) }

    /** Ángulos interiores, en grados. */
    fun angles(): List<Float> = (0 until 4).map { i ->
        val p = points
        val a = p[(i + 3) % 4]; val b = p[i]; val c = p[(i + 1) % 4]
        val ux = a.x - b.x; val uy = a.y - b.y; val vx = c.x - b.x; val vy = c.y - b.y
        val d = (hypot(ux, uy) * hypot(vx, vy)).coerceAtLeast(1e-6f)
        Math.toDegrees(acos(((ux * vx + uy * vy) / d).coerceIn(-1f, 1f).toDouble())).toFloat()
    }

    fun isConvex(): Boolean {
        val p = points
        var sign = 0
        for (i in 0 until 4) {
            val a = p[i]; val b = p[(i + 1) % 4]; val c = p[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            val s = if (cross > 0) 1 else if (cross < 0) -1 else 0
            if (s == 0) return false
            if (sign == 0) sign = s else if (s != sign) return false
        }
        return true
    }

    companion object {
        val FULL = Quad(P(0f, 0f), P(1f, 0f), P(1f, 1f), P(0f, 1f))

        /** Ordena 4 puntos cualesquiera como arriba-izq, arriba-der, abajo-der, abajo-izq. */
        fun ordered(pts: List<P>): Quad {
            require(pts.size == 4)
            val cx = pts.sumOf { it.x.toDouble() }.toFloat() / 4f
            val cy = pts.sumOf { it.y.toDouble() }.toFloat() / 4f
            // Sentido horario en pantalla (y hacia abajo) = ángulo creciente con atan2(y, x).
            val byAngle = pts.sortedBy { kotlin.math.atan2((it.y - cy).toDouble(), (it.x - cx).toDouble()) }
            val start = byAngle.indices.minBy { byAngle[it].x + byAngle[it].y }
            val r = (0 until 4).map { byAngle[(start + it) % 4] }
            return Quad(r[0], r[1], r[2], r[3])
        }
    }
}

object ScanGeometry {
    /**
     * Lleva un cuadrilátero normalizado del cuadro del sensor al cuadro derecho, cuando la imagen
     * debe girarse [degrees] en sentido horario para verse derecha.
     */
    fun rotateUpright(q: Quad, degrees: Int): Quad {
        val f: (P) -> P = when (((degrees % 360) + 360) % 360) {
            90 -> { p -> P(1f - p.y, p.x) }
            180 -> { p -> P(1f - p.x, 1f - p.y) }
            270 -> { p -> P(p.y, 1f - p.x) }
            else -> return q
        }
        return Quad.ordered(q.points.map(f))
    }

    /**
     * Tamaño del documento enderezado a partir de sus esquinas en píxeles: el promedio de los
     * lados opuestos, con el lado largo a lo más [maxSide].
     */
    fun outputSize(q: Quad, maxSide: Int): Pair<Int, Int> {
        val w = (q.tl.dist(q.tr) + q.bl.dist(q.br)) / 2f
        val h = (q.tl.dist(q.bl) + q.tr.dist(q.br)) / 2f
        val k = minOf(1f, maxSide / max(w, h).coerceAtLeast(1f))
        return (w * k).roundToInt().coerceAtLeast(1) to (h * k).roundToInt().coerceAtLeast(1)
    }

    /** Diagonal de la imagen normalizada (para tolerancias relativas). */
    val UNIT_DIAGONAL = sqrt(2f)
}
