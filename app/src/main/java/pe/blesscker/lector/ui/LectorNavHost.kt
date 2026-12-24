package pe.blesscker.lector.ui

import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import pe.blesscker.lector.core.canvas.Paper
import pe.blesscker.lector.core.canvas.Sheet
import pe.blesscker.lector.ui.canvas.CanvasScreen
import pe.blesscker.lector.ui.scan.ScanScreen
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import pe.blesscker.lector.appContainer
import pe.blesscker.lector.core.files.DocumentKind
import pe.blesscker.lector.ui.home.FolderScreen
import pe.blesscker.lector.ui.home.HomeScreen
import pe.blesscker.lector.ui.image.ImageViewerScreen
import pe.blesscker.lector.ui.reader.ReaderScreen
import pe.blesscker.lector.ui.settings.SettingsScreen
import pe.blesscker.lector.ui.text.TextViewerScreen
import pe.blesscker.lector.ui.tools.MergeScreen
import pe.blesscker.lector.ui.tools.PdfToolScreen
import pe.blesscker.lector.ui.tools.ToolJobHost
import pe.blesscker.lector.ui.tools.ToolMode
import pe.blesscker.lector.ui.office.OfficeScreen
import pe.blesscker.lector.ui.tools.ToolsScreen
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier

object Routes {
    const val HOME = "home"
    const val READER = "reader?uri={uri}"
    const val IMAGE = "image?uri={uri}"
    const val TEXT = "text?uri={uri}"
    const val OFFICE = "office?uri={uri}"
    const val FOLDER = "folder?tree={tree}&name={name}"
    const val SETTINGS = "settings"
    const val TOOLS = "tools"
    const val MERGE = "tools/merge"
    const val TOOL = "tool?mode={mode}&uri={uri}&page={page}"
    const val CANVAS = "canvas"
    const val SCAN = "scan"
    fun tool(mode: ToolMode, uri: Uri, page: Int = -1) =
        "tool?mode=${mode.name}&uri=" + Uri.encode(uri.toString()) + "&page=$page"
    fun reader(uri: Uri) = "reader?uri=" + Uri.encode(uri.toString())
    fun image(uri: Uri) = "image?uri=" + Uri.encode(uri.toString())
    fun text(uri: Uri) = "text?uri=" + Uri.encode(uri.toString())
    fun office(uri: Uri) = "office?uri=" + Uri.encode(uri.toString())
    fun folder(tree: String, name: String) = "folder?tree=" + Uri.encode(tree) + "&name=" + Uri.encode(name)
}

