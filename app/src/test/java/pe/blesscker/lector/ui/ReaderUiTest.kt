package pe.blesscker.lector.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pe.blesscker.lector.core.pdf.PageColor
import pe.blesscker.lector.core.pdf.ScrollMode
import pe.blesscker.lector.data.AppTheme
import pe.blesscker.lector.data.library.DocumentEntity
import pe.blesscker.lector.data.library.LibraryRepository
import pe.blesscker.lector.ui.home.HomeActions
import pe.blesscker.lector.ui.home.HomeContent
import pe.blesscker.lector.ui.home.HomeTab
import pe.blesscker.lector.ui.settings.SettingsContent
import pe.blesscker.lector.ui.reader.PageBar
import pe.blesscker.lector.ui.theme.LectorTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReaderUiTest {
    @get:Rule val rule = createComposeRule()

    @Test fun pageBarShowsCounterAndActions() {
        var mode: ScrollMode? = null
        var night = 0
        rule.setContent {
            LectorTheme {
                PageBar(
                    page = 33, pageCount = 120,
                    scrollMode = ScrollMode.CONTINUOUS, pageColor = PageColor.NORMAL,
                    onSeek = {}, onCounterClick = {}, onNavigate = {},
                    onToggleMode = { mode = ScrollMode.PAGE }, onToggleNight = { night++ }, onAppearance = {},
                )
            }
        }
        rule.onNodeWithTag("page_counter").assertTextEquals("34 / 120")
        rule.onNodeWithText("Continua").performClick()
        assertEquals(ScrollMode.PAGE, mode)
        rule.onNodeWithText("Nocturno").performClick()
        assertEquals(1, night)
        rule.onNodeWithText("Navegar").assertIsDisplayed()
        rule.onNodeWithText("Apariencia").assertIsDisplayed()
    }

    private fun doc(name: String, last: Int, pages: Int = 120, fav: Boolean = false) = DocumentEntity(
        uri = "content://x/$name", name = "$name.pdf", kind = LibraryRepository.KIND_PDF, mimeType = "application/pdf",
        sizeBytes = 2_200_000, pageCount = pages, lastPage = last, lastOpened = 0, favorite = fav,
    )

    @Test fun homeShowsRecentsContinueCardStampAndOpen() {
        var picks = 0
        var tab: HomeTab? = null
        var opened: String? = null
        val recents = listOf(doc("Contrato", last = 33), doc("Manual", last = 0))
        rule.setContent {
            LectorTheme {
                HomeContent(
                    tab = HomeTab.RECENTS, query = "", recents = recents, favorites = emptyList(), folders = emptyList(), now = 0,
                    actions = HomeActions(onPick = { picks++ }, onTab = { tab = it }, onOpenDoc = { opened = it.name }),
                )
            }
        }
        rule.onNodeWithText("Seguir leyendo").assertIsDisplayed()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Manual"))
        rule.onAllNodesWithText("Manual", useUnmergedTree = true).onFirst().performClick()
        assertEquals("Manual.pdf", opened)
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Sin anuncios · Sin rastreo · Funciona sin internet"))
        rule.onNodeWithText("Sin anuncios · Sin rastreo · Funciona sin internet").assertIsDisplayed()
        rule.onNode(hasScrollAction()).performScrollToIndex(0)
        rule.onNodeWithTag("fab_open").performClick()
        assertEquals(1, picks)
        rule.onNodeWithText("Carpetas").performClick()
        assertEquals(HomeTab.FOLDERS, tab)
    }

    @Test fun settingsShowsPrivacyCardAndClearsRecents() {
        var clear = 0
        var keep: Boolean? = null
        rule.setContent {
            LectorTheme {
                SettingsContent(
                    theme = AppTheme.SYSTEM, pageColor = PageColor.NORMAL, scroll = ScrollMode.CONTINUOUS,
                    keepScreenOn = false, version = "0.4", recentsCleared = false,
                    onBack = {}, onTheme = {}, onPageColor = {}, onScroll = {},
                    onKeepScreenOn = { keep = it }, onClearRecents = { clear++ },
                )
            }
        }
        rule.onNodeWithText("Lo que esta app nunca hace").assertExists()
        rule.onNodeWithText("Sin permiso de internet").assertExists()
        rule.onNodeWithText("Mantener la pantalla encendida").performScrollTo().performClick()
        assertEquals(true, keep)
        rule.onNodeWithText("Borrar la lista de recientes").performScrollTo().performClick()
        assertEquals(1, clear)
        rule.onNodeWithText("Lector 0.4 · Código propio, sin librerías de anuncios").assertExists()
    }
}
