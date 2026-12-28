package app.taktfahrplan.core.model

/** What became of the last change of a pick or of anything else in the plan. */
public sealed interface PickChange {
    /** Tells changes with the same outcome apart. */
    public val number: Int

    /** The change is stored and can be undone. */
    public data class Saved(
        override val number: Int,
        /** What the session became, `null` if it was taken out of the plan. */
        val state: PickState?,
    ) : PickChange

    /** Another change of the plan is stored and can be undone. */
    public data class Edited(override val number: Int, val edit: PlanEdit) : PickChange

    /** The device could not store the change, so the plan is as it was before. */
    public data class Failed(
        override val number: Int,
        /** Whether an undo failed, which can be tried again. */
        val canUndo: Boolean,
    ) : PickChange
}

/** The changes of a plan that are not about the pick of one session. */
public enum class PlanEdit {
    /** A session was turned down, together with its repetitions. */
    Dismissed,

    /** The same was taken back later than an undo can. */
    ShownAgain,

    /** An own entry was added or changed. */
    OwnSaved,
    OwnDeleted,

    /** A session was marked as watched. */
    Watched,

    /** The mark was taken off again. */
    NotWatched,
}
