package pe.blesscker.lector.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import pe.blesscker.lector.core.pdf.PageColor
import pe.blesscker.lector.core.pdf.ScrollMode
import pe.blesscker.lector.data.AppTheme
import pe.blesscker.lector.ui.icons.LectorIcons
import pe.blesscker.lector.ui.theme.LectorTheme

/** Panel "Apariencia": tema de la app, color de la página y vista. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSheet(
    appTheme: AppTheme,
    pageColor: PageColor,
    scrollMode: ScrollMode,
    onAppTheme: (AppTheme) -> Unit,
    onPageColor: (PageColor) -> Unit,
    onScrollMode: (ScrollMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LectorTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
    ) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("Apariencia", style = MaterialTheme.typography.titleLarge, color = c.text)

            Section("Color de la página")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PageColor.entries.forEach { color ->
                    ChoiceCard(color == pageColor, { onPageColor(color) }, Modifier.weight(1f)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            PageSwatch(color)
                            Spacer(Modifier.height(6.dp))
                            Text(color.label, style = MaterialTheme.typography.labelMedium, color = c.text)
                        }
                    }
                }
            }

            Section("Vista")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ScrollMode.entries.forEach { mode ->
                    ChoiceCard(mode == scrollMode, { onScrollMode(mode) }, Modifier.weight(1f)) {
                        IconLabel(
                            if (mode == ScrollMode.CONTINUOUS) LectorIcons.Continuous else LectorIcons.SinglePage,
                            mode.label,
                        )
                    }
                }
            }

            Section("Tema de la app")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppTheme.entries.forEach { theme ->
                    ChoiceCard(theme == appTheme, { onAppTheme(theme) }, Modifier.weight(1f)) {
                        IconLabel(
                            when (theme) {
                                AppTheme.SYSTEM -> LectorIcons.Appearance
                                AppTheme.LIGHT -> LectorIcons.Sun
                                AppTheme.DARK -> LectorIcons.Moon
                            },
                            when (theme) {
                                AppTheme.SYSTEM -> "Sistema"
                                AppTheme.LIGHT -> "Claro"
                                AppTheme.DARK -> "Oscuro"
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(text: String) {
    Spacer(Modifier.height(18.dp))
    Text(text, style = MaterialTheme.typography.labelMedium, color = LectorTheme.colors.textMuted)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun IconLabel(icon: ImageVector, label: String) {
    val c = LectorTheme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = c.text, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.text)
    }
}

/** Mini hoja con líneas de texto en los colores de cada modo. */
@Composable
private fun PageSwatch(color: PageColor) {
    val (paper, ink) = when (color) {
        PageColor.NORMAL -> Color.White to Color(0xFF1B1C1E)
        PageColor.SEPIA -> Color(0xFFF4ECD8) to Color(0xFF3B2F20)
        PageColor.NIGHT -> Color(0xFF2A2C30) to Color(0xFFECECEC)
    }
    Box(
        Modifier
            .size(width = 40.dp, height = 52.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(paper)
            .border(1.dp, LectorTheme.colors.line, RoundedCornerShape(6.dp))
            .padding(7.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf(1f, 0.8f, 1f, 0.6f).forEach { w ->
                Box(Modifier.fillMaxWidth(w).height(3.dp).clip(RoundedCornerShape(2.dp)).background(ink))
            }
        }
    }
}
