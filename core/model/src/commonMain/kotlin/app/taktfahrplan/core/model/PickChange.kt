package app.taktfahrplan.core.model

/** A change of one pick that can still be undone. */
public data class PickChange(
    /** Tells changes with the same outcome apart. */
    val number: Int,
    /** What the session became, `null` if it was taken out of the plan. */
    val state: PickState?,
)
