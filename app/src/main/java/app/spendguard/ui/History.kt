package app.spendguard.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.spendguard.data.Store
import app.spendguard.model.*
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun dateOf(e: Expense) = Instant.ofEpochMilli(e.at).atZone(ZoneId.systemDefault()).toLocalDate()

private fun bucketName(store: Store, bucket: String): String {
    val id = bucket.substringAfter(':')
    return when {
        bucket == Expense.IGNORE -> "Not counted"
        id == FLEXIBLE -> "Everything else"
        id == Plan.FUND_DEPOSIT || id == Plan.FUND_SEED -> store.commitments().firstOrNull { it.id == id }?.label ?: "Insurance fund"
        else -> store.plan.essentials.firstOrNull { it.id == id }?.label ?: store.plan.fixed.firstOrNull { it.id == id }?.label
            ?: store.plan.policies.firstOrNull { it.id == id }?.provider ?: store.plan.emis.firstOrNull { it.id == id }?.label ?: Plan.pretty(id)
    }
}

@Composable
fun HistoryScreen(store: Store, modifier: Modifier) {
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    val review = store.expenses.filter { it.status == Status.REVIEW }
    val months = store.expenses.filter { it.status != Status.REVIEW }.groupBy { YearMonth.from(dateOf(it)) }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp, 16.dp)) {
        item { Text("History", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold) }
        if (store.expenses.isEmpty()) item { Quiet("Nothing yet. Payments you make or record will be listed here.") }
        if (review.isNotEmpty()) {
            item { Heading("Check these"); Quiet("Read from payment alerts. Tap to confirm where each one belongs.") }
            items(review, { it.id }) { Line(store, it) { editing = it.id } }
        }
        months.forEach { (m, list) ->
            item(m.toString()) { Heading(m.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))) }
            items(list, { it.id }) { Line(store, it) { editing = it.id } }
        }
    }
    editing?.let { store.find(it) }?.let { Edit(store, it) { editing = null } }
}

@Composable
private fun Line(store: Store, e: Expense, onClick: () -> Unit) = Column(Modifier.clickable(onClick = onClick).padding(vertical = 10.dp)) {
    val state = store.state()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Dot(e.envelopeId?.let { id -> state?.let { ringColor(it, id) } } ?: MaterialTheme.colorScheme.outline, hollow = e.status != Status.DONE)
        Column(Modifier.weight(1f)) {
            Text(e.payee.ifBlank { e.vpa }.ifBlank { e.note }.ifBlank { bucketName(store, e.bucket) })
            Quiet("${dateOf(e).format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))}, ${bucketName(store, e.bucket)}" + if (e.status == Status.PENDING) ", unconfirmed" else "")
            e.override?.let { Text("Emergency: $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
        }
        Text(e.paise.inr(), style = Figures)
    }
    HorizontalDivider(Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.surfaceVariant)
}

@Composable
private fun Edit(store: Store, e: Expense, onClose: () -> Unit) {
    var bucket by rememberSaveable(e.id) { mutableStateOf(e.bucket) }
    // Commitments are paid once, so only offer those still open (or the one already chosen).
    val fixed = store.commitments().filter { it.kind != Kind.RESERVE && (store.entryFor(it) == null || Expense.FIX + it.id == e.bucket) }
    val options = (store.plan.essentials.map { Expense.ENV + it.id } + (Expense.ENV + FLEXIBLE) + fixed.map { Expense.FIX + it.id } + Expense.IGNORE + e.bucket).distinct()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("${e.paise.inr()} ${e.payee}".trim(), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { b ->
                    Row(Modifier.fillMaxWidth().clickable { bucket = b }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(bucket == b, { bucket = b })
                        Text(if (b == Expense.IGNORE) "Don't count it (own transfer, card bill)" else bucketName(store, b))
                    }
                }
            }
        },
        confirmButton = {
            TextButton({
                val month = if (bucket == e.bucket) e.month else if (bucket.startsWith(Expense.FIX)) store.planMonth() else YearMonth.from(dateOf(e))
                store.update(e.copy(bucket = bucket, month = month, status = if (e.status == Status.REVIEW) Status.DONE else e.status))
                onClose()
            }) { Text(if (e.status == Status.REVIEW) "Confirm" else "Save") }
        },
        dismissButton = { TextButton({ store.delete(e.id); onClose() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
    )
}
