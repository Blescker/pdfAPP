package pe.blesscker.lector.core.pdf

/** Texto alrededor de un resultado: [before] + **[match]** + [after], ya recortado y en una línea. */
data class Snippet(val before: String, val match: String, val after: String)

object SearchSnippets {
    /**
     * Trozo de [pageText] alrededor de la coincidencia. Usa [startIndex] si ahí está [query]; si no
     * (el motor a veces cuenta distinto los saltos de línea), usa la aparición número [occurrence].
     */
    fun snippet(pageText: String, query: String, startIndex: Int, occurrence: Int, context: Int = 48): Snippet {
        val q = query.trim()
        if (q.isEmpty() || pageText.isEmpty()) return Snippet("", q, "")
        var start = startIndex.takeIf { it >= 0 && pageText.regionMatches(it, q, 0, q.length, ignoreCase = true) }
        if (start == null) {
            var from = 0
            var n = 0
            while (true) {
                val i = pageText.indexOf(q, from, ignoreCase = true)
                if (i < 0) break
                if (n == occurrence) { start = i; break }
                n++
                from = i + 1
            }
        }
        if (start == null) return Snippet("", q, "")
        val end = start + q.length
        var b = (start - context).coerceAtLeast(0)
        var a = (end + context).coerceAtMost(pageText.length)
        // Cortar en un espacio para no partir palabras.
        if (b > 0) pageText.indexOf(' ', b).takeIf { it in b until start }?.let { b = it + 1 }
        if (a < pageText.length) pageText.lastIndexOf(' ', a).takeIf { it > end }?.let { a = it }
        val before = (if (b > 0) "…" else "") + oneLine(pageText.substring(b, start)).trimStart()
        val after = oneLine(pageText.substring(end, a)).trimEnd() + if (a < pageText.length) "…" else ""
        return Snippet(before, oneLine(pageText.substring(start, end)), after)
    }

    private fun oneLine(s: String) = s.replace(Regex("\\s+"), " ")

    /** "9 resultados en 5 páginas". */
    fun summary(matches: Int, pages: Int): String {
        val r = if (matches == 1) "1 resultado" else "$matches resultados"
        val p = if (pages == 1) "1 página" else "$pages páginas"
        return "$r en $p"
    }
}
