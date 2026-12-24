package pe.blesscker.lector.ui.reading

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pe.blesscker.lector.appContainer
import pe.blesscker.lector.core.pdf.pdfbox.PdfBoxText
import pe.blesscker.lector.core.pdf.pdfbox.TextSource
import pe.blesscker.lector.core.reading.PageText
import pe.blesscker.lector.data.ReadingBackground
import pe.blesscker.lector.data.ReadingFont
import pe.blesscker.lector.data.ReadingPrefs
import pe.blesscker.lector.data.ReadingStyle
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.theme.Inter
import pe.blesscker.lector.ui.theme.LectorTheme
import pe.blesscker.lector.ui.tools.Segmented

/** Colores del texto en modo lectura, según el fondo elegido. */
data class ReadingColors(val bg: Color, val text: Color, val muted: Color)

@Composable
fun readingColors(bg: ReadingBackground): ReadingColors = when (bg) {
    ReadingBackground.WHITE -> ReadingColors(Color(0xFFFFFFFF), Color(0xFF1B1C1E), Color(0xFF5C6066))
    ReadingBackground.SEPIA -> ReadingColors(Color(0xFFF3E9D2), Color(0xFF2B2418), Color(0xFF5E513B))
    ReadingBackground.BLACK -> ReadingColors(Color(0xFF121314), Color(0xFFECECEC), Color(0xFFA3A7AD))
    ReadingBackground.AUTO -> readingColors(if (LectorTheme.colors.isDark) ReadingBackground.BLACK else ReadingBackground.WHITE)
}

fun ReadingFont.family(): FontFamily = if (this == ReadingFont.SERIF) FontFamily.Serif else Inter

class ReadingViewModel(
    private val uri: Uri,
    private val password: String?,
    private val startPage: Int,
    private val text: PdfBoxText,
    private val prefs: ReadingPrefs,
) : ViewModel() {
    /** Una entrada por página; null = todavía no se extrajo. */
    val pages = mutableStateListOf<PageText?>()
    var error by mutableStateOf<String?>(null)
        private set
    var done by mutableStateOf(false)
        private set
    val style: StateFlow<ReadingStyle> = prefs.style.stateIn(viewModelScope, SharingStarted.Eagerly, ReadingStyle())
    private var source: TextSource? = null

    init {
        viewModelScope.launch {
            val src = runCatching { text.open(uri, password) }.getOrElse {
                error = "No se pudo leer el texto de este PDF."
                return@launch
            }
            source = src
            repeat(src.pageCount) { pages += null }
            // Primero desde la página actual hacia adelante; luego lo de atrás.
            val start = startPage.coerceIn(0, (src.pageCount - 1).coerceAtLeast(0))
            for (p in start until src.pageCount) pages[p] = src.page(p)
            for (p in start - 1 downTo 0) pages[p] = src.page(p)
            done = true
            src.close()
            source = null
        }
    }

    val hasNoText: Boolean get() = done && pages.all { it?.isEmpty != false }

    fun setStyle(s: ReadingStyle) { viewModelScope.launch { prefs.setStyle(s) } }

    override fun onCleared() { source?.close() }
}

/**
 * Modo lectura: el texto del PDF acomodado a la pantalla, con tamaño, letra, interlínea y fondo.
 * [onClose] recibe la página que se estaba leyendo, para volver a ella en el PDF.
 */
