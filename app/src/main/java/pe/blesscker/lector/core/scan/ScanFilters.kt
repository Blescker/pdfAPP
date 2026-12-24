package pe.blesscker.lector.core.scan

enum class ScanFilter(val label: String) { ORIGINAL("Original"), DOCUMENT("Documento"), GRAY("Gris") }

/** Filtros del escáner sobre píxeles ARGB, en Kotlin puro. */
object ScanFilters {
    fun luma(argb: Int): Int {
        val r = (argb shr 16) and 0xFF; val g = (argb shr 8) and 0xFF; val b = argb and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }

    private fun gray(v: Int) = (0xFF shl 24) or (v shl 16) or (v shl 8) or v

    fun apply(filter: ScanFilter, w: Int, h: Int, px: IntArray) {
        when (filter) {
            ScanFilter.ORIGINAL -> Unit
            ScanFilter.GRAY -> for (i in px.indices) px[i] = gray(luma(px[i]))
            ScanFilter.DOCUMENT -> document(w, h, px)
        }
    }

    /**
     * B/N limpio: se divide cada píxel por el brillo medio de su zona (así se van las sombras y el
     * papel queda blanco parejo) y se estira el contraste. Conserva grises en los bordes de las
     * letras para que no se vean dentadas.
     */
    fun document(w: Int, h: Int, px: IntArray) {
        val lum = IntArray(w * h) { luma(px[it]) }
        // Imagen integral (cabe en Int hasta ~8 M de píxeles: 8e6 × 255 < 2^31).
        val sat = IntArray((w + 1) * (h + 1))
        for (y in 0 until h) {
            var row = 0
            for (x in 0 until w) {
                row += lum[y * w + x]
                sat[(y + 1) * (w + 1) + x + 1] = sat[y * (w + 1) + x + 1] + row
            }
        }
        val r = maxOf(8, maxOf(w, h) / 24)
        for (y in 0 until h) {
            val y0 = maxOf(0, y - r); val y1 = minOf(h, y + r + 1)
            for (x in 0 until w) {
                val x0 = maxOf(0, x - r); val x1 = minOf(w, x + r + 1)
                val sum = sat[y1 * (w + 1) + x1] - sat[y0 * (w + 1) + x1] - sat[y1 * (w + 1) + x0] + sat[y0 * (w + 1) + x0]
                val mean = (sum / ((x1 - x0) * (y1 - y0))).coerceAtLeast(1)
                val norm = (lum[y * w + x] * 255 / mean).coerceAtMost(255)
                // Papel (≈255 tras normalizar) a blanco; tinta (bastante más oscura que su zona) a negro.
                val v = ((norm - LOW) * 255 / (HIGH - LOW)).coerceIn(0, 255)
                px[y * w + x] = gray(v)
            }
        }
    }

    private const val LOW = 120
    private const val HIGH = 215
}
