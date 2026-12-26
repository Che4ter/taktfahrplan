package app.taktfahrplan.core.model

/** What became of the last change of a pick. */
public sealed interface PickChange {
    /** Tells changes with the same outcome apart. */
    public val number: Int

    /** The change is stored and can be undone. */
    public data class Saved(
        override val number: Int,
        /** What the session became, `null` if it was taken out of the plan. */
        val state: PickState?,
    ) : PickChange

    /** The device could not store the change, so the plan is as it was before. */
    public data class Failed(
        override val number: Int,
        /** Whether an undo failed, which can be tried again. */
        val canUndo: Boolean,
    ) : PickChange
}
