package app.taktfahrplan.core.designsystem

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.ChipShapes
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable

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
}
