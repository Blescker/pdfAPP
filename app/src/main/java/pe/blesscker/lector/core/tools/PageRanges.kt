package pe.blesscker.lector.core.tools

/**
 * Rangos de páginas escritos por el usuario, como "1-3, 5, 8-". Las páginas se escriben desde 1
 * y se devuelven como índices desde 0.
 */
object PageRanges {

    sealed interface Parsed {
        data class Ok(val ranges: List<IntRange>) : Parsed
        data class Error(val message: String) : Parsed
    }

    /**
     * Lee [text]. Acepta "5", "2-7", "8-" (hasta el final), "-3" (desde el inicio), separados por
     * coma, punto y coma o espacio. Admite "–" y "a" ("3 a 8") como guion.
     */
    fun parse(text: String, pageCount: Int): Parsed {
        if (pageCount <= 0) return Parsed.Error("El documento no tiene páginas.")
        val normalized = text.lowercase()
            .replace('–', '-').replace('—', '-')
            .replace(Regex("\\s+a\\s+"), "-")
            .replace(Regex("\\s*-\\s*"), "-")
        val parts = normalized.split(',', ';', ' ').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return Parsed.Error("Escribe las páginas, por ejemplo 1-3, 5.")
        val out = ArrayList<IntRange>()
        for (p in parts) {
            val range = when {
                p.contains('-') -> {
                    val (a, b) = p.split('-', limit = 2)
                    val start = if (a.isEmpty()) 1 else a.toIntOrNull() ?: return bad(p)
                    val end = if (b.isEmpty()) pageCount else b.toIntOrNull() ?: return bad(p)
                    if (start > end) return Parsed.Error("«$p»: el inicio va antes que el final.")
                    start..end
                }
                else -> {
                    val n = p.toIntOrNull() ?: return bad(p)
                    n..n
                }
            }
            if (range.first < 1 || range.last > pageCount) {
                return Parsed.Error(
                    if (pageCount == 1) "El documento tiene 1 página." else "Las páginas van de 1 a $pageCount.",
                )
            }
            out += (range.first - 1)..(range.last - 1)
        }
        return Parsed.Ok(out)
    }

    private fun bad(p: String) = Parsed.Error("No entiendo «$p». Usa números, comas y guiones: 1-3, 5.")

    /** Cortes de [n] páginas: 1-n, n+1-2n… (el último puede ser más corto). */
    fun everyN(n: Int, pageCount: Int): List<IntRange> {
        if (n <= 0 || pageCount <= 0) return emptyList()
        return (0 until pageCount step n).map { it..minOf(it + n - 1, pageCount - 1) }
    }

    /** Páginas distintas que cubren los rangos, en el orden en que aparecen. */
    fun pages(ranges: List<IntRange>): List<Int> = ranges.flatMap { it.toList() }.distinct()

    /** "3–8" o "5" (desde 1), para nombres de archivo y textos. */
    fun label(range: IntRange): String =
        if (range.first == range.last) "${range.first + 1}" else "${range.first + 1}-${range.last + 1}"

    /** «pág 5» o «págs 1-3». */
    fun named(range: IntRange): String = (if (range.first == range.last) "pág " else "págs ") + label(range)
}

/** Mueve el elemento de [from] a [to] (para ordenar arrastrando). */
fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from !in indices || to !in indices || from == to) return this
    val m = toMutableList()
    val item = m.removeAt(from)
    m.add(to, item)
    return m
}

/** Una página en el editor de páginas: de qué página del original viene y cuánto se giró. */
data class PageItem(val source: Int, val rotation: Int = 0) {
    fun rotated(delta: Int) = copy(rotation = Math.floorMod(rotation + delta, 360))
}

/** Niveles de compresión: lado máximo de las imágenes (px) y calidad JPEG. */
enum class CompressLevel(val label: String, val detail: String, val maxSide: Int, val quality: Float) {
    LOW("Baja", "Casi sin perder calidad", 2400, 0.85f),
    MEDIUM("Media", "Buena para compartir", 1600, 0.7f),
    HIGH("Alta", "El menor peso; fotos más suaves", 1100, 0.5f);

    /** Tamaño al que se lleva una imagen de [w]×[h], o null si ya es más chica que el límite. */
    fun target(w: Int, h: Int): Pair<Int, Int>? {
        val long = maxOf(w, h)
        if (long <= maxSide) return null
        val s = maxSide.toFloat() / long
        return maxOf(1, (w * s).toInt()) to maxOf(1, (h * s).toInt())
    }
}
