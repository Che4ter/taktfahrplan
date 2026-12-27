package app.taktfahrplan.core.designsystem

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.ChipShapes
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.util.lerp

/** The shapes between which buttons, chips and tabs change: sharper below a finger, rounder once they are selected. */
public object MorphingShapes {
    /** Of a chip or a tab that is not selected. */
    public val rest: CornerBasedShape
        @Composable @ReadOnlyComposable get() = MaterialTheme.shapes.small

    public val selected: CornerBasedShape
        @Composable @ReadOnlyComposable get() = MaterialTheme.shapes.large

    public val pressed: CornerBasedShape
        @Composable @ReadOnlyComposable get() = MaterialTheme.shapes.extraSmall

    @Composable
    public fun chip(): ChipShapes = ChipShapes(rest, selected, pressed)

    @Composable
    public fun button(): ButtonShapes = ButtonDefaults.shapes(MaterialTheme.shapes.medium, pressed)

    @Composable
    public fun iconButton(): IconButtonShapes = IconButtonDefaults.shapes(MaterialTheme.shapes.medium, pressed)

    /** For what draws its own shape, so that it can change without a new composition in every frame. */
    @Composable
    @ReadOnlyComposable
    public fun corners(): MorphingCorners = MorphingCorners(rest.topStart, selected.topStart, pressed.topStart)
}

/** The corners between which something changes while it is selected and pressed. */
public class MorphingCorners internal constructor(
    private val rest: CornerSize,
    private val selected: CornerSize,
    private val pressed: CornerSize,
) {
    /** The radius in pixels. [selection] and [press] go from 0 to 1, and a spring may take them a little beyond. */
    public fun radius(size: Size, density: Density, selection: Float, press: Float): Float {
        fun CornerSize.px() = toPx(size, density)
        return lerp(lerp(rest.px(), selected.px(), selection), pressed.px(), press).coerceAtLeast(0f)
    }
}
