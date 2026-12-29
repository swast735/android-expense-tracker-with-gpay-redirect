package app.spendguard.guard

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.spendguard.MainActivity
import app.spendguard.SpendGuardApp
import app.spendguard.model.MonthState
import app.spendguard.model.inr
import app.spendguard.ui.*
import kotlinx.coroutines.delay

const val PAUSE_SECONDS = 5
const val BLOCK_SECONDS = 60

/** Covers a spending app: a short pause while there is money, a real block when there is none. */
class PauseActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        val store = (application as SpendGuardApp).store
        val hidden = (application as SpendGuardApp).lock.on
        hideContents(hidden)
        val state = store.state()
        if (state == null) { finish(); return }
        val pkg = intent.getStringExtra(APP).orEmpty()
        val app = runCatching { packageManager.run { getApplicationLabel(getApplicationInfo(pkg, 0)).toString() } }.getOrDefault("this app")
        fun home() { startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish() }
        setContent {
            AppTheme {
                BackHandler { home() }
                PauseScreen(app, state, hidden, ::home, {
                    startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish()
                }) { store.grantPass(); finish() }
            }
        }
    }
    companion object { const val APP = "app" }
}

@Composable
fun PauseScreen(app: String, s: MonthState, hidden: Boolean, onHome: () -> Unit, onPayHere: () -> Unit, onContinue: () -> Unit) {
    val blocked = s.left <= 0
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(20.dp))
        Text(if (blocked) "$app is blocked" else "Before you open $app", style = MaterialTheme.typography.headlineMedium)
        // With the app lock on, whoever holds the phone shouldn't learn the amounts from here.
        if (!hidden) Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), Alignment.Center) {
            Orbit(s, 240.dp) { OrbitAmount(kotlin.math.abs(s.left).inr(), if (s.left < 0) "over your limit" else "left this month", if (blocked) Alarm else Ice, 26) }
        }
        if (hidden) Text(if (blocked) "This month's living money is gone." else "Unlock Spend Guard to see what you have left.")
        else if (blocked) Text("This month's living money is gone. ${s.spent.inr()} of ${s.budget.cap.inr()} is spent.")
        else Readout("Safe to spend today", wholeRupees(s.leftToday.coerceAtLeast(0)).inr())
        Spacer(Modifier.height(12.dp))
        Button(onHome, Modifier.fillMaxWidth().height(46.dp)) { Text("Leave it") }
        if (!blocked) {
            OutlinedButton(onPayHere, Modifier.fillMaxWidth().height(46.dp)) { Text("Pay from Spend Guard") }
            var left by rememberSaveable { mutableIntStateOf(PAUSE_SECONDS) }
            LaunchedEffect(Unit) { while (left > 0) { delay(1000); left-- } }
            TextButton(onContinue, Modifier.fillMaxWidth(), enabled = left == 0) { Text(if (left > 0) "Open $app in ${left}s" else "Open $app") }
        } else {
            Heading("Something that can't wait?")
            ReasonAndWait(BLOCK_SECONDS, "Open for 5 minutes") { onContinue() }
        }
    }
}
