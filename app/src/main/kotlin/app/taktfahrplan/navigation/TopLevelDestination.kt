package app.taktfahrplan.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.taktfahrplan.R
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.navigation.NowKey
import app.taktfahrplan.core.navigation.PlanKey
import app.taktfahrplan.core.navigation.ScheduleKey
import app.taktfahrplan.core.navigation.TaktfahrplanKey

/** The entries of the navigation bar, in their order. */
internal enum class TopLevelDestination(
    val key: TaktfahrplanKey,
    @StringRes val label: Int,
    @DrawableRes val icon: Int,
    @DrawableRes val selectedIcon: Int,
) {
    Now(NowKey, R.string.now, TaktfahrplanIcons.Bolt, TaktfahrplanIcons.BoltFilled),
    Schedule(ScheduleKey, R.string.schedule, TaktfahrplanIcons.Calendar, TaktfahrplanIcons.CalendarFilled),
    Plan(PlanKey, R.string.my_day, TaktfahrplanIcons.Star, TaktfahrplanIcons.StarFilled),
    ;

    companion object {
        /** Where the app opens, and the last place before back leaves it. */
        val Start = Schedule
    }
}
