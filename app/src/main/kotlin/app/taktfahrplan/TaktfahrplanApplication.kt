package app.taktfahrplan

import android.app.Application

class TaktfahrplanApplication : Application() {
    val container: AppContainer by lazy { AppContainer() }
}
