package pe.blesscker.lector.ui.reader

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import pe.blesscker.lector.core.pdf.androidx.PdfPages
import pe.blesscker.lector.core.pdf.androidx.rememberPdfPagesController
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.theme.LectorTheme

@Composable
fun ReaderScreen(uri: Uri, onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: ReaderViewModel = viewModel(
        key = uri.toString(),
        factory = viewModelFactory {
            initializer {
                val c = context.appContainer
                ReaderViewModel(uri, c.pdfEngine, c.files, c.readerPrefs)
            }
        },
    )
    val state by vm.state.collectAsState()
    val title by vm.title.collectAsState()
    val pageColor by vm.pageColor.collectAsState()
    val scrollMode by vm.scrollMode.collectAsState()
    val currentPage by vm.currentPage.collectAsState()
    val fullscreen by vm.fullscreen.collectAsState()
    val c = LectorTheme.colors

    SystemBarsEffect(hidden = fullscreen && state is ReaderState.Ready)
    BackHandler(enabled = fullscreen) { vm.exitFullscreen() }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) vm.saveNow() }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); vm.saveNow() }
    }

    val controller = rememberPdfPagesController()
    var showGoTo by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(c.surface2)) {
        when (val s = state) {
            ReaderState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = c.accent)
            is ReaderState.Error -> ErrorMessage(s.message, onBack, Modifier.align(Alignment.Center))
            is ReaderState.NeedsPassword -> {
                Box(Modifier.fillMaxSize())
                PasswordDialog(
                    wrong = s.wrongPassword,
                    onSubmit = { vm.open(it) },
                    onCancel = onBack,
                )
            }
            is ReaderState.Ready -> {
                val start = remember(s) { vm.positionForNewView() }
                PdfPages(
                    doc = s.doc,
                    controller = controller,
                    scrollMode = scrollMode,
                    pageColor = pageColor,
                    initialPosition = start,
                    onTap = vm::toggleFullscreen,
                    onPageChanged = vm::onPageChanged,
                    onPosition = vm::onPosition,
                    modifier = Modifier.fillMaxSize().testTag("pdf_pages"),
                )
            }
        }

        val ready = state as? ReaderState.Ready
        AnimatedVisibility(
            visible = !fullscreen || ready == null,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            ReaderTopBar(
                title = title,
                subtitle = ready?.let { "${it.doc.pageCount} páginas" },
                pageColor = pageColor,
                scrollMode = scrollMode,
                showMenu = ready != null,
                onBack = onBack,
                onPageColor = vm::setPageColor,
                onScrollMode = vm::setScrollMode,
            )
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
                    onToggleMode = {
                        vm.setScrollMode(if (scrollMode == ScrollMode.CONTINUOUS) ScrollMode.PAGE else ScrollMode.CONTINUOUS)
                    },
                    onCycleColor = { vm.setPageColor(PageColor.entries[(pageColor.ordinal + 1) % PageColor.entries.size]) },
                    onGoTo = { showGoTo = true },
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
        }
    }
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

@Composable
private fun ReaderTopBar(
    title: String,
    subtitle: String?,
    pageColor: PageColor,
    scrollMode: ScrollMode,
    showMenu: Boolean,
    onBack: () -> Unit,
    onPageColor: (PageColor) -> Unit,
    onScrollMode: (ScrollMode) -> Unit,
) {
    val c = LectorTheme.colors
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .background(c.surface)
            .statusBarsPadding()
            .height(56.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) { Icon(LectorIcons.Back, "Volver", tint = c.text) }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif),
                color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.textMuted, maxLines = 1)
            }
        }
        if (showMenu) {
            Box {
                IconButton(onClick = { menu = true }) { Icon(LectorIcons.More, "Más opciones", tint = c.text) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    MenuHeader("Color de página")
                    PageColor.entries.forEach { color ->
                        DropdownMenuItem(
                            text = { Text(color.label + if (color == pageColor) "  ✓" else "") },
                            onClick = { onPageColor(color); menu = false },
                        )
                    }
                    MenuHeader("Vista")
                    ScrollMode.entries.forEach { mode ->
                        DropdownMenuItem(
                            text = { Text(mode.label + if (mode == scrollMode) "  ✓" else "") },
                            onClick = { onScrollMode(mode); menu = false },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = LectorTheme.colors.textMuted,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )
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

/** Barra inferior: "34 / 120", deslizador y acciones rápidas. */
@Composable
fun PageBar(
    page: Int,
    pageCount: Int,
    scrollMode: ScrollMode,
    pageColor: PageColor,
    onSeek: (Int) -> Unit,
    onToggleMode: () -> Unit,
    onCycleColor: () -> Unit,
    onGoTo: () -> Unit,
) {
    val c = LectorTheme.colors
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(page) { if (!dragging) dragValue = (page + 1).toFloat() }
    val shown = if (dragging) ViewportMath.sliderToPage(dragValue, pageCount) + 1 else page + 1

    Column(
        Modifier
            .fillMaxWidth()
            .background(c.surface)
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "$shown / $pageCount",
                style = MaterialTheme.typography.labelMedium,
                color = c.text,
                modifier = Modifier.width(76.dp).testTag("page_counter"),
            )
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
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            BarAction(
                if (scrollMode == ScrollMode.CONTINUOUS) LectorIcons.Continuous else LectorIcons.SinglePage,
                scrollMode.label, onToggleMode,
            )
            BarAction(
                when (pageColor) {
                    PageColor.NORMAL -> LectorIcons.Sun
                    PageColor.SEPIA -> LectorIcons.Sepia
                    PageColor.NIGHT -> LectorIcons.Moon
                },
                pageColor.label, onCycleColor,
            )
            BarAction(LectorIcons.GoTo, "Ir a página", onGoTo)
        }
    }
}

@Composable
private fun BarAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    val c = LectorTheme.colors
    TextButton(onClick = onClick, shape = RoundedCornerShape(14.dp), modifier = Modifier.height(44.dp)) {
        Icon(icon, null, tint = c.text, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.text)
    }
}

@Composable
private fun PasswordDialog(wrong: Boolean, onSubmit: (String) -> Unit, onCancel: () -> Unit) {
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
