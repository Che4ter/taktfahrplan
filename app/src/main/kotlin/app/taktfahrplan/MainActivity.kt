package app.taktfahrplan

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.navigation.AppNavigation

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as AppContainerOwner).container
        setContent {
            TaktfahrplanTheme { AppNavigation(container) }
        }
    }
}
