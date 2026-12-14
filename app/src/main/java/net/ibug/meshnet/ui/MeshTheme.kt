package net.ibug.meshnet.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import net.ibug.meshnet.R

// 对应桌面端 desktop.css。secondary 表示直连，tertiary 表示中继或等待。
@Composable
internal fun MeshTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val background = colorResource(R.color.mesh_background)
    val ink = if (dark) Color(0xFFF0F5FF) else Color(0xFF112041)
    val panel = if (dark) Color(0xFF172237) else Color.White
    val accent = if (dark) Color(0xFF90B3FF) else colorResource(R.color.mesh_blue)
    val direct = if (dark) Color(0xFF54D9B3) else Color(0xFF087D60)
    val relay = if (dark) Color(0xFFFFBF66) else Color(0xFF995603)
    val danger = if (dark) Color(0xFFFF8F9D) else Color(0xFFBF2D40)
    MaterialTheme(
        colorScheme = base.copy(
            primary = accent,
            onPrimary = if (dark) background else Color.White,
            primaryContainer = if (dark) Color(0xFF213456) else Color(0xFFEDF3FF),
            onPrimaryContainer = accent,
            secondary = direct,
            secondaryContainer = if (dark) Color(0xFF123E3D) else Color(0xFFE2F8EF),
            onSecondaryContainer = direct,
            tertiary = relay,
            tertiaryContainer = if (dark) Color(0xFF453625) else Color(0xFFFFF3DD),
            onTertiaryContainer = relay,
            error = danger,
            errorContainer = if (dark) Color(0xFF462936) else Color(0xFFFFF0F1),
            onErrorContainer = danger,
            background = background,
            onBackground = ink,
            surface = panel,
            onSurface = ink,
            surfaceContainerHigh = panel,
            surfaceContainerHighest = if (dark) Color(0xFF324362) else Color(0xFFDCE4F1),
            onSurfaceVariant = if (dark) Color(0xFF9AACCC) else Color(0xFF60708C),
            outline = if (dark) Color(0xFF9AACCC) else Color(0xFF60708C),
            outlineVariant = if (dark) Color(0xFF273652) else Color(0xFFE9EEF7),
            surfaceTint = accent,
        ),
        content = content,
    )
}
