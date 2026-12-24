package pe.blesscker.lector.ui.reader

import pe.blesscker.lector.ui.reading.ReadingModeScreen
import pe.blesscker.lector.ui.reading.VoiceScreen

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import android.widget.Toast
import pe.blesscker.lector.ui.annotate.AnnotateScreen
import pe.blesscker.lector.ui.annotate.AnnotateViewModel
import pe.blesscker.lector.ui.annotate.SaveResult
import pe.blesscker.lector.ui.sign.SignScreen
import pe.blesscker.lector.ui.sign.SignViewModel
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import pe.blesscker.lector.appContainer
import pe.blesscker.lector.core.pdf.PageColor
import pe.blesscker.lector.core.pdf.ScrollMode
import pe.blesscker.lector.core.pdf.ViewportMath
import pe.blesscker.lector.core.pdf.androidx.PageMark
import pe.blesscker.lector.core.pdf.androidx.PdfPages
import pe.blesscker.lector.core.files.PdfPrinting
import pe.blesscker.lector.core.files.ShareIntents
import pe.blesscker.lector.core.pdf.androidx.rememberPdfPagesController
import pe.blesscker.lector.ui.components.BottomAction
import pe.blesscker.lector.ui.components.LectorTopBar
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.theme.LectorColors
import pe.blesscker.lector.ui.theme.LectorTheme

