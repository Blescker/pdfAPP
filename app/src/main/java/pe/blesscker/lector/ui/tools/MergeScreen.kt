package pe.blesscker.lector.ui.tools

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.blesscker.lector.appContainer
import pe.blesscker.lector.core.files.DocumentKinds
import pe.blesscker.lector.core.files.FileAccess
import pe.blesscker.lector.core.pdf.PdfPasswordRequiredException
import pe.blesscker.lector.core.pdf.pdfbox.PdfBoxTools
import pe.blesscker.lector.core.pdf.pdfbox.PdfSource
import pe.blesscker.lector.core.tools.ToolJobs
import pe.blesscker.lector.core.tools.ToolOutcome
import pe.blesscker.lector.core.tools.moved
import pe.blesscker.lector.data.library.LibraryFormat
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.reader.PasswordDialog
import pe.blesscker.lector.ui.theme.LectorTheme

data class MergeItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val pages: Int,
    val size: Long?,
    val password: String? = null,
)

data class MergeUi(
    val items: List<MergeItem> = emptyList(),
    /** PDF protegido esperando su contraseña. */
    val asking: Uri? = null,
    val askingWrong: Boolean = false,
    val message: String? = null,
)

class MergeViewModel(
    private val files: FileAccess,
    private val tools: PdfBoxTools,
    private val jobs: ToolJobs,
) : ViewModel() {
    private val _ui = MutableStateFlow(MergeUi())
    val ui: StateFlow<MergeUi> = _ui.asStateFlow()
    private val queue = ArrayDeque<Uri>()
    private var nextId = 1L

    fun add(uris: List<Uri>) {
        uris.forEach { files.persistReadPermission(it) }
        queue.addAll(uris)
        if (_ui.value.asking == null) viewModelScope.launch { drain() }
    }

    private suspend fun drain() {
        while (queue.isNotEmpty() && _ui.value.asking == null) {
            load(queue.removeFirst(), null)
        }
    }

    private suspend fun load(uri: Uri, password: String?) {
        try {
            val pages = tools.pageCount(PdfSource(uri, password))
            val info = runCatching { files.describe(uri) }.getOrNull()
            val item = MergeItem(
                id = nextId++,
                uri = uri,
                name = info?.displayName ?: "documento.pdf",
                pages = pages,
                size = info?.sizeBytes,
                password = password,
            )
            _ui.update { it.copy(items = it.items + item, asking = null, askingWrong = false) }
        } catch (e: PdfPasswordRequiredException) {
            _ui.update { it.copy(asking = uri, askingWrong = e.wasWrongPassword) }
        } catch (e: Exception) {
            _ui.update { it.copy(asking = null, message = "Uno de los archivos no se pudo leer: puede estar dañado o no ser un PDF.") }
        }
    }

    fun submitPassword(password: String) {
        val uri = _ui.value.asking ?: return
        viewModelScope.launch {
            load(uri, password)
            drain()
        }
    }

    fun skipPassword() {
        _ui.update { it.copy(asking = null, askingWrong = false) }
        viewModelScope.launch { drain() }
    }

    fun move(from: Int, to: Int) = _ui.update { it.copy(items = it.items.moved(from, to)) }
    fun remove(id: Long) = _ui.update { s -> s.copy(items = s.items.filterNot { it.id == id }) }
    fun clearMessage() = _ui.update { it.copy(message = null) }

    /** Empieza a unir en segundo plano; false si ya hay otra herramienta trabajando. */
    fun merge(dest: Uri): Boolean {
        val items = _ui.value.items
        val title = "Uniendo ${items.size} PDF"
        return jobs.start(title) { progress ->
            tools.merge(items.map { PdfSource(it.uri, it.password) }, dest, progress)
            val name = runCatching { files.describe(dest).displayName }.getOrNull() ?: "el PDF nuevo"
            val pages = items.sumOf { it.pages }
            ToolOutcome("Se unieron ${items.size} PDF (${LibraryFormat.pages(pages)}) en «$name». Los originales no se tocaron.", open = dest)
        }
    }
}

