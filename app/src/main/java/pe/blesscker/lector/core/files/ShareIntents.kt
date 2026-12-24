package pe.blesscker.lector.core.files

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Compartir con el selector de Android. Solo se presta permiso de lectura a la app que elija el usuario. */
object ShareIntents {
    fun share(context: Context, uri: Uri, mimeType: String?, title: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType ?: "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(title, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(Intent.createChooser(send, "Compartir «$title»")) }
            .onFailure { Toast.makeText(context, "No hay apps para compartir este archivo.", Toast.LENGTH_LONG).show() }
    }
}
