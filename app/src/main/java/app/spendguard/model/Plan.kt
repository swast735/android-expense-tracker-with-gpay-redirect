package app.spendguard.model

import org.json.JSONException
import org.json.JSONObject
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatterBuilder
import java.time.temporal.ChronoUnit
import java.util.Locale

data class Envelope(val id: String, val label: String, val paise: Long)
data class DueDate(val month: Month, val day: Int?)
/** [auto]: a standing instruction pays it, so paying again from here would be a double payment. */
data class Policy(val id: String, val provider: String, val number: String, val premium: Long, val dues: List<DueDate>, val auto: Boolean = false)

/** A loan paid in equal monthly instalments. It ends by itself after the last one. */
data class Emi(val id: String, val label: String, val paise: Long, val first: YearMonth, val count: Int, val day: Int?, val auto: Boolean = false) {
    val last: YearMonth get() = first.plusMonths(count - 1L)
    /** Which instalment falls in [month], or null when none does. */
    fun number(month: YearMonth): Int? = (ChronoUnit.MONTHS.between(first, month) + 1).toInt().takeIf { it in 1..count }
}

/** How much of the first month to hold back. The yearly format fixes this, so it has just one. */
data class Scenario(val name: String, val carry: Long)

/** PAY leaves your account to someone; the fund kinds move money in and out of the insurance fund. */
enum class Kind { PAY, FUND_IN, FUND_OUT, RESERVE }
data class Commitment(val id: String, val label: String, val paise: Long, val kind: Kind, val due: LocalDate? = null, val note: String = "", val auto: Boolean = false)

data class MonthBudget(val month: YearMonth, val cap: Long, val envelopes: List<Envelope>)

/** One month's money. [carryIn] was held back the month before, [holdBack] is kept for the month after. */
data class MonthPlan(
    val income: Long, val living: Long, val fixed: List<Envelope>, val directPremium: Long,
    val deposit: Long, val seed: Long, val carryIn: Long, val holdBack: Long,
    val essentials: List<Envelope>,
    /** Stated outright in the JSON. Null when it leaves them out, and then they are worked out. */
    val surplus: Long? = null, val fundEnd: Long? = null, val note: String = "",
)

const val FLEXIBLE = "flexible"

