package com.pixmori.litepix.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.pixmori.litepix.app.R

@OptIn(ExperimentalTextApi::class)
private val interfaceFont = FontFamily(
  listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
    Font(
      R.font.instrument_sans,
      weight,
      variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
    )
  }
)

private val defaults = Typography()

val Typography = Typography(
  displayLarge = defaults.displayLarge.copy(fontFamily = interfaceFont),
  displayMedium = defaults.displayMedium.copy(fontFamily = interfaceFont),
  headlineLarge = defaults.headlineLarge.copy(fontFamily = interfaceFont),
  headlineSmall = defaults.headlineSmall.copy(fontFamily = interfaceFont),
  titleSmall = defaults.titleSmall.copy(fontFamily = interfaceFont),
  bodySmall = defaults.bodySmall.copy(fontFamily = interfaceFont),
  labelMedium = defaults.labelMedium.copy(fontFamily = interfaceFont),
  displaySmall = TextStyle(
    fontFamily = interfaceFont,
    fontWeight = FontWeight.SemiBold,
    fontSize = 32.sp,
    lineHeight = 38.sp,
    letterSpacing = (-0.8).sp,
  ),
  headlineMedium = TextStyle(
    fontFamily = interfaceFont,
    fontWeight = FontWeight.SemiBold,
    fontSize = 24.sp,
    lineHeight = 30.sp,
    letterSpacing = (-0.5).sp,
  ),
  titleLarge = TextStyle(
    fontFamily = interfaceFont,
    fontWeight = FontWeight.Medium,
    fontSize = 18.sp,
    lineHeight = 24.sp,
    letterSpacing = (-0.2).sp,
  ),
  titleMedium = TextStyle(
    fontFamily = interfaceFont,
    fontWeight = FontWeight.Medium,
    fontSize = 15.sp,
    lineHeight = 20.sp,
    letterSpacing = 0.sp,
  ),
  bodyLarge = TextStyle(
    fontFamily = interfaceFont,
    fontWeight = FontWeight.Normal,
    fontSize = 15.sp,
    lineHeight = 22.sp,
    letterSpacing = 0.1.sp,
  ),
  bodyMedium = TextStyle(
    fontFamily = interfaceFont,
    fontWeight = FontWeight.Normal,
    fontSize = 13.sp,
    lineHeight = 18.sp,
    letterSpacing = 0.2.sp,
  ),
  labelLarge = TextStyle(
    fontFamily = interfaceFont,
    fontWeight = FontWeight.SemiBold,
    fontSize = 13.sp,
    lineHeight = 18.sp,
    letterSpacing = 0.4.sp,
  ),
  labelSmall = TextStyle(
    fontFamily = interfaceFont,
    fontWeight = FontWeight.Medium,
    fontSize = 11.sp,
    lineHeight = 14.sp,
    letterSpacing = 0.8.sp,
  ),
)
