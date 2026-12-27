package app.taktfahrplan.feature.schedule

import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription

/** Says that the schedule is loading. It stands still if the system has its animations turned off. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class) // reason: the loading indicator has no stable API yet
@Composable
internal fun Loading(modifier: Modifier = Modifier) {
    val description = stringResource(R.string.loading)
    val described = modifier.clearAndSetSemantics { contentDescription = description }
    if (rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
        ContainedLoadingIndicator(progress = { 0f }, described)
    } else {
        ContainedLoadingIndicator(described)
    }
}
