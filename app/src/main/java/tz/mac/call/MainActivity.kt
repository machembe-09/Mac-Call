package tz.mac.call

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import tz.mac.call.ui.AppRoot
import tz.mac.call.ui.MacTheme

class MainActivity : ComponentActivity() {
    val dialNumber = mutableStateOf<String?>(null)
    val openDial = mutableIntStateOf(0)
    val openRecents = mutableIntStateOf(0)
    val homeTab = mutableIntStateOf(1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        enableEdgeToEdge()
        handle(intent)
        setContent { MacTheme { AppRoot(this) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        if (i == null || i.data?.scheme == "macapp") return // imefunguliwa na Mac-App-Store
        when {
            i.action == Intent.ACTION_DIAL || i.action == Intent.ACTION_VIEW -> {
                dialNumber.value = i.data?.schemeSpecificPart ?: ""
                openDial.intValue = openDial.intValue + 1
            }
            i.getBooleanExtra("add_call", false) -> {
                dialNumber.value = ""
                openDial.intValue = openDial.intValue + 1
                i.removeExtra("add_call")
            }
            i.getBooleanExtra("recents", false) -> {
                homeTab.intValue = 1
                openRecents.intValue = openRecents.intValue + 1
                i.removeExtra("recents")
            }
        }
    }
}
