package pe.blesscker.lector.core.pdf

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchSnippetsTest {
    @Test fun usesStartIndexWhenItMatches() {
        val text = "El contrato dice que el Arrendatario paga"
        val s = SearchSnippets.snippet(text, "arrendatario", text.indexOf("Arrendatario"), 0)
        assertEquals("Arrendatario", s.match)
        assertEquals("El contrato dice que el ", s.before)
        assertEquals(" paga", s.after)
    }

    @Test fun fallsBackToOccurrenceWhenIndexIsOff() {
        val text = "uno gato dos gato tres"
        val s = SearchSnippets.snippet(text, "gato", 999, 1)
        assertEquals("uno gato dos ", s.before)
        assertEquals(" tres", s.after)
    }

    @Test fun cutsLongTextAtSpacesWithEllipsis() {
        val text = "palabra ".repeat(30) + "OBJETIVO" + " final".repeat(30)
        val s = SearchSnippets.snippet(text, "objetivo", text.indexOf("OBJETIVO"), 0, context = 20)
        assertEquals("OBJETIVO", s.match)
        assert(s.before.startsWith("…") && !s.before.startsWith("… ")) { s.before }
        assert(s.after.endsWith("…")) { s.after }
        assert(s.before.removePrefix("…").split(' ').all { it.isEmpty() || it == "palabra" }) { s.before }
    }

    @Test fun collapsesLineBreaks() {
        val s = SearchSnippets.snippet("línea uno\n\nlínea   dos", "uno", 6, 0)
        assertEquals(" línea dos", s.after)
    }

    @Test fun summaryPlurals() {
        assertEquals("9 resultados en 5 páginas", SearchSnippets.summary(9, 5))
        assertEquals("1 resultado en 1 página", SearchSnippets.summary(1, 1))
    }
}
