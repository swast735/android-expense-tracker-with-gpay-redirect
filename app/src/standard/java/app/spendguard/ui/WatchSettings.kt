package app.spendguard.ui

import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import app.spendguard.data.Store

/** This edition can't watch other apps; the full one has its own version of this file. */
@Composable
@Suppress("UNUSED_PARAMETER")
fun WatchSettings(store: Store, open: (String, Uri?) -> Unit) = Panel {
    Text("Standard edition", style = MaterialTheme.typography.titleMedium)
    Quiet("Limits apply to payments you make or record here. Pausing other apps and reading payment alerts are only in the full edition, on the project's GitHub page. It installs over this one and keeps your data.")
}

/** Nothing here watches other apps, so there is nothing to agree to or explain. */
@Composable
@Suppress("UNUSED_PARAMETER")
fun WatchReminder(store: Store) = Unit

val WATCH_NOTICE = emptyList<Pair<String, String>>()
