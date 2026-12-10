package ec.edu.yachaytech.arm4dof.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Paleta "Quantum State" de toda la app. Cambia aquí un color y cambia en todas las pantallas.
 * Los 4 colores base: morado #4C1D95, turquesa #2DD4BF, lima #BEF264, casi negro #030712.
 */
object Q {
    val Purple = Color(0xFF4C1D95)
    val Teal = Color(0xFF2DD4BF)
    val Lime = Color(0xFFBEF264)
    val Ink = Color(0xFF030712)

    // Derivados (mismo tono) para que se lea bien sobre fondo oscuro
    val PurpleLight = Color(0xFFA78BFA)   // líneas y texto morado legible
    val Surface = Color(0xFF0B0F1E)       // tarjetas
    val SurfaceHigh = Color(0xFF1A1236)   // barras, chips, fondos de gráficos
    val Text = Color(0xFFF1F5F9)
    val Muted = Color(0xFF64748B)
    val Danger = Color(0xFFF43F5E)        // STOP y errores: se mantiene rojo por seguridad
    val DangerDark = Color(0xFF7F1D1D)
}

private val Colors = darkColorScheme(
    primary = Q.Teal, onPrimary = Q.Ink,
    primaryContainer = Q.Purple, onPrimaryContainer = Q.Text,
    secondary = Q.Lime, onSecondary = Q.Ink,
    secondaryContainer = Q.Purple, onSecondaryContainer = Q.Lime,
    tertiary = Q.PurpleLight, onTertiary = Q.Ink,
    background = Q.Ink, onBackground = Q.Text,
    surface = Q.Ink, onSurface = Q.Text,
    surfaceVariant = Q.SurfaceHigh, onSurfaceVariant = Color(0xFFCBD5E1),
    surfaceContainer = Q.Surface, surfaceContainerLow = Q.Surface, surfaceContainerHigh = Q.SurfaceHigh,
    surfaceContainerHighest = Q.SurfaceHigh, surfaceContainerLowest = Q.Ink,
    outline = Q.PurpleLight.copy(alpha = 0.6f), outlineVariant = Q.Purple,
    error = Q.Danger, onError = Color.White,
)

/** Textos un poco más grandes que el estándar para leer bien en el celular. */
private val Type = Typography().let { t ->
    t.copy(
        titleLarge = t.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
        titleMedium = t.titleMedium.copy(fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Q.Lime),
        bodyLarge = t.bodyLarge.copy(fontSize = 17.sp),
        bodyMedium = t.bodyMedium.copy(fontSize = 16.sp),
        bodySmall = t.bodySmall.copy(fontSize = 14.sp),
        labelLarge = t.labelLarge.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
        labelMedium = t.labelMedium.copy(fontSize = 14.sp),
        labelSmall = t.labelSmall.copy(fontSize = 13.sp),
    )
}

@Composable
fun ArmTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = Colors, typography = Type, content = content)

val MonoStyle = TextStyle(fontWeight = FontWeight.Bold)
