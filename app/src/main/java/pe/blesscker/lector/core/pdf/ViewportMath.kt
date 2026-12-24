package pe.blesscker.lector.core.pdf

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Una página tal como está ubicada en el visor, en píxeles de pantalla. */
data class PageSlot(val page: Int, val top: Float, val bottom: Float)

/** Cálculos del visor separados de Android para poder probarlos. */
object ViewportMath {

    /** Zoom (1 px = 1 pt) que pone la página al ancho del visor. */
    fun fitWidthZoom(viewportWidthPx: Float, pageWidthPt: Float): Float =
        if (pageWidthPt <= 0f) 1f else viewportWidthPx / pageWidthPt

    /** Zoom que deja la página entera a la vista. */
    fun fitPageZoom(viewportWidthPx: Float, viewportHeightPx: Float, pageWidthPt: Float, pageHeightPt: Float): Float {
        if (pageWidthPt <= 0f || pageHeightPt <= 0f) return 1f
        return min(viewportWidthPx / pageWidthPt, viewportHeightPx / pageHeightPt)
    }

    /**
     * La página "actual" es la que más espacio ocupa en la zona visible [visibleTop, visibleBottom]
     * (la pantalla menos las barras).
     */
    fun currentPage(slots: List<PageSlot>, visibleTop: Float, visibleBottom: Float): Int? =
        slots.maxByOrNull { visibleHeight(it, visibleTop, visibleBottom) }?.page

    fun visibleHeight(slot: PageSlot, visibleTop: Float, visibleBottom: Float): Float =
        max(0f, min(slot.bottom, visibleBottom) - max(slot.top, visibleTop))

    /**
     * Modo "por página": a qué página encajar al soltar el dedo. Si la página que más se ve es la
     * misma en la que empezó el gesto pero el dedo la movió más de [threshold] de la pantalla,
     * se pasa a la siguiente o la anterior según la dirección.
     *
     * @param scrollDeltaPx desplazamiento del contenido durante el gesto (positivo = hacia abajo
     *   en el documento, es decir, hacia páginas siguientes).
     */
    fun snapTarget(
        startPage: Int,
        mostVisiblePage: Int,
        scrollDeltaPx: Float,
        viewportHeightPx: Float,
        pageCount: Int,
        threshold: Float = 0.12f,
    ): Int {
        if (pageCount <= 0) return 0
        val target = if (mostVisiblePage == startPage && abs(scrollDeltaPx) > viewportHeightPx * threshold) {
            if (scrollDeltaPx > 0) startPage + 1 else startPage - 1
        } else {
            mostVisiblePage
        }
        return target.coerceIn(0, pageCount - 1)
    }

    /** Valor del deslizador (1..n) a índice de página (0..n-1). */
    fun sliderToPage(value: Float, pageCount: Int): Int =
        (value.toInt() - 1).coerceIn(0, max(0, pageCount - 1))
}
