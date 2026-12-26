package app.taktfahrplan.core.data.db

import androidx.room3.ColumnTypeConverter
import kotlinx.serialization.json.Json
import kotlin.time.Instant

internal object Converters {
    @ColumnTypeConverter
    fun toEpochMilliseconds(instant: Instant): Long = instant.toEpochMilliseconds()

    @ColumnTypeConverter
    fun toInstant(epochMilliseconds: Long): Instant = Instant.fromEpochMilliseconds(epochMilliseconds)

    @ColumnTypeConverter
    fun toJson(texts: List<String>): String = Json.encodeToString(texts)

    @ColumnTypeConverter
    fun toTexts(json: String): List<String> = Json.decodeFromString(json)
}
