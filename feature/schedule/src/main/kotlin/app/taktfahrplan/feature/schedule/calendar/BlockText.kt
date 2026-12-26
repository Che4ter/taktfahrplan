package app.taktfahrplan.feature.schedule.calendar

import kotlin.math.floor

/** Which texts a block shows. Two sizes with the same plan need no new text layout. */
internal data class BlockText(
    /** 0 if there is no room for any text. */
    val titleLines: Int,
    val speakers: Boolean = false,
    val time: Boolean = false,
    val kind: Boolean = false,
) {
    val isEmpty: Boolean
        get() = titleLines == 0
}

/**
 * Fits texts into a block with [height] pixels for them. The title comes first and keeps the larger part, then who speaks.
 * Time and kind need a [isWide] block, on others the time rail and the colour have to do.
 */
internal fun blockText(height: Float, lineHeight: Float, isWide: Boolean, hasSpeakers: Boolean): BlockText {
    val lines = floor(height / lineHeight + LINE_TOLERANCE).toInt()
    val speakers = hasSpeakers && lines >= LINES_FOR_SPEAKERS
    val time = isWide && lines >= if (speakers) LINES_FOR_SPEAKERS + 1 else LINES_FOR_SPEAKERS
    val kind = isWide && lines >= LINES_FOR_KIND
    val others = listOf(speakers, time, kind).count { it }
    return BlockText((lines - others).coerceAtLeast(0), speakers, time, kind)
}

/** A line may reach a little into the padding of the block. */
private const val LINE_TOLERANCE = 0.12f

private const val LINES_FOR_SPEAKERS = 3
private const val LINES_FOR_KIND = 6
