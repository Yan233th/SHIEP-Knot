package io.github.yan233th.shiepknot.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Product palette inspired by calm store-style UIs (cool blue brand, soft gray
 * surfaces, restrained chroma). Values approximate APKCube's oklch tokens in sRGB.
 * Dynamic wallpaper colors are intentionally off so the shell stays consistent.
 */
private val Brand = Color(0xFF3B6CE0)
private val BrandStrong = Color(0xFF2F5BC4)
private val BrandSoft = Color(0xFF6B8CFF)

private val SeedLight = lightColorScheme(
    primary = Brand,
    onPrimary = Color(0xFFF7F8FA),
    primaryContainer = Color(0xFFDCE6FF),
    onPrimaryContainer = Color(0xFF0F1E4A),
    secondary = Color(0xFF5A6270),
    onSecondary = Color(0xFFF7F8FA),
    secondaryContainer = Color(0xFFE8EBF0),
    onSecondaryContainer = Color(0xFF1C2230),
    tertiary = Color(0xFF6B5B95),
    onTertiary = Color(0xFFF7F8FA),
    tertiaryContainer = Color(0xFFEDE7FF),
    onTertiaryContainer = Color(0xFF24183F),
    error = Color(0xFFC62828),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFE8E6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF7F8FA),
    onBackground = Color(0xFF2A2F3A),
    surface = Color(0xFFF7F8FA),
    onSurface = Color(0xFF2A2F3A),
    surfaceVariant = Color(0xFFE8EBF0),
    onSurfaceVariant = Color(0xFF5A6270),
    outline = Color(0xFF8B93A1),
    outlineVariant = Color(0xFFD5DAE2),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F5F8),
    surfaceContainer = Color(0xFFEEF1F5),
    surfaceContainerHigh = Color(0xFFE8EBF0),
    surfaceContainerHighest = Color(0xFFE2E5EA),
    inverseSurface = Color(0xFF2A2F3A),
    inverseOnSurface = Color(0xFFF0F2F5),
    inversePrimary = BrandSoft,
)

private val SeedDark = darkColorScheme(
    primary = BrandSoft,
    onPrimary = Color(0xFF0E1528),
    primaryContainer = Color(0xFF243B7A),
    onPrimaryContainer = Color(0xFFDCE6FF),
    secondary = Color(0xFFB0B7C3),
    onSecondary = Color(0xFF1A1D24),
    secondaryContainer = Color(0xFF2C313C),
    onSecondaryContainer = Color(0xFFE2E5EA),
    tertiary = Color(0xFFC4B5FD),
    onTertiary = Color(0xFF1A1D24),
    tertiaryContainer = Color(0xFF3B3360),
    onTertiaryContainer = Color(0xFFEDE7FF),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF12151B),
    onBackground = Color(0xFFE8EBF0),
    surface = Color(0xFF12151B),
    onSurface = Color(0xFFE8EBF0),
    surfaceVariant = Color(0xFF2C313C),
    onSurfaceVariant = Color(0xFFB0B7C3),
    outline = Color(0xFF8B93A1),
    outlineVariant = Color(0xFF3A404C),
    surfaceContainerLowest = Color(0xFF0C0E12),
    surfaceContainerLow = Color(0xFF181B22),
    surfaceContainer = Color(0xFF1C2028),
    surfaceContainerHigh = Color(0xFF252A34),
    surfaceContainerHighest = Color(0xFF2F3540),
    inverseSurface = Color(0xFFE8EBF0),
    inverseOnSurface = Color(0xFF2A2F3A),
    inversePrimary = Brand,
)

@Composable
fun ShiepKnotTheme(
    content: @Composable () -> Unit,
) {
    val darkTheme = isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = if (darkTheme) SeedDark else SeedLight,
        typography = ShiepKnotTypography,
        content = content,
    )
}
