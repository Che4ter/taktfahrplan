package app.taktfahrplan

import android.app.Application
import app.taktfahrplan.core.testing.FakeClock

/** Stands in for [TaktfahrplanApplication], which opens native libraries that the host lacks. */
class TestApplication : Application(), AppContainerOwner {
    override var container = AppContainer(FakeDataContainer(), FakeClock())
}
