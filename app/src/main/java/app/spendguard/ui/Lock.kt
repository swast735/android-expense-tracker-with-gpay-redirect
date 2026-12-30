package app.spendguard.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.spendguard.data.Store

/** Whether the app is locked. Lives as long as the process, so a restarted app always starts locked. */
class AppLock(private val context: Context, private val store: Store) {
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private var showing = 0
    /** When the app was last left. Null while it is in use; 0 before its first screen. */
    private var leftAt: Long? = 0
    var locked by mutableStateOf(true)
        private set

    /** Without a screen lock on the phone there is nothing to check against. Removing one needs the PIN. */
    val possible get() = keyguard.isDeviceSecure
    val on get() = store.appLock && possible

    /** Each of the app's own screens reports here, so moving between them, or turning the phone, isn't leaving. */
    fun shown() {
        showing++
        val since = leftAt
        if (since != null) locked = locked || !store.lockLater || SystemClock.elapsedRealtime() - since >= GRACE_MS
        leftAt = null
        if (!on) locked = false
    }
    /** Android can report [gone] seconds late, so a screen that knows it is being left says so at once. */
    fun leaving() { leftAt = SystemClock.elapsedRealtime() }
    fun gone(turning: Boolean) { if (--showing == 0 && !turning) leftAt = SystemClock.elapsedRealtime() }
    fun unlock() { locked = false }

    /** Android's own fingerprint, PIN or pattern screen. The app only learns yes or no. */
    @Suppress("DEPRECATION") // The replacement needs a newer Android than the oldest this app supports.
    fun question(title: String) = keyguard.createConfirmDeviceCredentialIntent(title, null)

    companion object { const val GRACE_MS = 60_000L }
}

/** Keeps the window out of screenshots and the recent apps view. */
fun Activity.hideContents(hide: Boolean) =
    if (hide) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)

/** Returns a function that asks for the phone's lock, then calls [onYes] if it was right. False when Android can't ask. */
@Composable
fun rememberOwnerCheck(lock: AppLock, title: String, onYes: () -> Unit): () -> Boolean {
    val launcher = rememberLauncherForActivityResult(StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) onYes() }
    return {
        val q = lock.question(title)
        try { if (q != null) launcher.launch(q); q != null } catch (_: ActivityNotFoundException) { false }
    }
}

/** Shows [content] only while unlocked. What you were typing is kept, not lost, when it locks. */
@Composable
fun Locked(lock: AppLock, content: @Composable () -> Unit) {
    val held = rememberSaveableStateHolder()
    if (lock.locked) LockScreen(lock) else held.SaveableStateProvider("app", content)
}

@Composable
private fun LockScreen(lock: AppLock) {
    val ask = rememberOwnerCheck(lock, "Unlock Spend Guard", lock::unlock)
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!asked) { asked = true; ask() } }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Text("Spend Guard is locked", style = MaterialTheme.typography.headlineMedium)
        Quiet("Use your fingerprint or your phone's PIN.")
        Button({ ask() }, Modifier.fillMaxWidth().padding(top = 12.dp).height(46.dp)) { Text("Unlock") }
    }
}

@Composable
fun LockSetting(store: Store, lock: AppLock, onChange: () -> Unit) = Panel {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("App lock", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(lock.on, { onChange() }, enabled = lock.possible)
    }
    Quiet(
        if (!lock.possible) "Set a screen lock on your phone first, then come back."
        else "Asks for your fingerprint or phone PIN when you come back. Also blocks screenshots and hides your amounts in recent apps."
    )
    if (lock.on) Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp)) {
        listOf(false to "Right away", true to "After 1 minute").forEach { (later, label) ->
            FilterChip(store.lockLater == later, { store.changeLockLater(later) }, { Text(label) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Lime.copy(alpha = .16f), selectedLabelColor = Ice))
        }
    }
}
