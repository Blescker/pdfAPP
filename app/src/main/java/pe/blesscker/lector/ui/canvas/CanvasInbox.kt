package pe.blesscker.lector.ui.canvas

import android.net.Uri
import pe.blesscker.lector.core.canvas.Sheet

/**
 * Lo que se le pasa al lienzo al abrirlo. Una lista de URI no cabe bien en una ruta de
 * navegación, así que queda aquí hasta que el lienzo la toma (una sola vez).
 */
class CanvasInbox {
    data class Request(val uris: List<Uri>, val sheet: Sheet?, val title: String, val angle: Float = 0f)

    private var pending: Request? = null

    fun put(uris: List<Uri>, sheet: Sheet? = null, title: String = "Imágenes", angle: Float = 0f) {
        pending = Request(uris, sheet, title, angle)
    }

    fun take(): Request = pending.also { pending = null } ?: Request(emptyList(), null, "Imágenes")
}
