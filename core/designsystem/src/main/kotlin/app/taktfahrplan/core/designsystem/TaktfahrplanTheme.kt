package app.taktfahrplan.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

private val LocalTaktfahrplanColors = staticCompositionLocalOf { lightColors }

/** The look of the app, light or dark as the system says. Colours stay the same whatever the wallpaper. */
@Composable
public fun TaktfahrplanTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    CompositionLocalProvider(LocalTaktfahrplanColors provides if (dark) darkColors else lightColors) {
        MaterialExpressiveTheme(
            colorScheme = if (dark) darkScheme else lightScheme,
            motionScheme = MotionScheme.expressive(),
            shapes = taktfahrplanShapes,
            typography = taktfahrplanTypography,
            content = content,
        )
    }
}

/** What the theme adds to `MaterialTheme`. */
public object TaktfahrplanTheme {
    /** The colours with a fixed meaning, for the current mode. */
    public val colors: TaktfahrplanColors
        @Composable @ReadOnlyComposable get() = LocalTaktfahrplanColors.current
}
