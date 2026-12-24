package pe.blesscker.lector.ui.scan

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import pe.blesscker.lector.core.scan.Quad
import pe.blesscker.lector.core.scan.ScanFilter
import pe.blesscker.lector.core.scan.ScanProcessor
import pe.blesscker.lector.core.scan.StillnessDetector
import java.io.File

data class ScanPage(
    val id: Long,
    val original: File,
    /** Esquinas usadas (normalizadas sobre la foto). */
    val quad: Quad,
    /** Lo que encontró la detección; null si no encontró nada. */
    val detected: Quad?,
    val output: File? = null,
    val version: Int = 0,
)

enum class FlashMode(val label: String) { AUTO("auto"), ON("sí"), OFF("no") }

data class ScanUi(
    val pages: List<ScanPage> = emptyList(),
    val filter: ScanFilter = ScanFilter.DOCUMENT,
    val flash: FlashMode = FlashMode.AUTO,
    val auto: Boolean = true,
    val capturing: Boolean = false,
    /** Documento en la vista previa (normalizado sobre el cuadro derecho) y tamaño de ese cuadro. */
    val live: Quad? = null,
    val frameWidth: Int = 3,
    val frameHeight: Int = 4,
    /** Avance hacia la captura sola (0..1). */
    val hold: Float = 0f,
    val working: Int = 0,
    val message: String? = null,
)

class ScanViewModel(private val processor: ScanProcessor) : ViewModel() {
    private val _ui = MutableStateFlow(ScanUi())
    val ui: StateFlow<ScanUi> = _ui.asStateFlow()

    val thumbs = mutableStateMapOf<Long, ImageBitmap>()
    private val renders = HashMap<Long, Job>()
    private val still = StillnessDetector()
    private var nextId = 1L

    init { viewModelScope.launch { runCatching { processor.cleanOld() } } }

    /**
     * Llega desde el hilo del análisis. Devuelve true si hay que disparar la captura sola.
     */
    fun onFrame(q: Quad?, width: Int, height: Int, nowMs: Long): Boolean {
        val s = _ui.value
        val hold = if (s.auto && !s.capturing) still.update(q, nowMs) else 0f
        _ui.update { it.copy(live = q, frameWidth = width, frameHeight = height, hold = hold) }
        return hold >= 1f && q != null
    }

    /** Antes de pedir la foto: marca la hoja como ya capturada para no repetirla. */
    fun beginCapture(): Boolean {
        if (_ui.value.capturing) return false
        _ui.value.live?.let(still::markCaptured)
        _ui.update { it.copy(capturing = true, hold = 0f) }
        return true
    }

    fun captureFailed() = _ui.update { it.copy(capturing = false, message = "No se pudo tomar la foto. Prueba otra vez.") }

    /** La foto ya derecha. Se guarda, se busca la hoja en ella y se endereza. */
    fun onPhoto(photo: Bitmap) {
        val hint = _ui.value.live
        val id = nextId++
        _ui.update { it.copy(working = it.working + 1) }
        viewModelScope.launch {
            try {
                val original = processor.saveOriginal(photo, id)
                photo.recycle()
                val detected = runCatching { processor.detect(original) }.getOrNull()
                val page = ScanPage(id, original, detected ?: hint ?: Quad.FULL, detected)
                _ui.update { it.copy(pages = it.pages + page, capturing = false) }
                render(page)
            } catch (e: Exception) {
                _ui.update { it.copy(capturing = false, message = "No se pudo guardar la foto.") }
            } finally {
                _ui.update { it.copy(working = it.working - 1) }
            }
        }
    }

    fun messageShown() = _ui.update { it.copy(message = null) }
    fun setFlash(f: FlashMode) = _ui.update { it.copy(flash = f) }
    fun setAuto(on: Boolean) = _ui.update { it.copy(auto = on, hold = 0f) }

    fun setFilter(f: ScanFilter) {
        if (f == _ui.value.filter) return
        _ui.update { it.copy(filter = f) }
        _ui.value.pages.forEach(::render)
    }

    fun setQuad(id: Long, q: Quad) {
        val page = _ui.value.pages.firstOrNull { it.id == id } ?: return
        val next = page.copy(quad = q)
        _ui.update { s -> s.copy(pages = s.pages.map { if (it.id == id) next else it }) }
        render(next)
    }

    fun delete(id: Long) {
        renders.remove(id)?.cancel()
        thumbs.remove(id)
        _ui.update { s -> s.copy(pages = s.pages.filter { it.id != id }) }
    }

    fun move(from: Int, to: Int) = _ui.update { s ->
        if (from !in s.pages.indices || to !in s.pages.indices) s
        else s.copy(pages = s.pages.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** Cuando todas las páginas están listas, entrega sus archivos en orden. */
    fun finish(onDone: (List<Uri>) -> Unit) {
        viewModelScope.launch {
            renders.values.toList().joinAll()
            val files = _ui.value.pages.mapNotNull { it.output }
            if (files.isEmpty()) _ui.update { it.copy(message = "No hay páginas listas.") } else onDone(files.map(Uri::fromFile))
        }
    }

    private fun render(page: ScanPage) {
        renders.remove(page.id)?.cancel()
        val filter = _ui.value.filter
        val version = page.version + 1
        _ui.update { it.copy(working = it.working + 1) }
        renders[page.id] = viewModelScope.launch {
            try {
                val out = processor.render(page.original, page.quad, filter, page.id, version)
                processor.decode(out, THUMB_SIDE)?.let { thumbs[page.id] = it.asImageBitmap() }
                _ui.update { s ->
                    s.copy(pages = s.pages.map { if (it.id == page.id) it.copy(output = out, version = version) else it })
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                _ui.update { it.copy(message = "No se pudo procesar una página.") }
            } finally {
                _ui.update { it.copy(working = it.working - 1) }
            }
        }
    }

    private companion object { const val THUMB_SIDE = 480 }
}
