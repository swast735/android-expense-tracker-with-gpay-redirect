package app.spendguard.model

import org.json.JSONArray
import org.json.JSONObject
import java.io.Serializable
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A named amount as typed. [key] is its name in the JSON, empty while new; history is filed under it. */
data class DraftRow(val key: String = "", val name: String = "", val amount: String = "", val group: String = "") : Serializable {
    /** The old key stays as long as the name does. */
    val newKey get() = if (key.isNotEmpty() && name.trim() == Plan.pretty(key)) key else name.trim().replace(Regex("\\s+"), "_")
    val blank get() = name.isBlank() && amount.isBlank()
}

data class DraftPolicy(
    val id: String = "", val provider: String = "", val number: String = "", val premium: String = "",
    val dues: String = "", val auto: Boolean = false, val raw: String = "{}",
) : Serializable

data class DraftEmi(
    val first: YearMonth, val id: String = "", val name: String = "", val amount: String = "", val count: String = "", val day: String = "",
    val loan: String = "", val rate: String = "", val auto: Boolean = false, val raw: String = "{}",
) : Serializable {
    val instalments get() = count.trim().toIntOrNull()?.takeIf { it in 1..600 }

    /** The instalment for the loan amount and yearly interest typed, to the nearest rupee; null until all three are there. */
    fun workedOut(): Long? {
        val p = Draft.amount(loan)?.takeIf { it > 0 } ?: return null
        val n = instalments ?: return null
        val r = (if (rate.isBlank()) 0.0 else rate.toDoubleOrNull()?.takeIf { it in 0.0..100.0 } ?: return null) / 1200
        val each = if (r == 0.0) p.toDouble() / n else Math.pow(1 + r, n.toDouble()).let { p * r * it / (it - 1) }
        return Math.round(each / 100) * 100
    }
}

data class DraftMonth(
    val income: String = "", val limit: String = "", val fixed: List<DraftRow> = emptyList(), val fromFund: Boolean = false,
    val deposit: String = "", val aside: String = "", val intoFund: String = "", val note: String = "",
    val direct: Long = 0, val fund: Long = 0, val raw: String = "{}",
) : Serializable {
    fun premiumSplit(due: Long): Pair<Long, Long> = when {
        direct + fund == due && (fund > 0) == fromFund -> direct to fund
        fromFund -> 0L to due
        else -> due to 0L
    }
}

