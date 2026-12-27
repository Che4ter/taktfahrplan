package app.taktfahrplan.core.designsystem

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics

/** The bar at the top of a screen, with its [title] marked as a heading for screen readers. */
@Composable
public fun TaktfahrplanTopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = { Text(title, Modifier.semantics { heading() }) },
        modifier = modifier,
        navigationIcon = navigationIcon,
        actions = actions,
    )
}
