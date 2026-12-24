package pe.blesscker.lector.core.image

import kotlin.math.max
import kotlin.math.min

/** Cálculos del visor de imágenes, sin Android. */
object ImageMath {

    /** Lado largo máximo al decodificar: suficiente para hacer zoom sin agotar la memoria. */
    const val MAX_LONG_SIDE = 4096

    /** Tamaño de destino que conserva la proporción y no pasa de [maxLongSide] ni de [maxPixels]. */
    fun targetSize(width: Int, height: Int, maxLongSide: Int = MAX_LONG_SIDE, maxPixels: Long = 24_000_000L): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return width to height
        var scale = min(1.0, maxLongSide.toDouble() / max(width, height))
        val pixels = width.toLong() * height * scale * scale
        if (pixels > maxPixels) scale *= kotlin.math.sqrt(maxPixels / pixels)
        val w = max(1, (width * scale).toInt())
        val h = max(1, (height * scale).toInt())
        return w to h
    }

    /** Escala para que la imagen quepa entera en el contenedor. */
    fun fitScale(imageW: Float, imageH: Float, boxW: Float, boxH: Float): Float =
        if (imageW <= 0f || imageH <= 0f) 1f else min(boxW / imageW, boxH / imageH)

    /**
     * Limita el desplazamiento para no dejar la imagen fuera de la pantalla. El contenido está
     * centrado; con zoom [scale] su tamaño es content*scale.
     */
    fun clampOffset(offset: Float, contentSize: Float, scale: Float, boxSize: Float): Float {
        val excess = (contentSize * scale - boxSize) / 2f
        return if (excess <= 0f) 0f else offset.coerceIn(-excess, excess)
    }

    /** Tamaño visible tras girar [degrees] (múltiplo de 90): con 90/270 se intercambian lados. */
    fun rotatedSize(w: Float, h: Float, degrees: Int): Pair<Float, Float> {
        val d = ((degrees % 360) + 360) % 360
        return if (d == 90 || d == 270) h to w else w to h
    }

    const val MIN_ZOOM = 1f
    const val MAX_ZOOM = 8f
    const val DOUBLE_TAP_ZOOM = 2.5f
}
