package app.taktfahrplan.feature.schedule.calendar

import kotlin.math.floor

/** Which texts a block shows. Two sizes with the same plan need no new text layout. */
internal data class BlockText(
    /** 0 if there is no room for any text. */
    val titleLines: Int,
    val place: Boolean = false,
    val speakers: Boolean = false,
    val time: Boolean = false,
    val kind: Boolean = false,
) {
    val isEmpty: Boolean
        get() = titleLines == 0
}

/**
 * Fits texts into a block with [height] pixels for them. The title comes first and keeps the larger part, then the place,
 * then who speaks.
 * Time and kind need a [isWide] block, on others the time rail and the colour have to do.
 */
internal fun blockText(
    height: Float,
    lineHeight: Float,
    isWide: Boolean,
    hasSpeakers: Boolean,
    hasPlace: Boolean = false,
): BlockText {
    val lines = floor(height / lineHeight + LINE_TOLERANCE).toInt()
    val place = hasPlace && lines >= LINES_FOR_MORE
    val placeLines = if (place) 1 else 0
    val speakers = hasSpeakers && lines >= LINES_FOR_MORE + placeLines
    val time = isWide && lines >= LINES_FOR_MORE + placeLines + if (speakers) 1 else 0
    val kind = isWide && lines >= LINES_FOR_KIND + placeLines
    val others = listOf(place, speakers, time, kind).count { it }
    return BlockText((lines - others).coerceAtLeast(0), place, speakers, time, kind)
}

/** A line may reach a little into the padding of the block. */
private const val LINE_TOLERANCE = 0.12f

/** From here on the title does not need every line. */
private const val LINES_FOR_MORE = 3
private const val LINES_FOR_KIND = 6
