package pe.blesscker.lector.ui.reader

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pe.blesscker.lector.core.files.DocumentKinds
import pe.blesscker.lector.core.files.FileAccess
import pe.blesscker.lector.core.pdf.PageColor
import pe.blesscker.lector.core.pdf.PdfDoc
import pe.blesscker.lector.core.pdf.PdfEngine
import pe.blesscker.lector.core.pdf.PdfOpenException
import pe.blesscker.lector.core.pdf.PdfPasswordRequiredException
import pe.blesscker.lector.core.pdf.ReadingPosition
import pe.blesscker.lector.core.pdf.ScrollMode
import pe.blesscker.lector.data.AppTheme
import pe.blesscker.lector.data.ReaderPrefs

sealed interface ReaderState {
    data object Loading : ReaderState
    data class NeedsPassword(val wrongPassword: Boolean) : ReaderState
    data class Error(val message: String) : ReaderState
    data class Ready(val doc: PdfDoc, val startPosition: ReadingPosition?) : ReaderState
}

class ReaderViewModel(
    private val uri: Uri,
    private val engine: PdfEngine,
    private val files: FileAccess,
    private val prefs: ReaderPrefs,
) : ViewModel() {

    private val _state = MutableStateFlow<ReaderState>(ReaderState.Loading)
    val state: StateFlow<ReaderState> = _state.asStateFlow()

    private val _title = MutableStateFlow("")
    val title: StateFlow<String> = _title.asStateFlow()

    val pageColor = prefs.pageColor.stateIn(viewModelScope, SharingStarted.Eagerly, PageColor.NORMAL)
    val appTheme = prefs.appTheme.stateIn(viewModelScope, SharingStarted.Eagerly, AppTheme.SYSTEM)
    val scrollMode = prefs.scrollMode.stateIn(viewModelScope, SharingStarted.Eagerly, ScrollMode.CONTINUOUS)

    private val _currentPage = MutableStateFlow(0)
    val currentPage: StateFlow<Int> = _currentPage.asStateFlow()

    private val _fullscreen = MutableStateFlow(false)
    val fullscreen: StateFlow<Boolean> = _fullscreen.asStateFlow()

    /** Última posición vista. Sobrevive a la rotación (el visor se vuelve a crear). */
    private var livePosition: ReadingPosition? = null
    private var saveJob: Job? = null
    private var doc: PdfDoc? = null
    private var thumbs: ThumbnailCache? = null

    init {
        viewModelScope.launch {
            _title.value = runCatching { DocumentKinds.titleOf(files.describe(uri).displayName) }.getOrDefault("Documento")
        }
        open(password = null)
    }

    /** La contraseña solo vive en esta llamada; no se guarda en ningún lado. */
    fun open(password: String?) {
        _state.value = ReaderState.Loading
        viewModelScope.launch {
            try {
                val opened = engine.open(uri, password)
                doc?.close()
                thumbs?.clear()
                thumbs = null
                doc = opened
                val saved = livePosition ?: prefs.position(uri)
                val start = saved?.takeIf { it.page < opened.pageCount }
                _currentPage.value = start?.page ?: 0
                _state.value = ReaderState.Ready(opened, start)
            } catch (e: PdfPasswordRequiredException) {
                _state.value = ReaderState.NeedsPassword(e.wasWrongPassword)
            } catch (e: PdfOpenException) {
                _state.value = ReaderState.Error(e.message ?: "No se pudo abrir el PDF.")
            }
        }
    }

    /** Miniaturas del documento abierto (se crean al primer uso). */
    fun thumbnails(widthPx: Int): ThumbnailCache? {
        val d = doc ?: return null
        return thumbs ?: ThumbnailCache(d, widthPx).also { thumbs = it }
    }

    /** Posición para un visor que se crea de nuevo (por ejemplo al girar). */
    fun positionForNewView(): ReadingPosition? = livePosition ?: (state.value as? ReaderState.Ready)?.startPosition

    fun onPageChanged(page: Int) { _currentPage.value = page }

    /** Se llama en cada fotograma del desplazamiento: solo anota y guarda como mucho cada 700 ms. */
    fun onPosition(position: ReadingPosition) {
        livePosition = position
        if (saveJob?.isActive == true) return
        saveJob = viewModelScope.launch {
            delay(700)
            livePosition?.let { prefs.savePosition(uri, it) }
        }
    }

    fun saveNow() {
        val p = livePosition ?: return
        saveJob?.cancel()
        viewModelScope.launch { withContext(NonCancellable) { prefs.savePosition(uri, p) } }
    }

    fun setPageColor(color: PageColor) { viewModelScope.launch { prefs.setPageColor(color) } }
    fun setAppTheme(theme: AppTheme) { viewModelScope.launch { prefs.setAppTheme(theme) } }
    fun setScrollMode(mode: ScrollMode) { viewModelScope.launch { prefs.setScrollMode(mode) } }
    fun toggleFullscreen() { _fullscreen.value = !_fullscreen.value }
    fun exitFullscreen() { _fullscreen.value = false }

    override fun onCleared() {
        thumbs?.clear()
        doc?.close()
        doc = null
    }
}
