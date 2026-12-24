package pe.blesscker.lector

import android.app.Application
import android.content.Context
import pe.blesscker.lector.core.files.FileAccess
import pe.blesscker.lector.core.pdf.PdfEngine
import pe.blesscker.lector.core.pdf.androidx.AndroidxPdfEngine
import pe.blesscker.lector.data.ReaderPrefs
import pe.blesscker.lector.data.library.LibraryDb
import pe.blesscker.lector.data.library.LibraryRepository
import pe.blesscker.lector.core.files.FolderBrowser

import pe.blesscker.lector.core.pdf.pdfbox.DisplayCopies
import pe.blesscker.lector.core.pdf.pdfbox.PdfBoxAnnotations
import pe.blesscker.lector.core.pdf.pdfbox.PdfBoxSigning
import pe.blesscker.lector.data.signatures.SignatureStore
import pe.blesscker.lector.core.pdf.pdfbox.PdfBoxTools
import pe.blesscker.lector.core.tools.PageExport
import pe.blesscker.lector.core.tools.ToolJobs

/** Inyección manual: un contenedor con las piezas compartidas de la app. */
class AppContainer(context: Context) {
    val files = FileAccess(context)
    val pdfEngine: PdfEngine = AndroidxPdfEngine(context)
    val readerPrefs = ReaderPrefs(context)
    private val db = LibraryDb.create(context)
    val library = LibraryRepository(context, db.dao())
    val folders = FolderBrowser(context)
    val pdfAnnotations = PdfBoxAnnotations(context)
    val displayCopies = DisplayCopies(context)
    val pdfSigning = PdfBoxSigning(context, pdfAnnotations)
    val signatures = SignatureStore(context)
    val pdfTools = PdfBoxTools(context)
    val pageExport = PageExport(context, pdfEngine)
    val toolJobs = ToolJobs()
    val canvasImages = pe.blesscker.lector.core.canvas.CanvasImages(context)
    val canvasWriter = pe.blesscker.lector.core.canvas.CanvasPdfWriter(context)
    /** Imágenes que esperan abrirse en el lienzo (de Herramientas, del visor o del escáner). */
    val canvasInbox = pe.blesscker.lector.ui.canvas.CanvasInbox()
    val scanProcessor = pe.blesscker.lector.core.scan.ScanProcessor(context)
    val readingPrefs = pe.blesscker.lector.data.ReadingPrefs(context)
    val pdfText = pe.blesscker.lector.core.pdf.pdfbox.PdfBoxText(context)
    /** Sesión de lectura en voz alta (una a la vez), compartida por la pantalla y la notificación. */
    val readAloud = pe.blesscker.lector.core.voice.ReadAloud(context, pdfText, readingPrefs)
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
