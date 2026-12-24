package pe.blesscker.lector.core.files

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.widget.Toast
import java.io.FileOutputStream

/**
 * Imprimir con el servicio de impresión del sistema. Se le pasa el PDF tal cual: el sistema
 * muestra la vista previa y elige la impresora; la app no se conecta a nada.
 */
object PdfPrinting {
    fun print(context: Context, uri: Uri, title: String) {
        val manager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (manager == null) {
            Toast.makeText(context, "Este teléfono no tiene servicio de impresión.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            manager.print(title, Adapter(context.applicationContext, uri, title), PrintAttributes.Builder().build())
        } catch (e: Exception) {
            Toast.makeText(context, "No se pudo abrir la impresión.", Toast.LENGTH_SHORT).show()
        }
    }

    private class Adapter(private val context: Context, private val uri: Uri, private val title: String) : PrintDocumentAdapter() {
        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?,
        ) {
            if (cancellationSignal?.isCanceled == true) { callback.onLayoutCancelled(); return }
            val name = if (title.endsWith(".pdf", ignoreCase = true)) title else "$title.pdf"
            val info = PrintDocumentInfo.Builder(name)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                .build()
            callback.onLayoutFinished(info, oldAttributes != newAttributes)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback,
        ) {
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destination.fileDescriptor).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            if (cancellationSignal?.isCanceled == true) { callback.onWriteCancelled(); return }
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                        }
                    }
                } ?: run { callback.onWriteFailed("No se pudo leer el PDF."); return }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback.onWriteFailed("No se pudo leer el PDF.")
            }
        }
    }
}
