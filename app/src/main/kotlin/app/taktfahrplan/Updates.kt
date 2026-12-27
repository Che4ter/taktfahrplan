package app.taktfahrplan

import androidx.compose.runtime.Composable

/**
 * What the app does about its own updates. Each distribution brings its own `updatesOf`: the one for GitHub updates
 * itself, the one for stores has [NoUpdates].
 */
interface Updates {
    /** Where everyone can download the app, or `null` if a store takes care of that. */
    val downloadPage: String?

    /** The section of the settings, or `null` if there is nothing to set. */
    val settings: (@Composable () -> Unit)?

    /** Has to be called each time the app comes to the foreground. */
    fun onForeground()

    /** Shows [content], and below it a new version if there is one and the visitor is [atStart]. */
    @Composable
    fun Frame(atStart: Boolean, content: @Composable () -> Unit)
}

/** For an app that someone else updates. */
object NoUpdates : Updates {
    override val downloadPage: String? = null
    override val settings: (@Composable () -> Unit)? = null

    override fun onForeground() = Unit

    @Composable
    override fun Frame(atStart: Boolean, content: @Composable () -> Unit) = content()
}
