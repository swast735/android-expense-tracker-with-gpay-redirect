package app.spendguard.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** The same facts as PRIVACY.md in the project. Change both together. */
private val NOTICE = listOf(
    "In short" to "Everything stays on this phone. The app has no internet permission, no account, no ads and no tracking. Its developer never receives your data.",
    "What it keeps" to "Your plan, including income, insurance and EMIs. Your payments: amount, date, category, note, who you paid, their UPI ID and the payment reference. Your settings.",
    "Why" to "Only to show your budget, hold your limits and open your UPI app with the payment filled in.",
    "Camera" to "Used only to read a QR code when you scan. No picture is saved.",
    "Your UPI app" to "When you pay, the UPI ID, name, amount and note go to the UPI app you use. Its own privacy policy applies there. This app never sees your PIN.",
    "Your choices" to "You can see, correct and export your history. You can delete one entry, or everything, in Settings. Uninstalling deletes everything too. Data stays until you delete it. Files you exported stay where you saved them.",
    "Other people" to "Your history can hold the names of people you pay. Take care when you share an export.",
    "Questions or complaints" to "Open an issue at github.com/swast735/android-expense-tracker-with-gpay-redirect. Issues are public, so don't include personal details.",
)

@Composable
fun PrivacyLink() {
    var open by rememberSaveable { mutableStateOf(false) }
    LinkButton("Privacy notice") { open = true }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Privacy notice", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.testTag("notice").verticalScroll(rememberScrollState()), Arrangement.spacedBy(4.dp)) {
                (NOTICE.take(3) + WATCH_NOTICE + NOTICE.drop(3)).forEach { (title, body) ->
                    Text(title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall); Quiet(body)
                }
            }
        },
        confirmButton = { TextButton({ open = false }) { Text("Close") } },
    )
}

@Composable
fun DeleteEverything(onDelete: () -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    TextButton({ asking = true }) { Text("Delete all my data", color = MaterialTheme.colorScheme.error) }
    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text("Delete everything?", style = MaterialTheme.typography.titleLarge) },
        text = { Text("This erases your plan, history and settings from this app. It can't be undone. Files you exported and records in Google Pay or your bank are not affected.") },
        confirmButton = { TextButton({ asking = false; onDelete() }) { Text("Delete everything", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ asking = false }) { Text("Keep my data") } },
    )
}
