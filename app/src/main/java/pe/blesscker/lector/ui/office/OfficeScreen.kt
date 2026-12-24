package pe.blesscker.lector.ui.office

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pe.blesscker.lector.appContainer
import pe.blesscker.lector.core.files.DocumentKinds
import pe.blesscker.lector.core.files.ShareIntents
import pe.blesscker.lector.core.office.Align
import pe.blesscker.lector.core.office.Block
import pe.blesscker.lector.core.office.CellValues
import pe.blesscker.lector.core.office.OfficeDocument
import pe.blesscker.lector.core.office.OfficeException
import pe.blesscker.lector.core.office.OfficeFormat
import pe.blesscker.lector.core.office.OfficeImages
import pe.blesscker.lector.core.office.OfficePdfWriter
import pe.blesscker.lector.core.office.OfficeReader
import pe.blesscker.lector.core.office.Para
import pe.blesscker.lector.core.office.Picture
import pe.blesscker.lector.core.office.Sheet
import pe.blesscker.lector.core.office.Table
import pe.blesscker.lector.core.office.TextRun
import pe.blesscker.lector.core.tools.ToolOutcome
import pe.blesscker.lector.ui.components.LectorTopBar
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.reader.ErrorMessage
import pe.blesscker.lector.ui.theme.LectorTheme

sealed interface OfficeState {
    data object Loading : OfficeState
    data class Ready(val name: String, val mime: String?, val doc: OfficeDocument) : OfficeState
    data class Error(val message: String) : OfficeState
}

/** Lee el documento una sola vez (sobrevive al girar la pantalla). */
class OfficeViewModel(app: Application, private val uri: Uri) : AndroidViewModel(app) {
    private val _state = MutableStateFlow<OfficeState>(OfficeState.Loading)
    val state: StateFlow<OfficeState> = _state

    init {
        viewModelScope.launch { _state.value = load(app, uri) }
    }

    /** Convierte a PDF en segundo plano (con el progreso de Herramientas). false si ya hay otro trabajo. */
    fun convert(dest: Uri): Boolean {
        val ready = _state.value as? OfficeState.Ready ?: return false
        val app = getApplication<Application>()
        val c = app.appContainer
        return c.toolJobs.start("Convirtiendo a PDF") { progress ->
            val pages = withContext(Dispatchers.Default) {
                val writer = OfficePdfWriter(ready.doc)
                val out = app.contentResolver.openOutputStream(dest, "wt") ?: throw java.io.FileNotFoundException()
                out.use { writer.write(it, progress) }
                writer.pages
            }
            val name = runCatching { c.files.describe(dest).displayName }.getOrNull() ?: "el PDF"
            ToolOutcome("Se creó «$name» (${if (pages == 1) "1 página" else "$pages páginas"}).", open = dest)
        }
    }
}

private suspend fun load(context: Context, uri: Uri): OfficeState = withContext(Dispatchers.IO) {
    try {
        val info = runCatching { context.appContainer.files.describe(uri) }.getOrNull()
        val doc = context.contentResolver.openInputStream(uri)?.use { OfficeReader.read(it.buffered()) }
            ?: return@withContext OfficeState.Error("No se pudo leer el archivo.")
        OfficeState.Ready(info?.displayName ?: "Documento", info?.mimeType, doc)
    } catch (e: OfficeException) {
        OfficeState.Error(e.message.orEmpty())
    } catch (e: SecurityException) {
        OfficeState.Error("Ya no hay permiso para leer este archivo. Ábrelo de nuevo.")
    } catch (e: OutOfMemoryError) {
        OfficeState.Error("El documento es demasiado grande para este teléfono.")
    } catch (e: Exception) {
        OfficeState.Error("No se pudo leer el archivo.")
    }
}

/** Word, Excel y OpenDocument en vista simple, con "Convertir a PDF" y compartir. */
@Composable
fun OfficeScreen(uri: Uri, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as Application
    val vm: OfficeViewModel = viewModel(key = "office:$uri") { OfficeViewModel(app, uri) }
    val state by vm.state.collectAsState()
    val ready = state as? OfficeState.Ready
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { dest ->
        if (dest != null && !vm.convert(dest)) {
            Toast.makeText(context, "Espera a que termine el trabajo en curso.", Toast.LENGTH_LONG).show()
        }
    }
    OfficeContent(
        state = state,
        onBack = onBack,
        onConvert = { ready?.let { create.launch(DocumentKinds.titleOf(it.name) + ".pdf") } },
        onShare = { ready?.let { ShareIntents.share(context, uri, it.mime ?: mimeOf(it.doc.format), it.name) } },
    )
}

