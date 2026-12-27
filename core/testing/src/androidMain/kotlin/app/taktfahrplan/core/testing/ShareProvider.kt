package app.taktfahrplan.core.testing

import android.content.Context

/**
 * Call it before a test that shares a picture. Robolectric gives every test folders of its own, but the provider of the
 * pictures remembers those of the test before until it starts again.
 */
public fun Context.startShareProvider() {
    contentResolver.acquireContentProviderClient("$packageName.share")?.close()
}
