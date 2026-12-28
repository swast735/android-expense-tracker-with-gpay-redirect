package app.spendguard.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.unit.sp
import app.spendguard.data.Store
import app.spendguard.model.*
import app.spendguard.upi.Payee
import app.spendguard.upi.ScanActivity
import app.spendguard.upi.Upi
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.delay
import java.time.YearMonth

const val EMERGENCY_WAIT = 30

/** One form for paying and for recording. Paying is checked against the budget; recording never is, because the money is already gone. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpendScreen(
    store: Store, visit: Int, commitment: Commitment?, scanFirst: Boolean, modifier: Modifier,
    onClose: () -> Unit, onPay: (Expense, Payee) -> Unit, onRecord: (Expense) -> Unit,
) {
    var amount by rememberSaveable { mutableStateOf(commitment?.paise?.plainAmount()?.removeSuffix(".00").orEmpty()) }
    var vpa by rememberSaveable { mutableStateOf(commitment?.let { store.savedVpa(it.id) }.orEmpty()) }
    var name by rememberSaveable { mutableStateOf(commitment?.label.orEmpty()) }
    var note by rememberSaveable { mutableStateOf("") }
    var envelope by rememberSaveable { mutableStateOf<String?>(null) }
    var qr by rememberSaveable { mutableStateOf<String?>(null) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    val scanned = remember(qr) { qr?.let(Upi::parseQr) }

    var editing by rememberSaveable { mutableStateOf(false) }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r ->
        val text = r.contents ?: return@rememberLauncherForActivityResult
        val p = Upi.parseQr(text)
        if (p == null) { message = "That isn't a UPI payment code."; editing = true } else {
            message = null; editing = false; qr = text; vpa = p.vpa
            if (p.name.isNotBlank()) name = p.name
            p.fixedPaise?.let { amount = it.plainAmount().removeSuffix(".00") }
        }
    }

    fun openScanner() = scan.launch(ScanOptions().setCaptureActivity(ScanActivity::class.java).setDesiredBarcodeFormats(ScanOptions.QR_CODE)
        .setPrompt("Point at the shop's UPI code").setBeepEnabled(false).setOrientationLocked(true))
    var scannedOnce by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (scanFirst && !scannedOnce) { scannedOnce = true; openScanner() } }

    val state = remember(visit, store.expenses, store.transfers, store.plan) { store.state() }
    val envelopes = state?.envelopes?.map { it.id to it.label } ?: store.plan.budget(store.plan.start, store.scenario)!!.envelopes.map { it.id to it.label }
    val paise = parsePaise(amount)
    val verdict = if (commitment != null || paise == null || envelope == null) null else Budget.judge(state, envelope!!, paise)
    val payee = scanned?.takeIf { it.vpa == vpa.trim() } ?: vpa.trim().takeIf(Upi::isVpa)?.let { Payee(it, name.trim()) }
    val ready = paise != null && (commitment != null || envelope != null)
    val blocked = verdict?.blocks == true

    fun draft(reason: String?) = Expense(
        paise = paise!!, payee = name.trim(), vpa = vpa.trim(), note = note.trim(),
        bucket = commitment?.let { Expense.FIX + it.id } ?: (Expense.ENV + envelope),
        month = if (commitment != null) store.planMonth() else YearMonth.from(store.today()),
        at = store.clock(), status = Status.DONE, source = Source.LOG, override = reason,
    )
    fun pay(reason: String? = null) {
        commitment?.let { store.saveVpa(it.id, vpa.trim()) }
        onPay(draft(reason), payee!!)
    }

    if (editing) {
        fun done() { editing = false; message = null }
        BackHandler { done() }
        Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Who to pay", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                IconButton(::done) { Icon(Icons.Default.Close, "Close", Modifier.size(20.dp)) }
            }
            message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            OutlinedTextField(vpa, { vpa = it.trim() }, Modifier.fillMaxWidth().testTag("vpa"), label = { Text("UPI ID") }, singleLine = true,
                isError = vpa.isNotEmpty() && payee == null, supportingText = if (vpa.isNotEmpty() && payee == null) { { Text("Looks like name@bank") } } else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false))
            OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth().testTag("name"), label = { Text("Name (optional)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
            OutlinedTextField(note, { note = it.take(50) }, Modifier.fillMaxWidth(), label = { Text("Note (optional)") }, singleLine = true)
            Button(::done, Modifier.fillMaxWidth().height(46.dp)) { Text("Done") }
            OutlinedButton({ openScanner() }, Modifier.fillMaxWidth().height(46.dp)) { Text("Scan QR instead") }
        }
        return
    }

    Column(modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(commitment?.let { "Pay ${it.label}" } ?: if (payee != null) "Pay ${name.ifBlank { vpa }}" else "Pay or record", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(onClose) { Icon(Icons.Default.Close, "Close", Modifier.size(20.dp)) }
        }
        val scroll = rememberScrollState()
        // The reason for a block is at the top, so bring it into view.
        LaunchedEffect(blocked) { if (blocked) scroll.animateScrollTo(0) }
        Column(Modifier.weight(1f).verticalScroll(scroll), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            val shownAmount = "₹" + amount.ifEmpty { "0" }
            if (state != null && commitment == null) {
                // Shrinks when blocked, to make room for the reason and the ways out.
                val size by animateDpAsState(if (blocked) 128.dp else 196.dp, label = "orbit")
                Orbit(state, size, focus = envelope, spending = paise ?: 0, blocked = blocked) {
                    Text(shownAmount, Modifier.testTag("amount"), style = Figures, fontSize = (if (blocked || amount.length > 5) 17 else 25).sp, color = if (blocked) Alarm else Ice)
                }
            } else Text(shownAmount, Modifier.padding(vertical = 26.dp).testTag("amount"), style = Figures, fontSize = 34.sp, lineHeight = 40.sp)
            if (payee?.fixedPaise != null) Quiet("Amount set by the QR code")

            if (commitment == null) {
                if (verdict != null && paise != null) VerdictPanel(verdict, state, envelope!!, paise, store, canPay = payee != null) { pay(it) }
                else Quiet(if (paise == null) "Enter an amount and choose where it comes from" else "Choose where it comes from")
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    envelopes.forEach { (id, label) ->
                        FilterChip(envelope == id, { envelope = id }, { Text(if (state == null) label else "$label  ${wholeRupees(state.available(id)).inr()}", style = MaterialTheme.typography.labelMedium) },
                            Modifier.height(34.dp), leadingIcon = state?.let { { Dot(ringColor(it, id)) } },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Lime.copy(alpha = .16f), selectedLabelColor = Ice))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { editing = true }.border(1.dp, Line, RoundedCornerShape(12.dp)).padding(14.dp, 9.dp).testTag("payee"), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (vpa.isNotBlank()) vpa else name.ifBlank { "Who to pay" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Quiet(note.ifBlank { if (vpa.isNotBlank()) name.ifBlank { "UPI ID" } else "Add a UPI ID, name or note" })
                }
                Text(if (vpa.isNotBlank()) "Edit" else "Add", color = Lime, style = MaterialTheme.typography.labelLarge)
            }
        }
        // Typing a reason brings up the phone's keyboard; the number pad makes room for it.
        if (!WindowInsets.isImeVisible) Keypad(enabled = payee?.fixedPaise == null) { amount = press(amount, it) }
        if (payee == null) Button({ openScanner() }, Modifier.fillMaxWidth().height(46.dp)) { Text("Scan a QR code to pay") }
        else Button({ pay() }, Modifier.fillMaxWidth().height(46.dp), enabled = ready && !blocked) { Text(if (paise != null) "Pay ${paise.inr()} with Google Pay" else "Pay with Google Pay") }
        TextButton({ onRecord(draft(null)) }, Modifier.fillMaxWidth().height(44.dp), enabled = ready) { Text("Already paid, just record it") }
    }
}

/** Applies one key to the typed amount: at most nine digits before the point and two after. */
fun press(amount: String, key: Char): String = when {
    key == '<' -> amount.dropLast(1)
    key == '.' -> if ('.' in amount) amount else amount.ifEmpty { "0" } + "."
    '.' in amount -> if (amount.substringAfter('.').length < 2) amount + key else amount
    amount == "0" -> key.toString()
    amount.length < 9 -> amount + key
    else -> amount
}