private fun mimeOf(f: OfficeFormat): String = when (f) {
    OfficeFormat.DOCX -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    OfficeFormat.XLSX -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    OfficeFormat.ODT -> "application/vnd.oasis.opendocument.text"
    OfficeFormat.ODS -> "application/vnd.oasis.opendocument.spreadsheet"
}

@Composable
fun OfficeContent(state: OfficeState, onBack: () -> Unit, onConvert: () -> Unit, onShare: () -> Unit) {
    val c = LectorTheme.colors
    val ready = state as? OfficeState.Ready
    Column(Modifier.fillMaxSize().background(c.bg)) {
        LectorTopBar(
            title = ready?.let { DocumentKinds.titleOf(it.name) } ?: "Documento",
            subtitle = ready?.let { "${it.doc.format.label} · vista simple" },
            onBack = onBack,
        ) {
            if (ready != null) {
                IconButton(onClick = onConvert, modifier = Modifier.testTag("office_convert")) {
                    Icon(LectorIcons.FilePdf, "Convertir a PDF", tint = c.text)
                }
                IconButton(onClick = onShare) { Icon(LectorIcons.Share, "Compartir", tint = c.text) }
            }
        }
        when (state) {
            OfficeState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.accent)
            }
            is OfficeState.Error -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ErrorMessage(state.message, onBack) }
            is OfficeState.Ready -> {
                val doc = state.doc
                when {
                    doc.isEmpty -> Column {
                        Notice(doc)
                        Text(
                            "Este documento no tiene texto ni tablas que mostrar.",
                            Modifier.padding(24.dp).testTag("office_empty"),
                            color = c.textMuted,
                        )
                    }
                    doc.format.isSheet -> SheetsView(doc)
                    else -> DocumentView(doc)
                }
            }
        }
    }
}

