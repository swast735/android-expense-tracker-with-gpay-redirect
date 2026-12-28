package app.spendguard.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.spendguard.data.Store
import app.spendguard.model.*
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Create or change the plan without touching JSON. */
@Composable
fun PlanForm(store: Store, modifier: Modifier, onClose: () -> Unit, say: (String) -> Unit) {
    val original = rememberSaveable { store.planText()?.let(Draft::from) ?: Draft.blank(YearMonth.from(store.today())) }
    var d by rememberSaveable { mutableStateOf(original) }
    var at by rememberSaveable { mutableIntStateOf((store.planMonth().takeIf { store.hasPlan } ?: d.start).let { m -> d.months.indices.firstOrNull { d.monthAt(it) == m } ?: 0 }) }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    var copied by rememberSaveable { mutableStateOf(false) }
    fun change(new: Draft) { d = new; problem = null; copied = false }
    fun close() { if (d == original) onClose() else leaving = true }
    fun save() {
        if (d == original && store.hasPlan) { onClose(); return }
        try { store.saveDraft(d); say("Plan saved."); onClose() }
        catch (e: IllegalArgumentException) { problem = "${e.message?.removeSuffix(".")}." }
    }
    BackHandler { close() }

    Column(modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (store.hasPlan) "Edit your plan" else "Create your plan", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            IconButton(::close) { Icon(Icons.Default.Close, "Close", Modifier.size(20.dp)) }
        }
        Column(Modifier.weight(1f).testTag("form").verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
            Heading("Spending categories")
            Quiet("Each one gets a ring. Leave this empty to have just one monthly limit.")
            Rows("cat", d.categories, "Category", "Add category") { change(d.copy(categories = it)) }
            if (d.categories.isNotEmpty()) Quiet("Together: ${d.categories.sumOf { Draft.amount(it.amount) ?: 0 }.inr()} a month")

            Heading("Insurance")
            d.policies.forEachIndexed { i, p ->
                fun put(n: DraftPolicy) = change(d.copy(policies = d.policies.toMutableList().also { it[i] = n }))
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Field(p.provider, "Company", "pol${i}name", Modifier.weight(1f)) { put(p.copy(provider = it)) }
                        IconButton({ change(d.copy(policies = d.policies - p)) }) { Icon(Icons.Default.Close, "Remove ${p.provider}", Modifier.size(18.dp), Mist) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field(p.premium, "Premium", "pol${i}premium", Modifier.weight(1f), money = true) { put(p.copy(premium = it)) }
                        Field(p.dues, "Due: 7 Jan, 7 Jul", "pol${i}dues", Modifier.weight(1.3f)) { put(p.copy(dues = it)) }
                    }
                    Field(p.number, "Policy number (optional)", "pol${i}number", Modifier.fillMaxWidth()) { put(p.copy(number = it)) }
                    Choice("Paid automatically by the bank", p.auto) { put(p.copy(auto = it)) }
                }
            }
            LinkButton("+ Add insurance") { change(d.copy(policies = d.policies + DraftPolicy())) }

            Heading("Months")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Starts", Modifier.weight(1f))
                IconButton({ change(d.copy(start = d.start.minusMonths(1))) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Start a month earlier") }
                Text(d.start.format(FULL), Modifier.testTag("start"), style = MaterialTheme.typography.titleMedium)
                IconButton({ change(d.copy(start = d.start.plusMonths(1))) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Start a month later") }
            }
            Quiet("After the last month, its amounts repeat, so one month is enough if they're all the same.")
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                d.months.indices.forEach { i ->
                    FilterChip(i == at, { at = i; copied = false }, { Text(d.monthAt(i).format(SHORT)) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Lime.copy(alpha = .16f), selectedLabelColor = Ice))
                }
                TextButton({
                    // The next month starts as a copy, without the parts that belong to one month only.
                    val last = d.months.last()
                    change(d.copy(months = d.months + last.copy(note = "", aside = "", intoFund = "", direct = 0, fund = 0, raw = "{}"))); at = d.months.lastIndex
                }) { Text("+ Add month") }
            }
            MonthPanel(d, at.coerceIn(d.months.indices), ::change)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (copied) Quiet("Income, limit, payments and fund deposit copied to later months.")
                else if (at < d.months.lastIndex) LinkButton("Copy to all later months") {
                    val m = d.months[at]
                    change(d.copy(months = d.months.mapIndexed { i, x -> if (i > at) x.copy(income = m.income, limit = m.limit, fixed = m.fixed, deposit = m.deposit) else x }))
                    copied = true
                }
                if (at == d.months.lastIndex && at > 0) LinkButton("Remove ${d.monthAt(at).format(SHORT)}") { change(d.copy(months = d.months.dropLast(1))); at-- }
            }
            Spacer(Modifier.height(8.dp))
        }
        problem?.let { Text(it, Modifier.testTag("problem").padding(top = 6.dp), color = MaterialTheme.colorScheme.error) }
        Button(::save, Modifier.fillMaxWidth().padding(vertical = 8.dp).height(46.dp)) { Text("Save plan") }
    }

    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        title = { Text("Leave without saving?", style = MaterialTheme.typography.titleLarge) },
        text = { Text("Your changes to the plan will be lost.") },
        confirmButton = { TextButton({ leaving = false; onClose() }) { Text("Leave", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ leaving = false }) { Text("Keep editing") } },
    )
}

