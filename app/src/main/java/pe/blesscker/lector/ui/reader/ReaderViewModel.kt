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
import pe.blesscker.lector.data.library.BookmarkEntity
import pe.blesscker.lector.data.library.LibraryRepository
import pe.blesscker.lector.core.pdf.OutlineItem
import pe.blesscker.lector.core.pdf.SearchMatch
import pe.blesscker.lector.core.pdf.pdfbox.DisplayCopies
import kotlinx.coroutines.Dispatchers

sealed interface OutlineState {
    data object Idle : OutlineState
    data object Loading : OutlineState
    data class Loaded(val items: List<OutlineItem>) : OutlineState
}

data class SearchState(
    val open: Boolean = false,
    val query: String = "",
    val results: List<SearchMatch> = emptyList(),
    val current: Int = -1,
    val searching: Boolean = false,
    /** La búsqueda terminó sin resultados y el PDF no tiene texto (es un escaneo). */
    val noText: Boolean = false,
    val done: Boolean = false,
) {
    val currentMatch: SearchMatch? get() = results.getOrNull(current)
    val pagesWithResults: Int get() = results.distinctBy { it.page }.size
}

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
    private val library: LibraryRepository,
    private val displayCopies: DisplayCopies? = null,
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

    /**
     * Contraseña del documento abierto. Vive solo en memoria mientras el lector está abierto
     * (la necesita Anotar para guardar); nunca se escribe en disco.
     */
    var password: String? = null
        private set
    private var copyJob: Job? = null

    fun open(password: String?) {
        _state.value = ReaderState.Loading
        copyJob?.cancel()
        viewModelScope.launch {
            try {
                var opened = engine.open(uri, password)
                this@ReaderViewModel.password = password
                // Copia de lectura: el mismo PDF con las anotaciones dibujadas en la página, para que
                // se vean (el visor no pinta anotaciones). Si no hay, se lee el original.
                val copies = displayCopies?.takeIf { password.isNullOrEmpty() }
                var needsBuild = false
                if (copies != null) {
                    when (val cached = withContext(Dispatchers.IO) { runCatching { copies.cached(uri) }.getOrNull() }) {
                        is DisplayCopies.Result.Copy -> openCopy(cached)?.let { copy -> opened.close(); opened = copy }
                        DisplayCopies.Result.NotNeeded -> Unit
                        null -> needsBuild = true
                    }
                }
                show(opened)
                if (needsBuild) buildCopy(copies!!)
            } catch (e: PdfPasswordRequiredException) {
                _state.value = ReaderState.NeedsPassword(e.wasWrongPassword)
            } catch (e: PdfOpenException) {
                _state.value = ReaderState.Error(e.message ?: "No se pudo abrir el PDF.")
            }
        }
    }

    private suspend fun show(opened: PdfDoc) {
        val old = doc
        thumbs?.clear()
        thumbs = null
        doc = opened
        textChecked = null
        val saved = livePosition ?: prefs.position(uri)
        val start = saved?.takeIf { it.page < opened.pageCount }
        _currentPage.value = start?.page ?: 0
        _state.value = ReaderState.Ready(opened, start)
        // El visor anterior puede estar pintando todavía: se cierra un poco después.
        if (old != null && old !== opened) viewModelScope.launch { delay(1500); old.close() }
        onDocumentReady(opened, start?.page ?: 0)
    }

    private suspend fun openCopy(copy: DisplayCopies.Result.Copy): PdfDoc? =
        runCatching { engine.open(Uri.fromFile(copy.file), null) }.getOrNull()

    private fun buildCopy(copies: DisplayCopies) {
        copyJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { copies.build(uri, null) }.getOrNull() }
            if (result is DisplayCopies.Result.Copy && _state.value is ReaderState.Ready) {
                val copy = openCopy(result) ?: return@launch
                show(copy)
            }
        }
    }

    /** Vuelve a abrir el documento (después de guardar anotaciones encima del original). */
    fun reload() {
        displayCopies?.let { c -> runCatching { c.invalidate(uri) } }
        open(password)
    }

    // --- Biblioteca: progreso y miniatura ---

    private fun onDocumentReady(d: PdfDoc, page: Int) {
        viewModelScope.launch {
            library.updateProgress(uri, page, d.pageCount)
            if (!library.hasThumb(uri)) {
                runCatching { d.renderThumbnail(0, LibraryRepository.THUMB_WIDTH) }.getOrNull()?.let {
                    library.saveThumb(uri, it)
                }
            }
        }
    }

    // --- Marcadores ---

    val bookmarks: StateFlow<List<BookmarkEntity>> =
        library.bookmarks(uri).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Marca o desmarca la página actual. */
    fun toggleBookmark(page: Int) {
        viewModelScope.launch {
            val existing = bookmarks.value.filter { it.page == page }
            if (existing.isEmpty()) library.addBookmark(uri, page, "Página ${page + 1}")
            else existing.forEach { library.deleteBookmark(it.id) }
        }
    }

    fun renameBookmark(id: Long, name: String) {
        val clean = name.trim().take(120)
        if (clean.isEmpty()) return
        viewModelScope.launch { library.renameBookmark(id, clean) }
    }

    fun deleteBookmark(id: Long) { viewModelScope.launch { library.deleteBookmark(id) } }

    // --- Índice ---

    private val _outline = MutableStateFlow<OutlineState>(OutlineState.Idle)
    val outline: StateFlow<OutlineState> = _outline.asStateFlow()

    fun loadOutline() {
        val d = doc ?: return
        if (_outline.value !is OutlineState.Idle) return
        _outline.value = OutlineState.Loading
        viewModelScope.launch { _outline.value = OutlineState.Loaded(d.outline().filter { it.page >= 0 }) }
    }

    // --- Búsqueda ---

    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search.asStateFlow()
    private var searchJob: Job? = null
    private var textChecked: Boolean? = null

    fun openSearch() { _search.value = _search.value.copy(open = true) }

    fun closeSearch() {
        searchJob?.cancel()
        _search.value = SearchState()
    }

    fun search(query: String) {
        val d = doc ?: return
        searchJob?.cancel()
        val q = query.trim()
        _search.value = _search.value.copy(query = query, results = emptyList(), current = -1, searching = q.isNotEmpty(), noText = false, done = false)
        if (q.isEmpty()) return
        searchJob = viewModelScope.launch {
            delay(250) // espera a que termine de escribir
            val results = runCatching { d.search(q) }.getOrDefault(emptyList())
            val noText = results.isEmpty() && (textChecked ?: d.hasText().also { textChecked = it }).not()
            val first = results.indexOfFirst { it.page >= _currentPage.value }.let { if (it < 0) 0 else it }
            _search.value = _search.value.copy(
                results = results,
                current = if (results.isEmpty()) -1 else first,
                searching = false,
                noText = noText,
                done = true,
            )
        }
    }

    fun selectResult(index: Int) {
        val s = _search.value
        if (s.results.isEmpty()) return
        val n = s.results.size
        _search.value = s.copy(current = ((index % n) + n) % n)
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
            livePosition?.let {
                prefs.savePosition(uri, it)
                library.updateProgress(uri, it.page, doc?.pageCount ?: 0)
            }
        }
    }

    fun saveNow() {
        val p = livePosition ?: return
        saveJob?.cancel()
        val count = doc?.pageCount ?: 0
        viewModelScope.launch {
            withContext(NonCancellable) {
                prefs.savePosition(uri, p)
                library.updateProgress(uri, p.page, count)
            }
        }
    }

    fun setPageColor(color: PageColor) { viewModelScope.launch { prefs.setPageColor(color) } }
    fun setAppTheme(theme: AppTheme) { viewModelScope.launch { prefs.setAppTheme(theme) } }
    fun setScrollMode(mode: ScrollMode) { viewModelScope.launch { prefs.setScrollMode(mode) } }
    fun toggleFullscreen() { _fullscreen.value = !_fullscreen.value }
    fun exitFullscreen() { _fullscreen.value = false }

    override fun onCleared() {
        copyJob?.cancel()
        thumbs?.clear()
        doc?.close()
        doc = null
    }
}
