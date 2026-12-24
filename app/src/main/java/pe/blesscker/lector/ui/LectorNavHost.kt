package pe.blesscker.lector.ui

import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.flow.Flow
import pe.blesscker.lector.appContainer
import pe.blesscker.lector.core.files.DocumentKind
import pe.blesscker.lector.ui.home.HomeScreen
import pe.blesscker.lector.ui.image.ImageViewerScreen
import pe.blesscker.lector.ui.reader.ReaderScreen

object Routes {
    const val HOME = "home"
    const val READER = "reader?uri={uri}"
    const val IMAGE = "image?uri={uri}"
    fun reader(uri: Uri) = "reader?uri=" + Uri.encode(uri.toString())
    fun image(uri: Uri) = "image?uri=" + Uri.encode(uri.toString())
}

@Composable
fun LectorNavHost(incoming: Flow<Uri>) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val files = context.appContainer.files

    // Abre un archivo según su tipo. Para los que vienen de "Abrir con" no hay permiso persistente:
    // se lee mientras la app tenga la concesión temporal.
    suspend fun open(uri: Uri, persist: Boolean) {
        if (persist) files.persistReadPermission(uri)
        val info = runCatching { files.describe(uri) }.getOrNull()
        when (info?.kind) {
            DocumentKind.PDF -> nav.openSingle(Routes.reader(uri))
            DocumentKind.IMAGE -> nav.openSingle(Routes.image(uri))
            else -> Toast.makeText(context, "Ese tipo de archivo aún no se puede abrir.", Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(incoming) {
        incoming.collect { open(it, persist = false) }
    }

    NavHost(navController = nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(onOpen = { uri -> open(uri, persist = true) })
        }
        composable(
            Routes.READER,
            arguments = listOf(navArgument("uri") { type = NavType.StringType }),
        ) { entry ->
            val uri = Uri.parse(entry.arguments?.getString("uri").orEmpty())
            ReaderScreen(uri = uri, onBack = { nav.popBackStack() })
        }
        composable(
            Routes.IMAGE,
            arguments = listOf(navArgument("uri") { type = NavType.StringType }),
        ) { entry ->
            val uri = Uri.parse(entry.arguments?.getString("uri").orEmpty())
            ImageViewerScreen(uri = uri, onBack = { nav.popBackStack() }, onOpenPdf = { nav.openSingle(Routes.reader(it)) })
        }
    }
}

/** Abre un documento dejando solo el inicio detrás (no se apilan lectores). */
private fun NavHostController.openSingle(route: String) {
    navigate(route) {
        popUpTo(Routes.HOME)
        launchSingleTop = true
    }
}
