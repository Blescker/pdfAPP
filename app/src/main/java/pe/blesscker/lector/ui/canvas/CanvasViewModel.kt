package pe.blesscker.lector.ui.canvas

import android.net.Uri
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.blesscker.lector.core.canvas.CanvasImages
import pe.blesscker.lector.core.canvas.CanvasItem
import pe.blesscker.lector.core.canvas.CanvasLayout
import pe.blesscker.lector.core.canvas.CanvasPage
import pe.blesscker.lector.core.canvas.CanvasPdfWriter
import pe.blesscker.lector.core.canvas.CanvasQuality
import pe.blesscker.lector.core.canvas.Crop
import pe.blesscker.lector.core.canvas.Paper
import pe.blesscker.lector.core.canvas.Sheet
import pe.blesscker.lector.core.canvas.SizeMm
import pe.blesscker.lector.core.files.FileAccess
import pe.blesscker.lector.data.library.LibraryFormat
import pe.blesscker.lector.core.tools.ToolJobs
import pe.blesscker.lector.core.tools.ToolOutcome

data class CanvasUi(
    val sheet: Sheet = Sheet(),
    val pages: List<CanvasPage> = listOf(CanvasPage()),
    val current: Int = 0,
    val selected: Long? = null,
    /** Imágenes que se están leyendo. */
    val loading: Int = 0,
    /** Recorte en curso de la imagen elegida (null = no se está recortando). */
    val cropping: Crop? = null,
    val message: String? = null,
) {
    val page: CanvasPage get() = pages[current.coerceIn(0, pages.lastIndex)]
    val pageSize: SizeMm get() = CanvasLayout.pageSize(sheet, page)
    val selectedItem: CanvasItem? get() = page.items.firstOrNull { it.id == selected }
    val imageCount: Int get() = pages.sumOf { it.items.size }
}

