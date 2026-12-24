package pe.blesscker.lector.ui.tools

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import pe.blesscker.lector.appContainer
import pe.blesscker.lector.core.tools.CompressLevel
import pe.blesscker.lector.core.tools.ImageFormat
import pe.blesscker.lector.core.tools.PageItem
import pe.blesscker.lector.core.tools.PageRanges
import pe.blesscker.lector.core.tools.ToolJobState
import pe.blesscker.lector.data.library.LibraryFormat
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.reader.PasswordDialog
import pe.blesscker.lector.ui.reader.ThumbnailCache
import pe.blesscker.lector.ui.theme.LectorTheme
import kotlin.math.min

/**
 * Una herramienta sobre un PDF: Dividir, Rotar, Reordenar, Comprimir o Exportar. [currentPage] es la
 * página que se estaba leyendo (para "Esta página" al exportar), o -1.
 */
@Composable
fun PdfToolScreen(uri: Uri, mode: ToolMode, currentPage: Int, onBack: () -> Unit) {
    val c = LocalContext.current.appContainer
    val vm: PdfToolViewModel = viewModel(key = "tool:$mode:$uri") {
        PdfToolViewModel(uri, c.pdfEngine, c.pdfTools, c.pageExport, c.files, c.toolJobs)
    }
    val ui by vm.ui.collectAsState()
    val job by c.toolJobs.state.collectAsState()
    val busy = job is ToolJobState.Running
    val theme = LectorTheme.colors

    Column(Modifier.fillMaxSize().background(theme.bg)) {
        val s = ui
        ToolTopBar(mode.title, onBack, subtitle = (s as? PdfToolUi.Ready)?.title)
        when (s) {
            PdfToolUi.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = theme.accent)
            }
            is PdfToolUi.NeedPassword -> {
                Spacer(Modifier.weight(1f))
                PasswordDialog(wrong = s.wrong, onSubmit = vm::open, onCancel = onBack)
            }
            is PdfToolUi.Failed -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(s.message, color = theme.textMuted)
            }
            is PdfToolUi.Ready -> when (mode) {
                ToolMode.SPLIT -> SplitPanel(s, busy) { folder, ranges -> if (vm.split(folder, ranges)) onBack() }
                ToolMode.ROTATE, ToolMode.ORGANIZE -> PagesPanel(
                    s, mode, busy, vm.thumbs,
                    onToggle = vm::toggle, onSelectAll = vm::selectAll, onMove = vm::move,
                    onRotate = vm::rotate, onDelete = vm::deleteSelected, onReset = vm::reset,
                    onSave = { dest -> if (vm.organize(dest, mode == ToolMode.ROTATE)) onBack() },
                )
                ToolMode.COMPRESS -> CompressPanel(s, busy) { level, dest -> if (vm.compress(level, dest)) onBack() }
                ToolMode.EXPORT -> ExportPanel(s, currentPage, busy) { pages, format, dpi, folder ->
                    if (vm.export(pages, format, dpi, folder)) onBack()
                }
            }
        }
    }
}

// ---------------------------------------------------------------- piezas comunes

@Composable
private fun ColumnScope.FormArea(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
}

