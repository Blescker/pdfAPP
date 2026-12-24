package pe.blesscker.lector.core.canvas

import pe.blesscker.lector.core.annot.Pt
import pe.blesscker.lector.core.annot.PtRect
import kotlin.math.abs

/**
 * Guías que "se pegan" al mover un objeto sobre una hoja (Firmar ahora, el lienzo de la Fase 8 después).
 * Clase pura: entra el rectángulo que el dedo quiere, salen el rectángulo ajustado y las guías activas.
 * Todas las medidas en la misma unidad (puntos PDF de la página, origen arriba a la izquierda).
 */
object SnapGuides {
    enum class Axis {
        /** Línea vertical en x = pos: ajusta left, centro o right. */
        VERTICAL,
        /** Línea horizontal en y = pos: ajusta top, centro o bottom. */
        HORIZONTAL,
    }

    enum class Kind(val label: String) {
        CENTER("Centro"), MARGIN("Margen"), EDGE("Borde"), OBJECT("Alineado"),
        /** Línea dibujada en el PDF: solo se pega la base del objeto ("Sobre la línea"). */
        LINE("Sobre la línea"),
    }

    /**
     * Una guía. Para [Kind.LINE], [from]..[to] es el tramo horizontal de la línea: solo atrae si el
     * objeto queda (al menos en parte) encima de ese tramo.
     */
    data class Guide(
        val axis: Axis,
        val pos: Float,
        val kind: Kind,
        val from: Float = Float.NEGATIVE_INFINITY,
        val to: Float = Float.POSITIVE_INFINITY,
    ) {
        val label: String get() = kind.label
    }

    data class Result(val rect: PtRect, val active: List<Guide>) {
        /** Clave para saber si entró en una guía nueva (y vibrar solo entonces). */
        val key: Set<Pair<Axis, Float>> get() = active.map { it.axis to it.pos }.toSet()
    }

    /** Guías de una hoja: bordes, márgenes y centros. */
    fun sheet(width: Float, height: Float, margin: Float, edges: Boolean = true): List<Guide> = buildList {
        add(Guide(Axis.VERTICAL, width / 2f, Kind.CENTER))
        add(Guide(Axis.HORIZONTAL, height / 2f, Kind.CENTER))
        if (margin > 0f && margin * 2 < width && margin * 2 < height) {
            add(Guide(Axis.VERTICAL, margin, Kind.MARGIN)); add(Guide(Axis.VERTICAL, width - margin, Kind.MARGIN))
            add(Guide(Axis.HORIZONTAL, margin, Kind.MARGIN)); add(Guide(Axis.HORIZONTAL, height - margin, Kind.MARGIN))
        }
        if (edges) {
            add(Guide(Axis.VERTICAL, 0f, Kind.EDGE)); add(Guide(Axis.VERTICAL, width, Kind.EDGE))
            add(Guide(Axis.HORIZONTAL, 0f, Kind.EDGE)); add(Guide(Axis.HORIZONTAL, height, Kind.EDGE))
        }
    }

    /** Bordes y centros de otros objetos de la hoja. */
    fun objects(rects: List<PtRect>): List<Guide> = rects.flatMap { r ->
        listOf(
            Guide(Axis.VERTICAL, r.left, Kind.OBJECT), Guide(Axis.VERTICAL, (r.left + r.right) / 2f, Kind.OBJECT),
            Guide(Axis.VERTICAL, r.right, Kind.OBJECT),
            Guide(Axis.HORIZONTAL, r.top, Kind.OBJECT), Guide(Axis.HORIZONTAL, r.centerY, Kind.OBJECT),
            Guide(Axis.HORIZONTAL, r.bottom, Kind.OBJECT),
        )
    }

    /**
     * Mueve [rect] para pegarlo a la guía más cercana de cada eje si está a menos de [threshold].
     * No cambia el tamaño. En empate gana la guía de prioridad más alta (línea > centro > margen > objeto > borde).
     */
    fun snapMove(rect: PtRect, guides: List<Guide>, threshold: Float): Result {
        val vx = best(guides.filter { it.axis == Axis.VERTICAL }, threshold) { g ->
            listOf(rect.left, (rect.left + rect.right) / 2f, rect.right).map { g.pos - it }
        }
        val hy = best(guides.filter { it.axis == Axis.HORIZONTAL && it.applies(rect) }, threshold) { g ->
            if (g.kind == Kind.LINE) listOf(g.pos - rect.bottom)
            else listOf(rect.top, rect.centerY, rect.bottom).map { g.pos - it }
        }
        val dx = vx?.second ?: 0f
        val dy = hy?.second ?: 0f
        val moved = PtRect(rect.left + dx, rect.top + dy, rect.right + dx, rect.bottom + dy)
        // Todas las guías que quedaron alineadas tras el ajuste (puede haber más de una por eje).
        val active = guides.filter { g -> g.applies(moved) && touches(g, moved) && (g.axis == Axis.VERTICAL && vx != null || g.axis == Axis.HORIZONTAL && hy != null) }
        return Result(moved, active.distinctBy { it.axis to it.pos }.sortedByDescending { it.kind.priority })
    }

