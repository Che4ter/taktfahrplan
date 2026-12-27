package app.taktfahrplan.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

/** Colours with a fixed meaning that Material has no role for. */
public data class TaktfahrplanColors(
    /** Reserved for the visitor's own plan. Filled for a firm choice. */
    val plan: Color,
    /** Titles and icons on [plan]. */
    val onPlan: Color,
    /** Secondary text on [plan]. */
    val onPlanVariant: Color,
    /** The outline around a tentative choice. */
    val planOutline: Color,
    /** Reserved for the current time. Warnings use the error roles, which have the same hue. */
    val now: Color,
    /** Text on [now]. */
    val onNow: Color,
    /** Colours for kinds and topics. */
    val categories: Categories,
)

/** How far the colour of a card goes towards the surface once its event is over. */
public const val PAST_FADE: Float = 0.6f

private val Yellow = Color(0xFFFFBC40)
private val Brown = Color(0xFF2A1900)

internal val lightColors = TaktfahrplanColors(
    plan = Yellow,
    onPlan = Brown,
    onPlanVariant = Color(0xFF5C3B00),
    planOutline = Color(0xFFA36B00),
    now = Color(0xFFB6371A),
    onNow = Color(0xFFFFFFFF),
    categories = lightCategories,
)

internal val darkColors = TaktfahrplanColors(
    plan = Yellow,
    onPlan = Brown,
    onPlanVariant = Color(0xFF5C3B00),
    planOutline = Yellow,
    now = Color(0xFFFF8C6B),
    onNow = Color(0xFF3A0B00),
    categories = darkCategories,
)

/** The neutral tones every Material role is made of. */
private class Neutrals(
    val background: Color,
    val container: Color,
    val containerHigh: Color,
    val text: Color,
    val textVariant: Color,
    val line: Color,
    val inverse: Color,
    val onInverse: Color,
)

private val lightNeutrals = Neutrals(
    background = Color(0xFFF8FAF5),
    container = Color(0xFFEDF0E8),
    containerHigh = Color(0xFFDFE4D8),
    text = Color(0xFF191E17),
    textVariant = Color(0xFF565E51),
    line = Color(0xFFDDE2D6),
    inverse = Color(0xFF20271D),
    onInverse = Color(0xFFF8FAF5),
)

private val darkNeutrals = Neutrals(
    background = Color(0xFF0F130E),
    container = Color(0xFF1A1F18),
    containerHigh = Color(0xFF282E25),
    text = Color(0xFFE9EDE4),
    textVariant = Color(0xFFA5AD9E),
    line = Color(0xFF262C23),
    inverse = Color(0xFFE6EBDF),
    onInverse = Color(0xFF171C14),
)

internal val lightScheme = schemeOf(lightNeutrals, lightColors, warningContainer = Color(0xFFF2D5CA))

internal val darkScheme = schemeOf(darkNeutrals, darkColors, warningContainer = Color(0xFF38291F))

/** Names every role, so that no default purple of Material slips in. */
private fun schemeOf(neutrals: Neutrals, colors: TaktfahrplanColors, warningContainer: Color) = with(neutrals) {
    ColorScheme(
        primary = inverse,
        onPrimary = onInverse,
        primaryContainer = containerHigh,
        onPrimaryContainer = text,
        inversePrimary = onInverse,
        secondary = textVariant,
        onSecondary = background,
        secondaryContainer = containerHigh,
        onSecondaryContainer = text,
        tertiary = textVariant,
        onTertiary = background,
        tertiaryContainer = containerHigh,
        onTertiaryContainer = text,
        background = background,
        onBackground = text,
        surface = background,
        onSurface = text,
        surfaceVariant = containerHigh,
        onSurfaceVariant = textVariant,
        surfaceTint = background,
        inverseSurface = inverse,
        inverseOnSurface = onInverse,
        error = colors.now,
        onError = colors.onNow,
        errorContainer = warningContainer,
        onErrorContainer = text,
        outline = textVariant,
        outlineVariant = line,
        scrim = Color.Black,
        surfaceBright = background,
        surfaceDim = container,
        surfaceContainer = container,
        surfaceContainerHigh = containerHigh,
        surfaceContainerHighest = containerHigh,
        surfaceContainerLow = container,
        surfaceContainerLowest = background,
        primaryFixed = lightNeutrals.containerHigh,
        primaryFixedDim = lightNeutrals.line,
        onPrimaryFixed = lightNeutrals.text,
        onPrimaryFixedVariant = lightNeutrals.textVariant,
        secondaryFixed = lightNeutrals.containerHigh,
        secondaryFixedDim = lightNeutrals.line,
        onSecondaryFixed = lightNeutrals.text,
        onSecondaryFixedVariant = lightNeutrals.textVariant,
        tertiaryFixed = lightNeutrals.containerHigh,
        tertiaryFixedDim = lightNeutrals.line,
        onTertiaryFixed = lightNeutrals.text,
        onTertiaryFixedVariant = lightNeutrals.textVariant,
    )
}