@Composable
fun ReadingModeScreen(
    uri: Uri,
    password: String?,
    startPage: Int,
    onListen: (page: Int) -> Unit,
    onClose: (page: Int) -> Unit,
) {
    val context = LocalContext.current
    val vm: ReadingViewModel = viewModel(
        key = "reading:$uri",
        factory = viewModelFactory {
            initializer {
                val c = context.appContainer
                ReadingViewModel(uri, password, startPage, c.pdfText, c.readingPrefs)
            }
        },
    )
    val style by vm.style.collectAsState()
    val colors = readingColors(style.background)
    val c = LectorTheme.colors
    val list = rememberLazyListState(initialFirstVisibleItemIndex = startPage)
    var panel by remember { mutableStateOf(false) }
    val count = vm.pages.size
    val visiblePage by remember { derivedStateOf { list.firstVisibleItemIndex } }
    val progress by remember {
        derivedStateOf {
            if (count == 0) 0f else {
                val info = list.layoutInfo.visibleItemsInfo.firstOrNull()
                val frac = if (info == null || info.size == 0) 0f else (-info.offset.toFloat() / info.size).coerceIn(0f, 1f)
                ((list.firstVisibleItemIndex + frac) / count).coerceIn(0f, 1f)
            }
        }
    }

    BackHandler { if (panel) panel = false else onClose(visiblePage) }

    Column(Modifier.fillMaxSize().background(colors.bg)) {
        Column(Modifier.fillMaxWidth().background(c.surface)) {
            Row(
                Modifier.statusBarsPadding().fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { onClose(visiblePage) }, modifier = Modifier.testTag("reading_back")) {
                    Icon(LectorIcons.Back, "Volver a la página original", tint = c.text)
                }
                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text("Modo lectura", color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    if (count > 0) {
                        Text(
                            "Página ${visiblePage + 1} · ${(progress * 100).toInt()} %",
                            color = c.textMuted, fontSize = 12.sp, maxLines = 1,
                        )
                    }
                }
                IconButton(onClick = { onListen(visiblePage) }, modifier = Modifier.testTag("reading_listen")) {
                    Icon(LectorIcons.Listen, "Escuchar desde aquí", tint = c.text)
                }
                IconButton(onClick = { panel = !panel }, modifier = Modifier.testTag("reading_style")) {
                    Icon(LectorIcons.TextSize, "Texto y fondo", tint = c.accent)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                vm.error != null -> Message(vm.error!!, colors, Modifier.align(Alignment.Center))
                count == 0 -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = c.accent)
                vm.hasNoText -> Message(
                    "Este PDF no tiene texto para mostrar: parece un escaneo o son fotos.\nEl modo lectura funciona con PDF que tienen texto.",
                    colors, Modifier.align(Alignment.Center),
                )
                else -> LazyColumn(
                    state = list,
                    modifier = Modifier.fillMaxSize().testTag("reading_text"),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 24.dp, vertical = 20.dp),
                ) {
                    items(count, key = { it }) { index -> PageBlock(index, vm.pages[index], style, colors) }
                }
            }
            if (panel) {
                Box(
                    Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null) { panel = false },
                )
                StylePanel(style, vm::setStyle, Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 12.dp))
            }
        }

        Column(Modifier.fillMaxWidth().background(colors.bg).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp)) {
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(colors.muted.copy(alpha = 0.2f))) {
                Box(Modifier.fillMaxWidth(progress).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.accent))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "El texto se acomoda a tu pantalla. Funciona en PDF con texto, no en escaneos.",
                color = colors.muted, fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun PageBlock(index: Int, page: PageText?, style: ReadingStyle, colors: ReadingColors) {
    Column(Modifier.fillMaxWidth().padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Página ${index + 1}", color = colors.muted, fontSize = 12.sp, fontFamily = Inter)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f).height(1.dp).background(colors.muted.copy(alpha = 0.3f)))
        }
        when {
            page == null -> Box(Modifier.fillMaxWidth().heightIn(min = 160.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = LectorTheme.colors.accent, strokeWidth = 2.dp)
            }
            page.isEmpty -> Text(
                "Esta página no tiene texto (es una imagen o un escaneo).",
                color = colors.muted, fontSize = 14.sp, fontStyle = FontStyle.Italic, fontFamily = Inter,
            )
            else -> page.paragraphs.forEach { p ->
                if (p.heading) {
                    Text(
                        p.text, color = colors.text, fontFamily = style.font.family(), fontWeight = FontWeight.Bold,
                        fontSize = (style.size * 1.3f).sp, lineHeight = 1.25.em,
                    )
                } else {
                    Text(
                        p.text, color = colors.text, fontFamily = style.font.family(),
                        fontSize = style.size.sp, lineHeight = style.lineHeight.em,
                    )
                }
            }
        }
    }
}

@Composable
private fun Message(text: String, colors: ReadingColors, modifier: Modifier) {
    Text(text, color = colors.muted, fontSize = 15.sp, modifier = modifier.padding(32.dp), fontFamily = Inter)
}

@Composable
private fun StylePanel(style: ReadingStyle, onChange: (ReadingStyle) -> Unit, modifier: Modifier) {
    val c = LectorTheme.colors
    Column(
        modifier
            .width(316.dp)
            .shadow(12.dp, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .background(c.surface)
            .border(1.dp, c.line, RoundedCornerShape(18.dp))
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
            .padding(16.dp)
            .testTag("reading_panel"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("Tamaño")
            Text("A", color = c.text, fontSize = 13.sp)
            Slider(
                value = style.size.toFloat(),
                onValueChange = { onChange(style.copy(size = it.toInt())) },
                valueRange = ReadingStyle.MIN_SIZE.toFloat()..ReadingStyle.MAX_SIZE.toFloat(),
                steps = ReadingStyle.MAX_SIZE - ReadingStyle.MIN_SIZE - 1,
                colors = SliderDefaults.colors(
                    thumbColor = c.accent, activeTrackColor = c.accent, inactiveTrackColor = c.surface2,
                    activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
                ),
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp).semantics { contentDescription = "Tamaño de letra" }
                    .testTag("reading_size"),
            )
            Text("A", color = c.text, fontSize = 19.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("Letra")
            Box(Modifier.weight(1f)) {
                Segmented(ReadingFont.entries, style.font, { it.label }, "reading_font") { onChange(style.copy(font = it)) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("Interlínea")
            Box(Modifier.weight(1f)) {
                Segmented(ReadingStyle.LINE_HEIGHTS, style.lineHeight, { "%.1f".format(it).replace('.', ',') }, "reading_line") {
                    onChange(style.copy(lineHeight = it))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(ReadingBackground.WHITE, ReadingBackground.SEPIA, ReadingBackground.BLACK).forEach { bg ->
                val rc = readingColors(bg)
                val on = style.background == bg
                Box(
                    Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(rc.bg)
                        .border(if (on) 2.dp else 1.dp, if (on) c.accent else c.line, RoundedCornerShape(12.dp))
                        .clickable { onChange(style.copy(background = if (on) ReadingBackground.AUTO else bg)) }
                        .semantics { contentDescription = "Fondo ${bg.label}" }
                        .testTag("reading_bg_${bg.label}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(bg.label, color = rc.text, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, color = LectorTheme.colors.textMuted, fontSize = 13.sp, modifier = Modifier.width(72.dp))
}
