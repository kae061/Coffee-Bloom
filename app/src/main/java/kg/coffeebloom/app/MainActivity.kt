package kg.coffeebloom.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kg.coffeebloom.app.data.BloomTheme
import kg.coffeebloom.app.ui.*

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val store: BloomViewModel by viewModels()
    @Inject internal lateinit var pilotOrders: PilotOrderClient
    private var pendingWidgetIntent by mutableStateOf<Intent?>(null)

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingWidgetIntent = if (savedInstanceState == null) intent else savedInstanceState.getParcelable("bloom_widget_intent")
        enableEdgeToEdge()
        setContent {
            val ui by store.state.collectAsStateWithLifecycle()
            val motion = rememberSystemMotionEnabled()
            val dark = when(ui.settings.theme) {
                BloomTheme.System -> isSystemInDarkTheme()
                BloomTheme.Light -> false
                BloomTheme.Dark -> true
            }
            val visualStyle = if (dark) AltDarkStyle else AltStyle
            val colors = if (dark && ui.settings.designMode == UiDesignMode.Classic) bloomColors else visualStyle.colors
            SideEffect {
                val style = if (!dark) SystemBarStyle.light(colors.background.toArgb(), colors.background.toArgb())
                    else SystemBarStyle.dark(colors.background.toArgb())
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            CompositionLocalProvider(LocalBloomMotion provides motion, LocalBloomStyle provides visualStyle) {
                MaterialTheme(colorScheme = colors) {
                    BloomRoot(store, ui, pilotOrders, pendingWidgetIntent) { handled ->
                        if (pendingWidgetIntent === handled) pendingWidgetIntent = null
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingWidgetIntent = intent
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putParcelable("bloom_widget_intent", pendingWidgetIntent)
    }
}
