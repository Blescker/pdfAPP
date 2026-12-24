package pe.blesscker.lector.ui

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pe.blesscker.lector.core.reading.PageText
import pe.blesscker.lector.core.reading.Paragraph
import pe.blesscker.lector.core.reading.Utterance
import pe.blesscker.lector.core.voice.ReadAloudState
import pe.blesscker.lector.core.voice.VoiceOption
import pe.blesscker.lector.ui.reading.VoiceContent
import pe.blesscker.lector.ui.theme.LectorTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VoiceUiTest {
    @get:Rule val rule = createComposeRule()

    private val page = PageText(33, listOf(Paragraph("Control diario", true), Paragraph("Antes de abrir. Si algo falla, avisa.")))
    private val playing = ReadAloudState(
        active = true, title = "Manual", playing = true, index = 1,
        utterance = Utterance(33, 1, 0, 15, "Antes de abrir."), word = 0 until 5, page = page,
        sentenceInPage = 2, sentencesInPage = 3, speed = 1f,
        voices = listOf(VoiceOption("es-1", "Español (España) · voz 1", "Español"), VoiceOption("es-2", "Español (México) · voz 1", "Español")),
        voice = VoiceOption("es-1", "Español (España) · voz 1", "Español"),
    )

    private fun show(state: ReadAloudState, log: MutableList<String>) = rule.setContent {
        LectorTheme {
            VoiceContent(
                state, "Manual", onClose = { log += "close" }, onStop = { log += "stop" }, onToggle = { log += "toggle" },
                onPrev = { log += "prev" }, onNext = { log += "next" }, onSpeed = { log += "speed $it" },
                onVoice = { log += "voice ${it.name}" }, onSleep = { log += "sleep $it" }, onTapText = { _, _, _ -> },
            )
        }
    }

    @Test fun showsProgressAndControls() {
        val log = mutableListOf<String>()
        show(playing, log)
        rule.onNodeWithTag("voice_sentence").assertTextEquals("Frase 2 de 3")
        rule.onNodeWithText("pág. 34").assertExists()
        rule.onNodeWithContentDescription("Pausar").assertExists()
        rule.onNodeWithTag("voice_toggle").performClick()
        rule.onNodeWithTag("voice_next").performClick()
        rule.onNodeWithTag("voice_prev").performClick()
        rule.onNodeWithText("Velocidad 1,0×").performClick()
        rule.onNodeWithText("Apagar: no").performClick()
        rule.onNodeWithText("En 30 minutos").performClick()
        rule.onNodeWithText("Voz: Español").performClick()
        rule.onNodeWithText("Español (México) · voz 1").performClick()
        rule.onNodeWithTag("voice_stop").performClick()
        assertEquals(listOf("toggle", "next", "prev", "speed 1.25", "sleep 30", "voice es-2", "stop"), log)
    }

    @Test fun errorDisablesControls() {
        show(ReadAloudState(active = true, error = "Este PDF no tiene texto para leer."), mutableListOf())
        rule.onNodeWithTag("voice_error").assertExists()
        rule.onNodeWithTag("voice_toggle").assertIsNotEnabled()
    }
}
