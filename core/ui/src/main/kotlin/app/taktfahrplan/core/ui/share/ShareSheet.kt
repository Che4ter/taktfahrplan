package app.taktfahrplan.core.ui.share

import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipDescription
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.service.chooser.ChooserAction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.ui.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PNG = "image/png"

/**
 * Opens the share sheet of Android for a session. It shares a text, and has an action to share a picture in the colours of
 * [colorMode] with that text instead. While one sheet is on its way, further calls do nothing.
 */
@Composable
public fun rememberSessionSharing(colorMode: ColorMode): (SessionToShare) -> Unit {
    var shared by remember { mutableStateOf<SessionToShare?>(null) }
    shared?.let { ShareSession(it, colorMode, onOpened = { shared = null }) }
    return remember { { if (shared == null) shared = it } }
}

@Composable
private fun ShareSession(session: SessionToShare, colorMode: ColorMode, onOpened: () -> Unit) {
    val context = LocalContext.current
    val title = session.title.shortened()
    val text = shareText(session)
    val card = shareCard(session, colorMode)
    val asPicture = stringResource(R.string.share_as_picture)
    LaunchedEffect(session) {
        val uri = withContext(Dispatchers.Default) { CardFiles(context).add(card.draw().asAndroidBitmap()) }
        val picture = uri?.let { ClipData(ClipDescription(card.description, arrayOf(PNG)), ClipData.Item(it)) }
        context.startActivity(context.shareSheet(title, text, picture, asPicture))
        onOpened()
    }
}

/** Opens the share sheet of Android for a plain [text]. */
@Composable
public fun ShareTextSheet(title: String, text: String, onOpened: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(title, text) {
        context.startActivity(context.chooser(message(title, text)))
        onOpened()
    }
}

/** For a text with the [picture] as its preview, and with [asPicture] as the name of the action that shares the picture itself. */
internal fun Context.shareSheet(title: String, text: String, picture: ClipData?, asPicture: String): Intent {
    if (picture == null) return chooser(message(title, text))
    val pictureMessage = message(title, text).setType(PNG).withPicture(picture)
        .putExtra(Intent.EXTRA_STREAM, picture.getItemAt(0).uri)
    val open = PendingIntent.getActivity(
        this,
        0,
        chooser(pictureMessage).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        // An update would keep the address of the picture before.
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT,
    )
    val action = ChooserAction.Builder(Icon.createWithResource(this, TaktfahrplanIcons.Image), asPicture, open).build()
    return chooser(message(title, text).withPicture(picture))
        .putExtra(Intent.EXTRA_CHOOSER_CUSTOM_ACTIONS, arrayOf(action))
}

private fun message(title: String, text: String) = Intent(Intent.ACTION_SEND)
    .setType("text/plain")
    .putExtra(Intent.EXTRA_TITLE, title)
    .putExtra(Intent.EXTRA_SUBJECT, title)
    .putExtra(Intent.EXTRA_TEXT, text)

/** The share sheet, and the app that is chosen there, may read the [picture] and nothing else. */
private fun Intent.withPicture(picture: ClipData) = apply {
    clipData = picture
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}

/** The share sheet without this app, which takes texts itself and could do nothing with its own. */
private fun Context.chooser(message: Intent): Intent {
    val self = packageManager.getLaunchIntentForPackage(packageName)?.component
    return Intent.createChooser(message, null)
        .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, listOfNotNull(self).toTypedArray())
}
