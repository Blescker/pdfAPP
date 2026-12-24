package pe.blesscker.lector.core.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.blesscker.lector.core.pdf.PdfPasswordRequiredException
import pe.blesscker.lector.core.pdf.pdfbox.PdfBoxText
import pe.blesscker.lector.core.pdf.pdfbox.TextSource
import pe.blesscker.lector.core.reading.PageText
import pe.blesscker.lector.core.reading.SpeechPlan
import pe.blesscker.lector.core.reading.Utterance
import pe.blesscker.lector.data.ReadingPrefs
import pe.blesscker.lector.data.VoiceSettings
import java.util.Locale

data class VoiceOption(val name: String, val label: String, val language: String)

data class ReadAloudState(
    val active: Boolean = false,
    val uri: Uri? = null,
    val title: String = "",
    val loading: Boolean = false,
    val playing: Boolean = false,
    val finished: Boolean = false,
    val index: Int = 0,
    val utterance: Utterance? = null,
    /** Palabra que se está diciendo, en coordenadas del párrafo de [utterance]. */
    val word: IntRange? = null,
    val page: PageText? = null,
    val sentenceInPage: Int = 0,
    val sentencesInPage: Int = 0,
    val pageCount: Int = 0,
    val speed: Float = 1f,
    val voices: List<VoiceOption> = emptyList(),
    val voice: VoiceOption? = null,
    /** Momento (elapsedRealtime) en que se apaga solo; null = no hay temporizador. */
    val sleepAt: Long? = null,
    val error: String? = null,
)

/**
 * Leer en voz alta con las voces instaladas en el teléfono (TextToSpeech, sin internet).
 * Vive mientras dure la sesión, aunque se cierre la pantalla: [ReadAloudService] lo mantiene
 * en primer plano y muestra la notificación con los controles.
 */
