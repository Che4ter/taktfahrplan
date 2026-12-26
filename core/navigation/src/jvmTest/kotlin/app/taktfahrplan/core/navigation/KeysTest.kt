package app.taktfahrplan.core.navigation

import androidx.navigation3.runtime.NavKey
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.SessionId
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class KeysTest {
    private val json = Json { serializersModule = navigationSerializersModule }

    @Test
    fun navigationKeys_savedAndRestored_areEqual() {
        val keys = listOf(
            NowKey,
            ScheduleKey,
            PlanKey,
            EventKey(SessionId("6a1f")),
            ShortlistKey(CongressDay.Day2),
            SettingsKey,
        )

        keys.forEach { key ->
            val serializer = PolymorphicSerializer(NavKey::class)
            assertEquals(key, json.decodeFromString(serializer, json.encodeToString(serializer, key)))
        }
    }

    @Test
    fun eventKey_serialized_carriesOnlyTheId() {
        assertEquals("""{"sessionId":"6a1f"}""", json.encodeToString(EventKey(SessionId("6a1f"))))
    }
}
