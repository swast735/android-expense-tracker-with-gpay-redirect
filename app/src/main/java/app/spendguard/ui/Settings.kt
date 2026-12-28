package app.spendguard.ui

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spendguard.capture.CaptureService
import app.spendguard.data.Store
import app.spendguard.guard.GuardService
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun enabled(context: Context, setting: String, service: Class<*>): Boolean =
    Settings.Secure.getString(context.contentResolver, setting).orEmpty().split(':')
        .any { ComponentName.unflattenFromString(it) == ComponentName(context, service) }

fun guardOn(context: Context) = enabled(context, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, GuardService::class.java)
fun captureOn(context: Context) = enabled(context, "enabled_notification_listeners", CaptureService::class.java)

@Composable
fun SettingsScreen(store: Store, visit: Int, modifier: Modifier, onForm: () -> Unit, say: (String) -> Unit) {
    // Kept outside key(visit): you may leave to copy the JSON from another app.
    var json by rememberSaveable { mutableStateOf("") }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    key(visit) {
    val context = LocalContext.current
    var showApps by rememberSaveable { mutableStateOf(false) }
    fun open(action: String, data: Uri? = null) = try { context.startActivity(Intent(action, data)) } catch (_: ActivityNotFoundException) { say("Your phone doesn't offer that settings page.") }

    fun <T> pick(launcher: ActivityResultLauncher<T>, input: T) = try { launcher.launch(input) } catch (_: ActivityNotFoundException) { say("This phone has no app for choosing files.") }

    fun save(uri: Uri?, text: String) {
        if (uri != null) try {
            context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }; say("Saved.")
        } catch (e: Exception) { say("Couldn't save the file: ${e.message}") }
    }
    val export = rememberLauncherForActivityResult(CreateDocument("text/csv")) { save(it, store.csv()) }
    val apps = remember(showApps) {
        val pm = context.packageManager
        if (!showApps) emptyList() else pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }.distinctBy { it.first }.filter { it.first != context.packageName }
            .sortedWith(compareBy({ it.first !in store.guarded }, { it.second.lowercase() }))
    }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold) }
        item {
            Toggle("Pause spending apps", guardOn(context), "Opening Google Pay or a shopping app directly shows what you have left first. When the month's money is gone, the app is blocked.") { open(Settings.ACTION_ACCESSIBILITY_SETTINGS) }
        }
        item {
            Toggle("Read payment alerts", captureOn(context), "Bank messages and UPI notifications are read on this phone, so spending elsewhere is counted too.") { open("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS") }
        }
        if (!guardOn(context) || !captureOn(context)) item {
            Quiet("If Android says \"Restricted setting\", open App info, tap the three dots, choose \"Allow restricted settings\", then try again.")
            LinkButton("Open App info") { open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")) }
        }
        item { LinkButton(if (showApps) "Hide app list" else "Choose which apps are paused") { showApps = !showApps } }
        items(apps, { it.first }) { (pkg, label) ->
            Row(Modifier.fillMaxWidth().clickable { store.guard(pkg, pkg !in store.guarded) }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(pkg in store.guarded, { store.guard(pkg, it) }); Text(label)
            }
        }
        item {
            val plan = store.plan
            fun name(m: YearMonth) = m.format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH))
            Heading("Your plan")
            Panel {
                Text(if (plan.yearly) "${name(plan.start)} to ${name(plan.lastMonth)}" else "Starts ${name(plan.start)}", style = MaterialTheme.typography.titleMedium)
                Quiet("Change it in a form or as JSON. Both edit the same plan. After the last month, its amounts repeat. Changing the plan keeps your history.")
                Button(onForm, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Edit in a form") }
                Text("Or use JSON", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
                PlanBox(store, json, problem, { json = it }, { problem = it }, say)
            }
        }
        item {
            Heading("Your data")
            Quiet("This app has no internet permission, so everything stays on this phone. Export gives you a list to read. It is not a backup: the app can't load it back, and uninstalling erases your history.")
            OutlinedButton({ pick(export, "spend-guard.csv") }, Modifier.padding(top = 8.dp)) { Text("Export history") }
        }
    }
}
}

/** Shown until a plan is loaded. */
@Composable
fun SetupScreen(store: Store, modifier: Modifier, onForm: () -> Unit, say: (String) -> Unit) {
    var json by rememberSaveable { mutableStateOf("") }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp, 16.dp), Arrangement.spacedBy(6.dp)) {
        Text("Set up your plan", style = MaterialTheme.typography.headlineMedium)
        Quiet("Your limits, categories, payments and savings all come from your plan. Nothing is limited until you add one.")
        if (store.expenses.isNotEmpty()) Quiet("Your history is safe and comes back once a plan is loaded.")
        Button(onForm, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Fill in a form") }
        Text("Or paste JSON", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
        PlanBox(store, json, problem, { json = it }, { problem = it }, say)
    }
}

@Composable
private fun PlanBox(store: Store, json: String, problem: String?, onJson: (String) -> Unit, onProblem: (String?) -> Unit, say: (String) -> Unit) {
    OutlinedTextField(
        json, { onJson(it); onProblem(null) }, Modifier.fillMaxWidth().padding(top = 8.dp).height(260.dp).testTag("json"),
        placeholder = { Text("Paste your plan JSON here") }, isError = problem != null,
        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
    )
    problem?.let { Text(it, Modifier.testTag("problem"), color = MaterialTheme.colorScheme.error) }
    Button({
        try { store.importPlan(json); onJson(""); say("New plan in use.") }
        catch (e: IllegalArgumentException) { onProblem("This plan can't be used: ${e.message?.removeSuffix(".")}." + if (store.hasPlan) " Your old plan is unchanged." else "") }
    }, Modifier.fillMaxWidth().padding(top = 8.dp), enabled = json.isNotBlank()) { Text("Use this plan") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ onJson(store.samplePlan()); onProblem(null) }) { Text("Show sample") }
        if (store.hasPlan) OutlinedButton({ onJson(store.currentPlan()); onProblem(null) }) { Text("Show my plan") }
    }
    if (json.isNotEmpty()) TextButton({ onJson(""); onProblem(null) }) { Text("Clear") }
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
