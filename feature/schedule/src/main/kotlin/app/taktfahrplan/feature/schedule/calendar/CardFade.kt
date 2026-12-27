package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Runs the [CardFade]s of a calendar in one place, so that hundreds of blocks do not need an animation of their own. */
internal class CardFades {
    private val waiting = Channel<CardFade>(Channel.UNLIMITED)

    fun start(fade: CardFade) {
        val _ = waiting.trySend(fade)
    }

    suspend fun run(spec: AnimationSpec<Float>): Unit = coroutineScope {
        for (fade in waiting) launch { fade.run(spec) }
    }
}

/** Fades one block from bar to card or back when it starts or ends to fit a text. */
internal class CardFade(private val fades: CardFades) {
    private var isCard: Boolean? = null
    private var from = 0f
    private var isWaiting = false
    private var runs = 0
    private var progress by mutableFloatStateOf(1f)

    /** How much of a card the block is. Read it while drawing only. [fits] is `null` while the zoom shows bars alone. */
    fun shareNow(fits: Boolean?): Float {
        // Read in any case, so that the block is drawn again.
        val share = share(progress)
        if (fits == isCard) return share
        val isAtOnce = isCard == null || fits == null
        isCard = fits
        if (isAtOnce) {
            isWaiting = false
            runs++
            // A fade that ends here never gets to its end.
            from = share(1f)
            return from
        }
        from = share
        isWaiting = true
        fades.start(this)
        return share
    }

    private fun share(progress: Float): Float {
        val end = if (isCard == true) 1f else 0f
        return if (isWaiting) from else lerp(from, end, progress)
    }

    suspend fun run(spec: AnimationSpec<Float>) {
        if (!isWaiting) return
        progress = 0f
        isWaiting = false
        val run = ++runs
        animate(0f, 1f, animationSpec = spec) { value, _ -> if (run == runs && !isWaiting) progress = value }
    }
}
