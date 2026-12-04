package com.pixmori.litepix.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class DarkroomColors(
    val amber: Color,
    val amberTint: Color,
    val action: Color,
    val onAction: Color,
    val accentInk: Color,
    val emerald: Color,
    val emeraldTint: Color,
    val alert: Color,
    val alertTint: Color,
    val hairline: Color,
    val hairlineStrong: Color,
    val topSheen: Color
)

private val DarkDarkroomColors = DarkroomColors(
    amber = OpticalAmberDark,
    amberTint = OpticalAmberDark.copy(alpha = 0.14f),
    action = OpticalAmberDark,
    onAction = ObsidianInk,
    accentInk = OpticalAmberDark,
    emerald = StudioEmeraldDark,
    emeraldTint = StudioEmeraldDark.copy(alpha = 0.14f),
    alert = PrivacyAlertDark,
    alertTint = PrivacyAlertDark.copy(alpha = 0.13f),
    hairline = Color.White.copy(alpha = 0.08f),
    hairlineStrong = Color.White.copy(alpha = 0.16f),
    topSheen = Color.White.copy(alpha = 0.06f)
)

private val LightDarkroomColors = DarkroomColors(
    amber = OpticalAmberLight,
    amberTint = OpticalAmberLight.copy(alpha = 0.10f),
    action = OpticalAmberDark,
    onAction = ObsidianInk,
    accentInk = Color(0xFF805000),
    emerald = StudioEmeraldLight,
    emeraldTint = StudioEmeraldLight.copy(alpha = 0.10f),
    alert = PrivacyAlertLight,
    alertTint = PrivacyAlertLight.copy(alpha = 0.09f),
    hairline = ObsidianInk.copy(alpha = 0.08f),
    hairlineStrong = ObsidianInk.copy(alpha = 0.16f),
    topSheen = Color.White.copy(alpha = 0.80f)
)

val LocalDarkroomColors = staticCompositionLocalOf { DarkDarkroomColors }

private val DarkColorScheme = darkColorScheme(
    primary = PlatinumPrimary,
    onPrimary = ObsidianInk,
    primaryContainer = ObsidianContainerHigh,
    onPrimaryContainer = AlabasterText,
    secondary = SlateMutedText,
    onSecondary = ObsidianInk,
    secondaryContainer = ObsidianContainer,
    onSecondaryContainer = AlabasterText,
    tertiary = StudioEmeraldDark,
    onTertiary = ObsidianBlack,
    error = PrivacyAlertDark,
    onError = ObsidianBlack,
    background = ObsidianBlack,
    onBackground = AlabasterText,
    surface = ObsidianSurface,
    onSurface = AlabasterText,
    surfaceVariant = ObsidianContainer,
    onSurfaceVariant = SlateMutedText,
    surfaceContainerLowest = ObsidianBlack,
    surfaceContainerLow = ObsidianContainerLow,
    surfaceContainer = ObsidianContainer,
    surfaceContainerHigh = ObsidianContainerHigh,
    outline = ObsidianBorder,
    outlineVariant = ObsidianBorderSubtle
)

private val LightColorScheme = lightColorScheme(
    primary = CharcoalPrimary,
    onPrimary = GallerySurface,
    primaryContainer = GalleryContainer,
    onPrimaryContainer = ObsidianInk,
    secondary = ZincSecondary,
    onSecondary = GallerySurface,
    secondaryContainer = GalleryContainerLow,
    onSecondaryContainer = ObsidianInk,
    tertiary = StudioEmeraldLight,
    onTertiary = GallerySurface,
    error = PrivacyAlertLight,
    onError = GallerySurface,
    background = GalleryPaper,
    onBackground = ObsidianInk,
    surface = GallerySurface,
    onSurface = ObsidianInk,
    surfaceVariant = GalleryContainerLow,
    onSurfaceVariant = ZincSecondary,
    surfaceContainerLowest = GallerySurface,
    surfaceContainerLow = GalleryContainerLow,
    surfaceContainer = GalleryContainer,
    surfaceContainerHigh = GalleryContainerHigh,
    outline = GalleryBorder,
    outlineVariant = GalleryBorderSubtle
)

val LitePixShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun LitePixTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val darkroomColors = if (darkTheme) DarkDarkroomColors else LightDarkroomColors

    CompositionLocalProvider(LocalDarkroomColors provides darkroomColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = LitePixShapes,
            content = content
        )
    }
}

