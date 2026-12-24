package pe.blesscker.lector.core.pdf

/** Color de la página del PDF, independiente del tema de la app. */
enum class PageColor { NORMAL, SEPIA, NIGHT }

/** Modo de desplazamiento del visor. */
enum class ScrollMode { CONTINUOUS, PAGE }

/**
 * Matrices de color 4x5 en el formato de android.graphics.ColorMatrix (desplazamientos en 0..255).
 */
object PageColorMatrices {
    // Sepia: papel crema y tinta café.
    private val SEPIA_PAPER = floatArrayOf(0xF4 / 255f, 0xEC / 255f, 0xD8 / 255f)
    private val SEPIA_INK = floatArrayOf(0x3B / 255f, 0x2F / 255f, 0x20 / 255f)

    // Nocturna: página y texto del mockup oscuro.
    private val NIGHT_PAPER = floatArrayOf(0x2A / 255f, 0x2C / 255f, 0x30 / 255f)
    private val NIGHT_INK = floatArrayOf(0xEC / 255f, 0xEC / 255f, 0xEC / 255f)

    /**
     * Rotación de tono de 180°. Aplicada después de invertir, devuelve a las fotos su tono
     * original (lo rojo sigue rojo) mientras el papel blanco pasa a oscuro. Cada fila suma 1, así
     * los grises no cambian.
     */
    private val HUE_180 = arrayOf(
        floatArrayOf(-0.574f, 1.430f, 0.144f),
        floatArrayOf(0.426f, 0.430f, 0.144f),
        floatArrayOf(0.426f, 1.430f, -0.856f),
    )

    fun forColor(color: PageColor): FloatArray? = when (color) {
        PageColor.NORMAL -> null
        PageColor.SEPIA -> sepia()
        PageColor.NIGHT -> night()
    }

    /** out = tinta + (papel - tinta) * entrada, por canal. */
    private fun sepia(): FloatArray {
        val m = FloatArray(20)
        for (c in 0..2) {
            m[c * 5 + c] = SEPIA_PAPER[c] - SEPIA_INK[c]
            m[c * 5 + 4] = SEPIA_INK[c] * 255f
        }
        m[18] = 1f
        return m
    }

    /**
     * Invertir + rotar tono + llevar al rango [papel oscuro, texto claro]:
     * out_c = tinta_c - (tinta_c - papel_c) * sum_j HUE[c][j] * in_j
     */
    private fun night(): FloatArray {
        val m = FloatArray(20)
        for (c in 0..2) {
            val range = NIGHT_INK[c] - NIGHT_PAPER[c]
            for (j in 0..2) m[c * 5 + j] = -range * HUE_180[c][j]
            m[c * 5 + 4] = NIGHT_INK[c] * 255f
        }
        m[18] = 1f
        return m
    }

    /** Aplica la matriz a un color RGB 0..255 (para pruebas). */
    fun apply(matrix: FloatArray, r: Int, g: Int, b: Int): IntArray {
        val input = floatArrayOf(r.toFloat(), g.toFloat(), b.toFloat(), 255f)
        return IntArray(3) { c ->
            var v = matrix[c * 5 + 4]
            for (j in 0..3) v += matrix[c * 5 + j] * input[j]
            v.toInt().coerceIn(0, 255)
        }
    }
}
