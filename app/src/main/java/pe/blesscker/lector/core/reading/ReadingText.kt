package pe.blesscker.lector.core.reading

/** Un párrafo del texto de una página. [heading] = parece un título (línea corta, sin punto final). */
data class Paragraph(val text: String, val heading: Boolean = false)

/** Texto de una página ya acomodado para leer de corrido. Vacío = la página no tiene texto (imagen o escaneo). */
data class PageText(val page: Int, val paragraphs: List<Paragraph>) {
    val isEmpty: Boolean get() = paragraphs.isEmpty()
}

/**
 * Convierte el texto crudo de una página (líneas cortadas como en el PDF) en párrafos fluidos.
 *
 * Entrada: líneas separadas por `\n`; el extractor marca con [PARAGRAPH] donde cree que empieza
 * un párrafo. Además se corta cuando hay una línea en blanco o cuando una línea termina en
 * punto y es bastante más corta que las demás (fin de párrafo típico).
 */
object TextFlow {
    const val PARAGRAPH = '\u2029'

    fun paragraphs(raw: String): List<Paragraph> {
        val blocks = mutableListOf<MutableList<String>>()
        var current = mutableListOf<String>()
        fun cut() {
            if (current.isNotEmpty()) blocks += current
            current = mutableListOf()
        }
        // PdfBox a veces marca "párrafo nuevo" a media frase (líneas muy separadas o
        // con sangría). La marca se aplica al llegar la línea siguiente: si lo anterior
        // no cerró la frase y lo nuevo empieza en minúscula, sigue el mismo párrafo.
        var pendingCut = false
        for (rawLine in raw.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            val parts = rawLine.split(PARAGRAPH)
            parts.forEachIndexed { i, part ->
                if (i > 0) pendingCut = true
                val line = clean(part)
                if (line.isEmpty()) {
                    if (parts.size == 1) { cut(); pendingCut = false }
                } else {
                    if (pendingCut) {
                        val prev = current.lastOrNull()
                        val continues = prev != null && prev.last() !in ".!?:;…»\"”)" && line.first().isLowerCase()
                        if (!continues) cut()
                        pendingCut = false
                    }
                    current += line
                }
            }
        }
        cut()

        val out = mutableListOf<Paragraph>()
        for (block in blocks) {
            val typical = block.map { it.length }.sorted().let { it[it.size * 3 / 4] }
            var lines = mutableListOf<String>()
            fun emit() {
                if (lines.isEmpty()) return
                val text = join(lines)
                lines = mutableListOf()
                if (isNoise(text)) return
                out += Paragraph(text, heading = isHeading(text, single = true))
            }
            for ((i, line) in block.withIndex()) {
                lines += line
                val last = i == block.lastIndex
                // Fin de párrafo dentro del bloque: termina en . ! ? : y es corta frente a las demás.
                if (!last && block.size >= 3 && line.last() in ".!?:»\"”" && line.length < typical * 0.7) emit()
                // Un título suelto al comienzo del bloque, seguido de texto normal.
                else if (!last && lines.size == 1 && i == 0 && isHeading(line, single = false) &&
                    block[1].length > line.length * 1.3
                ) emit()
            }
            emit()
        }
        return out
    }

    /** Une líneas: quita el guion de corte ("pala-\nbra") y pone un espacio en lo demás. */
    fun join(lines: List<String>): String {
        val sb = StringBuilder()
        for (line in lines) {
            if (sb.isEmpty()) { sb.append(line); continue }
            val prev = sb.last()
            val next = line.first()
            if ((prev == '-' || prev == '\u00AD') && sb.length >= 2 && sb[sb.length - 2].isLetter() && next.isLowerCase()) {
                sb.setLength(sb.length - 1)
                sb.append(line)
            } else {
                sb.append(' ').append(line)
            }
        }
        return sb.toString()
    }

    private fun clean(line: String): String =
        line.replace('\u00A0', ' ').replace('\t', ' ').replace(Regex(" {2,}"), " ").trim()

    /** Números de página sueltos y basura de una sola letra. */
    private fun isNoise(text: String): Boolean =
        text.length <= 1 || text.matches(Regex("""(?i)(p[áa]g(ina)?\.?\s*)?\d{1,4}(\s*(/|de)\s*\d{1,4})?"""))

    private fun isHeading(text: String, single: Boolean): Boolean {
        if (text.length > 70 || text.length < 2) return false
        if (text.last() in ".,;:!?…") return false
        val first = text.first()
        if (!first.isUpperCase() && !first.isDigit()) return false
        // Una línea suelta que es solo un número de sección ya la filtra isNoise.
        return single || text.split(' ').size <= 10
    }
}

/**
 * Corta un párrafo en frases para leerlas en voz alta (y resaltarlas). Devuelve rangos sobre el
 * texto. Respeta abreviaturas comunes, decimales ("1.5"), puntos suspensivos y comillas de cierre.
 * Una frase más larga que [maxLength] se parte en el último espacio o coma antes del límite.
 */