@Composable
private fun BottomActions(busy: Boolean, content: @Composable () -> Unit) {
    val c = LectorTheme.colors
    Column(Modifier.fillMaxWidth().background(c.surface).navigationBarsPadding().imePadding().padding(16.dp)) {
        content()
        if (busy) {
            Spacer(Modifier.height(8.dp))
            Text("Espera a que termine la herramienta en marcha.", color = c.textMuted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun PrimaryButton(text: String, enabled: Boolean, tag: String, modifier: Modifier = Modifier, fill: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = LectorTheme.colors.accent),
        modifier = (if (fill) modifier.fillMaxWidth() else modifier).heightIn(min = 48.dp).testTag(tag),
    ) { Text(text) }
}

@Composable
private fun Label(text: String) {
    Text(text, color = LectorTheme.colors.textMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
}

/** Opciones de una sola elección, como los botones del mockup Exportar. */
@Composable
internal fun <T> Segmented(options: List<T>, selected: T, label: (T) -> String, tag: String, onSelect: (T) -> Unit) {
    val c = LectorTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.surface2).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { o ->
            val on = o == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (on) c.surface else Color.Transparent)
                    .selectable(on, role = Role.RadioButton) { onSelect(o) }
                    .testTag("${tag}_${label(o)}")
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(o), fontSize = 14.sp, maxLines = 1,
                    color = if (on) c.accent else c.text,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun InfoLine(text: String, error: Boolean = false) {
    val c = LectorTheme.colors
    Text(text, color = if (error) androidx.compose.material3.MaterialTheme.colorScheme.error else c.textMuted, fontSize = 13.sp)
}

// ---------------------------------------------------------------- Dividir

@Composable
private fun ColumnScope.SplitPanel(s: PdfToolUi.Ready, busy: Boolean, onSplit: (Uri, List<IntRange>) -> Unit) {
    var byEvery by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var every by rememberSaveable { mutableStateOf("1") }
    val parsed = PdfToolViewModel.splitRanges(byEvery, text, every, s.pageCount)
    val ranges = (parsed as? PageRanges.Parsed.Ok)?.ranges.orEmpty()
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) onSplit(tree, ranges)
    }

    FormArea {
        InfoLine("«${s.title}» tiene ${LibraryFormat.pages(s.pageCount)}. Cada parte se guarda como un PDF nuevo.")
        Label("Cómo dividir")
        Segmented(listOf(false, true), byEvery, { if (it) "Cada N páginas" else "Por rangos" }, "split_mode") { byEvery = it }
        if (byEvery) {
            OutlinedTextField(
                value = every,
                onValueChange = { v -> every = v.filter(Char::isDigit).take(5) },
                label = { Text("Páginas por parte") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth().testTag("split_every"),
            )
        } else {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(200) },
                label = { Text("Rangos") },
                placeholder = { Text("Ej.: 1-3, 4-6, 7-") },
                supportingText = { Text("Un PDF por cada rango. «8-» es de la 8 al final.") },
                singleLine = true,
                isError = text.isNotBlank() && parsed is PageRanges.Parsed.Error,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                modifier = Modifier.fillMaxWidth().testTag("split_ranges"),
            )
        }
        when (parsed) {
            is PageRanges.Parsed.Ok -> InfoLine(
                (if (ranges.size == 1) "Se creará 1 PDF: " else "Se crearán ${ranges.size} PDF: ") +
                    ranges.take(12).joinToString(", ") { PageRanges.named(it) } + if (ranges.size > 12) "…" else "",
            )
            is PageRanges.Parsed.Error -> if (byEvery || text.isNotBlank()) InfoLine(parsed.message, error = true)
        }
    }
    BottomActions(busy) {
        PrimaryButton(
            if (ranges.isEmpty()) "Dividir" else "Elegir carpeta y dividir",
            enabled = ranges.isNotEmpty() && !busy, tag = "split_go",
        ) { pickFolder.launch(null) }
    }
}

// ---------------------------------------------------------------- Rotar / Reordenar

@Composable
private fun ColumnScope.PagesPanel(
    s: PdfToolUi.Ready,
    mode: ToolMode,
    busy: Boolean,
    thumbs: ThumbnailCache?,
    onToggle: (Int) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRotate: (Int) -> Unit,
    onDelete: () -> Unit,
    onReset: () -> Unit,
    onSave: (Uri) -> Unit,
) {
    val c = LectorTheme.colors
    val suffix = if (mode == ToolMode.ROTATE) "girado" else "ordenado"
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        if (dest != null) onSave(dest)
    }
    val grid = rememberLazyGridState()
    val reorder = rememberGridReorder(grid, onMove)
    val n = s.selected.size

    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                n > 0 -> if (n == 1) "1 elegida" else "$n elegidas"
                mode == ToolMode.ROTATE -> "Toca páginas para elegirlas. Sin elegir, se giran todas."
                else -> "Mantén pulsada una página y arrástrala. Toca para elegir."
            },
            color = c.textMuted, fontSize = 13.sp, modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { onSelectAll(n < s.pages.size) }) { Text(if (n < s.pages.size) "Todas" else "Ninguna") }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        state = grid,
        contentPadding = PaddingValues(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp).reorderGestures(reorder).testTag("pages_grid"),
    ) {
        itemsIndexed(s.pages, key = { _, p -> p.source }) { index, item ->
            PageTile(
                item = item,
                position = index,
                selected = item.source in s.selected,
                thumbs = thumbs,
                onClick = { onToggle(item.source) },
                modifier = (if (reorder.dragging == index) Modifier else Modifier.animateItem()).reorderItem(reorder, index),
            )
        }
    }
    BottomActions(busy) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallAction(LectorIcons.RotateLeft, "Girar izq.", Modifier.weight(1f), tag = "rotate_left") { onRotate(-90) }
            SmallAction(LectorIcons.RotateRight, "Girar der.", Modifier.weight(1f), tag = "rotate_right") { onRotate(90) }
            SmallAction(
                LectorIcons.Trash, "Borrar", Modifier.weight(1f), tag = "pages_delete",
                enabled = n in 1 until s.pages.size,
            ) { onDelete() }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onReset, enabled = s.changed, shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) { Text("Deshacer todo") }
            PrimaryButton("Guardar copia", enabled = s.changed && !busy, tag = "pages_save", modifier = Modifier.weight(1f), fill = false) {
                create.launch("${s.title} ($suffix).pdf")
            }
        }
    }
}

