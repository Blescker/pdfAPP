package pe.blesscker.lector.ui.tools

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.blesscker.lector.core.files.DocumentKinds
import pe.blesscker.lector.core.files.FileAccess
import pe.blesscker.lector.core.pdf.PdfDoc
import pe.blesscker.lector.core.pdf.PdfEngine
import pe.blesscker.lector.core.pdf.PdfPasswordRequiredException
import pe.blesscker.lector.core.pdf.pdfbox.PdfBoxTools
import pe.blesscker.lector.core.pdf.pdfbox.PdfSource
import pe.blesscker.lector.core.tools.CompressLevel
import pe.blesscker.lector.core.tools.ImageFormat
import pe.blesscker.lector.core.tools.PageExport
import pe.blesscker.lector.core.tools.PageItem
import pe.blesscker.lector.core.tools.PageRanges
import pe.blesscker.lector.core.tools.ToolJobs
import pe.blesscker.lector.core.tools.ToolOutcome
import pe.blesscker.lector.core.tools.moved
import pe.blesscker.lector.data.library.LibraryFormat
import pe.blesscker.lector.ui.reader.ThumbnailCache

sealed interface PdfToolUi {
    data object Loading : PdfToolUi
    data class NeedPassword(val wrong: Boolean) : PdfToolUi
    data class Failed(val message: String) : PdfToolUi
    data class Ready(
        val name: String,
        val pageCount: Int,
        val size: Long?,
        /** Páginas en el orden nuevo, con su giro (Rotar / Reordenar). */
        val pages: List<PageItem>,
        /** Páginas elegidas, por su número original. */
        val selected: Set<Int> = emptySet(),
    ) : PdfToolUi {
        val title: String get() = DocumentKinds.titleOf(name)
        val changed: Boolean get() = pages != List(pageCount) { PageItem(it) }
    }
}

