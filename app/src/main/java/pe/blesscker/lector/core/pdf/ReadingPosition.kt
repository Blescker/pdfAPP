package pe.blesscker.lector.core.pdf

import java.util.Locale

/**
 * Dónde quedó la lectura de un documento.
 *
 * [x] e [y] son el punto del PDF (en puntos de la página [page]) que estaba en el centro de la
 * pantalla. [zoomRelative] es el ancho de la página en pantalla dividido por el ancho del visor:
 * 1.0 = página al ancho. Así se restaura igual aunque gires el teléfono o cambies de equipo.
 */
data class ReadingPosition(
    val page: Int,
    val x: Float = Float.NaN,
    val y: Float = Float.NaN,
    val zoomRelative: Float = 1f,
) {
    val hasPoint: Boolean get() = !x.isNaN() && !y.isNaN()

    fun encode(): String = String.format(Locale.ROOT, "v1;%d;%.2f;%.2f;%.4f", page, x, y, zoomRelative)

    companion object {
        fun decode(raw: String?): ReadingPosition? {
            val parts = raw?.split(';') ?: return null
            if (parts.size != 5 || parts[0] != "v1") return null
            val page = parts[1].toIntOrNull()?.takeIf { it >= 0 } ?: return null
            val x = parts[2].toFloatOrNull() ?: Float.NaN
            val y = parts[3].toFloatOrNull() ?: Float.NaN
            val zoom = parts[4].toFloatOrNull()?.takeIf { it.isFinite() && it > 0f } ?: 1f
            return ReadingPosition(page, x, y, zoom.coerceIn(MIN_RELATIVE_ZOOM, MAX_RELATIVE_ZOOM))
        }

        const val MIN_RELATIVE_ZOOM = 0.2f
        const val MAX_RELATIVE_ZOOM = 12f
    }
}
