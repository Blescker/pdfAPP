package pe.blesscker.lector.core.reading

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.blesscker.lector.ui.reading.minutesLeft
import pe.blesscker.lector.ui.reading.speedLabel

class TextFlowTest {
    private val P = TextFlow.PARAGRAPH

    @Test fun joinsLinesAndRemovesHyphenation() {
        assertEquals("La información llega", TextFlow.join(listOf("La infor-", "mación llega")))
        assertEquals("Norte- Sur", TextFlow.join(listOf("Norte-", "Sur")))
        assertEquals("uno dos", TextFlow.join(listOf("uno", "dos")))
    }

    @Test fun buildsParagraphsFromExtractorMarks() {
        val raw = "3.1 Control diario\n" +
            "${P}Antes de abrir la línea, el operador enciende los\n" +
            "equipos, revisa los indicadores y prueba cada sen-\n" +
            "sor con el patrón de referencia.\n" +
            "${P}Si algo falla, se detiene esa estación y se avisa\n" +
            "al jefe de planta.\n" +
            "34\n"
        val ps = TextFlow.paragraphs(raw)
        assertEquals(3, ps.size)
        assertEquals(Paragraph("3.1 Control diario", heading = true), ps[0])
        assertEquals(
            "Antes de abrir la línea, el operador enciende los equipos, revisa los indicadores y prueba cada sensor con el patrón de referencia.",
            ps[1].text,
        )
        assertFalse(ps[1].heading)
        assertEquals("Si algo falla, se detiene esa estación y se avisa al jefe de planta.", ps[2].text)
    }

    @Test fun blankLinesAndShortClosingLinesSplitParagraphs() {
        val long = "Esta es una línea de texto bastante larga del documento"
        val raw = "$long\n$long\nfin del uno.\n$long\n$long\nfin del dos.\n\nOtro bloque aparte, también largo."
        val ps = TextFlow.paragraphs(raw)
        assertEquals(3, ps.size)
        assertTrue(ps[0].text.endsWith("fin del uno."))
        assertTrue(ps[1].text.endsWith("fin del dos."))
        assertEquals("Otro bloque aparte, también largo.", ps[2].text)
    }

    @Test fun falseParagraphMarksInsideASentenceAreIgnored() {
        val raw = "${P}Antes de abrir, revisa los indicadores\n${P}y prueba cada sensor. Si falla, avisa a\n${P}las 18.30 horas.\n${P}Otro párrafo."
        val ps = TextFlow.paragraphs(raw)
        assertEquals(2, ps.size)
        assertEquals("Antes de abrir, revisa los indicadores y prueba cada sensor. Si falla, avisa a las 18.30 horas.", ps[0].text)
    }

    @Test fun dropsPageNumbersAndEmptyPages() {
        assertTrue(TextFlow.paragraphs("").isEmpty())
        assertTrue(TextFlow.paragraphs("  \n\n 12 \n").isEmpty())
        assertTrue(TextFlow.paragraphs("Página 3 de 10").isEmpty())
        assertTrue(TextFlow.paragraphs("3 / 10").isEmpty())
    }

    @Test fun headingAtTheStartOfABlockIsSeparated() {
        val raw = "Capítulo 2\nEl texto del capítulo empieza aquí y sigue un buen rato más\ncon otra línea."
        val ps = TextFlow.paragraphs(raw)
        assertEquals(2, ps.size)
        assertTrue(ps[0].heading)
        assertEquals("Capítulo 2", ps[0].text)
    }
}

class SentencesTest {
    private fun split(t: String) = Sentences.split(t).map { t.substring(it.first, it.last + 1) }

    @Test fun splitsOnFinalPunctuation() {
        assertEquals(listOf("Hola.", "¿Cómo estás?", "¡Bien!"), split("Hola. ¿Cómo estás? ¡Bien!"))
    }

    @Test fun respectsAbbreviationsDecimalsAndInitials() {
        assertEquals(
            listOf("El Dr. Pérez llegó a las 3.5 horas.", "Luego salió."),
            split("El Dr. Pérez llegó a las 3.5 horas. Luego salió."),
        )
        assertEquals(listOf("Lo escribió J. R. Tolkien.", "Fin."), split("Lo escribió J. R. Tolkien. Fin."))
        assertEquals(1, split("Ver p. ej. la fig. 3 del anexo.").size)
    }

    @Test fun keepsClosingQuotesAndEllipsis() {
        assertEquals(listOf("Dijo: «Ya basta.»", "Luego se fue."), split("Dijo: «Ya basta.» Luego se fue."))
        assertEquals(listOf("Pues... no sé.", "Bueno."), split("Pues... no sé. Bueno."))
    }

    @Test fun textWithoutFinalPeriodIsOneSentence() {
        assertEquals(listOf("Sin punto al final"), split("Sin punto al final  "))
    }

    @Test fun longSentencesAreCutAtCommasWithinTheLimit() {
        val t = (1..40).joinToString(", ") { "parte número $it" } + "."
        val parts = Sentences.split(t, maxLength = 100)
        assertTrue(parts.size > 1)
        assertTrue(parts.all { it.last - it.first + 1 <= 100 })
        // Juntas cubren todo el texto (salvo espacios).
        assertEquals(t.replace(" ", ""), parts.joinToString("") { t.substring(it.first, it.last + 1) }.replace(" ", ""))
    }
}

class SpeechPlanTest {
    @Test fun numbersSentencesPerPageAndSkipsEmptyPages() {
        val plan = SpeechPlan()
        plan.add(PageText(0, listOf(Paragraph("Uno. Dos."), Paragraph("Tres."))))
        plan.add(PageText(1, emptyList()))
        plan.add(PageText(2, listOf(Paragraph("Cuatro."))))
        plan.add(PageText(2, listOf(Paragraph("Duplicada."))))
        assertEquals(4, plan.size)
        assertEquals(Utterance(0, 1, 0, 5, "Tres."), plan[2])
        assertEquals(Utterance(0, 0, 5, 9, "Dos."), plan[1])
        assertEquals(3, plan.firstAtOrAfter(1))
        assertNull(plan.firstAtOrAfter(3))
        assertEquals(2 to 3, plan.positionInPage(1))
        assertEquals(1 to 1, plan.positionInPage(3))
    }
}

class VoiceLabelsTest {
    @Test fun speedLabels() {
        assertEquals("1,0×", speedLabel(1f))
        assertEquals("0,75×", speedLabel(0.75f))
        assertEquals("1,5×", speedLabel(1.5f))
        assertEquals("2,0×", speedLabel(2f))
    }

    @Test fun minutesLeftRoundsUp() {
        assertEquals(15, minutesLeft(15 * 60_000L, 0))
        assertEquals(15, minutesLeft(14 * 60_000L + 30_000, 0))
        assertEquals(1, minutesLeft(1_000, 0))
        assertEquals(0, minutesLeft(0, 5_000))
    }
}
