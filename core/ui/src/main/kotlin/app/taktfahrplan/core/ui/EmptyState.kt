package app.taktfahrplan.core.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Says that there is nothing here, and why. The [actions] lead on, most of them as [EmptyStateButton]. In a room of a
 * fixed height the caller has to make it scroll, for large text.
 */
@Composable
public fun EmptyState(
    @DrawableRes icon: Int,
    text: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    actions: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val variant = MaterialTheme.colorScheme.onSurfaceVariant
        Icon(painterResource(icon), contentDescription = null, Modifier.size(48.dp), tint = variant)
        Text(text, Modifier.semantics { heading() }, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        if (hint != null) Text(hint, color = variant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
        actions()
    }
}

/** One way on from an [EmptyState]. Only one of them [isMain]. */
@Composable
public fun EmptyStateButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, isMain: Boolean = false) {
    val size = modifier.heightIn(min = 48.dp)
    val shape = MaterialTheme.shapes.medium
    if (isMain) {
        Button(onClick, size, shape = shape) { Text(text, textAlign = TextAlign.Center) }
    } else {
        FilledTonalButton(onClick, size, shape = shape) { Text(text, textAlign = TextAlign.Center) }
    }
}
