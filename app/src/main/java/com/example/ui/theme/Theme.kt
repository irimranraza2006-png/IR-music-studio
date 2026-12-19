package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val StudioDarkColorScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF14316B),
    onPrimaryContainer = Color(0xFFD6E6FF),
    secondary = StudioCyan,
    onSecondary = Color(0xFF041C24),
    secondaryContainer = Color(0xFF0C3644),
    onSecondaryContainer = Color(0xFFA5F3FC),
    tertiary = StudioPurple,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF2D1E57),
    onTertiaryContainer = Color(0xFFEDE9FE),
    background = StudioNavyDeep,
    onBackground = TextPrimaryDark,
    surface = StudioNavySurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = StudioNavyElevated,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = StudioNavyDeep,
    surfaceContainerLow = StudioNavySurface,
    surfaceContainer = StudioNavyElevated,
    surfaceContainerHigh = StudioNavyCard,
    surfaceContainerHighest = Color(0xFF1E2D4F),
    outline = StudioBorderDark,
    outlineVariant = Color(0xFF1A2640),
    error = StudioError,
    onError = Color.White
)

private val StudioLightColorScheme = lightColorScheme(
    primary = ElectricBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF0B2559),
    secondary = Color(0xFF0891B2),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFFAFE),
    onSecondaryContainer = Color(0xFF083344),
    tertiary = Color(0xFF7C3AED),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFEDE9FE),
    onTertiaryContainer = Color(0xFF2E1065),
    background = LightBackground,
    onBackground = TextPrimaryLight,
    surface = LightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = Color(0xFFF8FAFF),
    surfaceContainer = LightSurfaceVariant,
    surfaceContainerHigh = Color(0xFFDFE9F8),
    surfaceContainerHighest = Color(0xFFD2E0F5),
    outline = LightBorder,
    outlineVariant = Color(0xFFE2E8F0),
    error = StudioError,
    onError = Color.White
)

val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun IRMusicStudioTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) StudioDarkColorScheme else StudioLightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = StudioTypography,
        shapes = StudioShapes,
        content = content
    )
}
