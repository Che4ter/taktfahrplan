package app.taktfahrplan.core.model

/** What the colour of a session stands for. */
public enum class ColorMode { Kind, Track }

/** The visitor's settings. */
public data class Settings(
    val colorMode: ColorMode,
    val reminders: Boolean,
    val positioning: Boolean,
    /** Whether an assistant may use the app. */
    val assistant: Boolean,
)
