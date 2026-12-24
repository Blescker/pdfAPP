package pe.blesscker.lector.ui.reading

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import pe.blesscker.lector.appContainer
import pe.blesscker.lector.core.reading.PageText
import pe.blesscker.lector.core.voice.ReadAloudState
import pe.blesscker.lector.core.voice.VoiceOption
import pe.blesscker.lector.data.VoiceSettings
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.theme.LectorTheme

/** Texto para el botón de velocidad: "1,0×". */
fun speedLabel(speed: Float): String = "%.2f".format(java.util.Locale.US, speed).trimEnd('0').let {
    if (it.endsWith('.')) it + "0" else it
}.replace('.', ',') + "×"

/** Minutos que faltan para apagar, redondeados hacia arriba (para el botón "Apagar en N min"). */
fun minutesLeft(sleepAt: Long, now: Long): Int = (((sleepAt - now).coerceAtLeast(0) + 59_999) / 60_000).toInt()

/**
 * Leer en voz alta. La lectura sigue aunque se cierre esta pantalla ([onClose]); se detiene con
 * "Detener", desde la notificación o al terminar el documento.
 */
@Composable
fun VoiceScreen(uri: Uri, title: String, password: String?, startPage: Int, onClose: () -> Unit) {
    val context = LocalContext.current
    val voice = context.appContainer.readAloud
    val state by voice.state.collectAsState()

    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        voice.start(uri, title, password, startPage)
    }

    BackHandler(onBack = onClose)
    VoiceContent(
        state = state,
        title = title,
        onClose = onClose,
        onStop = { voice.stop(); onClose() },
        onToggle = voice::toggle,
        onPrev = voice::previous,
        onNext = voice::next,
        onSpeed = voice::setSpeed,
        onVoice = voice::setVoice,
        onSleep = voice::setSleep,
        onTapText = voice::jumpToText,
    )
}

@Composable
fun VoiceContent(
    state: ReadAloudState,
    title: String,
    onClose: () -> Unit,
    onStop: () -> Unit,
    onToggle: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSpeed: (Float) -> Unit,
    onVoice: (VoiceOption) -> Unit,
    onSleep: (Int?) -> Unit,
    onTapText: (page: Int, paragraph: Int, offset: Int) -> Unit,
) {
    val c = LectorTheme.colors
    Column(Modifier.fillMaxSize().background(c.bg)) {
        Column(Modifier.fillMaxWidth().background(c.surface)) {
            Row(
                Modifier.statusBarsPadding().fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose, modifier = Modifier.testTag("voice_back")) {
                    Icon(LectorIcons.Back, "Volver", tint = c.text)
                }
                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(title, color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, fontFamily = FontFamily.Serif)
                    val sub = when {
                        state.error != null -> "No se puede leer"
                        state.loading || state.utterance == null -> "Preparando…"
                        state.finished -> "Terminó de leer"
                        state.playing -> "Leyendo en voz alta"
                        else -> "En pausa"
                    }
                    Text(sub, color = c.textMuted, fontSize = 12.sp, maxLines = 1)
                }
                TextButton(onClick = onStop, modifier = Modifier.testTag("voice_stop")) {
                    Text("Detener", color = c.accent, fontSize = 14.sp)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
        }

        Box(Modifier.weight(1f).fillMaxWidth().background(c.surface2)) {
            when {
                state.error != null -> Text(
                    state.error, color = c.text, fontSize = 15.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(32.dp).testTag("voice_error"),
                )
                state.page == null -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = c.accent)
                else -> PageView(state, state.page, onTapText)
            }
        }

        Controls(state, onToggle, onPrev, onNext, onSpeed, onVoice, onSleep)
    }
}