class Plan(
    val start: YearMonth,
    val openingCarry: Long,
    val policies: List<Policy>,
    val scenarios: List<Scenario>,
    val defaultScenario: Int,
    /** True when every month was given; false for the older "first month, then the same" format. */
    val yearly: Boolean,
    /** The months given. Later months repeat the last one. */
    val months: List<MonthPlan>,
    /** Words in a payee's name that point to a category, by category id. */
    val keywords: Map<String, List<String>> = emptyMap(),
    /** The year's savings as stated in the JSON. */
    val yearSavings: Long? = null,
    val emis: List<Emi> = emptyList(),
) {
    val essentials: List<Envelope> = months.flatMap { it.essentials }.distinctBy { it.id }
    val hasFund = policies.isNotEmpty() || months.any { it.deposit > 0 || it.seed > 0 }
    val fixed: List<Envelope> = months.flatMap { it.fixed }.distinctBy { it.id }
    val lastMonth: YearMonth = start.plusMonths(months.size - 1L)

    private fun scenario(i: Int) = scenarios[i.coerceIn(scenarios.indices)]

    fun month(month: YearMonth, scenarioIndex: Int): MonthPlan? {
        if (month < start) return null
        val i = ChronoUnit.MONTHS.between(start, month).toInt()
        val m = months.getOrNull(i) ?: return months.last().let { l ->
            // With no fund being built up, a later premium can only come from that month's money.
            l.copy(directPremium = if (l.deposit > 0) 0 else premiums(month).sumOf { it.first.premium }, seed = 0, carryIn = 0, holdBack = 0, surplus = null, fundEnd = null, note = "")
        }
        val s = scenario(scenarioIndex)
        // In the yearly format the hold-back is part of the plan; in the older one it is the choice itself.
        return when {
            i == 0 -> m.copy(living = m.living - if (yearly) 0 else s.carry, holdBack = s.carry)
            i == 1 && !yearly -> m.copy(carryIn = s.carry)
            else -> m
        }
    }

    /** Null before the plan starts: there is nothing to enforce yet. */
    fun budget(month: YearMonth, scenarioIndex: Int): MonthBudget? {
        val m = month(month, scenarioIndex) ?: return null
        val cap = m.living
        val spare = (cap - m.essentials.sumOf { it.paise }).coerceAtLeast(0)
        return MonthBudget(month, cap, m.essentials + Envelope(FLEXIBLE, "Everything else", spare))
    }

    private fun premiums(month: YearMonth) = policies.flatMap { p -> p.dues.filter { it.month == month.month }.map { p to it } }

    fun commitments(month: YearMonth, scenarioIndex: Int): List<Commitment> = buildList {
        val m = month(month, scenarioIndex) ?: return@buildList
        val due = premiums(month)
        val total = due.sumOf { it.first.premium }
        for ((p, d) in due) {
            val direct = m.directPremium > 0 && (m.directPremium == total || m.directPremium == p.premium)
            add(Commitment(
                p.id, p.provider, p.premium, if (direct) Kind.PAY else Kind.FUND_OUT,
                d.day?.let { month.atDay(minOf(it, month.lengthOfMonth())) },
                listOfNotNull(
                    "Policy ending ${p.number.takeLast(4)}",
                    if (d.day == null) "check the exact due date" else null,
                    if (direct) null else "paid from the insurance fund",
                    if (p.auto) "taken automatically, so don't pay it yourself" else null,
                ).joinToString(", "),
                p.auto,
            ))
        }
        for (e in emis) e.number(month)?.let { n ->
            val rest = (e.count - n) * e.paise
            add(Commitment(e.id, e.label, e.paise, Kind.PAY, e.day?.let { month.atDay(minOf(it, month.lengthOfMonth())) }, listOfNotNull(
                "EMI $n of ${e.count}", if (rest > 0) "${rest.inr()} left after this" else "the last one",
                if (e.auto) "taken automatically, so don't pay it yourself" else null,
            ).joinToString(", "), e.auto))
        }
        m.fixed.forEach { add(Commitment(it.id, it.label, it.paise, Kind.PAY)) }
        if (m.holdBack > 0) add(Commitment("carry", if (yearly) pretty(SEED_ASIDE) else "Hold back for next month", m.holdBack, Kind.RESERVE, note = if (yearly) "Kept for next month, don't spend it" else "Don't spend this"))
        if (m.deposit > 0) add(Commitment(FUND_DEPOSIT, if (yearly) pretty(DEPOSIT) else "Insurance fund deposit", m.deposit, Kind.FUND_IN))
        if (m.seed > 0) add(Commitment(
            FUND_SEED, if (yearly) pretty(SEED_ADDED) else "Insurance fund starter", m.seed, Kind.FUND_IN,
            note = when {
                m.carryIn >= m.seed -> "From the money you held back"
                m.carryIn > 0 -> "${m.carryIn.inr()} held back, the rest from salary"
                else -> "From this month's salary"
            },
        ))
    }

    /** What should be left to save: the JSON's own figure if it gives one. */
    fun surplus(month: YearMonth, scenarioIndex: Int): Long = month(month, scenarioIndex)?.surplus ?: workedOutSurplus(month, scenarioIndex)

    /** What is left once every commitment and all living money is used. */
    fun workedOutSurplus(month: YearMonth, scenarioIndex: Int): Long {
        val m = month(month, scenarioIndex) ?: return 0
        return m.income + m.carryIn - m.living - commitments(month, scenarioIndex).filter { it.kind != Kind.FUND_OUT }.sumOf { it.paise }
    }

    /** Insurance fund balance at the end of [month] if every deposit is made on schedule; the JSON's own figure wins. */
    fun plannedFund(month: YearMonth): Long {
        var balance = 0L
        var m = start
        while (m <= month) {
            commitments(m, 0).forEach {
                if (it.kind == Kind.FUND_IN) balance += it.paise
                if (it.kind == Kind.FUND_OUT) balance -= it.paise
            }
            month(m, 0)?.fundEnd?.let { balance = it }
            m = m.plusMonths(1)
        }
        return balance
    }

    companion object {
        const val FUND_DEPOSIT = "fund_deposit"
        const val FUND_SEED = "fund_seed"
        /** Before any JSON is loaded: starts too far ahead to limit anything. */
        val NONE = Plan(YearMonth.of(9999, 1), 0, emptyList(), listOf(Scenario("None", 0)), 0, true, listOf(MonthPlan(0, 0, emptyList(), 0, 0, 0, 0, 0, emptyList())))
        internal const val LIVING = "living_essentials"
        internal const val DIRECT = "direct_insurance_payment"
        internal const val DEPOSIT = "insurance_sinking_fund_deposit"
        internal const val SEED_ASIDE = "insurance_seed_contribution"
        internal const val SEED_ADDED = "seed_added"
        internal val CARRYOVER = Regex("[a-z]+_\\d{4}_carryover")
        internal const val CATEGORIES = "adjusted_living_essentials"
        private val TOTALS = setOf("subtotal", "total")
        /** Everything else under a month's "expenses" is a fixed payment. */
        internal val NOT_FIXED = setOf(LIVING, DIRECT, DEPOSIT, SEED_ASIDE, "total_outflows")
        private val AUTO = Regex("standing instruction|auto.?(?:debit|pay)|mandate", RegexOption.IGNORE_CASE)
        internal fun isAuto(text: String) = AUTO.containsMatchIn(text)
        private val MONTH = DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("[MMMM][MMM] uuuu").toFormatter(Locale.ENGLISH)

        /** Reads the budget JSON. Throws IllegalArgumentException with a readable reason when it does not fit. */
        fun parse(json: String): Plan = try {
            val root = read(json)
            if (root.has("monthly_breakdown")) parseYear(root) else parseFirstMonth(root)
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            throw IllegalArgumentException(e.message?.lineSequence()?.first()?.take(120) ?: "unreadable text", e)
        }

        /** Android's own message quotes the entire text, so point at the line instead. */
        private fun read(json: String): JSONObject = try { JSONObject(json) } catch (e: JSONException) {
            val at = Regex("""at character (\d+)""").find(e.message.orEmpty())?.groupValues?.get(1)?.toInt()
            val line = at?.let { json.take(it).count { c -> c == '\n' } + 1 }
            throw IllegalArgumentException(if (line == null) "it isn't valid JSON" else "there is a mistake on or just before line $line, such as a missing comma, quote or bracket", e)
        }

        private fun categories(living: JSONObject) = buildList {
            for (group in living.keys()) (living.opt(group) as? JSONObject)?.let { g -> for (k in g.keys()) add(Envelope(k, pretty(k), g.money(k))) }
        }.also { require(it.isNotEmpty()) { "no living envelopes" } }

        private fun policies(root: JSONObject): List<Policy> {
            val pol = root.optJSONArray("insurance_policies") ?: return emptyList()
            return (0 until pol.length()).map { i ->
                val p = pol.getJSONObject(i)
                val dues = p.getJSONArray("due_dates")
                Policy(p.optString("id").ifEmpty { "premium_$i" }, p.getString("provider"), p.optString("policy_number"), p.money("premium_amount"),
                    (0 until dues.length()).map { due(dues.getString(it).trim()) }, isAuto(p.optString("auto_pay")))
            }
        }

        /** "2027-03-17", "March 17" or "March". Premiums come round every year, so the year itself is not kept. */
        internal fun due(text: String): DueDate {
            if (Regex("""\d{4}-\d{2}-\d{2}""").matches(text)) return LocalDate.parse(text).let { DueDate(it.month, it.dayOfMonth) }
            val parts = text.split(Regex("\\s+"))
            return DueDate(Month.valueOf(parts[0].uppercase()), parts.getOrNull(1)?.toInt())
        }

        private fun emis(root: JSONObject): List<Emi> {
            val a = root.optJSONArray("emis") ?: return emptyList()
            return (0 until a.length()).map { i ->
                val o = a.getJSONObject(i); val name = o.getString("name").trim()
                val count = o.getInt("instalments"); val day = if (o.has("due_day")) o.getInt("due_day") else null
                require(o.money("amount") > 0) { "EMI \"$name\" has no amount" }
                require(count in 1..600) { "EMI \"$name\": instalments should be between 1 and 600" }
                require(day == null || day in 1..31) { "EMI \"$name\": due_day should be between 1 and 31" }
                val first = try { YearMonth.parse(o.getString("first_month").trim(), MONTH) } catch (e: java.time.DateTimeException) {
                    throw IllegalArgumentException("EMI \"$name\": write first_month like Jan 2027", e)
                }
                Emi(o.optString("id").ifEmpty { "emi_$i" }, name, o.money("amount"), first, count, day, isAuto(o.optString("auto_pay")))
            }
        }

        private fun parseYear(root: JSONObject): Plan {
            val rows = root.getJSONArray("monthly_breakdown").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
            require(rows.isNotEmpty()) { "\"monthly_breakdown\" is empty" }
            val names = rows.map { it.getString("month") }
            val dates = names.map { YearMonth.parse(it.trim(), MONTH) }
            val policies = policies(root)
            var held = 0L
            val months = rows.mapIndexed { i, r ->
                require(dates[i] == dates[0].plusMonths(i.toLong())) { "${names[i]} is out of order or a month is missing before it" }
                val e = r.getJSONObject("expenses")
                val fund = r.optJSONObject("insurance_sinking_fund") ?: JSONObject()
                val direct = e.moneyOr0(DIRECT)
                val due = policies.sumOf { p -> p.dues.count { it.month == dates[i].month } * p.premium }
                val paid = direct + fund.moneyOr0("premium_paid_from_fund")
                require(paid == due) { "${names[i]}: premiums due are ${due.inr()} but the month pays ${paid.inr()}" }
                val seed = fund.moneyOr0(SEED_ADDED)
                val carryIn = held
                held += e.moneyOr0(SEED_ASIDE) - seed
                require(held >= 0) { "${names[i]}: more seed is added to the fund than was put aside" }
                // A month may give its own categories; otherwise the plan's apply. With none at all, the limit is one category.
                val split = (r.optJSONObject(CATEGORIES) ?: root.optJSONObject(CATEGORIES))?.let(::categories)
                val living = if (split != null && !e.has(LIVING)) split.sumOf { it.paise } else e.money(LIVING)
                MonthPlan(
                    r.money("income"), living,
                    e.keys().asSequence().filter { it !in NOT_FIXED }.map { Envelope(it, pretty(it), e.money(it)) }.filter { it.paise > 0 }.toList(),
                    direct, e.moneyOr0(DEPOSIT), seed, carryIn, held,
                    split ?: listOf(Envelope(LIVING, pretty(LIVING), living)),
                    r.signed("monthly_surplus"), fund.signed("ending_balance"), r.optString("note").trim(),
                )
            }
            val year = root.optJSONObject("annual_summary") ?: JSONObject()
            val plan = Plan(
                dates[0], year.keys().asSequence().firstOrNull { CARRYOVER.matches(it) }?.let { year.money(it) } ?: 0,
                policies, listOf(Scenario("Plan", months[0].holdBack)), 0, true, months, keywords(root), year.signed("total_unallocated_surplus"), emis(root))
            val spare = plan.workedOutSurplus(dates[0], 0)
            require(spare >= 0) { "${names[0]} spends ${(-spare).inr()} more than it has" }
            return plan
        }

        private fun parseFirstMonth(root: JSONObject): Plan {
            val planKey = root.keys().asSequence().firstOrNull { Regex("[a-z]+_\\d{4}_plan").matches(it) }
                ?: throw IllegalArgumentException("no first-month section such as \"january_2027_plan\"")
            val (monthName, year) = planKey.split("_")
            val start = YearMonth.of(year.toInt(), Month.valueOf(monthName.uppercase()))
            val first = root.getJSONObject(planKey)
            val living = first.getJSONObject("adjusted_living_essentials")
            val fixed = root.getJSONObject("fixed_monthly_commitments").let { f ->
                f.keys().asSequence().filter { it !in TOTALS }.map { Envelope(it, pretty(it), f.money(it)) }.toList()
            }
            val sc = first.getJSONArray("carryover_scenarios")
            val scenarios = (0 until sc.length()).map { i ->
                sc.getJSONObject(i).let { Scenario(it.getString("scenario"), it.money("carryover_to_feb")) }
            }
            val smoothKey = root.keys().asSequence().firstOrNull { it.startsWith("smoothed_monthly_budget") }
                ?: throw IllegalArgumentException("no \"smoothed_monthly_budget\" section")
            val summary = root.getJSONObject("insurance_summary")
            val income = root.getJSONObject("income")
            val cash = first.money("total_available_cash")
            val salary = income.money("monthly_take_home_salary")
            require(scenarios.isNotEmpty()) { "no carry-over scenarios" }
            val later = root.getJSONObject(smoothKey).getJSONObject("allocations").money("living_essentials")
            val policies = policies(root)
            val direct = policies.sumOf { p -> p.dues.count { it.month == start.month } * p.premium }
            val deposit = summary.money("recommended_monthly_sinking_fund")
            val split = categories(living)
            val regular = MonthPlan(salary, later, fixed, 0, deposit, 0, 0, 0, split)
            return Plan(
                start, cash - salary, policies, scenarios, minOf(1, scenarios.lastIndex), false,
                listOf(
                    MonthPlan(cash, first.money("balance_before_feb_reserve"), fixed, direct, 0, 0, 0, 0, split),
                    regular.copy(seed = summary.money("one_time_seed_needed_for_march_lic")), regular,
                ), keywords(root), emis = emis(root))
        }

        private fun keywords(root: JSONObject): Map<String, List<String>> {
            val o = root.optJSONObject("alert_keywords") ?: return emptyMap()
            return o.keys().asSequence().associateWith { k -> o.getJSONArray(k).let { a -> (0 until a.length()).map { a.getString(it).trim() }.filter { it.isNotEmpty() } } }
        }

        private fun JSONObject.moneyOr0(key: String) = if (has(key)) money(key) else 0
        /** May be below zero, and may be left out. */
        private fun JSONObject.signed(key: String): Long? = if (has(key)) Math.round(getDouble(key) * 100) else null
        private fun JSONObject.money(key: String): Long =
            getDouble(key).also { require(it >= 0) { "\"$key\" is negative" } }.let { Math.round(it * 100) }

        fun pretty(key: String) = key.replace('_', ' ').replaceFirstChar { it.uppercase() }.replace("Wifi", "Wi-Fi")
    }
}