@Composable
fun ReaderScreen(
    uri: Uri,
    onBack: () -> Unit,
    onOpenDocument: (Uri) -> Unit = {},
    onExportImages: (page: Int) -> Unit = {},
) {
    val context = LocalContext.current
    val vm: ReaderViewModel = viewModel(
        key = uri.toString(),
        factory = viewModelFactory {
            initializer {
                val c = context.appContainer
                ReaderViewModel(uri, c.pdfEngine, c.files, c.readerPrefs, c.library, c.displayCopies)
            }
        },
    )
    val state by vm.state.collectAsState()
    val title by vm.title.collectAsState()
    val pageColor by vm.pageColor.collectAsState()
    val scrollMode by vm.scrollMode.collectAsState()
    val appTheme by vm.appTheme.collectAsState()
    val currentPage by vm.currentPage.collectAsState()
    val fullscreen by vm.fullscreen.collectAsState()
    val bookmarks by vm.bookmarks.collectAsState()
    val outline by vm.outline.collectAsState()
    val search by vm.search.collectAsState()
    val keepScreenOn by context.appContainer.readerPrefs.keepScreenOn.collectAsState(false)
    val c = LectorTheme.colors
    val density = LocalDensity.current

    var showGoTo by rememberSaveable { mutableStateOf(false) }
    var showAppearance by rememberSaveable { mutableStateOf(false) }
    var showNav by rememberSaveable { mutableStateOf<NavTab?>(null) }
    var showResults by rememberSaveable { mutableStateOf(false) }
    var annotating by rememberSaveable { mutableStateOf(false) }
    val annotVm: AnnotateViewModel = viewModel(
        key = "annotate-$uri",
        factory = viewModelFactory {
            initializer {
                val c = context.appContainer
                AnnotateViewModel(uri, c.pdfEngine, c.pdfAnnotations)
            }
        },
    )
    var signing by rememberSaveable { mutableStateOf(false) }
    var reading by rememberSaveable { mutableStateOf(false) }
    /** Página desde la que empieza la voz; null = pantalla de voz cerrada. */
    var listenFrom by rememberSaveable { mutableStateOf<Int?>(null) }
    val voiceState by context.appContainer.readAloud.state.collectAsState()
    val signVm: SignViewModel = viewModel(
        key = "sign-$uri",
        factory = viewModelFactory {
            initializer {
                val c = context.appContainer
                SignViewModel(uri, c.pdfEngine, c.pdfSigning, c.signatures)
            }
        },
    )

    SystemBarsEffect(hidden = fullscreen && state is ReaderState.Ready && showNav == null && !search.open)
    BackHandler(enabled = fullscreen) { vm.exitFullscreen() }
    BackHandler(enabled = search.open && !fullscreen) { vm.closeSearch() }

    val view = LocalView.current
    DisposableEffect(keepScreenOn) {
        view.keepScreenOn = keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) vm.saveNow() }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); vm.saveNow() }
    }

    val controller = rememberPdfPagesController()

    // Marcas de búsqueda sobre las páginas y salto al resultado activo.
    LaunchedEffect(search.results, search.current) {
        val marks = search.results.flatMapIndexed { i, m ->
            m.rects.map { r -> PageMark(m.page, r.left, r.top, r.right, r.bottom, current = i == search.current) }
        }
        controller.setHighlights(marks)
        search.currentMatch?.let { m ->
            val r = m.rects.firstOrNull()
            if (r != null) controller.goToPoint(m.page, (r.left - 24f).coerceAtLeast(0f), (r.top - 60f).coerceAtLeast(0f))
            else controller.goToPage(m.page)
        }
    }

    // Espacio de las barras. Arranca con una estimación y se corrige al medirlas; no cambia al
    // ocultarlas (pantalla completa) para que la página no salte.
    val statusPx = WindowInsets.statusBars.getTop(density)
    val navPx = WindowInsets.navigationBars.getBottom(density)
    var topBarPx by remember { mutableIntStateOf(0) }
    var bottomBarPx by remember { mutableIntStateOf(0) }
    val padTop = if (topBarPx > 0) topBarPx else statusPx + with(density) { 57.dp.roundToPx() }
    val padBottom = if (bottomBarPx > 0) bottomBarPx else navPx + with(density) { 116.dp.roundToPx() }

    Box(Modifier.fillMaxSize().background(readerBackground(pageColor, c))) {
        when (val s = state) {
            ReaderState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = c.accent)
            is ReaderState.Error -> ErrorMessage(s.message, onBack, Modifier.align(Alignment.Center))
            is ReaderState.NeedsPassword -> PasswordDialog(
                wrong = s.wrongPassword,
                onSubmit = { vm.open(it) },
                onCancel = onBack,
            )
            is ReaderState.Ready -> {
                val start = remember(s) { vm.positionForNewView() }
                PdfPages(
                    doc = s.doc,
                    controller = controller,
                    scrollMode = scrollMode,
                    pageColor = pageColor,
                    initialPosition = start,
                    contentPaddingTopPx = padTop,
                    contentPaddingBottomPx = padBottom,
                    onTap = vm::toggleFullscreen,
                    onPageChanged = vm::onPageChanged,
                    onPosition = vm::onPosition,
                    modifier = Modifier.fillMaxSize().testTag("pdf_pages"),
                )
            }
        }

        val ready = state as? ReaderState.Ready
        AnimatedVisibility(
            visible = !fullscreen || ready == null || search.open,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            var menu by remember { mutableStateOf(false) }
            if (ready != null && search.open) {
                SearchBar(
                    state = search,
                    onQuery = vm::search,
                    onPrev = { vm.selectResult(search.current - 1) },
                    onNext = { vm.selectResult(search.current + 1) },
                    onShowResults = { showResults = true },
                    onClose = vm::closeSearch,
                    modifier = Modifier.onSizeChanged { if (it.height > 0 && topBarPx == 0) topBarPx = it.height },
                )
            } else LectorTopBar(
                title = title,
                subtitle = ready?.let { "${it.doc.pageCount} " + if (it.doc.pageCount == 1) "página" else "páginas" },
                onBack = onBack,
                modifier = Modifier.onSizeChanged { if (it.height > 0) topBarPx = it.height },
            ) {
                if (ready != null) {
                    val marked = bookmarks.any { it.page == currentPage }
                    IconButton(onClick = { annotating = true }, modifier = Modifier.testTag("open_annotate")) {
                        Icon(LectorIcons.Pen, "Anotar", tint = c.text)
                    }
                    IconButton(onClick = vm::openSearch, modifier = Modifier.testTag("open_search")) {
                        Icon(LectorIcons.Search, "Buscar", tint = c.text)
                    }
                    IconButton(onClick = { vm.toggleBookmark(currentPage) }, modifier = Modifier.testTag("toggle_bookmark")) {
                        Icon(
                            if (marked) LectorIcons.BookmarkFilled else LectorIcons.Bookmark,
                            if (marked) "Quitar marcador de esta página" else "Marcar esta página",
                            tint = if (marked) c.accent else c.text,
                        )
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(LectorIcons.More, "Más opciones", tint = c.text) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text("Modo lectura") },
                                leadingIcon = { Icon(LectorIcons.Book, null) },
                                onClick = { menu = false; reading = true },
                                modifier = Modifier.testTag("open_reading"),
                            )
                            DropdownMenuItem(
                                text = { Text("Leer en voz alta") },
                                leadingIcon = { Icon(LectorIcons.Listen, null) },
                                onClick = { menu = false; listenFrom = currentPage },
                                modifier = Modifier.testTag("open_voice"),
                            )
                            DropdownMenuItem(
                                text = { Text("Ir a página") },
                                leadingIcon = { Icon(LectorIcons.GoTo, null) },
                                onClick = { menu = false; showGoTo = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Apariencia") },
                                leadingIcon = { Icon(LectorIcons.Appearance, null) },
                                onClick = { menu = false; showAppearance = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Firmar") },
                                leadingIcon = { Icon(LectorIcons.Signature, null) },
                                onClick = { menu = false; signing = true },
                                modifier = Modifier.testTag("open_sign"),
                            )
                            DropdownMenuItem(
                                text = { Text("Exportar como imagen") },
                                leadingIcon = { Icon(LectorIcons.Export, null) },
                                onClick = { menu = false; onExportImages(currentPage) },
                                modifier = Modifier.testTag("open_export"),
                            )
                            DropdownMenuItem(
                                text = { Text("Compartir") },
                                leadingIcon = { Icon(LectorIcons.Share, null) },
                                onClick = { menu = false; ShareIntents.share(context, uri, "application/pdf", title) },
                            )
                            DropdownMenuItem(
                                text = { Text("Imprimir") },
                                leadingIcon = { Icon(LectorIcons.Print, null) },
                                onClick = { menu = false; PdfPrinting.print(context, uri, title) },
                            )
                        }
                    }
                }
            }
        }

        if (ready != null) {
            AnimatedVisibility(
                visible = !fullscreen,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                PageBar(
                    page = currentPage,
                    pageCount = ready.doc.pageCount,
                    scrollMode = scrollMode,
                    pageColor = pageColor,
                    onSeek = controller::goToPage,
                    onCounterClick = { showGoTo = true },
                    onNavigate = { showNav = NavTab.THUMBS },
                    onToggleMode = {
                        vm.setScrollMode(if (scrollMode == ScrollMode.CONTINUOUS) ScrollMode.PAGE else ScrollMode.CONTINUOUS)
                    },
                    onToggleNight = { vm.setPageColor(if (pageColor == PageColor.NIGHT) PageColor.NORMAL else PageColor.NIGHT) },
                    onAppearance = { showAppearance = true },
                    modifier = Modifier.onSizeChanged { if (it.height > 0) bottomBarPx = it.height },
                )
            }
            if (showGoTo) {
                GoToPageDialog(
                    pageCount = ready.doc.pageCount,
                    current = currentPage,
                    onGo = { controller.goToPage(it); showGoTo = false },
                    onDismiss = { showGoTo = false },
                )
            }
            if (showAppearance) {
                AppearanceSheet(
                    appTheme = appTheme,
                    pageColor = pageColor,
                    scrollMode = scrollMode,
                    onAppTheme = vm::setAppTheme,
                    onPageColor = vm::setPageColor,
                    onScrollMode = vm::setScrollMode,
                    onDismiss = { showAppearance = false },
                )
            }
            if (showResults && search.results.isNotEmpty()) {
                SearchResultsSheet(
                    state = search,
                    onPick = { vm.selectResult(it); showResults = false },
                    onDismiss = { showResults = false },
                )
            }
            showNav?.let { tab ->
                val widthPx = with(density) { 132.dp.roundToPx() }
                val cache = remember(ready) { vm.thumbnails(widthPx) }
                NavigateScreen(
                    title = title,
                    pageCount = ready.doc.pageCount,
                    currentPage = currentPage,
                    pageColor = pageColor,
                    initialTab = tab,
                    bookmarks = bookmarks,
                    outline = outline,
                    cache = cache,
                    onLoadOutline = vm::loadOutline,
                    onRenameBookmark = vm::renameBookmark,
                    onDeleteBookmark = vm::deleteBookmark,
                    onAddBookmark = { vm.toggleBookmark(currentPage) },
                    onPick = { controller.goToPage(it); showNav = null },
                    onClose = { showNav = null },
                )
            }
            if (annotating) {
                LaunchedEffect(Unit) { annotVm.start(currentPage, vm.password) }
                AnnotateScreen(annotVm, documentTitle = title) { result ->
                    annotating = false
                    when (result) {
                        SaveResult.Overwritten -> {
                            Toast.makeText(context, "Anotaciones guardadas", Toast.LENGTH_SHORT).show()
                            vm.reload()
                        }
                        is SaveResult.Copied -> {
                            Toast.makeText(context, "Copia guardada", Toast.LENGTH_SHORT).show()
                            onOpenDocument(result.uri)
                        }
                        else -> Unit
                    }
                }
            }
            if (signing) {
                LaunchedEffect(Unit) { signVm.start(currentPage, vm.password) }
                SignScreen(signVm, documentTitle = title) { result ->
                    signing = false
                    when (result) {
                        SaveResult.Overwritten -> {
                            Toast.makeText(context, "PDF firmado", Toast.LENGTH_SHORT).show()
                            vm.reload()
                        }
                        is SaveResult.Copied -> {
                            Toast.makeText(context, "Copia firmada guardada", Toast.LENGTH_SHORT).show()
                            onOpenDocument(result.uri)
                        }
                        else -> Unit
                    }
                }
            }
            val listening = voiceState.active && voiceState.uri == uri
            if (listening && listenFrom == null && !reading && !fullscreen) {
                VoicePill(
                    playing = voiceState.playing,
                    page = voiceState.utterance?.page,
                    onToggle = context.appContainer.readAloud::toggle,
                    onOpen = { listenFrom = voiceState.utterance?.page ?: currentPage },
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = with(density) { padBottom.toDp() } + 10.dp),
                )
            }
            if (reading) {
                ReadingModeScreen(
                    uri = uri,
                    password = vm.password,
                    startPage = currentPage,
                    onListen = { page -> listenFrom = page },
                    onClose = { page -> reading = false; if (page != currentPage) controller.goToPage(page) },
                )
            }
            listenFrom?.let { from ->
                VoiceScreen(uri = uri, title = title, password = vm.password, startPage = from, onClose = { listenFrom = null })
            }
        }
    }
}

