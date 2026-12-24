package pe.blesscker.lector.core.tools

import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.blesscker.lector.core.pdf.PdfPasswordRequiredException
import pe.blesscker.lector.core.pdf.pdfbox.ToolRefusedException
import java.io.FileNotFoundException

/** Lo que dejó un trabajo terminado. */
data class ToolOutcome(
    val message: String,
    /** PDF que se puede abrir al terminar ("Abrir"). */
    val open: Uri? = null,
)

sealed interface ToolJobState {
    val title: String

    data class Running(override val title: String, val progress: Float) : ToolJobState
    data class Done(override val title: String, val outcome: ToolOutcome) : ToolJobState
    data class Failed(override val title: String, val message: String) : ToolJobState
}

/**
 * Corre las herramientas en segundo plano, una a la vez, fuera de las pantallas: si sales de la
 * pantalla, el trabajo sigue. La app muestra el progreso y deja cancelar.
 */
class ToolJobs(private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)) {
    private val _state = MutableStateFlow<ToolJobState?>(null)
    val state: StateFlow<ToolJobState?> = _state.asStateFlow()
    private var job: Job? = null

    val busy: Boolean get() = _state.value is ToolJobState.Running

    /** Empieza [work]; devuelve false si ya hay otro en marcha. */
    fun start(title: String, work: suspend (progress: (Float) -> Unit) -> ToolOutcome): Boolean {
        if (busy) return false
        _state.value = ToolJobState.Running(title, 0f)
        job = scope.launch {
            val result = try {
                ToolJobState.Done(title, work { p ->
                    _state.update { s -> if (s is ToolJobState.Running) s.copy(progress = p.coerceIn(0f, 1f)) else s }
                })
            } catch (e: CancellationException) {
                null
            } catch (e: Throwable) {
                // Solo al logcat del propio teléfono (nada sale del dispositivo).
                runCatching { android.util.Log.w("Lector", "Falló «$title»", e) }
                ToolJobState.Failed(title, messageFor(e))
            }
            _state.value = result
        }
        return true
    }

    fun cancel() {
        job?.cancel()
        _state.value = null
    }

    /** Cierra el aviso de "terminado" o "falló". */
    fun dismiss() {
        if (!busy) _state.value = null
    }

    companion object {
        fun messageFor(e: Throwable): String = when (e) {
            is ToolRefusedException -> e.message.orEmpty()
            is PdfPasswordRequiredException -> "Ese PDF tiene contraseña. Vuelve a elegirlo y escríbela."
            is FileNotFoundException -> "No se encontró el archivo o ya no hay permiso para leerlo."
            is SecurityException -> "No hay permiso para leer o escribir ese archivo. Elígelo de nuevo."
            is OutOfMemoryError -> "El archivo es demasiado grande para la memoria del teléfono."
            is IllegalArgumentException, is IllegalStateException -> e.message ?: "No se pudo terminar."
            else -> "No se pudo terminar: el archivo puede estar dañado."
        }
    }
}
