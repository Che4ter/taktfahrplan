package app.taktfahrplan.core.data

import app.taktfahrplan.core.model.Position
import app.taktfahrplan.core.model.PositionSource
import app.taktfahrplan.core.model.RoomId
import kotlinx.coroutines.flow.first
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What [PositionRepository] promises. [repository] must be new. */
internal suspend fun checkPosition(repository: PositionRepository) {
    assertNull(repository.position.first())
    assertEquals(emptyList(), repository.recentRooms.first())

    listOf("one", "two", "three", "four", "five", "three").forEach { repository.setRoom(RoomId(it)) }
    assertEquals(chosen("three"), repository.position.first())
    assertEquals(recentRooms, repository.recentRooms.first())

    val measured = Position(RoomId("six"), PositionSource.Wifi, precisionMeters = 12.5)
    repository.update(measured)
    assertEquals(measured, repository.position.first())

    val nowhere = Position(roomId = null, PositionSource.Wifi, precisionMeters = null)
    repository.update(nowhere)
    assertEquals(nowhere, repository.position.first())
    assertEquals(recentRooms, repository.recentRooms.first())
}

/** What [checkPosition] leaves behind. */
internal val recentRooms = listOf("three", "five", "four", "two").map(::RoomId)

internal fun chosen(room: String) = Position(RoomId(room), PositionSource.Manual, precisionMeters = null)
