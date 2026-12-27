package com.deskcal.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DeskCalShapes = Shapes(
    extraSmall = RoundedCornerShape(0.dp),
    small = RoundedCornerShape(3.dp),
    medium = RoundedCornerShape(3.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

private val DeskCalLightColorScheme = lightColorScheme(
            primary = DeskCalPrimary,
            onPrimary = DeskCalOnPrimary,
            primaryContainer = DeskCalPrimaryContainer,
            onPrimaryContainer = DeskCalOnPrimaryContainer,
            secondary = DeskCalSurfaceDark,
            onSecondary = DeskCalInkInverse,
            secondaryContainer = DeskCalSurfaceDarkRaised,
            onSecondaryContainer = DeskCalInkInverse,
            tertiary = DeskCalPrimaryRaised,
            onTertiary = DeskCalOnPrimary,
            tertiaryContainer = DeskCalPrimaryWash,
            onTertiaryContainer = DeskCalInk,
            background = DeskCalBackground,
            onBackground = DeskCalInk,
            surface = DeskCalBackground,
            onSurface = DeskCalOnSurface,
            surfaceVariant = DeskCalSurfaceVariant,
            onSurfaceVariant = DeskCalOnSurfaceVariant,
            surfaceTint = Color.Transparent,
            inverseSurface = DeskCalSurfaceDark,
            inverseOnSurface = DeskCalInkInverse,
            outline = DeskCalHairlineStrong,
            outlineVariant = DeskCalHairline,
            error = DeskCalError,
            onError = DeskCalOnPrimary,
        )

private val DeskCalDarkColorScheme = darkColorScheme(
    primary = DeskCalPrimaryLight,
    onPrimary = DeskCalInk,
    primaryContainer = DeskCalSurfaceDarkRow,
    onPrimaryContainer = DeskCalInkInverse,
    secondary = DeskCalSurfaceDarkRaised,
    onSecondary = DeskCalInkInverse,
    secondaryContainer = DeskCalSurfaceDarkRow,
    onSecondaryContainer = DeskCalInkInverse,
    tertiary = DeskCalPrimaryRaised,
    onTertiary = DeskCalInk,
    tertiaryContainer = DeskCalSurfaceDarkRow,
    onTertiaryContainer = DeskCalInkInverse,
    background = DeskCalSurfaceDark,
    onBackground = DeskCalInkInverse,
    surface = DeskCalSurfaceDarkCard,
    onSurface = DeskCalInkInverse,
    surfaceVariant = DeskCalSurfaceDarkRow,
    onSurfaceVariant = DeskCalInkInverseMuted,
    surfaceTint = Color.Transparent,
    inverseSurface = DeskCalBackground,
    inverseOnSurface = DeskCalInk,
    outline = DeskCalHairlineDarkStrong,
    outlineVariant = DeskCalHairlineDark,
    error = DeskCalErrorInverse,
    onError = DeskCalInk,
)

@Composable
fun DeskCalTheme(textScale: Float = 1f, darkTheme: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DeskCalDarkColorScheme else DeskCalLightColorScheme,
        typography = DeskCalTypography(textScale),
        shapes = DeskCalShapes,
        content = content,
    )
}
