package com.deskcal.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val DisplayFont = FontFamily.SansSerif
private val BodyFont = FontFamily.SansSerif
private val MonoFont = FontFamily.Monospace

private val BaseTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = DisplayFont,
        fontSize = 72.sp,
        lineHeight = 74.88.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-2.16).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = DisplayFont,
        fontSize = 51.84.sp,
        lineHeight = 57.02.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-1.56).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = DisplayFont,
        fontSize = 44.sp,
        lineHeight = 49.28.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-1.1).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = DisplayFont,
        fontSize = 41.53.sp,
        lineHeight = 43.61.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.83).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = DisplayFont,
        fontSize = 34.sp,
        lineHeight = 39.1.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.68).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = DisplayFont,
        fontSize = 24.sp,
        lineHeight = 28.8.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.48).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = DisplayFont,
        fontSize = 24.sp,
        lineHeight = 28.8.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.48).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = DisplayFont,
        fontSize = 20.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.2).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = BodyFont,
        fontSize = 17.sp,
        lineHeight = 28.9.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodyLarge = TextStyle(
        fontFamily = BodyFont,
        fontSize = 17.sp,
        lineHeight = 28.9.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = TextStyle(
        fontFamily = BodyFont,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontFamily = BodyFont,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontFamily = BodyFont,
        fontSize = 14.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelMedium = TextStyle(
        fontFamily = MonoFont,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.72.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = MonoFont,
        fontSize = 11.sp,
        lineHeight = 16.5.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.66.sp,
    ),
)

private fun TextStyle.scaled(scale: Float) = copy(
    fontSize = fontSize * scale,
    lineHeight = lineHeight * scale,
)

fun DeskCalTypography(scale: Float = 1f): Typography {
    val b = BaseTypography
    return Typography(
        displayLarge = b.displayLarge.scaled(scale),
        displayMedium = b.displayMedium.scaled(scale),
        displaySmall = b.displaySmall.scaled(scale),
        headlineLarge = b.headlineLarge.scaled(scale),
        headlineMedium = b.headlineMedium.scaled(scale),
        headlineSmall = b.headlineSmall.scaled(scale),
        titleLarge = b.titleLarge.scaled(scale),
        titleMedium = b.titleMedium.scaled(scale),
        titleSmall = b.titleSmall.scaled(scale),
        bodyLarge = b.bodyLarge.scaled(scale),
        bodyMedium = b.bodyMedium.scaled(scale),
        bodySmall = b.bodySmall.scaled(scale),
        labelLarge = b.labelLarge.scaled(scale),
        labelMedium = b.labelMedium.scaled(scale),
        labelSmall = b.labelSmall.scaled(scale),
    )
}