@Composable
private fun Notice(doc: OfficeDocument) {
    val c = LectorTheme.colors
    val what = if (doc.format.isSheet) "los valores de las celdas" else "el texto, las tablas y las imágenes"
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp).fillMaxWidth()
            .background(c.accentSoft, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("office_notice"),
    ) {
        Text(
            "Vista simple: se muestran $what, pero no se ve idéntico al original.",
            color = c.text, fontSize = 13.sp, lineHeight = 18.sp,
        )
        if (doc.truncated) {
            Text(
                "Es un archivo muy grande: se muestra solo una parte.",
                Modifier.padding(top = 4.dp).testTag("office_truncated"),
                color = c.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

// ---------- Documento de texto ----------

/** Límites del zoom con dos dedos en documentos y hojas. */
internal object OfficeZoom {
    const val MIN = 0.6f
    const val MAX = 3f
    fun next(current: Float, factor: Float): Float = (current * factor).coerceIn(MIN, MAX)
}

/**
 * Zoom con dos dedos. Mira los toques antes que la lista (pase Initial): con dos dedos se queda con
 * el gesto para que la lista no se desplace; con uno no hace nada y la lista se mueve normal.
 */
private fun Modifier.pinchZoom(onZoom: (Float) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        do {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            if (e.changes.count { it.pressed } >= 2) {
                val z = e.calculateZoom()
                if (z != 1f) onZoom(z)
                e.changes.forEach { it.consume() }
            }
        } while (e.changes.any { it.pressed })
    }
}

@Composable
private fun ZoomBadge(zoom: Float, onReset: () -> Unit, modifier: Modifier) {
    val c = LectorTheme.colors
    if (abs(zoom - 1f) < 0.02f) return
    Box(
        modifier.heightIn(min = 44.dp).background(c.surface, RoundedCornerShape(22.dp)).border(1.dp, c.line, RoundedCornerShape(22.dp))
            .clickable(onClick = onReset).padding(horizontal = 14.dp).testTag("office_zoom"),
        contentAlignment = Alignment.Center,
    ) {
        Text("${(zoom * 100).roundToInt()} % · volver a 100 %", color = c.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun DocumentView(doc: OfficeDocument) {
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    Box(Modifier.fillMaxSize().pinchZoom { zoom = OfficeZoom.next(zoom, it) }) {
        SelectionContainer(Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize().navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                item { Notice(doc) }
                itemsIndexed(doc.blocks) { _, b -> BlockView(b, doc, zoom) }
            }
        }
        ZoomBadge(zoom, { zoom = 1f }, Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(12.dp))
    }
}

@Composable
private fun BlockView(b: Block, doc: OfficeDocument, z: Float) {
    val pad = Modifier.padding(horizontal = 20.dp)
    when (b) {
        is Para -> ParaView(b, pad, z)
        is Table -> TableView(b, Modifier.padding(vertical = 8.dp), z)
        is Picture -> PictureView(b, doc, pad.padding(vertical = 8.dp), z)
    }
}

fun annotated(runs: List<TextRun>): AnnotatedString = buildAnnotatedString {
    for (r in runs) {
        val deco = listOfNotNull(
            TextDecoration.Underline.takeIf { r.underline },
            TextDecoration.LineThrough.takeIf { r.strike },
        )
        if (!r.bold && !r.italic && deco.isEmpty()) { append(r.text); continue }
        pushStyle(
            SpanStyle(
                fontWeight = if (r.bold) FontWeight.Bold else null,
                fontStyle = if (r.italic) FontStyle.Italic else null,
                textDecoration = if (deco.isEmpty()) null else TextDecoration.combine(deco),
            ),
        )
        append(r.text)
        pop()
    }
}

@Composable
private fun ParaView(p: Para, modifier: Modifier, z: Float) {
    val c = LectorTheme.colors
    if (p.runs.isEmpty()) { Spacer(Modifier.height((10 * z).dp)); return }
    val size = z * when (p.heading) { 1 -> 23f; 2 -> 19.5f; 3 -> 17f; 4, 5, 6 -> 15.5f; else -> 15.5f }
    val weight = if (p.heading in 1..3) FontWeight.SemiBold else if (p.heading > 0) FontWeight.Medium else FontWeight.Normal
    val align = when (p.align) { Align.CENTER -> TextAlign.Center; Align.END -> TextAlign.End; Align.JUSTIFY -> TextAlign.Justify; Align.START -> TextAlign.Start }
    val top = if (p.heading > 0) (if (p.heading == 1) 18.dp else 12.dp) else 3.dp
    Row(modifier.fillMaxWidth().padding(top = top * z, bottom = 3.dp, start = (p.level * 18 * z).dp)) {
        if (p.marker != null) {
            Text(p.marker, Modifier.widthIn(min = (22 * z).dp).padding(end = 6.dp), color = c.textMuted, fontSize = size.sp, lineHeight = (size * 1.45f).sp)
        }
        Text(
            annotated(p.runs),
            Modifier.weight(1f),
            color = c.text,
            fontSize = size.sp,
            lineHeight = (size * if (p.heading > 0) 1.3f else 1.5f).sp,
            fontWeight = weight,
            textAlign = align,
        )
    }
}

/** Ancho de cada columna según su texto (en dp), para que las tablas se lean sin apretarse. */
internal fun columnWidths(rows: List<List<String>>, columns: Int, min: Float, max: Float, perChar: Float): List<Dp> {
    val chars = IntArray(columns)
    for (r in rows.asSequence().take(300)) r.forEachIndexed { i, t ->
        if (i < columns) chars[i] = maxOf(chars[i], t.split('\n').maxOf { it.length })
    }
    return chars.map { (it * perChar + 20f).coerceIn(min, max).dp }
}

@Composable
private fun TableView(t: Table, modifier: Modifier, z: Float) {
    val c = LectorTheme.colors
    val cols = t.columns
    if (cols == 0) return
    val widths = remember(t) {
        val plain = t.rows.map { row -> row.flatMap { cell -> listOf(if (cell.span == 1) cell.text else "") + List(cell.span - 1) { "" } } }
        columnWidths(plain, cols, 64f, 260f, 7.5f)
    }
    Box(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Column(Modifier.border(1.dp, c.line, RoundedCornerShape(4.dp))) {
            t.rows.forEachIndexed { r, row ->
                Row(Modifier.height(IntrinsicSize.Min)) {
                    var col = 0
                    for (cell in row) {
                        val span = cell.span.coerceIn(1, (cols - col).coerceAtLeast(1))
                        var w = 0.dp
                        for (i in col until col + span) w += widths.getOrElse(i) { 64.dp } * z
                        Column(
                            Modifier.width(w).fillMaxHeight().border(0.5.dp, c.line)
                                .background(if (r == 0) c.surface2 else c.surface).padding(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            cell.paras.forEach { p ->
                                Text(annotated(p.runs), color = c.text, fontSize = (14 * z).sp, lineHeight = (19 * z).sp,
                                    textAlign = when (p.align) { Align.CENTER -> TextAlign.Center; Align.END -> TextAlign.End; else -> TextAlign.Start },
                                    modifier = Modifier.fillMaxWidth())
                            }
                        }
                        col += span
                    }
                    // Fila más corta que la tabla: se completa con celdas vacías.
                    while (col < cols) {
                        Box(Modifier.width(widths[col] * z).fillMaxHeight().border(0.5.dp, c.line).background(c.surface))
                        col++
                    }
                }
            }
        }
    }
}

@Composable
private fun PictureView(p: Picture, doc: OfficeDocument, modifier: Modifier, z: Float) {
    val c = LectorTheme.colors
    val bitmap by produceState<Bitmap?>(null, p.path) {
        value = withContext(Dispatchers.IO) { doc.images[p.path]?.let { OfficeImages.decode(it, 1600) } }
    }
    val b = bitmap
    val ratio = when {
        b != null -> b.width.toFloat() / b.height
        p.widthPt != null && p.heightPt != null && p.heightPt > 0f -> p.widthPt / p.heightPt
        else -> 1.5f
    }.coerceIn(0.2f, 6f)
    val maxW = (p.widthPt ?: 2000f).times(1.33f * z).dp
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.widthIn(max = maxW).fillMaxWidth().aspectRatio(ratio).background(c.surface2)) {
            if (b != null) Image(b.asImageBitmap(), "Imagen del documento", Modifier.fillMaxSize())
        }
    }
}

// ---------- Hojas de cálculo ----------

@Composable
private fun SheetsView(doc: OfficeDocument) {
    val c = LectorTheme.colors
    var current by rememberSaveable { mutableIntStateOf(0) }
    val sheet = doc.sheets.getOrNull(current) ?: doc.sheets.first()
    Column(Modifier.fillMaxSize()) {
        Notice(doc)
        if (doc.sheets.size > 1) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                doc.sheets.forEachIndexed { i, s ->
                    val on = i == current
                    Box(
                        Modifier.heightIn(min = 44.dp).background(if (on) c.accentSoft else c.surface, RoundedCornerShape(12.dp))
                            .border(1.dp, if (on) c.accent else c.line, RoundedCornerShape(12.dp))
                            .clickable { current = i }.padding(horizontal = 14.dp).testTag("sheet_tab_$i"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(s.name.ifBlank { "Hoja ${i + 1}" }, color = if (on) c.accent else c.text, fontSize = 14.sp,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
        }
        if (sheet.rows.isEmpty()) {
            Text("Esta hoja está vacía.", Modifier.padding(24.dp), color = c.textMuted)
        } else {
            var zoom by rememberSaveable { mutableFloatStateOf(1f) }
            Box(Modifier.fillMaxSize().pinchZoom { zoom = OfficeZoom.next(zoom, it) }) {
                SheetGrid(sheet, zoom)
                ZoomBadge(zoom, { zoom = 1f }, Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(12.dp))
            }
        }
    }
}

@Composable
private fun SheetGrid(sheet: Sheet, z: Float) {
    val c = LectorTheme.colors
    val cols = sheet.columns
    val base = remember(sheet) { columnWidths(sheet.rows, cols, 56f, 220f, 7.2f) }
    val widths = remember(base, z) { base.map { it * z } }
    val headW = ((sheet.rows.size.toString().length * 9 + 18) * z).dp
    val hScroll = remember(sheet) { ScrollState(0) }
    LazyColumn(Modifier.fillMaxSize().navigationBarsPadding().padding(top = 4.dp)) {
        stickyHeaderCompat {
            Row(Modifier.background(c.surface2)) {
                HeadCell("", headW, z)
                Row(Modifier.horizontalScroll(hScroll)) {
                    for (i in 0 until cols) HeadCell(CellValues.columnName(i), widths[i], z)
                }
            }
        }
        itemsIndexed(sheet.rows) { r, row ->
            Row(Modifier.height(IntrinsicSize.Min)) {
                HeadCell((r + 1).toString(), headW, z)
                Row(Modifier.horizontalScroll(hScroll)) {
                    for (i in 0 until cols) {
                        val v = row.getOrNull(i).orEmpty()
                        val numeric = v.isNotEmpty() && v.any { it.isDigit() } && v.all { it.isDigit() || it in "-+.,% " }
                        Text(
                            v,
                            Modifier.width(widths[i]).fillMaxHeight().background(c.surface).border(0.5.dp, c.line)
                                .padding(horizontal = (6 * z).dp, vertical = (5 * z).dp),
                            color = c.text, fontSize = (13 * z).sp, lineHeight = (17 * z).sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
                            textAlign = if (numeric) TextAlign.End else TextAlign.Start,
                        )
                    }
                }
            }
        }
        if (sheet.truncated) item {
            Text("Hay más filas o columnas: se muestran las primeras.", Modifier.padding(16.dp), color = c.textMuted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun HeadCell(text: String, width: Dp, z: Float) {
    val c = LectorTheme.colors
    Box(
        Modifier.width(width).fillMaxHeight().heightIn(min = (28 * z).dp).background(c.surface2).border(0.5.dp, c.line),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = c.textMuted, fontSize = (12 * z).sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun androidx.compose.foundation.lazy.LazyListScope.stickyHeaderCompat(content: @Composable () -> Unit) =
    stickyHeader { content() }

