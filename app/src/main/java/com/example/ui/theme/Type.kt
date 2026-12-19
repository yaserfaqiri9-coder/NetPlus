package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

val JahanFontFamily = FontFamily(
    // Generated from the existing IranSans assets; only digit mappings use the existing Inter outlines.
    // This also covers Material fields/dialogs that do not pass through latinDigitText().
    Font(R.font.iransansx_latin_regular, FontWeight.Normal),
    Font(R.font.iransansx_latin_medium, FontWeight.Medium),
    Font(R.font.iransansx_latin_bold, FontWeight.Bold)
)

object ArianaTypography {
    val DisplayHero = TextStyle(
        fontFamily = JahanFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 28.sp,
        lineHeight = 39.sp,
        color = ArianaColors.TextPrimary
    )
    val BalanceAmount = TextStyle(
        fontFamily = JahanFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 27.sp,
        lineHeight = 35.sp,
        color = ArianaColors.TextOnPrimary
    )
    val ScreenTitle = TextStyle(
        fontFamily = JahanFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 25.sp,
        color = ArianaColors.TextPrimary
    )
    val SectionHeading = TextStyle(
        fontFamily = JahanFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 25.sp,
        color = ArianaColors.TextPrimary
    )
    val CardTitle = TextStyle(
        fontFamily = JahanFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 23.sp,
        color = ArianaColors.TextPrimary
    )
    val Body = TextStyle(
        fontFamily = JahanFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 22.sp,
        color = ArianaColors.TextPrimary
    )
    val BodyMedium = TextStyle(
        fontFamily = JahanFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 22.sp,
        color = ArianaColors.TextPrimary
    )
    val Secondary = TextStyle(
        fontFamily = JahanFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 20.sp,
        color = ArianaColors.TextSecondary
    )
    val Caption = TextStyle(
        fontFamily = JahanFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 19.sp,
        color = ArianaColors.TextSecondary
    )
    val BrandLatin = TextStyle(
        fontFamily = JahanFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 27.sp,
        color = ArianaColors.TextPrimary
    )
}

// ArianaTypography also reads this file's font family during object initialization.
// Defer the Material mapping until all text styles are initialized, in either load order.
val ArianaMaterialTypography: Typography by lazy { Typography(
    displayLarge = ArianaTypography.DisplayHero, displayMedium = ArianaTypography.DisplayHero, displaySmall = ArianaTypography.ScreenTitle,
    headlineSmall = ArianaTypography.ScreenTitle, titleSmall = ArianaTypography.CardTitle,
    labelMedium = ArianaTypography.Secondary, labelLarge = ArianaTypography.BodyMedium,
    headlineLarge = ArianaTypography.DisplayHero,
    headlineMedium = ArianaTypography.ScreenTitle,
    titleLarge = ArianaTypography.SectionHeading,
    titleMedium = ArianaTypography.CardTitle,
    bodyLarge = ArianaTypography.Body,
    bodyMedium = ArianaTypography.BodyMedium,
    bodySmall = ArianaTypography.Secondary,
    labelSmall = ArianaTypography.Caption
) }