class PdfToolViewModel(
    private val uri: Uri,
    private val engine: PdfEngine,
    private val tools: PdfBoxTools,
    private val export: PageExport,
    private val files: FileAccess,
    private val jobs: ToolJobs,
) : ViewModel() {
    private val _ui = MutableStateFlow<PdfToolUi>(PdfToolUi.Loading)
    val ui: StateFlow<PdfToolUi> = _ui.asStateFlow()
    private var doc: PdfDoc? = null
    private var password: String? = null
    var thumbs: ThumbnailCache? = null
        private set

    init {
        open(null)
    }

    fun open(pw: String?) {
        _ui.value = PdfToolUi.Loading
        viewModelScope.launch {
            try {
                val d = engine.open(uri, pw)
                doc = d
                password = pw
                thumbs = ThumbnailCache(d, 280)
                val info = runCatching { files.describe(uri) }.getOrNull()
                _ui.value = PdfToolUi.Ready(
                    name = info?.displayName ?: "documento.pdf",
                    pageCount = d.pageCount,
                    size = info?.sizeBytes,
                    pages = List(d.pageCount) { PageItem(it) },
                )
            } catch (e: PdfPasswordRequiredException) {
                _ui.value = PdfToolUi.NeedPassword(e.wasWrongPassword)
            } catch (e: Exception) {
                _ui.value = PdfToolUi.Failed("No se pudo abrir el PDF. Puede estar dañado o ya no hay permiso para leerlo.")
            }
        }
    }

    private fun ready(f: (PdfToolUi.Ready) -> PdfToolUi.Ready) = _ui.update { if (it is PdfToolUi.Ready) f(it) else it }

    // --- Rotar y reordenar ---
    fun toggle(source: Int) = ready { s -> s.copy(selected = if (source in s.selected) s.selected - source else s.selected + source) }
    fun selectAll(all: Boolean) = ready { s -> s.copy(selected = if (all) s.pages.map { it.source }.toSet() else emptySet()) }
    fun move(from: Int, to: Int) = ready { it.copy(pages = it.pages.moved(from, to)) }

    /** Gira las elegidas; si no hay ninguna elegida, todas. */
    fun rotate(delta: Int) = ready { s ->
        val target = s.selected.ifEmpty { s.pages.map { it.source }.toSet() }
        s.copy(pages = s.pages.map { if (it.source in target) it.rotated(delta) else it })
    }

    fun deleteSelected() = ready { s ->
        val left = s.pages.filterNot { it.source in s.selected }
        if (left.isEmpty()) s else s.copy(pages = left, selected = emptySet())
    }

    fun reset() = ready { s -> s.copy(pages = List(s.pageCount) { PageItem(it) }, selected = emptySet()) }

    private val source get() = PdfSource(uri, password)
    private val readyState get() = _ui.value as? PdfToolUi.Ready

    fun organize(dest: Uri, rotateOnly: Boolean): Boolean {
        val s = readyState ?: return false
        return jobs.start(if (rotateOnly) "Girando páginas" else "Ordenando páginas") { progress ->
            tools.organize(source, s.pages, dest, progress)
            ToolOutcome("Se guardó «${nameOf(dest)}» con ${LibraryFormat.pages(s.pages.size)}. El original no se tocó.", open = dest)
        }
    }

    fun split(folder: Uri, ranges: List<IntRange>): Boolean {
        val s = readyState ?: return false
        return jobs.start("Dividiendo «${s.title}»") { progress ->
            val made = tools.split(source, ranges, folder, s.title, progress)
            val n = made.size
            ToolOutcome(if (n == 1) "Se creó 1 PDF en la carpeta elegida." else "Se crearon $n PDF en la carpeta elegida.")
        }
    }

    fun compress(level: CompressLevel, dest: Uri): Boolean {
        val s = readyState ?: return false
        return jobs.start("Comprimiendo «${s.title}»") { progress ->
            val r = tools.compress(source, level, dest, progress)
            val before = r.before.takeIf { it > 0 } ?: s.size ?: 0L
            val msg = when {
                before <= 0L -> "Se guardó «${nameOf(dest)}»: ahora pesa ${LibraryFormat.size(r.after)}."
                r.after < before -> {
                    val pct = ((before - r.after) * 100 / before).toInt()
                    "Antes ${LibraryFormat.size(before)}, ahora ${LibraryFormat.size(r.after)} ($pct % menos)."
                }
                else -> "Antes ${LibraryFormat.size(before)}, ahora ${LibraryFormat.size(r.after)}. " +
                    "No bajó: este PDF casi no tiene imágenes que se puedan comprimir más."
            }
            ToolOutcome(msg, open = dest)
        }
    }

    fun export(pages: List<Int>, format: ImageFormat, dpi: Int, folder: Uri): Boolean {
        val s = readyState ?: return false
        return jobs.start("Exportando ${if (pages.size == 1) "1 imagen" else "${pages.size} imágenes"}") { progress ->
            val n = export.export(uri, password, pages, format, dpi, folder, s.title, progress)
            ToolOutcome(if (n == 1) "Se guardó 1 imagen en la carpeta elegida." else "Se guardaron $n imágenes en la carpeta elegida.")
        }
    }

    private suspend fun nameOf(dest: Uri): String =
        runCatching { files.describe(dest).displayName }.getOrNull() ?: "el PDF nuevo"

    override fun onCleared() {
        runCatching { doc?.close() }
    }

    companion object {
        /** Rangos de Dividir: por texto ("1-3, 5") o cada N páginas. */
        fun splitRanges(byEvery: Boolean, text: String, every: String, pageCount: Int): PageRanges.Parsed =
            if (byEvery) {
                val n = every.toIntOrNull()
                when {
                    n == null || n < 1 -> PageRanges.Parsed.Error("Escribe cada cuántas páginas cortar.")
                    n >= pageCount -> PageRanges.Parsed.Error("El documento tiene ${LibraryFormat.pages(pageCount)}: elige un número menor.")
                    else -> PageRanges.Parsed.Ok(PageRanges.everyN(n, pageCount))
                }
            } else {
                PageRanges.parse(text, pageCount)
            }
    }
}
