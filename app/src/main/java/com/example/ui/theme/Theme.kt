package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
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
import com.example.domain.model.ThemePreference

private val DarkStudioColorScheme = darkColorScheme(
    primary = StudioCyan,
    onPrimary = StudioOnCyan,
    primaryContainer = StudioCyanContainer,
    onPrimaryContainer = StudioOnCyanContainer,
    secondary = StudioCoral,
    onSecondary = Color.White,
    secondaryContainer = StudioCoralContainer,
    onSecondaryContainer = StudioOnCoralContainer,
    tertiary = StudioEmerald,
    onTertiary = Color(0xFF022C22),
    tertiaryContainer = StudioEmeraldContainer,
    onTertiaryContainer = StudioOnEmeraldContainer,
    background = ObsidianBackground,
    onBackground = InkLightPrimary,
    surface = ObsidianSurface,
    onSurface = InkLightPrimary,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = InkLightSecondary,
    surfaceContainerLowest = ObsidianBackground,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceElevated,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    surfaceContainerHighest = Color(0xFF2B354C),
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineVariant,
    error = StudioError,
    onError = Color(0xFF4C0519),
    errorContainer = StudioErrorContainer,
    onErrorContainer = StudioOnErrorContainer
)

private val LightStudioColorScheme = lightColorScheme(
    primary = DaylightPrimary,
    onPrimary = Color.White,
    primaryContainer = DaylightPrimaryContainer,
    onPrimaryContainer = DaylightOnPrimaryContainer,
    secondary = DaylightSecondary,
    onSecondary = Color.White,
    secondaryContainer = DaylightSecondaryContainer,
    onSecondaryContainer = DaylightOnSecondaryContainer,
    tertiary = DaylightTertiary,
    onTertiary = Color.White,
    tertiaryContainer = DaylightTertiaryContainer,
    onTertiaryContainer = DaylightOnTertiaryContainer,
    background = DaylightBackground,
    onBackground = InkDarkPrimary,
    surface = DaylightSurface,
    onSurface = InkDarkPrimary,
    surfaceVariant = DaylightSurfaceElevated,
    onSurfaceVariant = InkDarkSecondary,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = DaylightBackground,
    surfaceContainer = DaylightSurfaceElevated,
    surfaceContainerHigh = DaylightSurfaceHighest,
    surfaceContainerHighest = Color(0xFFCFD9E8),
    outline = DaylightOutline,
    outlineVariant = DaylightOutlineVariant,
    error = Color(0xFFE11D48),
    onError = Color.White,
    errorContainer = Color(0xFFFFE4E6),
    onErrorContainer = Color(0xFF881337)
)

val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun VideoMergerTheme(
    themePreference: ThemePreference = ThemePreference.DARK,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (themePreference) {
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }

    val colorScheme = if (useDarkTheme) DarkStudioColorScheme else LightStudioColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !useDarkTheme
                    isAppearanceLightNavigationBars = !useDarkTheme
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = VideoMergerTypography,
        shapes = StudioShapes,
        content = content
    )
}
