package pe.blesscker.lector.ui.annotate

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pe.blesscker.lector.core.annot.Annot
import pe.blesscker.lector.core.annot.AnnotColor
import pe.blesscker.lector.core.annot.AnnotStyle
import pe.blesscker.lector.core.annot.AnnotTool
import pe.blesscker.lector.core.annot.AnnotationHistory
import pe.blesscker.lector.core.annot.Geometry
import pe.blesscker.lector.core.annot.Glyph
import pe.blesscker.lector.core.annot.PageGeometry
import pe.blesscker.lector.core.annot.Pt
import pe.blesscker.lector.core.annot.PtRect
import pe.blesscker.lector.core.pdf.PdfDoc
import pe.blesscker.lector.core.pdf.PdfEngine
import pe.blesscker.lector.core.pdf.pdfbox.AnnotSession
import pe.blesscker.lector.core.pdf.pdfbox.PdfBoxAnnotations
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Lo que muestra la pantalla Anotar de la página actual. */
data class AnnotPageState(
    val index: Int,
    val geometry: PageGeometry,
    val glyphs: List<Glyph>,
    val bitmap: Bitmap?,
)

data class AnnotateUi(
    val active: Boolean = false,
    val loading: Boolean = true,
    val error: String? = null,
    val pageCount: Int = 0,
    val page: AnnotPageState? = null,
    val pageIndex: Int = 0,
    val tool: AnnotTool = AnnotTool.HIGHLIGHT,
    val color: AnnotColor = AnnotColor.YELLOW,
    /** Anotaciones de la página actual. */
    val annotations: List<Annot> = emptyList(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val hasChanges: Boolean = false,
    val saving: Boolean = false,
)

sealed interface SaveResult {
    data object Overwritten : SaveResult
    data class Copied(val uri: Uri) : SaveResult
    data class Failed(val message: String) : SaveResult
}

/**
 * Estado de la pantalla Anotar. Las anotaciones viven en memoria hasta que el usuario guarda:
 * el PDF original no se toca si no elige "Guardar" y lo confirma.
 */
class AnnotateViewModel(
    private val uri: Uri,
    private val engine: PdfEngine,
    private val pdfbox: PdfBoxAnnotations,
) : ViewModel() {
    private val _ui = MutableStateFlow(AnnotateUi())
    val ui: StateFlow<AnnotateUi> = _ui.asStateFlow()

    private val history = AnnotationHistory()
    private var session: AnnotSession? = null
    private var render: PdfDoc? = null
    private var password: String? = null
    private var viewportPx = 1080
    private var pageJob: Job? = null
    private var startJob: Job? = null

    /** Abre la pantalla en [page]. Si ya estaba abierta (por ejemplo tras girar), la deja como está. */
    fun start(page: Int, password: String?) {
        if (_ui.value.active) return
        this.password = password
        history.clear()
        _ui.value = AnnotateUi(active = true, pageIndex = page)
        startJob = viewModelScope.launch {
            try {
                val s = pdfbox.openSession(uri, password)
                if (!s.canAnnotate) {
                    s.close()
                    _ui.update { it.copy(loading = false, error = "El autor de este PDF no permite agregar anotaciones.") }
                    return@launch
                }
                session = s
                render = engine.open(uri, password)
                _ui.update { it.copy(pageCount = s.pageCount) }
                showPage(page.coerceIn(0, (s.pageCount - 1).coerceAtLeast(0)))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _ui.update { it.copy(loading = false, error = "No se pudo preparar el PDF para anotar.") }
            }
        }
    }

    /** Cierra la pantalla y descarta lo que no se guardó. */
    fun finish() {
        startJob?.cancel(); pageJob?.cancel()
        history.clear()
        closeDocs()
        _ui.value = AnnotateUi()
    }

    fun setViewportWidth(px: Int) {
        if (px <= 0 || px == viewportPx) return
        viewportPx = px
        _ui.value.page?.let { if (it.bitmap == null || it.bitmap.width < targetWidth(it.geometry)) showPage(it.index) }
    }

    fun goToPage(page: Int) {
        val count = _ui.value.pageCount
        if (page !in 0 until count || page == _ui.value.pageIndex && _ui.value.page != null) return
        showPage(page)
    }

    private fun targetWidth(g: PageGeometry): Int {
        // El doble del ancho de pantalla para que se vea nítido con zoom, con tope de memoria (~10 MP).
        val w = min(viewportPx * 2, 2600).toFloat()
        val h = w * g.displayHeight / g.displayWidth.coerceAtLeast(1f)
        val scale = min(1f, sqrt(10_000_000f / (w * h).coerceAtLeast(1f)))
        return (w * scale).roundToInt().coerceAtLeast(200)
    }

    private fun showPage(page: Int) {
        val s = session ?: return
        val r = render ?: return
        pageJob?.cancel()
        _ui.update { it.copy(pageIndex = page, loading = it.page?.index != page) }
        pageJob = viewModelScope.launch {
            val (g, glyphs) = withContext(Dispatchers.IO) {
                val g = s.geometry(page)
                if (!history.isPageLoaded(page)) {
                    val existing = s.existing(page, history::newId)
                    withContext(Dispatchers.Main) { history.loadExisting(page, existing) }
                }
                g to s.glyphs(page)
            }
            val old = _ui.value.page
            val sameBitmap = old?.index == page && old.bitmap != null && old.bitmap.width >= targetWidth(g)
            val bmp = if (sameBitmap) old!!.bitmap else runCatching { r.renderThumbnail(page, targetWidth(g)) }.getOrNull()
            _ui.update { it.copy(loading = false, page = AnnotPageState(page, g, glyphs, bmp)) }
            refresh()
        }
    }

    fun setTool(tool: AnnotTool) = _ui.update { it.copy(tool = tool) }
    fun setColor(color: AnnotColor) = _ui.update { it.copy(color = color) }

    fun undo() = history.undo()?.let(::afterHistory)
    fun redo() = history.redo()?.let(::afterHistory)

    /** Si el cambio deshecho o rehecho era de otra página, va a esa página para que se vea. */
    private fun afterHistory(page: Int) {
        if (page != current()) showPage(page) else refresh()
    }

    private fun current(): Int = _ui.value.pageIndex
    private fun colorArgb(): Int = _ui.value.color.argb

    /** Resaltado o subrayado ya pegado al texto (rectángulos por renglón). */
    fun addMarkup(rects: List<PtRect>, underline: Boolean) {
        val clean = rects.filter { it.width > 0.5f && it.height > 0.5f }
        if (clean.isEmpty()) return
        history.add(Annot.Markup(history.newId(), current(), colorArgb(), null, underline, clean))
        refresh()
    }

    fun addInk(points: List<Pt>) {
        if (points.isEmpty()) return
        val simple = Geometry.simplify(points, 0.35f)
        history.add(Annot.Ink(history.newId(), current(), colorArgb(), null, listOf(simple), AnnotStyle.PEN_WIDTH))
        refresh()
    }

    /** Caja de texto con la esquina superior izquierda en [at]. */
    fun addText(at: Pt, text: String) {
        val t = text.trimEnd().take(AnnotStyle.MAX_TEXT)
        if (t.isBlank()) return
        history.add(Annot.FreeText(history.newId(), current(), colorArgb(), null, textRect(at, t), t, AnnotStyle.TEXT_SIZE))
        refresh()
    }

    fun editText(old: Annot.FreeText, text: String) {
        val t = text.trimEnd().take(AnnotStyle.MAX_TEXT)
        if (t.isBlank()) { erase(listOf(old)); return }
        if (t == old.text) return
        val at = Pt(old.rect.left, old.rect.top)
        history.replace(old, old.copy(id = history.newId(), source = null, text = t, rect = textRect(at, t, old.fontSize)))
        refresh()
    }

    private fun textRect(at: Pt, text: String, size: Float = AnnotStyle.TEXT_SIZE): PtRect {
        val g = _ui.value.page?.geometry
        val pad = AnnotStyle.TEXT_PAD
        val w = (session?.textWidth(text, size) ?: (text.length * size * 0.55f)) * 1.06f + pad * 2 + 2f
        val h = text.lines().size * size * 1.25f + pad * 2 + 2f
        var x = at.x; var y = at.y
        if (g != null) {
            x = x.coerceIn(0f, (g.displayWidth - w).coerceAtLeast(0f))
            y = y.coerceIn(0f, (g.displayHeight - h).coerceAtLeast(0f))
        }
        return PtRect(x, y, x + w, y + h)
    }

    fun addNote(at: Pt, text: String) {
        val t = text.trim().take(AnnotStyle.MAX_TEXT)
        if (t.isEmpty()) return
        val g = _ui.value.page?.geometry
        val s = AnnotStyle.NOTE_SIZE
        // La nota queda centrada donde se tocó.
        val c = Pt(at.x - s / 2f, at.y - s / 2f)
        val p = if (g == null) c else Pt(c.x.coerceIn(0f, g.displayWidth - s), c.y.coerceIn(0f, g.displayHeight - s))
        history.add(Annot.Note(history.newId(), current(), colorArgb(), null, p, t))
        refresh()
    }

    fun editNote(old: Annot.Note, text: String) {
        val t = text.trim().take(AnnotStyle.MAX_TEXT)
        if (t.isEmpty() || t == old.text) return
        history.replace(old, old.copy(id = history.newId(), source = null, text = t))
        refresh()
    }

    fun erase(list: List<Annot>) {
        if (list.isEmpty()) return
        history.remove(list)
        refresh()
    }

    private fun refresh() {
        val all = history.annotations
        _ui.update { u ->
            u.copy(
                annotations = all.filter { it.page == u.pageIndex },
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                hasChanges = history.hasChanges,
            )
        }
    }

    /** Guarda en un archivo nuevo. */
    fun saveCopy(dest: Uri, onDone: (SaveResult) -> Unit) = save(onDone) {
        pdfbox.saveCopy(uri, password, history.added, history.removedSources, dest)
        SaveResult.Copied(dest)
    }

    /** Sobrescribe el original (la pantalla ya pidió confirmación). */
    fun overwrite(onDone: (SaveResult) -> Unit) = save(onDone) {
        pdfbox.overwrite(uri, password, history.added, history.removedSources)
        SaveResult.Overwritten
    }

    private fun save(onDone: (SaveResult) -> Unit, block: suspend () -> SaveResult) {
        if (_ui.value.saving) return
        _ui.update { it.copy(saving = true) }
        viewModelScope.launch {
            val result = try {
                block()
            } catch (e: SecurityException) {
                SaveResult.Failed("Este archivo no se puede sobrescribir (no hay permiso de escritura). Usa «Guardar copia».")
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                SaveResult.Failed("No se pudo guardar: ${e.message ?: "error al escribir el PDF"}.")
            }
            _ui.update { it.copy(saving = false) }
            if (result !is SaveResult.Failed) finish()
            onDone(result)
        }
    }

    private fun closeDocs() {
        runCatching { session?.close() }
        runCatching { render?.close() }
        session = null; render = null
    }

    override fun onCleared() = closeDocs()
}