class ReadAloud(context: Context, private val text: PdfBoxText, private val prefs: ReadingPrefs) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(ReadAloudState())
    val state: StateFlow<ReadAloudState> = _state.asStateFlow()

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var onTtsReady: (() -> Unit)? = null
    private val plan = SpeechPlan()
    private val pages = mutableMapOf<Int, PageText>()
    private var source: TextSource? = null
    private var extraction: Job? = null
    private var extracted = false
    private var sleepJob: Job? = null

    /** Generación de la cola: los avisos de TTS de una cola ya descartada se ignoran. */
    private var generation = 0
    private var queuedUpTo = -1
    private var waitingForText = false

    private val audio = app.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private var resumeOnFocus = false
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { change ->
            scope.launch {
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS -> { resumeOnFocus = false; pause() }
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK ->
                        if (_state.value.playing) { pause(); resumeOnFocus = true }
                    AudioManager.AUDIOFOCUS_GAIN -> if (resumeOnFocus) { resumeOnFocus = false; resume() }
                }
            }
        }
        .build()

    /**
     * Empieza a leer [uri] desde la página [page]. Si ya se está leyendo ese documento no hace nada
     * (la pantalla solo se vuelve a conectar). La contraseña solo se usa para abrir; no se guarda.
     */
    fun start(uri: Uri, title: String, password: String?, page: Int) {
        if (_state.value.active && _state.value.uri == uri) return
        stop()
        val saved = VoiceSettings()
        _state.value = ReadAloudState(active = true, uri = uri, title = title, loading = true, speed = saved.speed)
        ContextCompat.startForegroundService(app, Intent(app, ReadAloudService::class.java))
        extraction = scope.launch {
            val settings = prefs.voice()
            _state.update { it.copy(speed = settings.speed) }
            ensureTts(settings)
            val src = try {
                text.open(uri, password)
            } catch (e: PdfPasswordRequiredException) {
                fail("No se pudo abrir el PDF con esa contraseña.")
                return@launch
            } catch (e: Exception) {
                fail("No se pudo leer el PDF.")
                return@launch
            }
            source = src
            _state.update { it.copy(pageCount = src.pageCount) }
            var started = false
            for (p in page.coerceIn(0, (src.pageCount - 1).coerceAtLeast(0)) until src.pageCount) {
                val pt = src.page(p)
                pages[p] = pt
                plan.add(pt)
                if (!started && plan.size > 0) {
                    started = true
                    whenTtsReady { speakFrom(0) }
                } else if (waitingForText && _state.value.playing) {
                    waitingForText = false
                    ensureQueued(_state.value.index)
                }
            }
            extracted = true
            src.close()
            source = null
            if (plan.size == 0) {
                fail(
                    if (page > 0) "Desde esta página ya no hay texto para leer."
                    else "Este PDF no tiene texto para leer (parece un escaneo o son fotos).",
                )
            } else if (waitingForText) {
                finish()
            }
        }
    }

    private fun fail(message: String) {
        _state.update { it.copy(loading = false, playing = false, error = message) }
    }

    private fun ensureTts(settings: VoiceSettings) {
        if (tts != null) { applySettings(settings); return }
        ttsReady = false
        tts = TextToSpeech(app) { status ->
            scope.launch {
                if (status != TextToSpeech.SUCCESS) {
                    fail("Tu teléfono no tiene un motor de voz. Instala uno (por ejemplo «Servicios de voz de Google» o RHVoice) y vuelve a intentar.")
                    return@launch
                }
                val engine = tts ?: return@launch
                engine.setAudioAttributes(attributes)
                engine.setOnUtteranceProgressListener(listener)
                ttsReady = true
                applySettings(settings)
                onTtsReady?.invoke()
                onTtsReady = null
            }
        }
    }

    private fun applySettings(settings: VoiceSettings) {
        val engine = tts ?: return
        if (!ttsReady) return
        engine.setSpeechRate(settings.speed)
        val options = installedVoices(engine)
        val chosen = options.firstOrNull { it.name == settings.voice }
        if (chosen != null) {
            engine.voices?.firstOrNull { it.name == chosen.name }?.let { engine.voice = it }
        } else {
            val device = Locale.getDefault()
            val spanish = if (device.language == "es") device else Locale.forLanguageTag("es")
            if (engine.isLanguageAvailable(spanish) >= TextToSpeech.LANG_AVAILABLE) engine.language = spanish
        }
        val current = runCatching { engine.voice }.getOrNull()
        _state.update {
            it.copy(
                speed = settings.speed,
                voices = options,
                voice = options.firstOrNull { o -> o.name == current?.name } ?: current?.let(::option),
            )
        }
    }

    private fun installedVoices(engine: TextToSpeech): List<VoiceOption> {
        val list = runCatching { engine.voices?.toList() }.getOrNull().orEmpty()
            .filter { !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() }
        val es = Locale.forLanguageTag("es")
        val sorted = list.sortedWith(
            compareBy<Voice>({ if (it.locale.language == "es") 0 else 1 }, { it.locale.getDisplayName(es) }, { it.name }),
        )
        val counter = mutableMapOf<String, Int>()
        return sorted.map { v ->
            val base = v.locale.getDisplayName(es).replaceFirstChar { it.titlecase(es) }
            val n = (counter[base] ?: 0) + 1
            counter[base] = n
            VoiceOption(v.name, "$base · voz $n", v.locale.getDisplayLanguage(es).replaceFirstChar { it.titlecase(es) })
        }
    }

    private fun option(v: Voice): VoiceOption {
        val es = Locale.forLanguageTag("es")
        val lang = v.locale.getDisplayLanguage(es).replaceFirstChar { it.titlecase(es) }
        return VoiceOption(v.name, lang, lang)
    }

    private fun whenTtsReady(action: () -> Unit) {
        if (ttsReady) action() else onTtsReady = action
    }

    // --- Cola de frases -------------------------------------------------------------------

    private fun speakFrom(index: Int) {
        val engine = tts ?: return
        if (plan.size == 0) return
        val i = index.coerceIn(0, plan.size - 1)
        generation++
        engine.stop()
        queuedUpTo = i - 1
        waitingForText = false
        requestFocus()
        show(i, playing = true)
        ensureQueued(i)
    }

    /** Deja encoladas unas frases por delante: así la voz no se corta entre frases con la pantalla apagada. */
    private fun ensureQueued(current: Int) {
        val engine = tts ?: return
        while (queuedUpTo < current + LOOKAHEAD && queuedUpTo + 1 < plan.size) {
            queuedUpTo++
            val mode = if (queuedUpTo == current) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(plan[queuedUpTo].text, mode, Bundle(), "$generation:$queuedUpTo")
        }
    }

    private fun show(i: Int, playing: Boolean, word: IntRange? = null) {
        val u = plan[i]
        val (n, total) = plan.positionInPage(i)
        _state.update {
            it.copy(
                loading = false, playing = playing, finished = false, index = i, utterance = u, word = word,
                page = pages[u.page], sentenceInPage = n, sentencesInPage = total, error = null,
            )
        }
    }

    private fun finish() {
        _state.update { it.copy(playing = false, finished = true, word = null) }
        abandonFocus()
    }

    private val listener = object : UtteranceProgressListener() {
        private fun parse(id: String?): Int? {
            val parts = id?.split(':') ?: return null
            if (parts.size != 2 || parts[0].toIntOrNull() != generation) return null
            return parts[1].toIntOrNull()
        }

        override fun onStart(utteranceId: String?) {
            scope.launch {
                val i = parse(utteranceId) ?: return@launch
                show(i, playing = true)
                ensureQueued(i)
            }
        }

        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            scope.launch {
                val i = parse(utteranceId) ?: return@launch
                if (i != _state.value.index) return@launch
                val u = plan[i]
                _state.update { it.copy(word = (u.start + start) until (u.start + end).coerceAtMost(u.end)) }
            }
        }

        override fun onDone(utteranceId: String?) {
            scope.launch {
                val i = parse(utteranceId) ?: return@launch
                if (i + 1 < plan.size) return@launch // la siguiente ya está en cola
                if (extracted) finish() else waitingForText = true
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            scope.launch {
                val i = parse(utteranceId) ?: return@launch
                if (i + 1 < plan.size) speakFrom(i + 1) else finish()
            }
        }
    }

    // --- Controles --------------------------------------------------------------------------

    fun toggle() { if (_state.value.playing) pause() else resume() }

    fun pause() {
        if (!_state.value.active) return
        generation++
        tts?.stop()
        _state.update { it.copy(playing = false, word = null) }
    }

    fun resume() {
        val s = _state.value
        if (!s.active || plan.size == 0) return
        speakFrom(if (s.finished) 0 else s.index)
    }

    fun next() = jumpTo(_state.value.index + 1)
    fun previous() = jumpTo(_state.value.index - 1)

    fun jumpTo(index: Int) {
        if (plan.size == 0) return
        val i = index.coerceIn(0, plan.size - 1)
        if (_state.value.playing) speakFrom(i) else show(i, playing = false)
    }

    /** Salta a la frase de [page] y [paragraph] que contiene el carácter [offset] (al tocar el texto). */
    fun jumpToText(page: Int, paragraph: Int, offset: Int) {
        var best: Int? = null
        for (i in 0 until plan.size) {
            val u = plan[i]
            if (u.page == page && u.paragraph == paragraph && offset >= u.start) best = i
            if (u.page > page) break
        }
        best?.let(::jumpTo)
    }

    fun setSpeed(speed: Float) {
        tts?.setSpeechRate(speed)
        _state.update { it.copy(speed = speed) }
        save()
        if (_state.value.playing) speakFrom(_state.value.index)
    }

    fun setVoice(option: VoiceOption) {
        val engine = tts ?: return
        engine.voices?.firstOrNull { it.name == option.name }?.let { engine.voice = it }
        _state.update { it.copy(voice = option) }
        save()
        if (_state.value.playing) speakFrom(_state.value.index)
    }

    private fun save() {
        val s = _state.value
        scope.launch { prefs.setVoice(VoiceSettings(s.speed, s.voice?.name)) }
    }

    /** Apagar en [minutes] minutos (pausa la lectura). null = quitar el temporizador. */
    fun setSleep(minutes: Int?) {
        sleepJob?.cancel()
        if (minutes == null) { _state.update { it.copy(sleepAt = null) }; return }
        val at = SystemClock.elapsedRealtime() + minutes * 60_000L
        _state.update { it.copy(sleepAt = at) }
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            pause()
            _state.update { it.copy(sleepAt = null) }
        }
    }

    /** Termina la sesión: deja de hablar, libera el motor y cierra la notificación. */
    fun stop() {
        generation++
        extraction?.cancel()
        extraction = null
        sleepJob?.cancel()
        source?.close()
        source = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
        onTtsReady = null
        plan.clear()
        pages.clear()
        extracted = false
        waitingForText = false
        abandonFocus()
        _state.value = ReadAloudState()
    }

    private fun requestFocus() { runCatching { audio?.requestAudioFocus(focusRequest) } }
    private fun abandonFocus() { runCatching { audio?.abandonAudioFocusRequest(focusRequest) } }

    private companion object { const val LOOKAHEAD = 2 }
}
