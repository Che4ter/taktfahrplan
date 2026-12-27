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
    /** Whether the title stands alone and leaves at least one line free. */
    val hasSpareLine: Boolean = false,
) {
    val isEmpty: Boolean
        get() = titleLines == 0
}

/** How many lines fit into [height] pixels. */
internal fun linesIn(height: Float, lineHeight: Float): Int = floor(height / lineHeight + LINE_TOLERANCE).toInt().coerceAtLeast(0)

/**
 * Shares out the [lines] of a block. The title comes first and gets as many as it needs. What it leaves goes to the place,
 * which is only there if the column does not name it, then to who speaks, the time and the kind.
 * Time and kind need a [isWide] block, on others the time rail and the colour have to do.
 */
internal fun blockText(
    lines: Int,
    titleNeeds: Int,
    isWide: Boolean,
    hasSpeakers: Boolean,
    hasPlace: Boolean = false,
    hasKind: Boolean = true,
): BlockText {
    val titleLines = titleNeeds.coerceAtMost(lines)
    var left = lines - titleLines
    fun takeLine(isThere: Boolean): Boolean = (isThere && left > 0).also { if (it) left-- }
    val place = takeLine(hasPlace)
    val speakers = takeLine(hasSpeakers)
    val time = takeLine(isWide)
    val kind = takeLine(isWide && hasKind)
    val isAlone = !place && !speakers && !time && !kind
    return BlockText(titleLines, place, speakers, time, kind, hasSpareLine = isAlone && left > 0)
}

/** What an hour of a folded hall shows: how many lines each of the first titles gets, and how many events are missing. */
internal data class HourText(val titles: List<Int>, val more: Int)

/**
 * Shares out the [lines] of an hour among the titles, which need [needs] lines. Each one gets a line, then a second one,
 * and so on. If there are more titles than lines, the last line tells how many are missing.
 */
internal fun hourText(lines: Int, needs: List<Int>): HourText {
    if (needs.size > lines) {
        val shown = (lines - 1).coerceAtLeast(0)
        return HourText(List(shown) { 1 }, more = if (shown == 0) 0 else needs.size - shown)
    }
    val titles = IntArray(needs.size) { 1 }
    repeat(lines - needs.size) {
        // The shortest one that needs more, and of those the first.
        val next = needs.indices.filter { titles[it] < needs[it] }.minByOrNull { titles[it] } ?: return@repeat
        titles[next]++
    }
    return HourText(titles.toList(), more = 0)
}

/** A line may reach a little into the padding of the block. */
private const val LINE_TOLERANCE = 0.12f
