package app.taktfahrplan.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.ui.unit.Dp

/**
 * The look of the app as plain values, for what the system draws outside of the app, such as a widget. Screens take all
 * of it from [TaktfahrplanTheme].
 */
public class TaktfahrplanPalette private constructor(
    /** The roles of Material. */
    public val scheme: ColorScheme,
    /** The colours with a fixed meaning. */
    public val colors: TaktfahrplanColors,
) {
    public companion object {
        public val Light: TaktfahrplanPalette = TaktfahrplanPalette(lightScheme, lightColors)
        public val Dark: TaktfahrplanPalette = TaktfahrplanPalette(darkScheme, darkColors)

        public val typography: Typography = taktfahrplanTypography

        /** The corners of rows. */
        public val rowRadius: Dp = RowRadius

        /** The corners of cards and buttons. */
        public val cardRadius: Dp = CardRadius

        /** The corners of what holds cards. No corner is larger. */
        public val sheetRadius: Dp = SheetRadius
    }
}