@Composable
private fun Keypad(enabled: Boolean, onKey: (Char) -> Unit) = Column(Modifier.padding(vertical = 4.dp)) {
    listOf("123", "456", "789", ".0<").forEach { row ->
        Row {
            row.forEach { k ->
                Box(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled) { onKey(k) }.testTag("key$k"), Alignment.Center) {
                    val tint = if (enabled) Ice else MaterialTheme.colorScheme.outline
                    if (k == '<') Icon(Icons.AutoMirrored.Filled.ArrowBack, "Delete", Modifier.size(18.dp), tint) else Text(k.toString(), style = Figures, fontSize = 19.sp, color = tint)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VerdictPanel(v: Verdict, state: MonthState?, envelope: String, paise: Long, store: Store, canPay: Boolean, onEmergency: (String) -> Unit) {
    val label = state?.envelope(envelope)?.label.orEmpty()
    val c = MaterialTheme.colorScheme
    when (v) {
        Verdict.NoPlan -> Quiet("No limits until the plan starts.")
        Verdict.Fine -> Readout("$label after this", ((state?.envelope(envelope)?.left ?: 0) - paise).inr())
        is Verdict.Fast -> Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(5.dp)) {
            Readout("$label after this", ((state?.envelope(envelope)?.left ?: 0) - paise).inr())
            Text("${wholeRupees(paise - v.leftToday).inr()} over today's share. ${wholeRupees(v.perDayAfter).inr()} a day after this.", style = MaterialTheme.typography.bodyMedium, color = Amber)
        }
        is Verdict.EnvelopeEmpty -> Panel(c.errorContainer) {
            Text("$label is short by ${v.short.inr()}", style = MaterialTheme.typography.titleMedium)
            if (v.donors.isEmpty()) Text("No other envelope can cover it.") else {
                Text("To pay, move ${v.short.inr()} from another envelope:")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    v.donors.forEach { d -> OutlinedButton({ store.move(d.id, envelope, v.short) }) { Text(d.label) } }
                }
            }
            if (canPay) Emergency(onEmergency)
        }
        is Verdict.MonthEmpty -> Panel(c.errorContainer) {
            Text("Blocked: ${v.short.inr()} over this month's limit", style = MaterialTheme.typography.titleMedium)
            Text("${state!!.left.coerceAtLeast(0).inr()} is all that's left until ${state.budget.month.atEndOfMonth().dayOfMonth} ${Plan.pretty(state.budget.month.month.name.lowercase())}.")
            if (canPay) Emergency(onEmergency)
        }
    }
}

/** The way out: say why, wait, then pay. The reason stays in History. */
@Composable
private fun Emergency(onPay: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    if (!open) { LinkButton("It's an emergency") { open = true }; return }
    ReasonAndWait(EMERGENCY_WAIT, "Pay anyway", onPay)
}

@Composable
fun ReasonAndWait(seconds: Int, action: String, onGo: (String) -> Unit) {
    var reason by rememberSaveable { mutableStateOf("") }
    var left by rememberSaveable { mutableIntStateOf(seconds) }
    LaunchedEffect(Unit) { while (left > 0) { delay(1000); left-- } }
    OutlinedTextField(reason, { reason = it.take(80) }, Modifier.fillMaxWidth().testTag("reason"), label = { Text("What is it for?") }, singleLine = true)
    Spacer(Modifier.height(8.dp))
    Button({ onGo(reason.trim()) }, enabled = left == 0 && reason.trim().length >= 5,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)) {
        Text(if (left > 0) "$action in ${left}s" else action)
    }
}