@Composable
fun LectorNavHost(incoming: Flow<Uri>) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val c = context.appContainer
    val scope = rememberCoroutineScope()

    /**
     * Abre un archivo según su tipo y lo anota en Recientes si se podrá volver a abrir después:
     * con permiso persistente (selector de Android) o dentro de una carpeta elegida. Lo que llega por
     * "Abrir con" desde otra app suele traer solo un permiso temporal: se lee, pero no se anota.
     * Devuelve false si no se pudo leer.
     */
    suspend fun open(uri: Uri): Boolean {
        val persisted = c.files.persistReadPermission(uri)
        val info = runCatching { c.files.describe(uri) }.getOrNull() ?: return false
        val keep = persisted || runCatching { DocumentsContract.isTreeUri(uri) }.getOrDefault(false)
        if (keep && info.kind != DocumentKind.UNKNOWN) {
            runCatching { c.library.recordOpened(info) }
            if (info.kind == DocumentKind.IMAGE) scope.launch { c.library.ensureImageThumb(uri) }
        }
        when (info.kind) {
            DocumentKind.PDF -> nav.openSingle(Routes.reader(uri))
            DocumentKind.IMAGE -> nav.openSingle(Routes.image(uri))
            DocumentKind.TEXT -> nav.openSingle(Routes.text(uri))
            DocumentKind.OFFICE -> nav.openSingle(Routes.office(uri))
            DocumentKind.UNKNOWN -> Toast.makeText(
                context,
                "Ese tipo de archivo no se puede abrir. Lector abre PDF, imágenes, TXT, Word (.docx), Excel (.xlsx) y OpenDocument (.odt, .ods).",
                Toast.LENGTH_LONG,
            ).show()
        }
        return true
    }

    LaunchedEffect(incoming) {
        incoming.collect { uri ->
            if (!open(uri)) Toast.makeText(context, "No se pudo leer el archivo.", Toast.LENGTH_LONG).show()
        }
    }

    val uriArg = listOf(navArgument("uri") { type = NavType.StringType })

    Box(Modifier.fillMaxSize()) {
    NavHost(navController = nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                onOpen = ::open,
                onOpenFolder = { nav.navigate(Routes.folder(it.treeUri, it.name)) { launchSingleTop = true } },
                onSettings = { nav.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                onTools = { nav.navigate(Routes.TOOLS) { launchSingleTop = true } },
            )
        }
        composable(Routes.TOOLS) {
            ToolsScreen(
                onBack = { nav.popBackStack() },
                onMerge = { nav.navigate(Routes.MERGE) { launchSingleTop = true } },
                onTool = { mode, uri -> nav.navigate(Routes.tool(mode, uri)) { launchSingleTop = true } },
                onImages = { uris ->
                    c.canvasInbox.put(uris)
                    nav.navigate(Routes.CANVAS) { launchSingleTop = true }
                },
                onScan = { nav.navigate(Routes.SCAN) { launchSingleTop = true } },
            )
        }
        composable(Routes.CANVAS) {
            val req = remember { c.canvasInbox.take() }
            val title = rememberSaveable { req.title }
            CanvasScreen(req.uris, req.sheet, req.angle, title, onBack = { nav.popBackStack() })
        }
        composable(Routes.SCAN) {
            ScanScreen(
                onBack = { nav.popBackStack() },
                onDone = { pages ->
                    c.canvasInbox.put(pages, Sheet(Paper.FIT), title = "Escaneo")
                    nav.navigate(Routes.CANVAS) { popUpTo(Routes.SCAN) { inclusive = true } }
                },
            )
        }
        composable(Routes.MERGE) {
            MergeScreen(onBack = { nav.popBackStack() })
        }
        composable(
            Routes.TOOL,
            arguments = listOf(
                navArgument("mode") { type = NavType.StringType },
                navArgument("uri") { type = NavType.StringType },
                navArgument("page") { type = NavType.IntType; defaultValue = -1 },
            ),
        ) { entry ->
            val mode = runCatching { ToolMode.valueOf(entry.arguments?.getString("mode").orEmpty()) }.getOrDefault(ToolMode.EXPORT)
            val uri = Uri.parse(entry.arguments?.getString("uri").orEmpty())
            val page = entry.arguments?.getInt("page") ?: -1
            PdfToolScreen(uri = uri, mode = mode, currentPage = page, onBack = { nav.popBackStack() })
        }
        composable(
            Routes.FOLDER,
            arguments = listOf(
                navArgument("tree") { type = NavType.StringType },
                navArgument("name") { type = NavType.StringType },
            ),
        ) { entry ->
            val tree = Uri.parse(entry.arguments?.getString("tree").orEmpty())
            val name = entry.arguments?.getString("name").orEmpty()
            FolderScreen(tree = tree, name = name, onBack = { nav.popBackStack() }, onOpen = ::open)
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(onBack = { nav.popBackStack() })
        }
        composable(Routes.READER, arguments = uriArg) { entry ->
            val uri = Uri.parse(entry.arguments?.getString("uri").orEmpty())
            ReaderScreen(
                uri = uri,
                onBack = { nav.popBackStack() },
                onOpenDocument = { scope.launch { open(it) } },
                onExportImages = { page -> nav.navigate(Routes.tool(ToolMode.EXPORT, uri, page)) { launchSingleTop = true } },
            )
        }
        composable(Routes.IMAGE, arguments = uriArg) { entry ->
            val uri = Uri.parse(entry.arguments?.getString("uri").orEmpty())
            ImageViewerScreen(uri = uri, onBack = { nav.popBackStack() }, onToCanvas = { u, rotation ->
                c.canvasInbox.put(listOf(u), angle = rotation.toFloat())
                nav.navigate(Routes.CANVAS) { launchSingleTop = true }
            })
        }
        composable(Routes.TEXT, arguments = uriArg) { entry ->
            val uri = Uri.parse(entry.arguments?.getString("uri").orEmpty())
            TextViewerScreen(uri = uri, onBack = { nav.popBackStack() })
        }
        composable(Routes.OFFICE, arguments = uriArg) { entry ->
            val uri = Uri.parse(entry.arguments?.getString("uri").orEmpty())
            OfficeScreen(uri = uri, onBack = { nav.popBackStack() })
        }
    }
    // Progreso de Herramientas encima de todo: el trabajo sigue aunque se cambie de pantalla.
    ToolJobHost(c.toolJobs, onOpen = { scope.launch { open(it) } })
    }
}

/**
 * Abre un visor dejando detrás solo el inicio, o la carpeta si se abrió desde una (así "atrás"
 * vuelve a la carpeta). Los visores no se apilan.
 */
private fun NavHostController.openSingle(route: String) {
    val fromFolder = currentDestination?.route == Routes.FOLDER
    navigate(route) {
        if (!fromFolder) popUpTo(Routes.HOME)
        launchSingleTop = true
    }
}