object Sentences {
    private val ABBREVIATIONS = setOf(
        "sr", "sra", "srta", "dr", "dra", "lic", "ing", "arq", "prof", "etc", "ej", "p", "pág", "pag", "págs",
        "núm", "num", "nº", "art", "cap", "vol", "fig", "tel", "av", "aprox", "dpto", "cía", "ud", "uds",
        "vs", "mr", "mrs", "ms", "st", "jr", "inc", "ltd", "co",
    )

    fun split(text: String, maxLength: Int = 400): List<IntRange> {
        val out = mutableListOf<IntRange>()
        var start = skipSpaces(text, 0)
        var i = start
        while (i < text.length) {
            val ch = text[i]
            if (ch == '.' || ch == '!' || ch == '?' || ch == '…') {
                var end = i + 1
                while (end < text.length && text[end] in ".!?…") end++
                while (end < text.length && text[end] in "\"'”’»)]") end++
                val atEnd = end >= text.length
                val nextIsBreak = atEnd || (text[end].isWhitespace() && startsSentence(text, skipSpaces(text, end)))
                if (nextIsBreak && !(ch == '.' && isAbbreviationOrNumber(text, i))) {
                    addChunked(text, start, end, maxLength, out)
                    start = skipSpaces(text, end)
                    i = start
                    continue
                }
                i = end
                continue
            }
            i++
        }
        if (start < text.length) addChunked(text, start, trimEnd(text, text.length), maxLength, out)
        return out
    }

    private fun startsSentence(text: String, at: Int): Boolean {
        if (at >= text.length) return true
        val c = text[at]
        return c.isUpperCase() || c.isDigit() || c in "¿¡\"'“‘«(-–—•"
    }

    private fun isAbbreviationOrNumber(text: String, dot: Int): Boolean {
        var s = dot
        while (s > 0 && (text[s - 1].isLetterOrDigit() || text[s - 1] == 'º')) s--
        val word = text.substring(s, dot).lowercase()
        if (word.isEmpty()) return false
        if (word in ABBREVIATIONS) return true
        // Iniciales: "J. R. Tolkien".
        if (word.length == 1 && text[s].isUpperCase()) return true
        // Decimales y numeraciones "3.1".
        return dot + 1 < text.length && text[dot + 1].isDigit()
    }

    private fun addChunked(text: String, start: Int, endExclusive: Int, max: Int, out: MutableList<IntRange>) {
        var s = start
        val e = trimEnd(text, endExclusive)
        while (e - s > max) {
            val window = text.substring(s, s + max)
            val cut = maxOf(window.lastIndexOf(", "), window.lastIndexOf("; ")).takeIf { it > max / 3 }?.plus(1)
                ?: window.lastIndexOf(' ').takeIf { it > max / 3 }
                ?: max
            out += s until trimEnd(text, s + cut)
            s = skipSpaces(text, s + cut)
        }
        if (e > s) out += s until e
    }

    private fun skipSpaces(text: String, from: Int): Int {
        var i = from
        while (i < text.length && text[i].isWhitespace()) i++
        return i
    }

    private fun trimEnd(text: String, end: Int): Int {
        var e = end
        while (e > 0 && text[e - 1].isWhitespace()) e--
        return e
    }
}

/** Una frase para la voz: de qué página y párrafo sale, y su rango dentro del párrafo. */
data class Utterance(val page: Int, val paragraph: Int, val start: Int, val end: Int, val text: String)

/**
 * La lista de frases de la sesión de voz, que crece mientras se extrae el documento.
 * Se arma página por página, en orden.
 */
class SpeechPlan {
    private val items = mutableListOf<Utterance>()
    private val firstOfPage = mutableMapOf<Int, Int>()
    val size: Int get() = items.size
    operator fun get(i: Int): Utterance = items[i]

    fun add(page: PageText) {
        if (page.page in firstOfPage) return
        firstOfPage[page.page] = items.size
        page.paragraphs.forEachIndexed { p, para ->
            for (r in Sentences.split(para.text)) {
                items += Utterance(page.page, p, r.first, r.last + 1, para.text.substring(r.first, r.last + 1))
            }
        }
    }

    /** Índice de la primera frase de [page] o de la siguiente página con texto; null si no hay. */
    fun firstAtOrAfter(page: Int): Int? = items.indexOfFirst { it.page >= page }.takeIf { it >= 0 }

    /** Posición de la frase [index] dentro de su página: (número desde 1, total de la página). */
    fun positionInPage(index: Int): Pair<Int, Int> {
        val page = items[index].page
        val first = firstOfPage[page] ?: index
        var last = first
        while (last + 1 < items.size && items[last + 1].page == page) last++
        return (index - first + 1) to (last - first + 1)
    }

    fun clear() { items.clear(); firstOfPage.clear() }
}
