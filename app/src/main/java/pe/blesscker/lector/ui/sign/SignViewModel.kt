package pe.blesscker.lector.ui.sign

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
import pe.blesscker.lector.core.annot.PageGeometry
import pe.blesscker.lector.core.annot.PtRect
import pe.blesscker.lector.core.pdf.PdfDoc
import pe.blesscker.lector.core.pdf.PdfEngine
import pe.blesscker.lector.core.pdf.pdfbox.PageLine
import pe.blesscker.lector.core.pdf.pdfbox.PdfBoxSigning
import pe.blesscker.lector.core.pdf.pdfbox.SignSession
import pe.blesscker.lector.core.pdf.pdfbox.SignaturePlacement
import pe.blesscker.lector.data.signatures.SignatureEntity
import pe.blesscker.lector.data.signatures.SignatureStore
import pe.blesscker.lector.ui.annotate.SaveResult
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class SignPageState(
    val index: Int,
    val geometry: PageGeometry,
    val lines: List<PageLine>,
    val bitmap: Bitmap?,
)

/** Una firma guardada con su imagen ya cargada. */
data class SavedSignature(val entity: SignatureEntity, val bitmap: Bitmap) {
    val id: Long get() = entity.id
    val aspect: Float get() = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)
}

data class SignUi(
    val active: Boolean = false,
    val loading: Boolean = true,
    val error: String? = null,
    val pageCount: Int = 0,
    val pageIndex: Int = 0,
    val page: SignPageState? = null,
    val signatures: List<SavedSignature> = emptyList(),
    /** Todas las firmas puestas, de todas las páginas. */
    val placements: List<SignaturePlacement> = emptyList(),
    val selected: Long? = null,
    val saving: Boolean = false,
) {
    val pagePlacements: List<SignaturePlacement> get() = placements.filter { it.page == pageIndex }
    val hasChanges: Boolean get() = placements.isNotEmpty()
    val selectedPlacement: SignaturePlacement? get() = placements.firstOrNull { it.id == selected }
    fun signature(id: Long): SavedSignature? = signatures.firstOrNull { it.id == id }
}

/**
 * Pantalla Firmar: las firmas puestas viven en memoria hasta que el usuario aplica y elige cómo
 * guardar. El original solo se reemplaza con "Guardar" y su confirmación.
 */
