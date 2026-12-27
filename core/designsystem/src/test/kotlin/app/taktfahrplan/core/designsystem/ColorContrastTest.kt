package app.taktfahrplan.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

private const val TEXT = 4.5
private const val GRAPHICS = 3.0

class ColorContrastTest {
    @Test
    fun colorScheme_textRoles_meetContrast() {
        listOf("light" to lightScheme, "dark" to darkScheme).forEach { (mode, scheme) ->
            textPairs(scheme).forEach { (name, text, background) -> assertContrast("$mode $name", text, background, TEXT) }
        }
    }

    @Test
    fun categoryColors_everyCategory_meetContrast() {
        listOf("light" to lightColors, "dark" to darkColors).forEach { (mode, colors) ->
            colors.categories.all.forEachIndexed { index, category ->
                assertContrast("$mode $index", category.onContainer, category.container, TEXT)
                assertContrast("$mode $index variant", category.onContainerVariant, category.container, TEXT)
            }
        }
    }

    @Test
    fun categoryAccents_onChipsAndCalendarCells_areVisible() {
        listOf(Triple("light", lightColors, lightScheme), Triple("dark", darkColors, darkScheme)).forEach { (mode, colors, scheme) ->
            colors.categories.all.forEachIndexed { index, category ->
                assertContrast("$mode $index on chip", category.accent, scheme.surfaceContainer, GRAPHICS)
                assertContrast("$mode $index on cell", category.accent, scheme.surfaceContainerHighest, GRAPHICS)
            }
        }
    }

    @Test
    fun planOutline_aroundEveryCategory_isVisible() {
        listOf("light" to lightColors, "dark" to darkColors).forEach { (mode, colors) ->
            colors.categories.all.forEachIndexed { index, category ->
                assertContrast("$mode $index", colors.planOutline, category.container, GRAPHICS)
            }
        }
    }

    @Test
    fun planAndNow_lightAndDark_meetContrast() {
        listOf(Triple("light", lightColors, lightScheme), Triple("dark", darkColors, darkScheme)).forEach { (mode, colors, scheme) ->
            assertContrast("$mode plan", colors.onPlan, colors.plan, TEXT)
            assertContrast("$mode plan variant", colors.onPlanVariant, colors.plan, TEXT)
            assertContrast("$mode now", colors.onNow, colors.now, TEXT)
            assertContrast("$mode now on row", colors.now, scheme.surfaceContainer, TEXT)
            assertContrast("$mode now on high container", colors.now, scheme.surfaceContainerHigh, TEXT)
            assertContrast("$mode plan outline on row", colors.planOutline, scheme.surfaceContainer, GRAPHICS)
        }
    }

    @Test
    fun plan_overOrTentative_meetsContrast() {
        listOf(Triple("light", lightColors, lightScheme), Triple("dark", darkColors, darkScheme)).forEach { (mode, colors, scheme) ->
            assertContrast("$mode over", scheme.onSurface, lerp(colors.plan, scheme.surface, PAST_FADE), TEXT)
            assertContrast("$mode tentative", colors.planOutline, scheme.surface, GRAPHICS)
            assertContrast("$mode tentative and over", scheme.onSurfaceVariant, scheme.surface, TEXT)
        }
    }

    private fun textPairs(scheme: ColorScheme) = with(scheme) {
        listOf(
            Triple("primary", onPrimary, primary),
            Triple("primaryContainer", onPrimaryContainer, primaryContainer),
            Triple("secondary", onSecondary, secondary),
            Triple("secondaryContainer", onSecondaryContainer, secondaryContainer),
            Triple("tertiary", onTertiary, tertiary),
            Triple("tertiaryContainer", onTertiaryContainer, tertiaryContainer),
            Triple("background", onBackground, background),
            Triple("surface", onSurface, surface),
            Triple("surfaceVariant", onSurfaceVariant, surfaceVariant),
            Triple("surfaceContainer", onSurfaceVariant, surfaceContainer),
            Triple("surfaceContainerHighest", onSurfaceVariant, surfaceContainerHighest),
            Triple("inverseSurface", inverseOnSurface, inverseSurface),
            Triple("inversePrimary", inversePrimary, inverseSurface),
            Triple("error", onError, error),
            Triple("errorContainer", onErrorContainer, errorContainer),
            Triple("error on row", error, surfaceContainer),
            Triple("error on high container", error, surfaceContainerHigh),
            Triple("primaryFixed", onPrimaryFixed, primaryFixed),
            Triple("secondaryFixed", onSecondaryFixed, secondaryFixed),
            Triple("tertiaryFixed", onTertiaryFixed, tertiaryFixed),
        )
    }

    private fun assertContrast(name: String, foreground: Color, background: Color, minimum: Double) {
        val (darker, lighter) = listOf(foreground.luminance(), background.luminance()).sorted()
        val contrast = (lighter + 0.05) / (darker + 0.05)
        assertTrue("$name has contrast $contrast, needs $minimum", contrast >= minimum)
    }
}
