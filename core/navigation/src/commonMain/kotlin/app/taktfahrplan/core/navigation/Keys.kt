package app.taktfahrplan.core.navigation

import androidx.navigation3.runtime.NavKey
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.model.SessionId
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass

/** A place in the app. Features reach each other through these keys only. */
public sealed interface TaktfahrplanKey : NavKey {
    /** Whether the visitor sees there what has changed in their plan. The change stays news until they confirm it. */
    public val showsPlanChanges: Boolean
        get() = false
}

/** What is on now and what comes next. */
@Serializable
public data object NowKey : TaktfahrplanKey {
    override val showsPlanChanges: Boolean
        get() = true
}

/** The whole schedule. */
@Serializable
public data object ScheduleKey : TaktfahrplanKey {
    override val showsPlanChanges: Boolean
        get() = true
}

/** The visitor's plan. */
@Serializable
public data object PlanKey : TaktfahrplanKey {
    override val showsPlanChanges: Boolean
        get() = true
}

/** One session in detail. */
@Serializable
public data class EventKey(
    @Serializable(with = SessionIdSerializer::class) val sessionId: SessionId,
) : TaktfahrplanKey {
    override val showsPlanChanges: Boolean
        get() = true
}

/** The sessions of one day, one at a time, to keep or to drop. */
@Serializable
public data class ShortlistKey(val day: CongressDay) : TaktfahrplanKey {
    override val showsPlanChanges: Boolean
        get() = true
}

/** The settings. */
@Serializable
public data object SettingsKey : TaktfahrplanKey

/** The licenses of the libraries in the app. */
@Serializable
public data object LicensesKey : TaktfahrplanKey

/** Where the visitor hands over favourites as a file or a copied text. */
@Serializable
public data object ImportSourceKey : TaktfahrplanKey

/** Every key, so that a saved back stack restores without reflection and survives code shrinking. */
public val navigationSerializersModule: SerializersModule = SerializersModule {
    polymorphic(NavKey::class) {
        subclass(NowKey::class)
        subclass(ScheduleKey::class)
        subclass(PlanKey::class)
        subclass(EventKey::class)
        subclass(ImportKey::class)
        subclass(ImportSourceKey::class)
        subclass(ShortlistKey::class)
        subclass(SettingsKey::class)
        subclass(LicensesKey::class)
    }
}

internal object SessionIdSerializer : KSerializer<SessionId> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("SessionId", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: SessionId): Unit = encoder.encodeString(value.value)

    override fun deserialize(decoder: Decoder): SessionId = SessionId(decoder.decodeString())
}
