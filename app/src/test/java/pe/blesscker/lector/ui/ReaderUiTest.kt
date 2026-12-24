package pe.blesscker.lector.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pe.blesscker.lector.core.pdf.PageColor
import pe.blesscker.lector.core.pdf.ScrollMode
import pe.blesscker.lector.ui.home.HomeContent
import pe.blesscker.lector.ui.reader.PageBar
import pe.blesscker.lector.ui.theme.LectorTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReaderUiTest {
    @get:Rule val rule = createComposeRule()

    @Test fun pageBarShowsCounterAndActions() {
        var mode: ScrollMode? = null
        rule.setContent {
            LectorTheme {
                PageBar(
                    page = 33, pageCount = 120,
                    scrollMode = ScrollMode.CONTINUOUS, pageColor = PageColor.NORMAL,
                    onSeek = {}, onToggleMode = { mode = ScrollMode.PAGE }, onCycleColor = {}, onGoTo = {},
                )
            }
        }
        rule.onNodeWithTag("page_counter").assertTextEquals("34 / 120")
        rule.onNodeWithText("Continua").performClick()
        assertEquals(ScrollMode.PAGE, mode)
        rule.onNodeWithText("Ir a página").assertIsDisplayed()
    }

    @Test fun homeOffersPdfAndImageAndPrivacyStamp() {
        var pdf = 0
        var img = 0
        rule.setContent { LectorTheme { HomeContent(onPickPdf = { pdf++ }, onPickImage = { img++ }) } }
        rule.onNodeWithText("Sin anuncios · Sin rastreo · Funciona sin internet").assertIsDisplayed()
        rule.onNodeWithText("Abrir PDF").performClick()
        rule.onNodeWithText("Abrir imagen").performClick()
        assertEquals(1, pdf)
        assertEquals(1, img)
    }
}