    /**
     * Escala con la proporción fija arrastrando una esquina: [anchor] es la esquina opuesta (queda
     * quieta) y [finger] la posición del dedo. El borde que se mueve se pega a la guía más cercana.
     * [aspect] = ancho / alto; [minWidth] evita que la firma desaparezca.
     */
    fun snapResize(anchor: Pt, finger: Pt, aspect: Float, guides: List<Guide>, threshold: Float, minWidth: Float): Result {
        val a = aspect.coerceAtLeast(0.01f)
        val sx = if (finger.x >= anchor.x) 1f else -1f
        val sy = if (finger.y >= anchor.y) 1f else -1f
        // Ancho que sigue al dedo: el mayor de lo que pide cada eje (así no "salta" al cruzar la diagonal).
        var w = maxOf(abs(finger.x - anchor.x), abs(finger.y - anchor.y) * a, minWidth)
        fun rect(w: Float): PtRect {
            val h = w / a
            val x2 = anchor.x + sx * w; val y2 = anchor.y + sy * h
            return PtRect(minOf(anchor.x, x2), minOf(anchor.y, y2), maxOf(anchor.x, x2), maxOf(anchor.y, y2))
        }
        val draft = rect(w)
        val edgeX = anchor.x + sx * w
        val edgeY = anchor.y + sy * w / a
        var bestW: Float? = null
        var bestD = Float.MAX_VALUE
        for (g in guides) {
            val target = when (g.axis) {
                Axis.VERTICAL -> abs(g.pos - anchor.x).takeIf { abs(g.pos - edgeX) <= threshold && (g.pos - anchor.x) * sx > 0 }
                Axis.HORIZONTAL -> {
                    // Una línea del PDF solo atrae la base del objeto.
                    val ok = g.applies(draft) && (g.kind != Kind.LINE || sy > 0)
                    (abs(g.pos - anchor.y) * a).takeIf { ok && abs(g.pos - edgeY) <= threshold && (g.pos - anchor.y) * sy > 0 }
                }
            } ?: continue
            if (target < minWidth) continue
            val d = if (g.axis == Axis.VERTICAL) abs(g.pos - edgeX) else abs(g.pos - edgeY)
            if (d < bestD) { bestD = d; bestW = target }
        }
        bestW?.let { w = it }
        val r = rect(w)
        val active = if (bestW == null) emptyList() else guides.filter { g ->
            g.applies(r) && when (g.axis) {
                Axis.VERTICAL -> abs(g.pos - (anchor.x + sx * w)) < 0.01f
                Axis.HORIZONTAL -> abs(g.pos - (anchor.y + sy * w / a)) < 0.01f && (g.kind != Kind.LINE || sy > 0)
            }
        }
        return Result(r, active.distinctBy { it.axis to it.pos }.sortedByDescending { it.kind.priority })
    }

    private fun Guide.applies(r: PtRect): Boolean =
        kind != Kind.LINE || (r.right > from && r.left < to)

    private fun touches(g: Guide, r: PtRect): Boolean {
        val eps = 0.01f
        return when (g.axis) {
            Axis.VERTICAL -> listOf(r.left, (r.left + r.right) / 2f, r.right).any { abs(it - g.pos) < eps }
            Axis.HORIZONTAL ->
                if (g.kind == Kind.LINE) abs(r.bottom - g.pos) < eps
                else listOf(r.top, r.centerY, r.bottom).any { abs(it - g.pos) < eps }
        }
    }

    private val Kind.priority: Int get() = when (this) {
        Kind.LINE -> 5; Kind.CENTER -> 4; Kind.MARGIN -> 3; Kind.OBJECT -> 2; Kind.EDGE -> 1
    }

    private inline fun best(guides: List<Guide>, threshold: Float, deltas: (Guide) -> List<Float>): Pair<Guide, Float>? {
        var bestG: Guide? = null
        var bestD = 0f
        for (g in guides) for (d in deltas(g)) {
            val a = abs(d)
            if (a > threshold) continue
            val cur = bestG
            if (cur == null || a < abs(bestD) - 0.001f || (abs(a - abs(bestD)) <= 0.001f && g.kind.priority > cur.kind.priority)) {
                bestG = g; bestD = d
            }
        }
        return bestG?.let { it to bestD }
    }
}
