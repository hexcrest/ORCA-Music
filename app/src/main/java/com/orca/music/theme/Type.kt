package com.orca.music.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Typography
import com.orca.music.R

// One app font. Different roles use size and weight, not a different font family.
val ORCASansFontFamily = FontFamily(
    Font(R.font.orca_sans, FontWeight.Normal),
    Font(R.font.orca_sans, FontWeight.Medium),
    Font(R.font.orca_sans, FontWeight.SemiBold),
    Font(R.font.orca_sans, FontWeight.Bold),
    Font(R.font.orca_sans, FontWeight.Black)
)
val ORCARoundedFontFamily = ORCASansFontFamily
val ORCADisplayFontFamily = ORCASansFontFamily
val SectionHeadingFontFamily = ORCASansFontFamily
val DisplayFontFamily = ORCASansFontFamily
val BodyFontFamily = ORCASansFontFamily

private fun appStyle(size: Int, line: Int, weight: FontWeight, tracking: Float = 0f) = TextStyle(
    fontFamily = ORCASansFontFamily, fontSize = size.sp, lineHeight = line.sp,
    fontWeight = weight, letterSpacing = tracking.sp
)

val ORCATypography = Typography(
    displayLarge = appStyle(28, 36, FontWeight.Bold, -0.5f),
    displayMedium = appStyle(28, 36, FontWeight.Bold, -0.5f),
    displaySmall = appStyle(28, 36, FontWeight.Bold, -0.5f),
    headlineLarge = appStyle(28, 36, FontWeight.Bold, -0.5f),
    headlineMedium = appStyle(28, 36, FontWeight.Bold, -0.5f),
    headlineSmall = appStyle(20, 28, FontWeight.SemiBold),
    titleLarge = appStyle(20, 28, FontWeight.SemiBold),
    titleMedium = appStyle(16, 20, FontWeight.Medium),
    titleSmall = appStyle(15, 20, FontWeight.Medium),
    bodyLarge = appStyle(16, 24, FontWeight.Medium),
    bodyMedium = appStyle(15, 20, FontWeight.Medium),
    bodySmall = appStyle(13, 16, FontWeight.Normal),
    labelLarge = appStyle(15, 20, FontWeight.Medium),
    labelMedium = appStyle(13, 16, FontWeight.Medium),
    labelSmall = appStyle(13, 16, FontWeight.Normal),
)
