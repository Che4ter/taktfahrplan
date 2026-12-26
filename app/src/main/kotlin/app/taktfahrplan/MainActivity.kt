package app.taktfahrplan

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.navigation.ImportKey
import app.taktfahrplan.navigation.AppNavigation
import app.taktfahrplan.navigation.rememberNavigator

class MainActivity : ComponentActivity() {
    private val shareInbox: ShareInbox by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (intent.isNewFor(savedInstanceState)) shareInbox.receive(intent)
        val container = (application as AppContainerOwner).container
        setContent {
            val navigator = rememberNavigator()
            val shared = shareInbox.shared
            LaunchedEffect(shared) {
                if (shared != null) {
                    navigator.openImport(ImportKey(shared))
                    shareInbox.onOpened()
                }
            }
            TaktfahrplanTheme { AppNavigation(container, navigator) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        shareInbox.receive(intent)
    }
}
