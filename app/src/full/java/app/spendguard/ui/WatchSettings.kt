package app.spendguard.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.spendguard.capture.CaptureService
import app.spendguard.data.Store
import app.spendguard.guard.GuardService

private fun enabled(context: Context, setting: String, service: Class<*>): Boolean =
    Settings.Secure.getString(context.contentResolver, setting).orEmpty().split(':')
        .any { ComponentName.unflattenFromString(it) == ComponentName(context, service) }

fun guardOn(context: Context) = enabled(context, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, GuardService::class.java)
fun captureOn(context: Context) = enabled(context, "enabled_notification_listeners", CaptureService::class.java)

/** The two features that watch other apps. The standard edition has its own version of this file, without them. */
@Composable
fun WatchSettings(store: Store, open: (String, Uri?) -> Unit) {
    val context = LocalContext.current
    var showApps by rememberSaveable { mutableStateOf(false) }
    val apps = remember(showApps) {
        val pm = context.packageManager
        if (!showApps) emptyList() else pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }.distinctBy { it.first }.filter { it.first != context.packageName }
            .sortedWith(compareBy({ it.first !in store.guarded }, { it.second.lowercase() }))
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Watch.entries.forEach { w ->
            val allowed = w.allowed(context); val agreed = w.key in store.agreed
            Toggle(w, allowed && agreed, if (allowed && !agreed) "Android allows this, but it does nothing until you agree." else null,
                onAgree = { store.agree(w.key, true); if (!allowed) open(w.settings, null) },
                onStop = { store.agree(w.key, false) })
            if (!agreed && allowed) LinkButton("Remove Android's permission too") { open(w.settings, null) }
        }
        if (!guardOn(context) || !captureOn(context)) {
            Quiet("If Android says \"Restricted setting\", open App info, tap the three dots, choose \"Allow restricted settings\", then try again.")
            LinkButton("Open App info") { open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")) }
        }
        LinkButton(if (showApps) "Hide app list" else "Choose which apps are paused") { showApps = !showApps }
        apps.forEach { (pkg, label) ->
            Row(Modifier.fillMaxWidth().clickable { store.guard(pkg, pkg !in store.guarded) }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(pkg in store.guarded, { store.guard(pkg, it) }); Text(label)
            }
        }
    }
}

/** Asks once the phone already allows a feature but you haven't agreed to it here, as after an update. */
@Composable
fun WatchReminder(store: Store) {
    val context = LocalContext.current
    val waiting = Watch.entries.filter { it.allowed(context) && it.key !in store.agreed }
    if (waiting.isNotEmpty()) Panel(MaterialTheme.colorScheme.secondaryContainer) {
        Text("${waiting.joinToString(" and ") { it.title }}: off until you agree. See Settings.")
    }
}

val WATCH_NOTICE = listOf(
    "Payment alerts (only if you agree)" to "The app looks at notifications from your SMS app and UPI apps. From a payment it keeps the amount, who was paid, the reference, the time and a number that helps it spot repeats. It doesn't keep the message. Everything else is ignored.",
    "Pausing apps (only if you agree)" to "The app sees which app you open, so it can pause the ones you chose. It can't read the screen and keeps no record of the apps you open.",
)

private enum class Watch(val key: String, val title: String, val detail: String, val ask: String, val settings: String, val allowed: (Context) -> Boolean) {
    PAUSE(Store.PAUSING, "Pause spending apps", "Opening Google Pay or a shopping app directly shows what you have left first. When the month's money is gone, the app is blocked.",
        "To do this, Spend Guard needs Android's accessibility access. It uses it only to see which app you open.\n\nIt can't read your screen, and it keeps no record of the apps you open. Nothing leaves this phone.",
        Settings.ACTION_ACCESSIBILITY_SETTINGS, ::guardOn),
    ALERTS(Store.ALERTS, "Read payment alerts", "Bank messages and UPI notifications are read on this phone, so spending elsewhere is counted too.",
        "To do this, Spend Guard needs Android's notification access. It looks only at notifications from your SMS app and UPI apps.\n\nFrom a payment it keeps the amount, who was paid, the reference, the time and a number that helps it spot repeats, not the message. Nothing leaves this phone.",
        "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS", ::captureOn),
}

@Composable
private fun Toggle(w: Watch, on: Boolean, waiting: String?, onAgree: () -> Unit, onStop: () -> Unit) = Panel {
    var asking by rememberSaveable { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(w.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text(if (on) "On" else "Off", color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
    }
    Quiet(waiting ?: w.detail)
    Spacer(Modifier.height(8.dp))
    if (on) OutlinedButton(onStop) { Text("Turn off") } else Button({ asking = true }) { Text("Turn on") }
    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text(w.title, style = MaterialTheme.typography.titleLarge) },
        text = { Text(w.ask + "\n\nThis is optional. You can turn it off here at any time.") },
        confirmButton = { TextButton({ asking = false; onAgree() }) { Text("I agree") } },
        dismissButton = { TextButton({ asking = false }) { Text("No thanks") } },
    )
}
