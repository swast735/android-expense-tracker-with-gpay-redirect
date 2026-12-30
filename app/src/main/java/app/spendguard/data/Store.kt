package app.spendguard.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.spendguard.capture.Alert
import app.spendguard.capture.Alerts
import app.spendguard.model.*
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Everything the app knows, kept in private storage. Used from the main thread only. */
class Store(private val context: Context) {
    private val db = Db(context).writableDatabase
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Replaced in tests. */
    var clock: () -> Long = System::currentTimeMillis

    var expenses by mutableStateOf(readExpenses()); private set
    var transfers by mutableStateOf(readTransfers()); private set
    var plan by mutableStateOf(readPlan()); private set
    /** The app has no plan of its own: until you load one there are no limits. */
    val hasPlan get() = plan !== Plan.NONE
    /** Fixed by the plan itself. */
    val scenario get() = plan.defaultScenario
    var guarded by mutableStateOf(prefs.getStringSet("guarded", null)?.toSet() ?: DEFAULT_GUARDED); private set

    fun today(): LocalDate = Instant.ofEpochMilli(clock()).atZone(ZoneId.systemDefault()).toLocalDate()
    /** The month whose commitments are on screen: the first plan month until the plan has started. */
    fun planMonth(): YearMonth = maxOf(YearMonth.from(today()), plan.start)

    fun state(): MonthState? {
        val today = today()
        return plan.budget(YearMonth.from(today), scenario)?.let { Budget.state(it, expenses, transfers, today) }
    }

    fun commitments(): List<Commitment> = plan.commitments(planMonth(), scenario)
    fun entryFor(c: Commitment): Expense? = expenses.firstOrNull { it.commitmentId == c.id && it.month == planMonth() }

    fun add(e: Expense): Long {
        val id = db.insertOrThrow("expense", null, values(e))
        expenses = readExpenses()
        return id
    }

    fun update(e: Expense) {
        db.update("expense", values(e), "id=?", arrayOf(e.id.toString()))
        expenses = readExpenses()
    }

    fun delete(id: Long) {
        db.delete("expense", "id=?", arrayOf(id.toString()))
        expenses = readExpenses()
    }

    fun find(id: Long) = expenses.firstOrNull { it.id == id }

    fun move(from: String, to: String, paise: Long) {
        db.insertOrThrow("transfer", null, ContentValues().apply {
            put("month", YearMonth.from(today()).toString()); put("src", from); put("dst", to); put("paise", paise)
        })
        transfers = readTransfers()
    }

