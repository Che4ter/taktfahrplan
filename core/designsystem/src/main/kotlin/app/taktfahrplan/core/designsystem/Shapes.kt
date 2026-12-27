package app.taktfahrplan.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

private val SheetShape = RoundedCornerShape(12.dp)

/** Small radii: 4 dp in the calendar, 6 dp for rows, 8 dp for cards and buttons, 12 dp for sheets and no more. */
internal val taktfahrplanShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = SheetShape,
    extraLarge = SheetShape,
    largeIncreased = SheetShape,
    extraLargeIncreased = SheetShape,
    extraExtraLarge = SheetShape,
)
