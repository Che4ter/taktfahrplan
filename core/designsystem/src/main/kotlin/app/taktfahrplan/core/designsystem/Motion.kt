package app.taktfahrplan.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.MotionDurationScale

/** Whether things may move. If not, the visitor has turned off the animations of the system. */
@Composable
public fun hasMotion(): Boolean = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f