    /** Files a payment alert. Counts at once so the limit stays honest; you check it later. */
    fun capture(alert: Alert, fingerprint: String, at: Long) {
        when (val m = Alerts.merge(expenses, alert, fingerprint, at)) {
            Alerts.Merge.Skip -> Unit
            is Alerts.Merge.Update -> update(m.expense)
            Alerts.Merge.New -> {
                val month = YearMonth.from(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))
                val fixed = commitments().firstOrNull {
                    it.kind != Kind.RESERVE && it.paise == alert.paise && month >= plan.start && entryFor(it) == null
                }
                add(Expense(
                    paise = alert.paise, payee = alert.payee,
                    bucket = fixed?.let { Expense.FIX + it.id } ?: (Expense.ENV + Alerts.guessEnvelope(alert.payee, expenses, plan.essentials, plan.keywords)),
                    month = if (fixed != null) planMonth() else month,
                    at = at, status = Status.REVIEW, source = Source.CAPTURE, ref = alert.ref, fingerprint = fingerprint,
                ))
            }
        }
    }

    fun guard(pkg: String, on: Boolean) {
        guarded = if (on) guarded + pkg else guarded - pkg
        prefs.edit().putStringSet("guarded", guarded).apply()
    }

    private fun asset(name: String) = context.assets.open(name).bufferedReader().use { it.readText() }
    fun samplePlan(): String = asset("sample_plan.json")
    /** The plan in use, as text that can be edited and loaded again. */
    fun currentPlan(): String = JSONObject(prefs.getString("plan", null) ?: "{}").toString(2)

    /** Throws IllegalArgumentException when the text is not a usable plan; the old plan then stays. */
    fun importPlan(json: String) {
        // Text copied from a chat may carry a line before the JSON, or curly quotes.
        val from = json.indexOf('{'); val to = json.lastIndexOf('}')
        require(from >= 0) { "it isn't JSON. It should start with {" }
        require(to > from) { "the end is missing. Copy the whole text, up to the last }" }
        val body = json.substring(from, to + 1)
        val plain = if ('“' in body && '"' !in body) body.replace('“', '"').replace('”', '"') else body
        val parsed = Plan.parse(plain)
        prefs.edit().putString("plan", plain).apply()
        plan = parsed
    }

    /** The plan in use as it was loaded, or null without one. */
    fun planText(): String? = if (hasPlan) prefs.getString("plan", null) else null

    /** Saves the plan made in the form. A category or payment that was renamed keeps its history. */
    fun saveDraft(d: Draft) {
        importPlan(d.toJson())
        val names = d.renames()
        if (names.isEmpty()) return
        expenses.forEach { e -> names[e.bucket]?.let { db.update("expense", values(e.copy(bucket = it)), "id=?", arrayOf(e.id.toString())) } }
        names.forEach { (old, new) ->
            val from = old.substringAfter(':'); val to = new.substringAfter(':')
            if (old.startsWith(Expense.ENV)) for (c in listOf("src", "dst")) db.update("transfer", ContentValues().apply { put(c, to) }, "$c=?", arrayOf(from))
            else savedVpa(from).takeIf { it.isNotEmpty() }?.let { saveVpa(to, it) }
        }
        expenses = readExpenses(); transfers = readTransfers()
    }

    fun savedVpa(commitmentId: String) = prefs.getString("vpa_$commitmentId", "").orEmpty()
    fun saveVpa(commitmentId: String, vpa: String) = prefs.edit().putString("vpa_$commitmentId", vpa).apply()

    /** The payment currently open in a UPI app; survives this app being closed meanwhile. */
    var inFlight: Long
        get() = prefs.getLong("inflight", 0)
        set(v) = prefs.edit().putLong("inflight", v).apply()

    /** What you agreed to let the app watch. Without it those features do nothing, whatever Android's own switch says. */
    var agreed by mutableStateOf(prefs.getStringSet("agreed", null)?.toSet().orEmpty()); private set
    fun agree(to: String, yes: Boolean) {
        agreed = if (yes) agreed + to else agreed - to
        prefs.edit().putStringSet("agreed", agreed).apply()
    }

    /** Erases the plan, history and settings, and overwrites the old records instead of only unlinking them. */
    fun deleteEverything() {
        db.rawQuery("PRAGMA secure_delete=ON", null).use { it.moveToFirst() }
        db.delete("expense", null, null); db.delete("transfer", null, null); db.execSQL("VACUUM")
        prefs.edit().clear().commit()
        expenses = emptyList(); transfers = emptyList(); plan = Plan.NONE
        guarded = DEFAULT_GUARDED; agreed = emptySet(); appLock = false; lockLater = false
    }

    var appLock by mutableStateOf(prefs.getBoolean("lock", false))
        private set
    /** Off: lock as soon as the app is left. On: allow a minute. */
    var lockLater by mutableStateOf(prefs.getBoolean("lock_later", false))
        private set
    fun changeLockLater(on: Boolean) { prefs.edit().putBoolean("lock_later", on).apply(); lockLater = on }
    fun changeLock(on: Boolean) { prefs.edit().putBoolean("lock", on).apply(); appLock = on }

    /** Until this time guarded apps open without a pause. */
    var passUntil: Long
        get() = prefs.getLong("pass", 0)
        set(v) = prefs.edit().putLong("pass", v).apply()
    fun grantPass() { passUntil = clock() + PASS_MS }
    fun hasPass() = clock().let { it < passUntil && passUntil - it <= PASS_MS }

    fun csv(): String = buildString {
        append("date,amount,payee,upi_id,type,month,status,source,reference,note,override_reason\n")
        expenses.sortedBy { it.at }.forEach { e ->
            append(listOf(
                Instant.ofEpochMilli(e.at).atZone(ZoneId.systemDefault()).toLocalDateTime().withNano(0).toString(), e.paise.plainAmount(),
                e.payee, e.vpa, e.bucket.substringAfter(':'), e.month.toString(), e.status.name, e.source.name, e.ref.orEmpty(), e.note, e.override.orEmpty(),
            ).joinToString(",") { cell(it) }).append('\n')
        }
    }

    // A leading = + - @ would run as a formula in a spreadsheet, and payee names come from other people.
    private fun cell(s: String): String {
        val safe = if (s.isNotEmpty() && s[0] in "=+-@\t\r") "'$s" else s
        return if (safe.any { it in ",\"\n\r" }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    private fun readPlan(): Plan = prefs.getString("plan", null)?.let { runCatching { Plan.parse(it) }.getOrNull() }
        ?: Plan.NONE

    private fun values(e: Expense) = ContentValues().apply {
        put("paise", e.paise); put("payee", e.payee); put("vpa", e.vpa); put("note", e.note); put("bucket", e.bucket)
        put("month", e.month.toString()); put("at", e.at); put("status", e.status.name); put("source", e.source.name)
        put("ref", e.ref); put("fingerprint", e.fingerprint); put("override", e.override)
    }

    private fun readExpenses(): List<Expense> = db.rawQuery(
        "SELECT id,paise,payee,vpa,note,bucket,month,at,status,source,ref,fingerprint,override FROM expense ORDER BY at DESC, id DESC", null).use { c ->
        buildList {
            while (c.moveToNext()) add(Expense(
                c.getLong(0), c.getLong(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5), YearMonth.parse(c.getString(6)),
                c.getLong(7), Status.valueOf(c.getString(8)), Source.valueOf(c.getString(9)), c.getString(10), c.getString(11), c.getString(12)))
        }
    }

    private fun readTransfers(): List<Transfer> = db.rawQuery("SELECT month,src,dst,paise FROM transfer", null).use { c ->
        buildList { while (c.moveToNext()) add(Transfer(YearMonth.parse(c.getString(0)), c.getString(1), c.getString(2), c.getLong(3))) }
    }

    private class Db(context: Context) : SQLiteOpenHelper(context, "spend.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE expense(id INTEGER PRIMARY KEY AUTOINCREMENT, paise INTEGER NOT NULL, payee TEXT NOT NULL, vpa TEXT NOT NULL, note TEXT NOT NULL, bucket TEXT NOT NULL, month TEXT NOT NULL, at INTEGER NOT NULL, status TEXT NOT NULL, source TEXT NOT NULL, ref TEXT, fingerprint TEXT, override TEXT)")
            db.execSQL("CREATE TABLE transfer(id INTEGER PRIMARY KEY AUTOINCREMENT, month TEXT NOT NULL, src TEXT NOT NULL, dst TEXT NOT NULL, paise INTEGER NOT NULL)")
        }
        override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = Unit
    }

    companion object {
        const val PAUSING = "pausing"
        const val ALERTS = "alerts"
        const val PASS_MS = 5 * 60_000L
        val PAYMENT_APPS = setOf(
            "com.google.android.apps.nbu.paisa.user", "com.phonepe.app", "net.one97.paytm", "in.org.npci.upiapp", "in.amazon.mShop.android.shopping",
            "com.dreamplug.androidapp", "com.naviapp", "money.super.payments")
        val DEFAULT_GUARDED = PAYMENT_APPS + setOf(
            "com.flipkart.android", "com.myntra.android", "com.meesho.supply", "in.swiggy.android", "com.application.zomato",
            "com.grofers.customerapp", "com.zeptoconsumerapp", "com.bigbasket.mobileapp", "com.ril.ajio", "com.fsn.nykaa")
    }
}
