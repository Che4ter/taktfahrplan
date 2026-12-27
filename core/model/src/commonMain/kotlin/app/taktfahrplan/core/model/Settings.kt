package app.taktfahrplan.core.model

/** What the colour of a session stands for. The settings store the names, so a renamed value is lost. */
public enum class ColorMode { Kind, Track }

/** The visitor's settings. The default values are those of a new installation. */
public data class Settings(
    val colorMode: ColorMode = ColorMode.Kind,
    val reminders: Boolean = true,
    val positioning: Boolean = false,
    /** Whether an assistant may use the app. */
    val assistant: Boolean = false,
    /** Whether the app has once shown that a session in a list can be swiped. */
    val swipeHintShown: Boolean = false,
    /** The same for the long press on a session in the calendar. */
    val longPressHintShown: Boolean = false,
)
