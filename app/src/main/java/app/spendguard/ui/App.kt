package app.spendguard.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.spendguard.data.Store
import app.spendguard.model.*
import app.spendguard.upi.Payee
import app.spendguard.upi.Upi
import kotlinx.coroutines.launch

enum class Tab(val label: String) { TODAY("Today"), FIXED("Fixed"), HISTORY("History"), SETTINGS("Settings") }

@Composable
fun App(store: Store, lock: AppLock, visit: Int) {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    var spending by rememberSaveable { mutableStateOf(false) }
    var form by rememberSaveable { mutableStateOf(false) }
    var scanFirst by rememberSaveable { mutableStateOf(false) }
    var fixedId by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun say(text: String) { scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(text) } }
    fun close() { spending = false; fixedId = null }

    val upi = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        val e = store.find(store.inFlight)
        store.inFlight = 0
        // A bank alert may already have settled it while the UPI app was open.
        if (e != null && e.status == Status.PENDING) {
            val (outcome, ref) = Upi.outcome(result.data?.getStringExtra("response"))
            when (outcome) {
                Upi.Outcome.SUCCESS -> { store.update(e.copy(status = Status.DONE, ref = ref ?: e.ref)); say("Paid ${e.paise.inr()}") }
                Upi.Outcome.FAILED -> { store.delete(e.id); say("Payment failed. ${e.paise.inr()} is back in your budget.") }
                Upi.Outcome.UNKNOWN -> tab = Tab.TODAY
            }
        }
    }

    fun pay(draft: Expense, payee: Payee) {
        val id = store.add(draft.copy(status = Status.PENDING, source = Source.PAY))
        store.inFlight = id
        store.grantPass()
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(Upi.link(payee, draft.paise, draft.note)))
        try {
            try { upi.launch(Intent(view).setPackage(Upi.GPAY)) }
            catch (_: ActivityNotFoundException) { upi.launch(view); say("Google Pay isn't installed, so your other UPI app was opened.") }
            close(); tab = Tab.TODAY
        } catch (_: ActivityNotFoundException) {
            store.delete(id); store.inFlight = 0
            say("No UPI app found. Install Google Pay, then try again.")
        }
    }

    /** For payments Google Pay refuses from a link: you paste the ID there yourself. */
    fun openGpay(e: Expense) {
        val open = context.packageManager.getLaunchIntentForPackage(Upi.GPAY)
        if (open == null) { say("Google Pay isn't installed."); return }
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("UPI ID", e.vpa))
        store.grantPass()
        context.startActivity(open)
    }

    if (form) {
        Scaffold(containerColor = Color.Transparent, snackbarHost = { SnackbarHost(snackbar) }) { pad ->
            PlanForm(store, Modifier.padding(pad).consumeWindowInsets(pad).imePadding(), { form = false }, ::say)
        }
        return
    }

    if (!store.hasPlan) {
        Scaffold(containerColor = Color.Transparent, snackbarHost = { SnackbarHost(snackbar) }) { pad ->
            SetupScreen(store, Modifier.padding(pad).consumeWindowInsets(pad).imePadding(), { form = true }, ::say)
        }
        return
    }

    if (spending) {
        val c = fixedId?.let { id -> store.commitments().firstOrNull { it.id == id } }
        BackHandler { close() }
        Scaffold(containerColor = Color.Transparent, snackbarHost = { SnackbarHost(snackbar) }) { pad ->
            SpendScreen(store, visit, c, scanFirst, Modifier.padding(pad).consumeWindowInsets(pad).imePadding(), ::close, ::pay) { store.add(it); close(); say("Recorded ${it.paise.inr()}") }
        }
        return
    }

    BackHandler(tab != Tab.TODAY) { tab = Tab.TODAY }
    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = Color.Transparent) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(tab == t, { tab = t }, label = { Text(t.label) }, colors = NavigationBarItemDefaults.colors(Lime, Lime, Color.Transparent, Mist, Mist), icon = {
                        Icon(when (t) { Tab.TODAY -> Icons.Default.Home; Tab.FIXED -> Icons.Default.DateRange; Tab.HISTORY -> Icons.AutoMirrored.Filled.List; Tab.SETTINGS -> Icons.Default.Settings }, null, Modifier.size(21.dp))
                    })
                }
            }
        },
    ) { pad ->
        val m = Modifier.padding(pad)
        when (tab) {
            Tab.TODAY -> TodayScreen(store, visit, m, { scanFirst = it; spending = true }, ::openGpay)
            Tab.FIXED -> FixedScreen(store, visit, m) { fixedId = it; scanFirst = false; spending = true }
            Tab.HISTORY -> HistoryScreen(store, m)
            Tab.SETTINGS -> SettingsScreen(store, lock, visit, m.consumeWindowInsets(pad).imePadding(), { form = true }, ::say)
        }
    }
}