@Composable
private fun PageView(state: ReadAloudState, page: PageText, onTapText: (Int, Int, Int) -> Unit) {
    val c = LectorTheme.colors
    val scroll = rememberScrollState()
    var viewport by remember { mutableIntStateOf(0) }
    val tops = remember(page.page) { mutableStateMapOf<Int, Int>() }
    val layouts = remember(page.page) { mutableStateMapOf<Int, TextLayoutResult>() }
    val u = state.utterance

    // Mantiene a la vista la frase que se está leyendo.
    LaunchedEffect(u, layouts[u?.paragraph], tops[u?.paragraph], viewport) {
        if (u == null || viewport == 0) return@LaunchedEffect
        val top = tops[u.paragraph] ?: return@LaunchedEffect
        val layout = layouts[u.paragraph] ?: return@LaunchedEffect
        val line = layout.getLineTop(layout.getLineForOffset(u.start.coerceAtMost(layout.layoutInput.text.length))).toInt()
        val y = top + line
        if (y < scroll.value + viewport * 0.12f || y > scroll.value + viewport * 0.7f) {
            scroll.animateScrollTo((y - (viewport * 0.25f).toInt()).coerceAtLeast(0))
        }
    }

    Box(Modifier.fillMaxSize().onSizeChanged { viewport = it.height }.verticalScroll(scroll).padding(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 36.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .shadow(2.dp, RoundedCornerShape(4.dp))
                .background(if (c.isDark) c.surface else androidx.compose.ui.graphics.Color.White, RoundedCornerShape(4.dp))
                .padding(horizontal = 22.dp, vertical = 26.dp)
                .testTag("voice_page"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Página ${page.page + 1}", color = c.textMuted, fontSize = 12.sp)
            page.paragraphs.forEachIndexed { i, p ->
                val text = buildAnnotatedString {
                    append(p.text)
                    if (u != null && u.paragraph == i) {
                        addStyle(SpanStyle(background = c.accentSoft), u.start, u.end)
                        state.word?.let { w ->
                            val s = w.first.coerceIn(u.start, u.end)
                            val e = (w.last + 1).coerceIn(s, u.end)
                            if (e > s) addStyle(
                                SpanStyle(color = c.accent, textDecoration = TextDecoration.Underline, fontWeight = FontWeight.SemiBold), s, e,
                            )
                        }
                    }
                }
                Text(
                    text,
                    color = c.text,
                    fontFamily = FontFamily.Serif,
                    fontWeight = if (p.heading) FontWeight.Bold else FontWeight.Normal,
                    fontSize = if (p.heading) 17.sp else 15.sp,
                    lineHeight = 1.7.em,
                    onTextLayout = { layouts[i] = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { tops[i] = it.positionInParent().y.toInt() }
                        .pointerInput(page.page, i) {
                            detectTapGestures { pos ->
                                layouts[i]?.let { onTapText(page.page, i, it.getOffsetForPosition(pos)) }
                            }
                        },
                )
            }
        }
    }
}

@Composable
private fun Controls(
    state: ReadAloudState,
    onToggle: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSpeed: (Float) -> Unit,
    onVoice: (VoiceOption) -> Unit,
    onSleep: (Int?) -> Unit,
) {
    val c = LectorTheme.colors
    var pickVoice by remember { mutableStateOf(false) }
    var sleepMenu by remember { mutableStateOf(false) }
    val enabled = state.error == null && state.utterance != null

    Column(
        Modifier
            .fillMaxWidth()
            .offset(y = (-16).dp)
            .shadow(8.dp, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(c.surface, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (state.sentencesInPage > 0) "Frase ${state.sentenceInPage} de ${state.sentencesInPage}" else "Frase –",
                color = c.textMuted, fontSize = 12.sp, modifier = Modifier.testTag("voice_sentence"),
            )
            Box(Modifier.weight(1f).padding(horizontal = 10.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(c.surface2)) {
                val f = if (state.sentencesInPage > 0) state.sentenceInPage.toFloat() / state.sentencesInPage else 0f
                Box(Modifier.fillMaxWidth(f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(c.accent))
            }
            Text(state.utterance?.let { "pág. ${it.page + 1}" } ?: "", color = c.textMuted, fontSize = 12.sp)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            RoundButton(LectorIcons.PrevSentence, "Frase anterior", 52, c.surface2, c.text, enabled, onPrev, "voice_prev")
            Spacer(Modifier.size(28.dp))
            RoundButton(
                if (state.playing) LectorIcons.Pause else LectorIcons.Play,
                if (state.playing) "Pausar" else "Leer",
                68, c.accent, c.bg, enabled, onToggle, "voice_toggle",
            )
            Spacer(Modifier.size(28.dp))
            RoundButton(LectorIcons.NextSentence, "Frase siguiente", 52, c.surface2, c.text, enabled, onNext, "voice_next")
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            Chip("Velocidad ${speedLabel(state.speed)}", "voice_speed") {
                val list = VoiceSettings.SPEEDS
                val i = list.indexOfFirst { kotlin.math.abs(it - state.speed) < 0.01f }
                onSpeed(list[(i + 1) % list.size])
            }
            Chip("Voz: ${state.voice?.language ?: "del teléfono"}", "voice_pick", enabled = state.voices.isNotEmpty()) { pickVoice = true }
            Box {
                var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
                LaunchedEffect(state.sleepAt) {
                    while (state.sleepAt != null) { now = SystemClock.elapsedRealtime(); delay(10_000) }
                }
                Chip(
                    state.sleepAt?.let { "Apagar en ${minutesLeft(it, now)} min" } ?: "Apagar: no",
                    "voice_sleep",
                ) { sleepMenu = true }
                DropdownMenu(sleepMenu, onDismissRequest = { sleepMenu = false }) {
                    DropdownMenuItem(text = { Text("No apagar") }, onClick = { sleepMenu = false; onSleep(null) })
                    listOf(15, 30, 45, 60).forEach { m ->
                        DropdownMenuItem(text = { Text("En $m minutos") }, onClick = { sleepMenu = false; onSleep(m) })
                    }
                }
            }
        }
        Text(
            "Usa las voces instaladas en tu teléfono, sin internet. Sigue sonando con la pantalla apagada.",
            color = c.textMuted, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
    }

    if (pickVoice) VoicePicker(state.voices, state.voice, onPick = { onVoice(it); pickVoice = false }, onDismiss = { pickVoice = false })
}

@Composable
private fun RoundButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    size: Int,
    bg: androidx.compose.ui.graphics.Color,
    fg: androidx.compose.ui.graphics.Color,
    enabled: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    Box(
        Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(if (enabled) bg else bg.copy(alpha = 0.4f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = fg, modifier = Modifier.size(if (size > 60) 26.dp else 22.dp))
    }
}

@Composable
private fun Chip(text: String, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    val c = LectorTheme.colors
    Box(
        Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.height(36.dp).border(1.dp, c.line, RoundedCornerShape(18.dp)).padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text, color = if (enabled) c.text else c.textMuted, fontSize = 13.sp, maxLines = 1)
        }
    }
}

@Composable
private fun VoicePicker(voices: List<VoiceOption>, current: VoiceOption?, onPick: (VoiceOption) -> Unit, onDismiss: () -> Unit) {
    val c = LectorTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = { Text("Elegir voz", color = c.text) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(voices, key = { it.name }) { v ->
                    val on = v.name == current?.name
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(on, role = Role.RadioButton) { onPick(v) }
                            .testTag("voice_option"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(on, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = c.accent))
                        Spacer(Modifier.size(10.dp))
                        Text(v.label, color = c.text, fontSize = 14.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar", color = c.accent) } },
    )
}
