package app.taktfahrplan.core.model

/** What the colour of a session stands for. The settings store the names, so a renamed value is lost. */
public enum class ColorMode { Kind, Track }

/** How the visitor wants to see the schedule. The settings store the names, so a renamed value is lost. */
public enum class ScheduleView { Calendar, List }

/** Whether the app is light or dark. The settings store the names, so a renamed value is lost. */
public enum class Appearance {
    /** The app follows the dark theme setting of the device. */
    System,
    Light,
    Dark,
}

/** The visitor's settings. The default values are those of a new installation. */
public data class Settings(
    val colorMode: ColorMode = ColorMode.Kind,
    val appearance: Appearance = Appearance.System,
    val reminders: Boolean = true,
    /** Whether an assistant may use the app. */
    val assistant: Boolean = false,
    /** The view of the schedule that was used last. */
    val scheduleView: ScheduleView = ScheduleView.Calendar,
    /** Whether the visitor has seen or used the gestures that plan a session. */
    val pickHintShown: Boolean = false,
    /** Whether the visitor was told about Congress Navi, the other app that shows ways. */
    val naviSuggested: Boolean = false,
)
