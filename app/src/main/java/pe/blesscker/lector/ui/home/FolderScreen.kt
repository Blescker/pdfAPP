package pe.blesscker.lector.ui.home

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pe.blesscker.lector.appContainer
import pe.blesscker.lector.core.files.DocumentKind
import pe.blesscker.lector.core.files.DocumentKinds
import pe.blesscker.lector.core.files.FolderBrowser
import pe.blesscker.lector.core.files.FolderItem
import pe.blesscker.lector.data.library.LibraryFormat
import pe.blesscker.lector.ui.components.LectorTopBar
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.theme.LectorTheme

data class FolderLevel(val documentId: String, val name: String)

data class FolderUiState(
    val stack: List<FolderLevel>,
    val items: List<FolderItem>? = null,
    val error: String? = null,
)

class FolderViewModel(private val tree: Uri, rootName: String, private val browser: FolderBrowser) : ViewModel() {
    private val _state = MutableStateFlow(
        FolderUiState(listOf(FolderLevel(runCatching { browser.rootDocumentId(tree) }.getOrDefault(""), rootName))),
    )
    val state: StateFlow<FolderUiState> = _state.asStateFlow()
    private var job: Job? = null

    init { load() }

    private fun load() {
        job?.cancel()
        val level = _state.value.stack.last()
        _state.value = _state.value.copy(items = null, error = null)
        job = viewModelScope.launch {
            _state.value = try {
                _state.value.copy(items = browser.list(tree, level.documentId))
            } catch (e: SecurityException) {
                _state.value.copy(items = emptyList(), error = "Ya no hay permiso para esta carpeta. Quítala y vuelve a añadirla.")
            } catch (e: Exception) {
                _state.value.copy(items = emptyList(), error = "No se pudo leer la carpeta.")
            }
        }
    }

    fun enter(item: FolderItem) {
        _state.value = _state.value.copy(stack = _state.value.stack + FolderLevel(item.documentId, item.name))
        load()
    }

    /** false si ya está en la carpeta raíz. */
    fun up(): Boolean {
        val s = _state.value.stack
        if (s.size <= 1) return false
        _state.value = _state.value.copy(stack = s.dropLast(1))
        load()
        return true
    }
}

@Composable
fun FolderScreen(tree: Uri, name: String, onBack: () -> Unit, onOpen: suspend (Uri) -> Boolean) {
    val c = LocalContext.current.appContainer
    val vm: FolderViewModel = viewModel(key = tree.toString()) { FolderViewModel(tree, name, c.folders) }
    val state by vm.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val colors = LectorTheme.colors

    BackHandler { if (!vm.up()) onBack() }

    Column(Modifier.fillMaxSize().background(colors.bg)) {
        LectorTopBar(
            title = state.stack.last().name,
            subtitle = if (state.stack.size > 1) state.stack.dropLast(1).joinToString(" › ") { it.name } else null,
            onBack = { if (!vm.up()) onBack() },
        )
        val items = state.items
        when {
            items == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.accent)
            }
            state.error != null || items.isEmpty() -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    state.error ?: "No hay PDF, imágenes ni TXT en esta carpeta.",
                    color = colors.textMuted,
                    fontSize = 15.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
                items(items, key = { it.documentId }) { item ->
                    FolderItemRow(item) {
                        if (item.isDirectory) vm.enter(item) else scope.launch { onOpen(item.uri) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderItemRow(item: FolderItem, onClick: () -> Unit) {
    val c = LectorTheme.colors
    val icon = when {
        item.isDirectory -> LectorIcons.Folder
        item.kind == DocumentKind.IMAGE -> LectorIcons.Image
        item.kind == DocumentKind.TEXT -> LectorIcons.FileText
        item.kind == DocumentKind.OFFICE -> if (DocumentKinds.isSheet(item.name)) LectorIcons.FileSheet else LectorIcons.FileDoc
        else -> LectorIcons.FilePdf
    }
    Column {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(if (item.isDirectory) c.accentSoft else c.surface2),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = if (item.isDirectory) c.accent else c.textMuted, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(item.name, color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val meta = listOfNotNull(
                    item.sizeBytes?.takeIf { !item.isDirectory && it > 0 }?.let(LibraryFormat::size),
                    item.modified?.takeIf { it > 0 }?.let { LibraryFormat.relativeDay(it, System.currentTimeMillis()) },
                ).joinToString(" · ")
                if (meta.isNotEmpty()) Text(meta, color = c.textMuted, fontSize = 12.sp)
            }
            if (item.isDirectory) Icon(LectorIcons.ChevronRight, null, tint = c.textMuted, modifier = Modifier.size(20.dp))
        }
        HorizontalDivider(color = c.line, modifier = Modifier.padding(start = 54.dp))
    }
}
