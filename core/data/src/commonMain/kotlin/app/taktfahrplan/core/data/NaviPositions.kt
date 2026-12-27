package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.MapPoint
import app.taktfahrplan.core.model.NaviPosition
import app.taktfahrplan.core.model.levelOfShortName
import kotlin.time.Instant

/** From very slow to running. Outside of this the other app is wrong. */
private val possibleSpeeds = 0.3..2.0

/**
 * What another app said about the visitor, or `null` if that cannot be right. Any value can be missing or nonsense.
 *
 * @param level the short name of the level, such as `z`
 * @param measuredAt in milliseconds since 1970
 * @param speed in metres per second. Without a usable one the position still counts.
 */
internal fun naviPositionOf(
    level: String?,
    x: Double?,
    y: Double?,
    accuracyMeters: Double?,
    measuredAt: Long?,
    speed: Double?,
): NaviPosition? {
    val point = MapPoint(level?.let(::levelOfShortName) ?: return null, x ?: return null, y ?: return null)
    if (!point.isOnMap || accuracyMeters == null || !accuracyMeters.isFinite() || accuracyMeters < 0) return null
    return NaviPosition(
        point = point,
        accuracyMeters = accuracyMeters,
        measuredAt = Instant.fromEpochMilliseconds(measuredAt ?: return null),
        walkingSpeed = speed?.takeIf { it in possibleSpeeds },
    )
}
