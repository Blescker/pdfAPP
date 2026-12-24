package pe.blesscker.lector.ui

import androidx.compose.ui.test.assertIsDisplayed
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
import pe.blesscker.lector.core.office.OfficeFixtures
import pe.blesscker.lector.core.office.OfficeReader
import pe.blesscker.lector.ui.office.OfficeContent
import pe.blesscker.lector.ui.office.OfficeState
import pe.blesscker.lector.ui.theme.LectorTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OfficeUiTest {
    @get:Rule val rule = createComposeRule()

    private fun show(state: OfficeState, log: MutableList<String> = mutableListOf()) = rule.setContent {
        LectorTheme { OfficeContent(state, onBack = { log += "back" }, onConvert = { log += "pdf" }, onShare = { log += "share" }) }
    }

    @Test fun wordShowsNoticeTextAndTables() {
        val log = mutableListOf<String>()
        show(OfficeState.Ready("Informe.docx", null, OfficeReader.read(OfficeFixtures.docx().inputStream())), log)
        rule.onNodeWithTag("office_notice").assertIsDisplayed()
        rule.onNodeWithText("no se ve idéntico al original", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Word · vista simple").assertIsDisplayed()
        rule.onNodeWithText("Informe mensual").assertIsDisplayed()
        rule.onNodeWithText("Norte").assertIsDisplayed()
        rule.onNodeWithTag("office_convert").performClick()
        assertEquals(listOf("pdf"), log)
    }

    @Test fun spreadsheetShowsTabsAndCells() {
        show(OfficeState.Ready("Ventas.xlsx", null, OfficeReader.read(OfficeFixtures.xlsx().inputStream())))
        rule.onNodeWithText("Excel · vista simple").assertIsDisplayed()
        rule.onNodeWithText("Café molido").assertIsDisplayed()
        rule.onNodeWithText("A").assertIsDisplayed()
        rule.onNodeWithTag("sheet_tab_1").performClick()
        rule.onNodeWithText("Esta hoja está vacía.").assertIsDisplayed()
    }

    @Test fun errorsAreExplained() {
        show(OfficeState.Error("Este archivo tiene contraseña o es del formato antiguo (.doc / .xls)."))
        rule.onNodeWithText("contraseña", substring = true).assertIsDisplayed()
    }
}