@Composable
private fun SmallAction(icon: ImageVector, label: String, modifier: Modifier, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    val c = LectorTheme.colors
    val tint = if (enabled) c.text else c.textMuted.copy(alpha = 0.5f)
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(c.surface2)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag(tag)
            .heightIn(min = 52.dp)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Text(label, color = tint, fontSize = 12.sp)
    }
}

private const val TILE_RATIO = 0.72f

@Composable
private fun PageTile(item: PageItem, position: Int, selected: Boolean, thumbs: ThumbnailCache?, onClick: () -> Unit, modifier: Modifier) {
    val c = LectorTheme.colors
    val bitmap by produceState<Bitmap?>(thumbs?.peek(item.source), item.source, thumbs) { value = thumbs?.get(item.source) }
    val shape = RoundedCornerShape(10.dp)
    Column(modifier.clickable(onClick = onClick).testTag("page_${item.source}"), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(TILE_RATIO)
                .clip(shape)
                .background(c.surface2)
                .border(if (selected) 3.dp else 1.dp, if (selected) c.accent else c.line, shape),
            contentAlignment = Alignment.Center,
        ) {
            bitmap?.let { bmp ->
                val r = bmp.width.toFloat() / bmp.height
                // Escala para que la miniatura girada siga entrando en la casilla.
                val turned = item.rotation % 180 != 0
                val fit = min(TILE_RATIO / r, 1f)
                val fitTurned = min(TILE_RATIO, 1f / r)
                Image(
                    bmp.asImageBitmap(),
                    contentDescription = "Página ${item.source + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(6.dp).graphicsLayer {
                        rotationZ = item.rotation.toFloat()
                        val k = if (turned) fitTurned / fit else 1f
                        scaleX = k; scaleY = k
                    },
                )
            }
            if (selected) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(CircleShape).background(c.accent),
                    contentAlignment = Alignment.Center,
                ) { Text("✓", color = c.surface, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            }
        }
        Spacer(Modifier.height(6.dp))
        val moved = item.source != position
        Text(
            if (moved) "${position + 1} (era ${item.source + 1})" else "${position + 1}",
            color = if (selected) c.accent else c.textMuted, fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

// ---------------------------------------------------------------- Comprimir

@Composable
private fun ColumnScope.CompressPanel(s: PdfToolUi.Ready, busy: Boolean, onCompress: (CompressLevel, Uri) -> Unit) {
    val c = LectorTheme.colors
    var level by rememberSaveable { mutableStateOf(CompressLevel.MEDIUM) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        if (dest != null) onCompress(level, dest)
    }
    FormArea {
        InfoLine(
            "Tamaño actual: " + (s.size?.let(LibraryFormat::size) ?: "desconocido") + " · ${LibraryFormat.pages(s.pageCount)}. " +
                "Se recodifican las imágenes; el texto no cambia. Al terminar verás el tamaño nuevo.",
        )
        Label("Nivel")
        CompressLevel.entries.forEach { l ->
            val on = l == level
            val shape = RoundedCornerShape(16.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(if (on) c.accentSoft else c.surface)
                    .border(if (on) 2.dp else 1.dp, if (on) c.accent else c.line, shape)
                    .selectable(on, role = Role.RadioButton) { level = l }
                    .testTag("compress_${l.name.lowercase()}")
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(l.label, color = if (on) c.accent else c.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(l.detail, color = c.textMuted, fontSize = 12.sp)
                }
                Box(
                    Modifier.size(20.dp).clip(CircleShape).border(2.dp, if (on) c.accent else c.line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { if (on) Box(Modifier.size(10.dp).clip(CircleShape).background(c.accent)) }
            }
        }
    }
    BottomActions(busy) {
        PrimaryButton("Comprimir y guardar copia", enabled = !busy, tag = "compress_go") {
            create.launch("${s.title} (comprimido).pdf")
        }
    }
}

// ---------------------------------------------------------------- Exportar

private enum class ExportWhich(val label: String) { ALL("Todas"), CURRENT("Esta página"), RANGE("Rango") }

@Composable
private fun ColumnScope.ExportPanel(
    s: PdfToolUi.Ready,
    currentPage: Int,
    busy: Boolean,
    onExport: (List<Int>, ImageFormat, Int, Uri) -> Unit,
) {
    val hasCurrent = currentPage in 0 until s.pageCount
    var which by rememberSaveable { mutableStateOf(if (hasCurrent) ExportWhich.CURRENT else ExportWhich.ALL) }
    var from by rememberSaveable { mutableStateOf("1") }
    var to by rememberSaveable { mutableStateOf(s.pageCount.toString()) }
    var format by rememberSaveable { mutableStateOf(ImageFormat.PNG) }
    var dpi by rememberSaveable { mutableIntStateOf(150) }

    val a = from.toIntOrNull()
    val b = to.toIntOrNull()
    val rangeError = when {
        which != ExportWhich.RANGE -> null
        a == null || b == null -> "Escribe las dos páginas."
        a < 1 || b > s.pageCount -> "Las páginas van de 1 a ${s.pageCount}."
        a > b -> "La primera va antes que la última."
        else -> null
    }
    val pages: List<Int> = when (which) {
        ExportWhich.ALL -> (0 until s.pageCount).toList()
        ExportWhich.CURRENT -> listOf(currentPage)
        ExportWhich.RANGE -> if (rangeError == null) ((a!! - 1)..(b!! - 1)).toList() else emptyList()
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null && pages.isNotEmpty()) onExport(pages, format, dpi, tree)
    }

    FormArea {
        Label("Páginas")
        val options = if (hasCurrent) ExportWhich.entries else listOf(ExportWhich.ALL, ExportWhich.RANGE)
        Segmented(options, which, { it.label }, "export_pages") { which = it }
        if (which == ExportWhich.RANGE) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("De la", color = LectorTheme.colors.text)
                OutlinedTextField(
                    value = from, onValueChange = { from = it.filter(Char::isDigit).take(5) }, singleLine = true,
                    isError = rangeError != null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(84.dp).testTag("export_from"),
                )
                Text("a la", color = LectorTheme.colors.text)
                OutlinedTextField(
                    value = to, onValueChange = { to = it.filter(Char::isDigit).take(5) }, singleLine = true,
                    isError = rangeError != null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(84.dp).testTag("export_to"),
                )
            }
        }
        if (rangeError != null) InfoLine(rangeError, error = true) else InfoLine(if (pages.size == 1) "1 página" else "${pages.size} páginas")
        Label("Formato")
        Segmented(ImageFormat.entries, format, { it.label }, "export_format") { format = it }
        Label("Calidad")
        Segmented(listOf(150, 300), dpi, { if (it == 150) "Normal (150 ppp)" else "Alta (300 ppp)" }, "export_dpi") { dpi = it }
        InfoLine(
            if (format == ImageFormat.PNG) "PNG guarda el texto nítido; pesa más." else "JPG pesa menos; ideal para fotos y escaneos.",
        )
        Label("Guardar en")
        InfoLine("Al tocar Exportar eliges la carpeta. Los archivos se llaman «${s.title} - página 01».")
    }
    BottomActions(busy) {
        val n = pages.size
        PrimaryButton(
            if (n == 1) "Elegir carpeta y exportar 1 imagen" else "Elegir carpeta y exportar $n imágenes",
            enabled = n > 0 && !busy, tag = "export_go",
        ) { pickFolder.launch(null) }
    }
}
