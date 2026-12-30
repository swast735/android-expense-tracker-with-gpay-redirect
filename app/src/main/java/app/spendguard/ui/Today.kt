package app.spendguard.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.spendguard.data.Store
import app.spendguard.model.*
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun TodayScreen(store: Store, visit: Int, modifier: Modifier, onSpend: (scan: Boolean) -> Unit, onOpenGpay: (Expense) -> Unit) = key(visit) {
    val state = store.state()
    val pending = store.expenses.filter { it.status == Status.PENDING }
    val review = store.expenses.count { it.status == Status.REVIEW }
    Column(modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(20.dp, 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(store.today().format(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    if (state != null) Quiet("Day ${state.today.dayOfMonth} of ${state.budget.month.lengthOfMonth()}")
                }
            }
            item { WatchReminder(store) }
            items(pending, { it.id }) { e -> PendingCard(e, store, onOpenGpay) }
            item { if (state != null) Hero(state) else BeforeStart(store) }
            if (review > 0) item {
                Panel(MaterialTheme.colorScheme.secondaryContainer) {
                    Text(if (review == 1) "1 payment read from your alerts needs a check. See History." else "$review payments read from your alerts need a check. See History.")
                }
            }
            if (state != null) {
                item { Column { state.shown().forEach { EnvelopeRow(it, state) } } }
                val sum = state.envelopes.sumOf { it.limit }
                if (sum > state.budget.cap) item {
                    Quiet("The envelopes add up to ${(sum - state.budget.cap).inr()} more than this month's limit. The month's limit wins.")
                }
            }
        }
        Row(Modifier.padding(20.dp, 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button({ onSpend(true) }, Modifier.weight(1f).height(46.dp)) { Text("Scan & pay") }
            OutlinedButton({ onSpend(false) }, Modifier.weight(1f).height(46.dp)) { Text("Pay or record") }
        }
    }
}

@Composable
private fun Hero(s: MonthState) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val month = s.budget.month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val over = s.left <= 0
    BoxWithConstraints(Modifier.fillMaxWidth(), Alignment.Center) {
        Orbit(s, minOf(maxWidth, 290.dp)) {
            OrbitAmount(kotlin.math.abs(s.left).inr(), if (s.left < 0) "over your limit" else "left this month", if (over) Alarm else Ice)
        }
    }
    if (over) Readout("Spending is locked", "until next month", Alarm)
    else Readout(if (s.leftToday > 0) "Safe to spend today" else "Today's share is used up", wholeRupees(s.leftToday.coerceAtLeast(0)).inr(), if (s.leftToday > 0) Lime else Amber)
    Quiet("${s.spent.inr()} of ${s.budget.cap.inr()} spent in $month" + if (over) "" else ". An even share is ${wholeRupees(s.dayShare).inr()} a day.", Modifier.fillMaxWidth())
}

fun wholeRupees(p: Long) = p / 100 * 100

@Composable
private fun BeforeStart(store: Store) = Panel {
    val start = store.plan.start.atDay(1)
    Text("Your plan starts ${start.format(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH))}", style = MaterialTheme.typography.titleLarge)
    Spacer(Modifier.height(6.dp))
    val b = store.plan.budget(store.plan.start, store.scenario)!!
    Text("Limits switch on that day, with ${b.cap.inr()} for the month. Until then you can pay and record, but nothing is blocked.")
    if (store.plan.openingCarry > 0) {
        Spacer(Modifier.height(10.dp))
        Text("The plan counts on ${store.plan.openingCarry.inr()} still being in your account that day. Don't spend it.", color = Amber)
    }
}

@Composable
private fun PendingCard(e: Expense, store: Store, onOpenGpay: (Expense) -> Unit) = Panel(MaterialTheme.colorScheme.tertiaryContainer) {
    Text("Did ${e.paise.inr()} to ${e.payee.ifBlank { e.vpa }} go through?", style = MaterialTheme.typography.titleMedium)
    Text("It counts as spent until you answer.", style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ store.update(e.copy(status = Status.DONE)) }) { Text("Yes, paid") }
        OutlinedButton({ store.delete(e.id) }) { Text("No") }
    }
    if (e.vpa.isNotBlank()) LinkButton("Google Pay refused it: copy UPI ID and open the app") { onOpenGpay(e) }
}

@Composable
private fun EnvelopeRow(e: EnvelopeState, s: MonthState) = Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Dot(when { e.left < 0 || s.left <= 0 -> Alarm; e.left == 0L -> MaterialTheme.colorScheme.outline; else -> ringColor(s, e.id) })
    Text(e.label, Modifier.weight(1f))
    Text(if (e.left < 0) "${(-e.left).inr()} over" else e.left.inr(), style = Figures, color = if (e.left < 0) Alarm else if (e.left == 0L) Mist else Ice)
}