/** Barrita sobre el lector mientras sigue la lectura en voz alta con la pantalla de voz cerrada. */
@Composable
private fun VoicePill(playing: Boolean, page: Int?, onToggle: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val c = LectorTheme.colors
    Row(
        modifier
            .shadow(6.dp, RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(c.surface)
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, end = 4.dp)
            .height(48.dp)
            .testTag("voice_pill"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(LectorIcons.Listen, null, tint = c.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            (if (playing) "Leyendo" else "En pausa") + (page?.let { " · pág. ${it + 1}" } ?: ""),
            color = c.text, fontSize = 14.sp,
        )
        IconButton(onClick = onToggle) {
            Icon(if (playing) LectorIcons.Pause else LectorIcons.Play, if (playing) "Pausar" else "Seguir", tint = c.text)
        }
    }
}

/** Fondo detrás de las hojas: acompaña al color de página para que no se vea un marco claro. */
fun readerBackground(pageColor: PageColor, c: LectorColors): Color = when (pageColor) {
    PageColor.NORMAL -> if (c.isDark) Color(0xFF0E0F10) else Color(0xFFDCDCD6)
    PageColor.SEPIA -> if (c.isDark) Color(0xFF1E1A14) else Color(0xFFDDD3BC)
    PageColor.NIGHT -> Color(0xFF0E0F10)
}

@Composable
private fun SystemBarsEffect(hidden: Boolean) {
    val view = LocalView.current
    DisposableEffect(hidden) {
        val window = (view.context as? Activity)?.window
        val ctl = window?.let { WindowCompat.getInsetsController(it, view) }
        if (ctl != null) {
            if (hidden) {
                ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                ctl.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                ctl.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose { ctl?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

val PageColor.label: String get() = when (this) {
    PageColor.NORMAL -> "Normal"
    PageColor.SEPIA -> "Sepia"
    PageColor.NIGHT -> "Nocturno"
}

val ScrollMode.label: String get() = when (this) {
    ScrollMode.CONTINUOUS -> "Continua"
    ScrollMode.PAGE -> "Por página"
}

/** Barra inferior del mockup: "34 / 120", deslizador y Navegar · Vista · Nocturno · Apariencia. */
@Composable
fun PageBar(
    page: Int,
    pageCount: Int,
    scrollMode: ScrollMode,
    pageColor: PageColor,
    onSeek: (Int) -> Unit,
    onCounterClick: () -> Unit,
    onNavigate: () -> Unit,
    onToggleMode: () -> Unit,
    onToggleNight: () -> Unit,
    onAppearance: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LectorTheme.colors
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(page) { if (!dragging) dragValue = (page + 1).toFloat() }
    val shown = if (dragging) ViewportMath.sliderToPage(dragValue, pageCount) + 1 else page + 1

    Column(modifier.fillMaxWidth().background(c.surface)) {
        HorizontalDivider(color = c.line, thickness = 1.dp)
        Column(Modifier.navigationBarsPadding().padding(horizontal = 10.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(48.dp)) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.surface2)
                        .clickable(onClickLabel = "Ir a página", onClick = onCounterClick)
                        .testTag("page_counter")
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        "$shown / $pageCount",
                        style = MaterialTheme.typography.labelMedium,
                        color = c.text,
                    )
                }
                Spacer(Modifier.width(10.dp))
                if (pageCount > 1) {
                    Slider(
                        value = dragValue.coerceIn(1f, pageCount.toFloat()),
                        onValueChange = { dragging = true; dragValue = it },
                        onValueChangeFinished = {
                            dragging = false
                            onSeek(ViewportMath.sliderToPage(dragValue, pageCount))
                        },
                        valueRange = 1f..pageCount.toFloat(),
                        colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent, inactiveTrackColor = c.line),
                        modifier = Modifier.weight(1f).testTag("page_slider"),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
            }
            Row(Modifier.fillMaxWidth()) {
                BottomAction(LectorIcons.Navigate, "Navegar", onNavigate)
                BottomAction(
                    if (scrollMode == ScrollMode.CONTINUOUS) LectorIcons.Continuous else LectorIcons.SinglePage,
                    scrollMode.label, onToggleMode,
                )
                BottomAction(LectorIcons.Moon, "Nocturno", onToggleNight, selected = pageColor == PageColor.NIGHT)
                BottomAction(LectorIcons.Appearance, "Apariencia", onAppearance, selected = pageColor == PageColor.SEPIA)
            }
        }
    }
}

@Composable
internal fun PasswordDialog(wrong: Boolean, onSubmit: (String) -> Unit, onCancel: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onCancel,
        icon = { Icon(LectorIcons.Lock, null) },
        title = { Text("PDF protegido") },
        text = {
            Column {
                Text(
                    if (wrong) "La contraseña no es correcta. Inténtalo de nuevo."
                    else "Escribe la contraseña para abrirlo. No se guarda.",
                    color = if (wrong) MaterialTheme.colorScheme.error else LectorTheme.colors.textMuted,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text("Contraseña") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (text.isNotEmpty()) onSubmit(text) }),
                    modifier = Modifier.focusRequester(focus).testTag("password_field"),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSubmit(text) }, enabled = text.isNotEmpty()) { Text("Abrir") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancelar") } },
    )
}

@Composable
private fun GoToPageDialog(pageCount: Int, current: Int, onGo: (Int) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf((current + 1).toString()) }
    val number = text.toIntOrNull()
    val valid = number != null && number in 1..pageCount
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ir a página") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { v -> text = v.filter(Char::isDigit).take(6) },
                singleLine = true,
                label = { Text("Página (1–$pageCount)") },
                isError = text.isNotEmpty() && !valid,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (valid) onGo(number!! - 1) }),
            )
        },
        confirmButton = { TextButton(onClick = { onGo(number!! - 1) }, enabled = valid) { Text("Ir") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun ErrorMessage(message: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val c = LectorTheme.colors
    Column(modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(LectorIcons.Alert, null, tint = c.guide, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(12.dp))
        Text(message, style = MaterialTheme.typography.bodyLarge, color = c.text)
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onBack) { Text("Volver") }
    }
}

/** Opción seleccionable con borde de acento (usada en Apariencia). */
@Composable
internal fun ChoiceCard(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val c = LectorTheme.colors
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) c.accentSoft else c.surface2)
            .border(if (selected) 2.dp else 1.dp, if (selected) c.accent else c.line, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}