class SignViewModel(
    private val uri: Uri,
    private val engine: PdfEngine,
    private val signing: PdfBoxSigning,
    private val store: SignatureStore,
) : ViewModel() {
    private val _ui = MutableStateFlow(SignUi())
    val ui: StateFlow<SignUi> = _ui.asStateFlow()

    private var session: SignSession? = null
    private var render: PdfDoc? = null
    private var password: String? = null
    private var viewportPx = 1080
    private var pageJob: Job? = null
    private var startJob: Job? = null
    private var nextId = 1L
    private val bitmaps = HashMap<Long, Bitmap>()

    init {
        viewModelScope.launch {
            store.signatures.collect { list ->
                val loaded = list.mapNotNull { e ->
                    val b = bitmaps[e.id] ?: store.load(e)?.also { bitmaps[e.id] = it }
                    b?.let { SavedSignature(e, it) }
                }
                _ui.update { u ->
                    val ids = loaded.map { it.id }.toSet()
                    u.copy(signatures = loaded, placements = u.placements.filter { it.signatureId in ids })
                }
            }
        }
    }

    fun start(page: Int, password: String?) {
        if (_ui.value.active) return
        this.password = password
        _ui.update { SignUi(active = true, pageIndex = page, signatures = it.signatures) }
        startJob = viewModelScope.launch {
            try {
                val s = signing.openSession(uri, password)
                if (!s.canModify) {
                    s.close()
                    _ui.update { it.copy(loading = false, error = "El autor de este PDF no permite modificarlo, así que no se puede firmar aquí.") }
                    return@launch
                }
                session = s
                render = engine.open(uri, password)
                _ui.update { it.copy(pageCount = s.pageCount) }
                showPage(page.coerceIn(0, (s.pageCount - 1).coerceAtLeast(0)))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _ui.update { it.copy(loading = false, error = "No se pudo preparar el PDF para firmar.") }
            }
        }
    }

    fun finish() {
        startJob?.cancel(); pageJob?.cancel()
        closeDocs()
        _ui.update { SignUi(signatures = it.signatures) }
    }

    fun setViewportWidth(px: Int) {
        if (px <= 0 || px == viewportPx) return
        viewportPx = px
        _ui.value.page?.let { if (it.bitmap == null || it.bitmap.width < targetWidth(it.geometry)) showPage(it.index) }
    }

    fun goToPage(page: Int) {
        if (page !in 0 until _ui.value.pageCount || page == _ui.value.pageIndex && _ui.value.page != null) return
        _ui.update { it.copy(selected = null) }
        showPage(page)
    }

    private fun targetWidth(g: PageGeometry): Int {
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
            val (g, lines) = withContext(Dispatchers.IO) { s.geometry(page) to s.lines(page) }
            val old = _ui.value.page
            val same = old?.index == page && old.bitmap != null && old.bitmap.width >= targetWidth(g)
            val bmp = if (same) old!!.bitmap else runCatching { r.renderThumbnail(page, targetWidth(g)) }.getOrNull()
            _ui.update { it.copy(loading = false, page = SignPageState(page, g, lines, bmp)) }
        }
    }

    /** Pone [signatureId] en la página actual: sobre la última línea de firma si la hay, si no abajo al centro. */
    fun place(signatureId: Long) {
        val u = _ui.value
        val page = u.page ?: return
        val sig = u.signature(signatureId) ?: return
        val rect = defaultRect(page.geometry, page.lines, sig.aspect)
        val p = SignaturePlacement(nextId++, page.index, signatureId, rect)
        _ui.update { it.copy(placements = it.placements + p, selected = p.id) }
    }

    fun move(id: Long, rect: PtRect) = _ui.update { u ->
        u.copy(placements = u.placements.map { if (it.id == id) it.copy(rect = rect) else it })
    }

    fun select(id: Long?) = _ui.update { it.copy(selected = id) }

    fun remove(id: Long) = _ui.update { u -> u.copy(placements = u.placements.filterNot { it.id == id }, selected = null) }

    /** Guarda una firma nueva (solo en el teléfono) y la pone en la página. */
    fun addSignature(bitmap: Bitmap) {
        viewModelScope.launch {
            val id = runCatching { store.add(bitmap) }.getOrNull() ?: return@launch
            bitmaps[id] = bitmap
            // Espera a que la lista la incluya y la coloca.
            repeat(20) {
                if (_ui.value.signature(id) != null) { place(id); return@launch }
                kotlinx.coroutines.delay(25)
            }
        }
    }

    fun deleteSignature(sig: SavedSignature) {
        viewModelScope.launch {
            _ui.update { u -> u.copy(placements = u.placements.filterNot { it.signatureId == sig.id }, selected = null) }
            store.delete(sig.entity)
            bitmaps.remove(sig.id)
        }
    }

    fun saveCopy(dest: Uri, onDone: (SaveResult) -> Unit) = save(onDone) {
        val u = _ui.value
        signing.saveCopy(uri, password, u.placements, imagesFor(u), dest)
        SaveResult.Copied(dest)
    }

    fun overwrite(onDone: (SaveResult) -> Unit) = save(onDone) {
        val u = _ui.value
        signing.overwrite(uri, password, u.placements, imagesFor(u))
        SaveResult.Overwritten
    }

    private fun imagesFor(u: SignUi): Map<Long, Bitmap> =
        u.placements.map { it.signatureId }.distinct().mapNotNull { id -> u.signature(id)?.let { id to it.bitmap } }.toMap()

    private fun save(onDone: (SaveResult) -> Unit, block: suspend () -> SaveResult) {
        if (_ui.value.saving || !_ui.value.hasChanges) return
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

    companion object {
        /** Tamaño inicial: 35 % del ancho de la página (o el largo de la línea si es más corta). */
        fun defaultRect(g: PageGeometry, lines: List<PageLine>, aspect: Float): PtRect {
            val pw = g.displayWidth; val ph = g.displayHeight
            val a = aspect.coerceIn(0.2f, 10f)
            val line = lines.filter { it.y > ph * 0.15f }.maxByOrNull { it.y }
            var w = pw * 0.35f
            if (line != null) w = min(w, line.length * 0.9f).coerceAtLeast(pw * 0.15f)
            var h = w / a
            if (h > ph * 0.25f) { h = ph * 0.25f; w = h * a }
            return if (line != null) {
                val cx = ((line.left + line.right) / 2f).coerceIn(w / 2f, pw - w / 2f)
                val bottom = line.y.coerceIn(h, ph)
                PtRect(cx - w / 2f, bottom - h, cx + w / 2f, bottom)
            } else {
                val cx = pw / 2f; val cy = ph * 0.78f
                PtRect(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
            }
        }
    }
}
