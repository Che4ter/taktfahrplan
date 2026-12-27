package app.taktfahrplan.core.designsystem

import androidx.compose.ui.graphics.Color

/** The colours of one category. Always show its icon or name too, so that colour never carries meaning alone. */
public data class CategoryColors(
    /** For small marks beside text. Too light for text itself. */
    val accent: Color,
    /** The background of a card or an icon tile. */
    val container: Color,
    /** Titles and icons on [container]. */
    val onContainer: Color,
    /** Secondary text on [container]. */
    val onContainerVariant: Color,
)

/**
 * Colours to tell categories apart. They differ in hue, and the accents also in lightness where two of them would look the
 * same without red or green. The rest is of the same lightness, so that none stands out.
 */
public data class Categories(
    val green: CategoryColors,
    val pink: CategoryColors,
    val cyan: CategoryColors,
    val blue: CategoryColors,
    val purple: CategoryColors,
    val violet: CategoryColors,
    val orange: CategoryColors,
    val red: CategoryColors,
    val teal: CategoryColors,
    val indigo: CategoryColors,
    val sand: CategoryColors,
    /** For what belongs to no category. */
    val neutral: CategoryColors,
) {
    internal val all: List<CategoryColors>
        get() = listOf(green, pink, cyan, blue, purple, violet, orange, red, teal, indigo, sand, neutral)
}

internal val lightCategories: Categories = Categories(
    green = CategoryColors(Color(0xFF358B3D), Color(0xFFCAEACA), Color(0xFF0E3111), Color(0xFF345B35)),
    pink = CategoryColors(Color(0xFFBF5A8A), Color(0xFFFED1E3), Color(0xFF42182C), Color(0xFF6F3E54)),
    cyan = CategoryColors(Color(0xFF008C9B), Color(0xFFB5EBF1), Color(0xFF003239), Color(0xFF005B63)),
    blue = CategoryColors(Color(0xFF5876CF), Color(0xFFD0DFFF), Color(0xFF1A264B), Color(0xFF3E4E79)),
    purple = CategoryColors(Color(0xFF8B54AA), Color(0xFFECD6FB), Color(0xFF341D41), Color(0xFF5E436E)),
    violet = CategoryColors(Color(0xFF9858AB), Color(0xFFEFD5F8), Color(0xFF371C3F), Color(0xFF61426A)),
    orange = CategoryColors(Color(0xFF8C4201), Color(0xFFFED6BF), Color(0xFF431D01), Color(0xFF704327)),
    red = CategoryColors(Color(0xFF951E3D), Color(0xFFFFD0D5), Color(0xFF47151F), Color(0xFF763B44)),
    teal = CategoryColors(Color(0xFF077470), Color(0xFFB6ECE8), Color(0xFF003330), Color(0xFF005D59)),
    indigo = CategoryColors(Color(0xFF6971CC), Color(0xFFD6DDFF), Color(0xFF21244B), Color(0xFF464B78)),
    sand = CategoryColors(Color(0xFF786040), Color(0xFFE8DED0), Color(0xFF312719), Color(0xFF5A4E3E)),
    neutral = CategoryColors(Color(0xFF797E75), Color(0xFFDEE0DD), Color(0xFF282A26), Color(0xFF4E514C)),
)

internal val darkCategories: Categories = Categories(
    green = CategoryColors(Color(0xFF8CD78E), Color(0xFF213F23), Color(0xFFE3F4E2), Color(0xFFAAC7AA)),
    pink = CategoryColors(Color(0xFFEA8CB6), Color(0xFF4E293A), Color(0xFFFFE7F0), Color(0xFFD8B1C1)),
    cyan = CategoryColors(Color(0xFF18C4D3), Color(0xFF003F45), Color(0xFFD8F5F8), Color(0xFF98C8CD)),
    blue = CategoryColors(Color(0xFF8CAAFD), Color(0xFF293556), Color(0xFFE6EEFF), Color(0xFFB0BDDF)),
    purple = CategoryColors(Color(0xFFB583D3), Color(0xFF412D4D), Color(0xFFF5E9FE), Color(0xFFC9B5D6)),
    violet = CategoryColors(Color(0xFFC288D4), Color(0xFF432C4B), Color(0xFFF7E9FC), Color(0xFFCCB4D3)),
    orange = CategoryColors(Color(0xFFEC9660), Color(0xFF4F2D17), Color(0xFFFFE9DD), Color(0xFFD9B5A1)),
    red = CategoryColors(Color(0xFFE27485), Color(0xFF53272D), Color(0xFFFFE6E8), Color(0xFFDFB0B4)),
    teal = CategoryColors(Color(0xFF00ACA5), Color(0xFF00403D), Color(0xFFD9F5F3), Color(0xFF99C9C5)),
    indigo = CategoryColors(Color(0xFF9CA5FC), Color(0xFF2F3355), Color(0xFFE9EDFF), Color(0xFFB6BBDE)),
    sand = CategoryColors(Color(0xFFC1AA8B), Color(0xFF3E3529), Color(0xFFF3EDE6), Color(0xFFC5BCB0)),
    neutral = CategoryColors(Color(0xFFB8BDB4), Color(0xFF363734), Color(0xFFEEEFED), Color(0xFFBCBEBB)),
)
