package app.spendguard.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spendguard.data.Store
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun SettingsScreen(store: Store, lock: AppLock, visit: Int, modifier: Modifier, onForm: () -> Unit, say: (String) -> Unit) {
    // Kept outside key(visit): you may leave to copy the JSON from another app.
    var json by rememberSaveable { mutableStateOf("") }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    val activity = LocalActivity.current
    val ask = rememberOwnerCheck(lock, if (lock.on) "Turn off app lock" else "Turn on app lock") {
        store.changeLock(!lock.on); lock.unlock(); activity?.hideContents(lock.on)
        say(if (lock.on) "App lock is on." else "App lock is off.")
    }
    key(visit) {
    val context = LocalContext.current
    fun open(action: String, data: Uri? = null) = try { context.startActivity(Intent(action, data)) } catch (_: ActivityNotFoundException) { say("Your phone doesn't offer that settings page.") }

    fun <T> pick(launcher: ActivityResultLauncher<T>, input: T) = try { launcher.launch(input) } catch (_: ActivityNotFoundException) { say("This phone has no app for choosing files.") }

    fun save(uri: Uri?, text: String) {
        if (uri != null) try {
            context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }; say("Saved.")
        } catch (e: Exception) { say("Couldn't save the file: ${e.message}") }
    }
    val export = rememberLauncherForActivityResult(CreateDocument("text/csv")) { save(it, store.csv()) }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold) }
        item { LockSetting(store, lock) { if (!ask()) say("This phone can't check your screen lock.") } }
        item { WatchSettings(store, ::open) }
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
            PrivacyLink()
            DeleteEverything { store.deleteEverything(); activity?.hideContents(false) }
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
        PrivacyLink()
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
