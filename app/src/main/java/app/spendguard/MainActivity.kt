package app.spendguard

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import app.spendguard.ui.App
import app.spendguard.ui.AppTheme

class MainActivity : ComponentActivity() {
    /** Bumped on every return to the app, so dates and permission states are read afresh. */
    private val visit = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        val store = (application as SpendGuardApp).store
        setContent { AppTheme { App(store, visit.intValue) } }
    }

    override fun onResume() {
        super.onResume()
        visit.intValue++
    }
}
