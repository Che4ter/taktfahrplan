package app.taktfahrplan

import android.content.Context
import kotlinx.coroutines.CoroutineScope

/** The store updates the app. */
@Suppress("UNUSED_PARAMETER") // reason: the distribution for GitHub needs both
internal fun updatesOf(context: Context, scope: CoroutineScope): Updates = NoUpdates