@Composable
fun MergeScreen(onBack: () -> Unit) {
    val c = LocalContext.current.appContainer
    val vm: MergeViewModel = viewModel { MergeViewModel(c.files, c.pdfTools, c.toolJobs) }
    val ui by vm.ui.collectAsState()
    val jobState by c.toolJobs.state.collectAsState()
    val busy = jobState is pe.blesscker.lector.core.tools.ToolJobState.Running

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.add(uris)
    }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        if (dest != null && vm.merge(dest)) onBack()
    }

    MergeContent(
        ui = ui,
        busy = busy,
        onBack = onBack,
        onAdd = { pick.launch(arrayOf("application/pdf")) },
        onMove = vm::move,
        onRemove = vm::remove,
        onMerge = {
            val first = ui.items.firstOrNull()?.name?.let(DocumentKinds::titleOf) ?: "PDF"
            create.launch("$first (unido).pdf")
        },
    )
    ui.asking?.let {
        PasswordDialog(wrong = ui.askingWrong, onSubmit = vm::submitPassword, onCancel = vm::skipPassword)
    }
    ui.message?.let { msg ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = vm::clearMessage,
            text = { Text(msg) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = vm::clearMessage) { Text("Aceptar") } },
        )
    }
}

@Composable
fun MergeContent(
    ui: MergeUi,
    busy: Boolean,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (Long) -> Unit,
    onMerge: () -> Unit,
) {
    val c = LectorTheme.colors
    val grid = rememberLazyGridState()
    val reorder = rememberGridReorder(grid, onMove)
    Column(Modifier.fillMaxSize().background(c.bg)) {
        ToolTopBar("Unir PDF", onBack, subtitle = if (ui.items.size > 1) "Mantén pulsado y arrastra para ordenar" else null)
        Box(Modifier.weight(1f)) {
            if (ui.items.isEmpty()) {
                Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(LectorIcons.Merge, null, tint = c.textMuted, modifier = Modifier.size(40.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Elige dos o más PDF. Se juntan en el orden de la lista.", color = c.textMuted, fontSize = 14.sp)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(1),
                    state = grid,
                    contentPadding = PaddingValues(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp).reorderGestures(reorder).testTag("merge_list"),
                ) {
                    itemsIndexed(ui.items, key = { _, it -> it.id }) { index, item ->
                        MergeRow(
                            index, item, onRemove = { onRemove(item.id) },
                            modifier = (if (reorder.dragging == index) Modifier else Modifier.animateItem()).reorderItem(reorder, index),
                        )
                    }
                }
            }
        }
        Column(Modifier.background(c.surface).navigationBarsPadding().padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onAdd,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("merge_add"),
                ) {
                    Icon(LectorIcons.Plus, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Añadir PDF")
                }
                Button(
                    onClick = onMerge,
                    enabled = ui.items.size >= 2 && !busy,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("merge_go"),
                ) { Text(if (ui.items.size >= 2) "Unir ${ui.items.size} PDF" else "Unir") }
            }
            if (busy) {
                Spacer(Modifier.height(8.dp))
                Text("Espera a que termine la herramienta en marcha.", color = c.textMuted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun MergeRow(index: Int, item: MergeItem, onRemove: () -> Unit, modifier: Modifier) {
    val c = LectorTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.line, shape)
            .padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(LectorIcons.DragHandle, "Arrastrar", tint = c.textMuted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(c.accentSoft),
            contentAlignment = Alignment.Center,
        ) { Text("${index + 1}", color = c.accent, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(DocumentKinds.titleOf(item.name), color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val size = item.size?.let { " · " + LibraryFormat.size(it) }.orEmpty()
            val lock = if (item.password != null) " · con contraseña" else ""
            Text(LibraryFormat.pages(item.pages) + size + lock, color = c.textMuted, fontSize = 12.sp)
        }
        IconButton(onClick = onRemove) { Icon(LectorIcons.Close, "Quitar de la lista", tint = c.textMuted) }
    }
}