/** The plan as a form. It is read from the plan's JSON and written back to it; parts the form doesn't show are kept. */
data class Draft(
    val start: YearMonth, val categories: List<DraftRow> = emptyList(), val policies: List<DraftPolicy> = emptyList(),
    val months: List<DraftMonth> = listOf(DraftMonth()), val raw: String = "{}", val emis: List<DraftEmi> = emptyList(),
) : Serializable {
    fun monthAt(i: Int): YearMonth = start.plusMonths(i.toLong())

    /** Premiums due in month [i]. Dates or amounts still being typed count as nothing. */
    fun due(i: Int): Long = policies.sumOf { p ->
        val n = runCatching { dues(p.dues) }.getOrDefault(emptyList()).count { it.month == monthAt(i).month }
        n * (amount(p.premium) ?: 0)
    }

    /** EMIs falling in month [i]. */
    fun emi(i: Int): Long = emis.sumOf { e ->
        val n = java.time.temporal.ChronoUnit.MONTHS.between(e.first, monthAt(i)) + 1
        if (n in 1..(e.instalments ?: 0)) amount(e.amount) ?: 0 else 0
    }

    fun left(i: Int): Long? = months[i].let { m ->
        val out = m.fixed.map { amount(it.amount) } + listOf(m.limit, m.deposit, m.aside).map(::amount)
        val income = amount(m.income)
        if (income == null || null in out) null else income - out.sumOf { it!! } - m.premiumSplit(due(i)).first - emi(i)
    }

    /** Throws IllegalArgumentException with a readable reason when something is missing. */
    fun toJson(): String {
        val root = JSONObject(raw)
        val cats = categories.filterNot { it.blank }
        checkNames("Categories", cats)
        val renamed = categories.filter { it.key.isNotEmpty() }.associate { it.key to it.newKey }

        root.remove(Plan.CATEGORIES)
        if (cats.isNotEmpty()) root.put(Plan.CATEGORIES, JSONObject().also { o ->
            cats.forEach { c ->
                val g = c.group.ifEmpty { "categories" }
                (o.optJSONObject(g) ?: JSONObject().also { o.put(g, it) }).put(c.newKey, number(c.amount, c.name))
            }
        })
        root.optJSONObject("alert_keywords")?.let { k ->
            val words = JSONObject(); for (id in k.keys()) words.put(renamed[id] ?: id, k.get(id)); root.put("alert_keywords", words)
        }

        val taken = policies.map { it.id }.toMutableSet()
        root.put("insurance_policies", JSONArray(policies.map { p ->
            require(p.provider.isNotBlank()) { "An insurance has no name" }
            val dates = dues(p.dues)
            require(dates.isNotEmpty()) { "${p.provider}: add a due date, like 7 Jan" }
            val o = JSONObject(p.raw)
            val before = o.optJSONArray("due_dates")?.let { a -> (0 until a.length()).map { Plan.due(a.getString(it).trim()) } }
            if (before != dates) o.put("due_dates", JSONArray(dates.map { listOfNotNull(name(it.month), it.day?.toString()).joinToString(" ") }))
            val premium = number(p.premium, "${p.provider} premium")
            require(amount(p.premium)!! > 0) { "${p.provider}: enter the premium" }
            if (o.optDouble("premium_amount") != premium.toDouble()) o.remove("annual_total")
            if (Plan.isAuto(o.optString("auto_pay")) != p.auto) o.put("auto_pay", if (p.auto) "Standing Instruction" else "Manual payment")
            // Kept in the file, so removing one policy doesn't shift another's history.
            val id = p.id.ifEmpty { generateSequence(0) { it + 1 }.map { "premium_$it" }.first { it !in taken }.also { taken += it } }
            o.put("id", id).put("provider", p.provider.trim()).put("policy_number", p.number.trim()).put("premium_amount", premium)
        }))

        val used = emis.map { it.id }.toMutableSet()
        if (emis.isEmpty()) root.remove("emis") else root.put("emis", JSONArray(emis.map { e ->
            val what = e.name.trim()
            require(what.isNotEmpty()) { "An EMI has no name" }
            val each = number(e.amount, "$what EMI")
            require(amount(e.amount)!! > 0) { "$what: enter the monthly EMI" }
            val o = JSONObject(e.raw)
            if (e.day.isBlank()) o.remove("due_day") else o.put("due_day", requireNotNull(e.day.trim().toIntOrNull()?.takeIf { it in 1..31 }) { "$what: the due day should be between 1 and 31" })
            for ((k, v) in listOf("loan_amount" to e.loan, "interest_rate" to e.rate)) if (v.isBlank()) o.remove(k) else o.put(k, number(v, "$what $k".replace('_', ' ')))
            if (Plan.isAuto(o.optString("auto_pay")) != e.auto) o.put("auto_pay", if (e.auto) "Auto debit" else "Manual payment")
            val id = e.id.ifEmpty { generateSequence(0) { it + 1 }.map { "emi_$it" }.first { it !in used }.also { used += it } }
            o.put("id", id).put("name", what).put("amount", each).put("first_month", e.first.format(SHORT))
                .put("instalments", requireNotNull(e.instalments) { "$what: enter how many instalments there are" })
        }))

        root.put("monthly_breakdown", JSONArray(months.mapIndexed { i, m ->
            val label = monthAt(i).format(SHORT)
            val rows = m.fixed.filterNot { it.blank }
            checkNames(label, rows)
            rows.forEach { require(it.newKey.lowercase() !in Plan.NOT_FIXED) { "$label: choose another name for \"${it.name.trim()}\"" } }
            require(m.income.isNotBlank()) { "$label: enter the income" }
            require(m.limit.isNotBlank()) { "$label: enter the spending limit" }
            val (direct, fund) = m.premiumSplit(due(i))
            val o = JSONObject(m.raw)
            o.optJSONObject(Plan.CATEGORIES)?.let { own ->
                for (g in own.keys().asSequence().toList()) own.optJSONObject(g)?.let { old ->
                    own.put(g, JSONObject().also { n -> for (k in old.keys()) n.put(renamed[k] ?: k, old.get(k)) })
                }
            }
            val e = JSONObject()
            rows.forEach { e.put(it.newKey, number(it.amount, "$label, ${it.name.trim()}")) }
            e.put(Plan.LIVING, number(m.limit, "$label spending limit")).put(Plan.DIRECT, plain(direct))
                .put(Plan.DEPOSIT, number(m.deposit, "$label fund deposit")).put(Plan.SEED_ASIDE, number(m.aside, "$label money put aside"))
            // Totals written for the old figures would now be wrong; the app works them out when they are absent.
            for (k in listOf("monthly_surplus", "cumulative_surplus")) o.remove(k)
            val f = o.optJSONObject("insurance_sinking_fund") ?: JSONObject()
            for (k in listOf("regular_deposit", "ending_balance")) f.remove(k)
            f.put(Plan.SEED_ADDED, number(m.intoFund, "$label money moved into the fund")).put("premium_paid_from_fund", plain(fund))
            o.put("month", label).put("income", number(m.income, "$label income")).put("expenses", e).put("insurance_sinking_fund", f)
            if (m.note.isBlank()) o.remove("note") else o.put("note", m.note.trim())
            o
        }))
        root.optJSONObject("annual_summary")?.let { y ->
            for (k in y.keys().asSequence().toList()) if (!Plan.CARRYOVER.matches(k)) y.remove(k)
            if (y.length() == 0) root.remove("annual_summary")
        }
        return root.toString(2)
    }

    /** Old key to new key, for names that were changed and are no longer used, so history can follow. */
    fun renames(): Map<String, String> {
        fun moved(prefix: String, rows: List<DraftRow>): Map<String, String> {
            val now = rows.map { it.newKey }.toSet()
            return rows.filter { it.key.isNotEmpty() && it.key != it.newKey && it.key !in now }.associate { prefix + it.key to prefix + it.newKey }
        }
        return moved(Expense.ENV, categories) + moved(Expense.FIX, months.flatMap { it.fixed })
    }

    private fun checkNames(where: String, rows: List<DraftRow>) {
        rows.forEach { r ->
            require(r.name.isNotBlank()) { "$where: an amount has no name" }
            require(r.newKey !in RESERVED && !r.newKey.startsWith("premium_") && !r.newKey.startsWith("emi_")) { "$where: choose another name for \"${r.name.trim()}\"" }
        }
        rows.groupBy { it.newKey.lowercase() }.values.firstOrNull { it.size > 1 }?.let { throw IllegalArgumentException("$where: \"${it[0].name.trim()}\" is there twice") }
    }

    companion object {
        private val SHORT = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)
        private val RESERVED = setOf(FLEXIBLE, "carry", Plan.FUND_DEPOSIT, Plan.FUND_SEED)
        private val AMOUNT = Regex("""\d{1,9}(\.\d{0,2})?|\.\d{1,2}""")

        /** Paise; an empty box is zero, and null means it isn't a number. */
        fun amount(text: String): Long? = text.replace(",", "").trim().let { t ->
            if (t.isEmpty()) 0 else if (AMOUNT.matches(t)) t.toBigDecimal().movePointRight(2).toLong() else null
        }
        private fun plain(paise: Long): Number = if (paise % 100 == 0L) paise / 100 else paise / 100.0
        private fun number(text: String, what: String): Number = plain(requireNotNull(amount(text)) { "$what isn't a number" })
        private fun typed(paise: Long): String = if (paise == 0L) "" else plain(paise).toString().let { if ('.' in it && it.substringAfter('.').length == 1) it + "0" else it }
        private fun name(m: Month) = m.name.lowercase().replaceFirstChar { it.uppercase() }

        /** "7 Jan, 7 July" or "Mar", also written as "Jan 7". */
        fun dues(text: String): List<DueDate> = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { part ->
            val words = part.split(Regex("[\\s-]+"))
            val month = words.firstNotNullOfOrNull { w -> Month.entries.firstOrNull { w.length >= 3 && it.name.startsWith(w.uppercase()) } }
            val rest = words.filterNot { w -> w.length >= 3 && Month.entries.any { it.name.startsWith(w.uppercase()) } }
            val day = rest.firstOrNull()?.toIntOrNull()
            require(month != null && words.size - rest.size == 1 && rest.size <= 1 && (rest.isEmpty() || day in 1..month.maxLength())) { "\"$part\" isn't a date. Write it like 7 Jan" }
            DueDate(month, day)
        }

        fun blank(start: YearMonth) = Draft(start)

        fun from(json: String): Draft {
            val plan = Plan.parse(json)
            val given = JSONObject(json)
            val root = if (plan.yearly) given else asYear(plan, given)
            val cats = root.optJSONObject(Plan.CATEGORIES)
            val rows = root.getJSONArray("monthly_breakdown")
            return Draft(
                plan.start,
                cats?.keys()?.asSequence()?.toList().orEmpty().flatMap { g ->
                    cats!!.optJSONObject(g)?.let { o -> o.keys().asSequence().map { DraftRow(it, Plan.pretty(it), typed(o.paise(it)), g) }.toList() }.orEmpty()
                },
                plan.policies.mapIndexed { i, p ->
                    val dues = p.dues.joinToString(", ") { listOfNotNull(it.day?.toString(), name(it.month).take(3)).joinToString(" ") }
                    DraftPolicy(p.id, p.provider, p.number, typed(p.premium), dues, p.auto, root.getJSONArray("insurance_policies").getJSONObject(i).toString())
                },
                (0 until rows.length()).map { i ->
                    val r = rows.getJSONObject(i); val e = r.getJSONObject("expenses"); val f = r.optJSONObject("insurance_sinking_fund") ?: JSONObject()
                    DraftMonth(
                        typed(r.paise("income")).ifEmpty { "0" }, typed(plan.months.getOrNull(i)?.living.takeIf { plan.yearly } ?: e.paise(Plan.LIVING)).ifEmpty { "0" },
                        e.keys().asSequence().filter { it !in Plan.NOT_FIXED }.map { DraftRow(it, Plan.pretty(it), typed(e.paise(it))) }.toList(),
                        f.paise("premium_paid_from_fund") > 0, typed(e.paise(Plan.DEPOSIT)), typed(e.paise(Plan.SEED_ASIDE)), typed(f.paise(Plan.SEED_ADDED)),
                        r.optString("note"), e.paise(Plan.DIRECT), f.paise("premium_paid_from_fund"), r.toString(),
                    )
                },
                root.toString(),
                plan.emis.mapIndexed { i, e ->
                    val o = root.getJSONArray("emis").getJSONObject(i)
                    DraftEmi(e.first, e.id, e.label, typed(e.paise), e.count.toString(), e.day?.toString().orEmpty(), typed(o.paise("loan_amount")), typed(o.paise("interest_rate")), e.auto, o.toString())
                },
            )
        }

        private fun JSONObject.paise(key: String): Long = if (has(key)) Math.round(getDouble(key) * 100) else 0

        /** The older "first month, then the same" format, written out as twelve months. */
        private fun asYear(plan: Plan, given: JSONObject): JSONObject = JSONObject().apply {
            put("insurance_policies", given.getJSONArray("insurance_policies"))
            put(Plan.CATEGORIES, JSONObject().put("categories", JSONObject().also { o -> plan.essentials.forEach { o.put(it.id, plain(it.paise)) } }))
            given.optJSONArray("emis")?.let { put("emis", it) }
            given.optJSONObject("alert_keywords")?.let { put("alert_keywords", it) }
            put("monthly_breakdown", JSONArray((0L until 12).map { i ->
                val at = plan.start.plusMonths(i); val m = plan.month(at, plan.defaultScenario)!!
                val due = plan.policies.sumOf { p -> p.dues.count { it.month == at.month } * p.premium }
                val e = JSONObject(); m.fixed.forEach { e.put(it.id, plain(it.paise)) }
                e.put(Plan.LIVING, plain(m.living)).put(Plan.DIRECT, plain(m.directPremium)).put(Plan.DEPOSIT, plain(m.deposit))
                    .put(Plan.SEED_ASIDE, plain(m.holdBack - m.carryIn + m.seed))
                JSONObject().put("month", at.format(SHORT)).put("income", plain(m.income)).put("expenses", e)
                    .put("insurance_sinking_fund", JSONObject().put(Plan.SEED_ADDED, plain(m.seed)).put("premium_paid_from_fund", plain(due - m.directPremium)))
            }))
        }
    }
}
