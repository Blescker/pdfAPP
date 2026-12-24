package pe.blesscker.lector.ui

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pe.blesscker.lector.core.tools.ToolJobState
import pe.blesscker.lector.core.tools.ToolJobs
import pe.blesscker.lector.core.tools.ToolOutcome
import pe.blesscker.lector.ui.theme.LectorTheme
import pe.blesscker.lector.ui.tools.MergeContent
import pe.blesscker.lector.ui.tools.MergeItem
import pe.blesscker.lector.ui.tools.MergeUi
import pe.blesscker.lector.ui.tools.ToolItem
import pe.blesscker.lector.ui.tools.ToolJobHost
import pe.blesscker.lector.ui.tools.ToolsContent

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ToolsUiTest {
    @get:Rule val rule = createComposeRule()

    @Test fun toolsGridShowsAllToolsAndTheLocalStamp() {
        var picked: ToolItem? = null
        rule.setContent { LectorTheme { ToolsContent(onBack = {}, onPick = { picked = it }) } }
        rule.onNodeWithText("Todo se hace en tu teléfono. Nada se sube a internet.").assertExists()
        rule.onNodeWithTag("tool_compress").performClick()
        assertEquals(ToolItem.COMPRESS, picked)
        rule.onNodeWithTag("tool_merge").performClick()
        assertEquals(ToolItem.MERGE, picked)
    }

    @Test fun mergeNeedsTwoFiles() {
        val one = MergeItem(1, Uri.parse("content://a/1"), "uno.pdf", 3, 1000)
        val two = MergeItem(2, Uri.parse("content://a/2"), "dos.pdf", 2, 2000)
        var ui by androidx.compose.runtime.mutableStateOf(MergeUi(items = listOf(one)))
        var merged = 0
        rule.setContent {
            LectorTheme {
                MergeContent(ui, busy = false, onBack = {}, onAdd = {}, onMove = { _, _ -> }, onRemove = {}, onMerge = { merged++ })
            }
        }
        rule.onNodeWithTag("merge_go").assertIsNotEnabled()
        ui = ui.copy(items = listOf(one, two))
        rule.onNodeWithTag("merge_go").assertIsEnabled().assertTextContains("Unir 2 PDF")
        rule.onNodeWithText("uno").assertExists()
        rule.onNodeWithText("3 págs · 1000 B", substring = true).assertExists()
        rule.onNodeWithTag("merge_go").performClick()
        assertEquals(1, merged)
    }

    @Test fun progressCardCancelsTheJob() {
        val jobs = ToolJobs(CoroutineScope(SupervisorJob() + Dispatchers.Main))
        rule.setContent { LectorTheme { ToolJobHost(jobs, onOpen = {}) } }
        jobs.start("Comprimiendo «a»") { p -> p(0.5f); awaitCancellation() }
        rule.onNodeWithText("Comprimiendo «a»").assertExists()
        rule.onNodeWithText("50 %").assertExists()
        rule.onNodeWithText("Cancelar").performClick()
        rule.waitForIdle()
        assertNull(jobs.state.value)
        rule.onNodeWithTag("tool_progress").assertDoesNotExist()
    }

    @Test fun finishedJobOffersToOpenTheResult() {
        val jobs = ToolJobs(CoroutineScope(SupervisorJob() + Dispatchers.Main))
        var opened: Uri? = null
        val out = Uri.parse("content://a/nuevo")
        rule.setContent { LectorTheme { ToolJobHost(jobs, onOpen = { opened = it }) } }
        jobs.start("Uniendo 2 PDF") { ToolOutcome("Se unieron 2 PDF.", open = out) }
        rule.waitForIdle()
        assertEquals(true, jobs.state.value is ToolJobState.Done)
        rule.onNodeWithText("Se unieron 2 PDF.").assertExists()
        rule.onNodeWithText("Abrir").performClick()
        assertEquals(out, opened)
    }
}
