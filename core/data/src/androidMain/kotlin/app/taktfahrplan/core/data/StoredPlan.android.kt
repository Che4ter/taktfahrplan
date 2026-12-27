package app.taktfahrplan.core.data

import android.content.Context
import app.taktfahrplan.core.data.db.PlanDatabase

/** Deletes the plan with everything that the database keeps beside it. Only to make room for one from a backup. */
public fun Context.deleteStoredPlan() {
    deleteDatabase(PlanDatabase.FILE_NAME)
}
