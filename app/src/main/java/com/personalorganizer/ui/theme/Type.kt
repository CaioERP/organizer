package com.personalorganizer.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import com.personalorganizer.R

/** Bricolage no tamanho óptico de títulos grandes (>= 24 sp). */
@OptIn(ExperimentalTextApi::class)
val BricolageDisplay = FontFamily(
    Font(
        resId = R.font.bricolage_grotesque,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(700),
            FontVariation.Setting("opsz", 32f),
        ),
    ),
)

/** Bricolage no tamanho óptico de títulos pequenos e números (14 a 20 sp). */
@OptIn(ExperimentalTextApi::class)
val BricolageText = FontFamily(
    Font(
        resId = R.font.bricolage_grotesque,
        weight = FontWeight(600),
        variationSettings = FontVariation.Settings(
            FontVariation.weight(600),
            FontVariation.Setting("opsz", 16f),
        ),
    ),
    Font(
        resId = R.font.bricolage_grotesque,
        weight = FontWeight(650),
        variationSettings = FontVariation.Settings(
            FontVariation.weight(650),
            FontVariation.Setting("opsz", 16f),
        ),
    ),
    Font(
        resId = R.font.bricolage_grotesque,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(700),
            FontVariation.Setting("opsz", 16f),
        ),
    ),
)

val AtkinsonHyperlegible = FontFamily(
    Font(resId = R.font.atkinson_hyperlegible_regular, weight = FontWeight.Normal),
    Font(resId = R.font.atkinson_hyperlegible_bold, weight = FontWeight.Bold),
)

private val DisplayWeight = FontWeight.Bold
private val TitleWeight = FontWeight(650)

val OrganizerTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = BricolageDisplay,
        fontWeight = DisplayWeight,
        fontSize = 48.sp,
        lineHeight = 52.sp,
        letterSpacing = (-0.3).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = BricolageDisplay,
        fontWeight = DisplayWeight,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.3).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = BricolageDisplay,
        fontWeight = DisplayWeight,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.3).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = BricolageDisplay,
        fontWeight = DisplayWeight,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.3).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = BricolageDisplay,
        fontWeight = DisplayWeight,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = 0.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = BricolageDisplay,
        fontWeight = DisplayWeight,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = 0.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = BricolageText,
        fontWeight = TitleWeight,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = BricolageText,
        fontWeight = TitleWeight,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = BricolageText,
        fontWeight = TitleWeight,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = AtkinsonHyperlegible,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = AtkinsonHyperlegible,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = AtkinsonHyperlegible,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = AtkinsonHyperlegible,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = AtkinsonHyperlegible,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = AtkinsonHyperlegible,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp,
    ),
)

/**
 * Papéis extras: números em Bricolage Text 600 com algarismos tabulares (a Atkinson
 * tem zero cortado). `numeric` não define tamanho: combine com `style.merge(numeric)`.
 */
object OrganizerTextStyles {
    val numeric: TextStyle = TextStyle(
        fontFamily = BricolageText,
        fontWeight = FontWeight(600),
        fontFeatureSettings = "tnum",
    )

    val numericLarge: TextStyle = numeric.copy(
        fontSize = 48.sp,
        lineHeight = 52.sp,
    )
}

/** Acrescenta [text] com algarismos tabulares (valores em R$, contagens, horários). */
fun AnnotatedString.Builder.appendNumeric(text: String) {
    withStyle(OrganizerTextStyles.numeric.toSpanStyle()) { append(text) }
}

/** Texto em que só os trechos `numbers` usam o papel `numeric`; os demais ficam como estão. */
fun numericText(prefix: String, numbers: String, suffix: String = ""): AnnotatedString =
    buildAnnotatedString {
        append(prefix)
        appendNumeric(numbers)
        append(suffix)
    }
