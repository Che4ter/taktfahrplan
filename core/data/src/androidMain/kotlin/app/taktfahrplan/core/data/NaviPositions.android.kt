package app.taktfahrplan.core.data

import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.os.RemoteException
import app.taktfahrplan.core.model.NaviPosition
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val AUTHORITY = "app.congressnavi.position"
private const val LEVEL = "level"
private const val X = "x"
private const val Y = "y"
private const val ACCURACY = "accuracy_m"
private const val MEASURED_AT = "measured_at"
private const val SPEED = "speed_mps"

/**
 * Asks Congress Navi where the visitor is. The answer is `null` without that app, if it is too old to know this one, if it
 * has no recent position, and if anything goes wrong over there. [dispatcher] is where the call waits for its answer.
 */
public suspend fun ContentResolver.readNaviPosition(dispatcher: CoroutineDispatcher = Dispatchers.IO): NaviPosition? =
    withContext(dispatcher) {
        try {
            // Through the unstable client, because with the usual one the system ends this app too if the other one crashes.
            acquireUnstableContentProviderClient(AUTHORITY)?.use { client ->
                client.query(Uri.parse("content://$AUTHORITY/current"), arrayOf(LEVEL, X, Y, ACCURACY, MEASURED_AT, SPEED), null, null, null)
                    ?.use { it.naviPosition() }
            }
        } catch (_: RemoteException) {
            null
        } catch (_: RuntimeException) {
            // A missing permission, and whatever else the other app or its data can cause.
            null
        }
    }

private fun Cursor.naviPosition(): NaviPosition? {
    if (!moveToFirst()) return null
    return naviPositionOf(
        level = value(LEVEL, Cursor::getString),
        x = value(X, Cursor::getDouble),
        y = value(Y, Cursor::getDouble),
        accuracyMeters = value(ACCURACY, Cursor::getDouble),
        measuredAt = value(MEASURED_AT, Cursor::getLong),
        speed = value(SPEED, Cursor::getDouble),
    )
}

private fun <T> Cursor.value(column: String, read: Cursor.(Int) -> T): T? =
    getColumnIndex(column).takeIf { it >= 0 && !isNull(it) }?.let { read(it) }
