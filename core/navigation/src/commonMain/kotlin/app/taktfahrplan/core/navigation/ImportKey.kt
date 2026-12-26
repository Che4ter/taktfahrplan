package app.taktfahrplan.core.navigation

import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SharedSession
import app.taktfahrplan.core.model.SharedSessions
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * Sessions from another app, to put into the plan. They are in the key because nothing else has them after the process
 * died. [SharedSessions.of] keeps them small enough for that.
 */
@Serializable
public data class ImportKey(
    @Serializable(with = SharedSessionsSerializer::class) val shared: SharedSessions,
) : TaktfahrplanKey

internal object SharedSessionsSerializer : KSerializer<SharedSessions> {
    override val descriptor: SerialDescriptor = SavedSessions.serializer().descriptor

    override fun serialize(encoder: Encoder, value: SharedSessions): Unit =
        encoder.encodeSerializableValue(SavedSessions.serializer(), SavedSessions(value))

    override fun deserialize(decoder: Decoder): SharedSessions =
        decoder.decodeSerializableValue(SavedSessions.serializer()).toSharedSessions()
}

/** One list for each value, because saved state needs far more room for a list of objects. Missing values are empty. */
@Serializable
private class SavedSessions(
    val slugs: List<String>,
    val ids: List<String>,
    val titles: List<String>,
    val omitted: Int,
) {
    constructor(shared: SharedSessions) : this(
        slugs = shared.sessions.map { it.slug.orEmpty() },
        ids = shared.sessions.map { it.id?.value.orEmpty() },
        titles = shared.sessions.map { it.title.orEmpty() },
        omitted = shared.omitted,
    )

    fun toSharedSessions() = SharedSessions(
        sessions = slugs.indices.map { index ->
            SharedSession(
                slug = slugs[index].ifEmpty { null },
                id = ids[index].ifEmpty { null }?.let(::SessionId),
                title = titles[index].ifEmpty { null },
            )
        },
        omitted = omitted,
    )
}
