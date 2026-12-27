package app.taktfahrplan.core.navigation

import androidx.navigation3.runtime.NavKey
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SharedSession
import app.taktfahrplan.core.model.SharedSessions
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KeysTest {
    private val json = Json { serializersModule = navigationSerializersModule }

    @Test
    fun navigationKeys_savedAndRestored_areEqual() {
        val keys = listOf(
            NowKey,
            ScheduleKey,
            PlanKey,
            EventKey(SessionId("6a1f")),
            ImportKey(
                SharedSessions(
                    listOf(
                        SharedSession("lego", SessionId("6a1f"), "Lego"),
                        SharedSession(slug = null, id = null, title = "Shift"),
                        SharedSession("yoga", id = null, title = null),
                    ),
                    omitted = 3,
                ),
            ),
            ImportKey(SharedSessions.None),
            ShortlistKey(CongressDay.Day2),
            SettingsKey,
            LicensesKey,
            ImportSourceKey,
        )

        keys.forEach { key ->
            val serializer = PolymorphicSerializer(NavKey::class)
            assertEquals(key, json.decodeFromString(serializer, json.encodeToString(serializer, key)))
        }
    }

    @Test
    fun showsPlanChanges_onlyScreensWithSessions_isTrue() {
        val event = EventKey(SessionId("6a1f"))
        val shortlist = ShortlistKey(CongressDay.Day2)

        listOf(NowKey, ScheduleKey, PlanKey, event, shortlist).forEach { assertTrue(it.showsPlanChanges, "$it") }
        listOf(SettingsKey, ImportSourceKey, ImportKey(SharedSessions.None)).forEach { assertFalse(it.showsPlanChanges, "$it") }
    }

    @Test
    fun eventKey_serialized_carriesOnlyTheId() {
        assertEquals("""{"sessionId":"6a1f"}""", json.encodeToString(EventKey(SessionId("6a1f"))))
    }
}
