package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.MapPoint
import app.taktfahrplan.core.model.NaviPosition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

/** The other app can send anything. */
class NaviPositionsTest {
    private val time = Instant.parse("2026-12-27T13:37:00Z")

    private fun read(
        level: String? = "z",
        x: Double? = 250.5,
        y: Double? = 300.25,
        accuracy: Double? = 6.0,
        measuredAt: Long? = time.toEpochMilliseconds(),
        speed: Double? = 1.2,
    ) = naviPositionOf(level, x, y, accuracy, measuredAt, speed)

    @Test
    fun naviPosition_allRight_isTaken() {
        assertEquals(NaviPosition(MapPoint(213, 250.5, 300.25), 6.0, time, 1.2), read())
    }

    @Test
    fun naviPosition_everyLevel_isTheOneOfTheMap() {
        val levels = listOf("0", "z", "Z", "1", "2", "3").map { read(level = it)?.point?.level }

        assertEquals(listOf<Int?>(2, 213, 213, 214, 215, 216), levels)
    }

    @Test
    fun naviPosition_missingOrImpossible_isNone() {
        val nonsense = listOf(
            read(level = null),
            read(level = "4"),
            read(level = "-1"),
            read(level = ""),
            read(x = null),
            read(x = 97.9),
            read(x = 765.1),
            read(x = Double.NaN),
            read(y = null),
            read(y = 125.9),
            read(y = 440.1),
            read(y = Double.POSITIVE_INFINITY),
            read(accuracy = null),
            read(accuracy = -1.0),
            read(accuracy = Double.NaN),
            read(accuracy = Double.POSITIVE_INFINITY),
            read(measuredAt = null),
        )

        assertEquals(nonsense.map { null }, nonsense)
    }

    @Test
    fun naviPosition_impossibleSpeed_isLeftOut() {
        listOf(null, 0.0, 0.29, 2.01, -1.0, Double.NaN, Double.POSITIVE_INFINITY).forEach { assertNull(read(speed = it)?.walkingSpeed) }
        assertEquals(6.0, read(speed = null)?.accuracyMeters)
        assertEquals(listOf<Double?>(0.3, 2.0), listOf(0.3, 2.0).map { read(speed = it)?.walkingSpeed })
    }
}