class CanvasViewModel(
    private val images: CanvasImages,
    private val writer: CanvasPdfWriter,
    private val files: FileAccess,
    private val jobs: ToolJobs,
) : ViewModel() {
    private val _ui = MutableStateFlow(CanvasUi())
    val ui: StateFlow<CanvasUi> = _ui.asStateFlow()

    /** Vistas livianas para la pantalla, por URI. Nunca van al PDF. */
    val previews = mutableStateMapOf<String, ImageBitmap>()
    private var nextId = 1L
    private var nextPage = 1L
    private var started = false

    /** Al abrir: una imagen por página. [sheet] permite que el escáner pida "Ajustar a imagen". */
    fun start(uris: List<Uri>, sheet: Sheet? = null, angle: Float = 0f) {
        if (started) return
        started = true
        if (sheet != null) _ui.update { it.copy(sheet = sheet) }
        add(uris, onePerPage = true, angle = angle)
    }

    /**
     * [onePerPage]: cada imagen en su página (la primera va en la actual si está vacía). Si no,
     * todas a la página actual, un poco corridas para que no se tapen.
     */
    fun add(uris: List<Uri>, onePerPage: Boolean, angle: Float = 0f) {
        if (uris.isEmpty()) return
        _ui.update { it.copy(loading = it.loading + uris.size) }
        viewModelScope.launch {
            var failed = 0
            for ((n, uri) in uris.withIndex()) {
                val loaded = runCatching { images.load(uri) }.getOrNull()
                if (loaded == null) {
                    failed++
                    _ui.update { it.copy(loading = it.loading - 1) }
                    continue
                }
                previews[uri.toString()] = loaded.preview.asImageBitmap()
                _ui.update { s ->
                    val id = nextId++
                    val newPage = onePerPage && (n > 0 || s.page.items.isNotEmpty())
                    val pages = s.pages.toMutableList()
                    val at = if (newPage) (s.current + 1).also { pages.add(it, CanvasPage(key = nextPage++)) } else s.current
                    val target = pages[at]
                    val size = CanvasLayout.pageSize(s.sheet, target)
                    var item = CanvasLayout.place(id, uri.toString(), loaded.width, loaded.height, size, s.sheet)
                    if (angle != 0f) item = CanvasLayout.fitInside(item.copy(angle = angle), size, s.sheet.effectiveMargin)
                    if (target.items.isNotEmpty()) {
                        // Sobre otra imagen: más chica y corrida, para que se vea que hay dos.
                        val k = 0.6f
                        val shift = 8f * (target.items.size % 5)
                        item = item.copy(width = item.width * k, height = item.height * k, cx = item.cx + shift, cy = item.cy + shift)
                    }
                    pages[at] = CanvasLayout.normalizeFit(s.sheet, target.copy(items = target.items + item))
                    s.copy(pages = pages, current = at, selected = id, loading = s.loading - 1)
                }
            }
            if (failed > 0) _ui.update { it.copy(message = if (failed == 1) "Una imagen no se pudo leer." else "$failed imágenes no se pudieron leer.") }
        }
    }

    fun messageShown() = _ui.update { it.copy(message = null) }

    fun select(id: Long?) = _ui.update { if (it.cropping != null) it else it.copy(selected = id) }

    /** Cambio durante un gesto: sin normalizar, para que siga al dedo. */
    fun move(item: CanvasItem) = editPage { p -> p.copy(items = p.items.map { if (it.id == item.id) item else it }) }

    /** Fin de un gesto: en "Ajustar a imagen" la hoja vuelve a tomar la forma de la primera. */
    fun settle() = editPage { CanvasLayout.normalizeFit(_ui.value.sheet, it) }

    fun bringToFront(id: Long) = editPage { p ->
        val it = p.items.firstOrNull { i -> i.id == id } ?: return@editPage p
        if (_ui.value.sheet.paper == Paper.FIT) p else p.copy(items = p.items.filter { i -> i.id != id } + it)
    }

    fun rotate90() = editSelected { CanvasLayout.rotate90(it) }
    fun fillSheet() = editSelected { CanvasLayout.fillSheet(it, _ui.value.pageSize) }
    fun center() = editSelected { CanvasLayout.center(it, _ui.value.pageSize) }

    fun removeSelected() {
        val id = _ui.value.selected ?: return
        editPage { p -> p.copy(items = p.items.filter { it.id != id }) }
        _ui.update { it.copy(selected = null) }
    }

    fun setPaper(paper: Paper) = resheet { it.copy(paper = paper) }
    fun setLandscape(landscape: Boolean) = resheet { it.copy(landscape = landscape) }
    fun setMargin(mm: Float) = _ui.update { it.copy(sheet = it.sheet.copy(marginMm = mm.coerceIn(0f, 40f))) }

    private fun resheet(change: (Sheet) -> Sheet) = _ui.update { s ->
        val sheet = change(s.sheet)
        if (sheet == s.sheet) return@update s
        val pages = s.pages.map { p ->
            val moved = CanvasLayout.resheet(p, CanvasLayout.pageSize(s.sheet, p), CanvasLayout.pageSize(sheet, p))
            CanvasLayout.normalizeFit(sheet, moved)
        }
        s.copy(sheet = sheet, pages = pages)
    }

    fun selectPage(i: Int) = _ui.update { if (i in it.pages.indices && it.cropping == null) it.copy(current = i, selected = null) else it }

    fun addPage() = _ui.update { s ->
        val pages = s.pages.toMutableList().apply { add(s.current + 1, CanvasPage(key = nextPage++)) }
        s.copy(pages = pages, current = s.current + 1, selected = null, cropping = null)
    }

    fun deletePage(i: Int) = _ui.update { s ->
        if (s.pages.size <= 1 || i !in s.pages.indices) return@update s
        val pages = s.pages.toMutableList().apply { removeAt(i) }
        s.copy(pages = pages, current = s.current.coerceAtMost(pages.lastIndex).let { if (i < s.current) it - 1 else it }.coerceAtLeast(0), selected = null)
    }

    fun movePage(from: Int, to: Int) = _ui.update { s ->
        if (from !in s.pages.indices || to !in s.pages.indices) return@update s
        val pages = s.pages.toMutableList().apply { add(to, removeAt(from)) }
        val cur = when (s.current) { from -> to; in minOf(from, to)..maxOf(from, to) -> if (from < to) s.current - 1 else s.current + 1; else -> s.current }
        s.copy(pages = pages, current = cur)
    }

    fun startCrop() = _ui.update { s -> s.selectedItem?.let { s.copy(cropping = it.crop) } ?: s }
    fun setCrop(c: Crop) = _ui.update { if (it.cropping != null) it.copy(cropping = c) else it }
    fun cancelCrop() = _ui.update { it.copy(cropping = null) }
    fun commitCrop() {
        val c = _ui.value.cropping ?: return
        editSelected { CanvasLayout.applyCrop(it, c) }
        _ui.update { it.copy(cropping = null) }
    }

    /** Crea el PDF en segundo plano (sigue aunque se salga de la pantalla). */
    fun create(dest: Uri, quality: CanvasQuality): Boolean {
        val s = _ui.value
        val pages = s.pages.filter { it.items.isNotEmpty() }
        if (pages.isEmpty()) return false
        return jobs.start("Creando PDF") { progress ->
            writer.write(s.sheet, pages, quality, dest, progress)
            val name = runCatching { files.describe(dest).displayName }.getOrNull() ?: "el PDF nuevo"
            ToolOutcome("Se creó «$name» (${LibraryFormat.pages(pages.size)}).", open = dest)
        }
    }

    private fun editSelected(change: (CanvasItem) -> CanvasItem) {
        val id = _ui.value.selected ?: return
        editPage { p -> CanvasLayout.normalizeFit(_ui.value.sheet, p.copy(items = p.items.map { if (it.id == id) change(it) else it })) }
    }

    private fun editPage(change: (CanvasPage) -> CanvasPage) = _ui.update { s ->
        val pages = s.pages.toMutableList()
        val i = s.current.coerceIn(0, pages.lastIndex)
        pages[i] = change(pages[i])
        s.copy(pages = pages)
    }
}
