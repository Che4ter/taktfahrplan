package app.taktfahrplan.feature.schedule.calendar

import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track

internal const val STRIP_STEP = 15

/** How much is on during the day, for the strip above the calendar. */
internal data class DayStrip(
    /** From the bottom of the stack to its top. */
    val layers: List<StripLayer>,
    /** When the visitor is busy, ordered by start. */
    val plan: List<PlanSpan>,
) {
    /** The largest number of sessions at the same time. */
    val peak: Int = layers.firstOrNull()?.counts?.indices?.maxOfOrNull { step -> layers.sumOf { it.counts[step] } } ?: 0
}

/** The sessions of one kind or track, counted every [STRIP_STEP] minutes. */
internal data class StripLayer(val kind: SessionKind, val track: Track?, val counts: List<Int>)

/** A time for which the visitor has something in mind. It [isFirm] unless it is only a maybe. */
internal data class PlanSpan(val from: Float, val until: Float, val isFirm: Boolean)

internal class StripSession(val kind: SessionKind, val track: Track?, val from: Float, val until: Float)

/** Without a track a session only counts if none has one: they are many and say nothing about the tracks. */
internal fun stripLayers(sessions: List<StripSession>, colorMode: ColorMode, first: Int, last: Int): List<StripLayer> {
    val anyTrack = colorMode == ColorMode.Track && sessions.any { it.track != null }
    val layers = when (colorMode) {
        ColorMode.Kind -> sessions.groupBy { it.kind to null }.toSortedMap(compareBy { it.first })
        ColorMode.Track -> sessions.filter { !anyTrack || it.track != null }
            .groupBy { SessionKind.MainStage to it.track }.toSortedMap(compareBy(nullsLast()) { it.second })
    }
    return layers.map { (topic, inLayer) ->
        val counts = (first until last step STRIP_STEP).map { step ->
            inLayer.count { it.from < step + STRIP_STEP && it.until > step }
        }
        StripLayer(topic.first, topic.second, counts)
    }
}
