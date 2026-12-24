package pe.blesscker.lector

import android.app.Application
import android.content.Context
import pe.blesscker.lector.core.files.FileAccess
import pe.blesscker.lector.core.image.ImageToPdf
import pe.blesscker.lector.core.pdf.PdfEngine
import pe.blesscker.lector.core.pdf.androidx.AndroidxPdfEngine
import pe.blesscker.lector.data.ReaderPrefs

/** Inyección manual: un contenedor con las piezas compartidas de la app. */
class AppContainer(context: Context) {
    val files = FileAccess(context)
    val pdfEngine: PdfEngine = AndroidxPdfEngine(context)
    val readerPrefs = ReaderPrefs(context)
    val imageToPdf = ImageToPdf(context)
}

class LectorApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

val Context.appContainer: AppContainer get() = (applicationContext as LectorApp).container
