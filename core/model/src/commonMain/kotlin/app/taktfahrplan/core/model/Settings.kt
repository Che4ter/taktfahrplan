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
    val positioning: Boolean = false,
    /** Whether an assistant may use the app. */
    val assistant: Boolean = false,
    /** The view of the schedule that was used last. */
    val scheduleView: ScheduleView = ScheduleView.Calendar,
    /** Whether the app has once shown that a session in a list can be swiped. */
    val swipeHintShown: Boolean = false,
    /** The same for the long press on a session in the calendar. */
    val longPressHintShown: Boolean = false,
)
