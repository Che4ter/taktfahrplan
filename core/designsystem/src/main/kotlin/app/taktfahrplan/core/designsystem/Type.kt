package app.taktfahrplan.core.designsystem

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp

/** The system font, dense and with bold titles. */
internal val taktfahrplanTypography = Typography(
    headlineLarge = style(size = 27, line = 30, weight = 800),
    headlineMedium = style(size = 25, line = 28, weight = 800),
    headlineSmall = style(size = 21, line = 25, weight = 800),
    titleLarge = style(size = 26, line = 30, weight = 800),
    titleMedium = style(size = 19, line = 23, weight = 700),
    titleSmall = style(size = 15, line = 19, weight = 700),
    bodyLarge = style(size = 15, line = 21, weight = 400),
    bodyMedium = style(size = 14, line = 20, weight = 400),
    bodySmall = style(size = 13, line = 18, weight = 400),
    labelLarge = style(size = 14, line = 20, weight = 600),
    labelMedium = style(size = 14, line = 18, weight = 600),
    labelSmall = style(size = 13, line = 16, weight = 600),
)

private fun style(size: Int, line: Int, weight: Int) = TextStyle(
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = FontWeight(weight),
    // Every line gets its full height, so that icons beside text line up with it.
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)