private val SHORT = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)
private val FULL = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

@Composable
private fun MonthPanel(d: Draft, at: Int, change: (Draft) -> Unit) = Panel {
    val m = d.months[at]
    fun put(n: DraftMonth) = change(d.copy(months = d.months.toMutableList().also { it[at] = n }))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(d.monthAt(at).format(FULL), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(m.income, "Income", "income", Modifier.weight(1f), money = true) { put(m.copy(income = it)) }
            Field(m.limit, "Spending limit", "limit", Modifier.weight(1f), money = true) { put(m.copy(limit = it)) }
        }
        val sum = d.categories.sumOf { Draft.amount(it.amount) ?: 0 }
        if (org.json.JSONObject(m.raw).has(Plan.CATEGORIES)) Quiet("This month has its own categories. Change them in the JSON.")
        else if (sum > 0 && Draft.amount(m.limit) != sum) LinkButton("Use the categories' total, ${sum.inr()}") { put(m.copy(limit = (sum / 100).toString() + if (sum % 100 == 0L) "" else ".%02d".format(sum % 100))) }

        Text("Fixed payments", style = MaterialTheme.typography.titleSmall)
        Rows("fix", m.fixed, "Payment", "Add payment") { rows ->
            // A payment renamed here is the same payment in every other month.
            val names = m.fixed.zip(rows).filter { (a, b) -> rows.size == m.fixed.size && a.key.isNotEmpty() && a.key == b.key && a.name != b.name }.associate { (_, b) -> b.key to b.name }
            change(d.copy(months = d.months.mapIndexed { i, x -> if (i == at) x.copy(fixed = rows) else x.copy(fixed = x.fixed.map { r -> names[r.key]?.let { r.copy(name = it) } ?: r }) }))
        }
        if (d.policies.isNotEmpty() || listOf(m.deposit, m.aside, m.intoFund).any { it.isNotEmpty() }) {
            Text("Insurance", style = MaterialTheme.typography.titleSmall)
            val due = d.due(at)
            if (due > 0) Choice("${due.inr()} is due. Pay it from the insurance fund", m.fromFund) { put(m.copy(fromFund = it)) }
            Field(m.deposit, "Put into the insurance fund", "deposit", Modifier.fillMaxWidth(), money = true) { put(m.copy(deposit = it)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(m.aside, "Keep aside for later", "aside", Modifier.weight(1f), money = true) { put(m.copy(aside = it)) }
                Field(m.intoFund, "Move aside into fund", "into", Modifier.weight(1f), money = true) { put(m.copy(intoFund = it)) }
            }
        }
        Field(m.note, "Note (optional)", "note", Modifier.fillMaxWidth(), lines = 4) { put(m.copy(note = it)) }
        val left = d.left(at)
        if (left != null && left < 0) Readout("Short by", (-left).inr(), Alarm) else Readout("Left to save", left?.inr() ?: "?")
    }
}

@Composable
private fun Rows(tag: String, rows: List<DraftRow>, hint: String, add: String, onChange: (List<DraftRow>) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    rows.forEachIndexed { i, r ->
        fun put(n: DraftRow) = onChange(rows.toMutableList().also { it[i] = n })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(r.name, hint, "$tag${i}name", Modifier.weight(1.5f)) { put(r.copy(name = it)) }
            Field(r.amount, "Amount", "$tag${i}amount", Modifier.weight(1f), money = true) { put(r.copy(amount = it)) }
            IconButton({ onChange(rows.toMutableList().also { it.removeAt(i) }) }, Modifier.size(32.dp)) { Icon(Icons.Default.Close, "Remove ${r.name}", Modifier.size(18.dp), Mist) }
        }
    }
    LinkButton("+ $add") { onChange(rows + DraftRow()) }
}

@Composable
private fun Choice(text: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(text, Modifier.weight(1f).padding(end = 8.dp))
    Switch(on, onChange, Modifier.testTag(text.takeLast(4)))
}

@Composable
private fun Field(value: String, label: String, tag: String, modifier: Modifier, money: Boolean = false, lines: Int = 1, onChange: (String) -> Unit) = OutlinedTextField(
    value, { t -> onChange(if (money) t.filter { it.isDigit() || it == '.' }.take(12) else t) }, modifier.testTag(tag),
    label = { Text(label, maxLines = 1) }, singleLine = lines == 1, maxLines = lines, prefix = if (money) { { Text("₹") } } else null,
    isError = money && Draft.amount(value) == null, textStyle = MaterialTheme.typography.bodyLarge,
    keyboardOptions = if (money) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
)
