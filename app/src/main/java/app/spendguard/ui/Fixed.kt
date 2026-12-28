package app.spendguard.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.spendguard.data.Store
import app.spendguard.model.*
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun FixedScreen(store: Store, visit: Int, modifier: Modifier, onPay: (String) -> Unit) = key(visit) {
    val month = store.planMonth()
    val list = store.commitments()
    val open = list.filter { it.kind != Kind.RESERVE && store.entryFor(it) == null }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Quiet(if (open.isEmpty()) "Everything is done." else "${open.sumOf { it.paise }.inr()} still to go out. None of it comes from your living money.")
            store.plan.month(month, store.scenario)?.note?.takeIf { it.isNotEmpty() }?.let { Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium) }
        }
        items(list, { it.id }) { c ->
            val done = store.entryFor(c)
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dot(if (done != null || c.kind == Kind.RESERVE) MaterialTheme.colorScheme.outline else Lime, hollow = done == null && c.kind != Kind.RESERVE)
                    Column(Modifier.weight(1f)) {
                        Text(c.label)
                        val word = when {
                            done == null -> null
                            done.status == Status.PENDING -> "Waiting for your answer on Today"
                            c.kind == Kind.FUND_IN -> "Set aside"
                            else -> "Paid"
                        }
                        val due = c.due?.let { "Due ${it.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))}" }
                        (word ?: listOfNotNull(due, c.note.ifBlank { null }).joinToString(". ")).takeIf { it.isNotEmpty() }?.let { Quiet(it) }
                    }
                    Text(c.paise.inr(), style = Figures, color = if (done != null) Mist else Ice)
                    if (done != null && done.status != Status.PENDING) LinkButton("Undo") { store.delete(done.id) }
                }
                if (done == null && c.kind != Kind.RESERVE) Row(Modifier.padding(start = 21.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (c.kind != Kind.FUND_IN && !c.auto) Button({ onPay(c.id) }, Modifier.height(36.dp), contentPadding = PaddingValues(18.dp, 0.dp)) { Text("Pay") }
                    OutlinedButton({
                        store.add(Expense(paise = c.paise, payee = c.label, bucket = Expense.FIX + c.id, month = month, at = store.clock(), status = Status.DONE, source = Source.LOG))
                    }, Modifier.height(36.dp), contentPadding = PaddingValues(16.dp, 0.dp)) { Text(if (c.kind == Kind.FUND_IN) "Mark as set aside" else "Mark as paid") }
                }
                HorizontalDivider(Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.surfaceVariant)
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (store.plan.hasFund) Readout("Insurance fund now", Budget.fund(store.plan, store.expenses).inr())
                val save = store.plan.surplus(month, store.scenario); val worked = store.plan.workedOutSurplus(month, store.scenario)
                Readout("Left to save this month", save.inr())
                if (save != worked) Text("Your JSON says ${save.inr()}, but its income and payments leave ${worked.inr()}.", style = MaterialTheme.typography.bodyMedium, color = Amber)
                if (store.plan.hasFund) Quiet("The fund should hold ${store.plan.plannedFund(month).inr()} at the end of the month.")
            }
        }
        if (store.plan.yearly && store.plan.months.size > 1) {
            val months = (0L until store.plan.months.size).map { store.plan.start.plusMonths(it) }
            val savings = months.map { store.plan.surplus(it, store.scenario) }
            item {
                Heading("Your year")
                Quiet("Planned savings, month by month")
                Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), Alignment.Center) {
                    SavingsWheel(savings, months.map { it.month.name.take(1) }, months.indexOf(month), (store.plan.yearSavings ?: savings.sum()).inr())
                }
                YearRow("Month", "Living", "Save", "Fund", Mist)
            }
            items(months, { it.toString() }) { m ->
                YearRow(m.format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)), store.plan.budget(m, store.scenario)!!.cap.inr(),
                    store.plan.surplus(m, store.scenario).inr(), store.plan.plannedFund(m).inr(), if (m == month) Lime else Ice)
            }
        }
    }
}

@Composable
private fun YearRow(month: String, living: String, save: String, fund: String, color: Color) = Row(Modifier.fillMaxWidth()) {
    Text(month, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = color)
    listOf(living, save, fund).forEach { Text(it, Modifier.weight(1f), style = Figures, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = color, textAlign = TextAlign.End) }
}
