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
        Toggle("Pause spending apps", guardOn(context), "Opening Google Pay or a shopping app directly shows what you have left first. When the month's money is gone, the app is blocked.") { open(Settings.ACTION_ACCESSIBILITY_SETTINGS, null) }
        Toggle("Read payment alerts", captureOn(context), "Bank messages and UPI notifications are read on this phone, so spending elsewhere is counted too.") { open("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS", null) }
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

@Composable
private fun Toggle(title: String, on: Boolean, detail: String, onClick: () -> Unit) = Panel {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text(if (on) "On" else "Off", color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
    }
    Quiet(detail)
    Spacer(Modifier.height(8.dp))
    if (on) OutlinedButton(onClick) { Text("Change") } else Button(onClick) { Text("Turn on") }
}
