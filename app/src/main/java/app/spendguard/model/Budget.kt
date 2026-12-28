package app.spendguard.model

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** PENDING: sent to a UPI app, outcome unknown. REVIEW: read from an alert, not checked by you yet. Both count as spent. */
enum class Status { PENDING, REVIEW, DONE }
enum class Source { PAY, LOG, CAPTURE }

data class Expense(
    val id: Long = 0,
    val paise: Long,
    val payee: String = "",
    val vpa: String = "",
    val note: String = "",
    val bucket: String,
    val month: YearMonth,
    val at: Long,
    val status: Status,
    val source: Source,
    val ref: String? = null,
    val fingerprint: String? = null,
    val override: String? = null,
) {
    val envelopeId get() = bucket.removePrefix(ENV).takeIf { bucket.startsWith(ENV) }
    val commitmentId get() = bucket.removePrefix(FIX).takeIf { bucket.startsWith(FIX) }

    companion object {
        const val ENV = "env:"
        const val FIX = "fix:"
        const val IGNORE = "ignore"
    }
}

data class Transfer(val month: YearMonth, val from: String, val to: String, val paise: Long)
data class EnvelopeState(val id: String, val label: String, val limit: Long, val spent: Long) {
    val left get() = limit - spent
}

data class MonthState(
    val budget: MonthBudget,
    val envelopes: List<EnvelopeState>,
    val spent: Long,
    val spentToday: Long,
    val today: LocalDate,
) {
    val left get() = budget.cap - spent
    val daysLeft get() = budget.month.lengthOfMonth() - today.dayOfMonth + 1
    /** An even share of what was left this morning. */
    val dayShare get() = ((left + spentToday).coerceAtLeast(0)) / daysLeft
    val leftToday get() = dayShare - spentToday
    val monthGone get() = today.dayOfMonth.toFloat() / budget.month.lengthOfMonth()

    fun envelope(id: String) = envelopes.firstOrNull { it.id == id }

    /** What can really be spent from an envelope: never more than the month has left. */
    fun available(id: String) = minOf(envelope(id)?.left ?: 0, left).coerceAtLeast(0)
}

sealed interface Verdict {
    data object NoPlan : Verdict
    data object Fine : Verdict
    /** Allowed, but more than an even daily share. */
    data class Fast(val leftToday: Long, val perDayAfter: Long) : Verdict
    data class EnvelopeEmpty(val short: Long, val donors: List<EnvelopeState>) : Verdict
    data class MonthEmpty(val short: Long) : Verdict

    val blocks get() = this is EnvelopeEmpty || this is MonthEmpty
}

object Budget {
    fun state(budget: MonthBudget, expenses: List<Expense>, transfers: List<Transfer>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): MonthState {
        val living = expenses.filter { it.month == budget.month && it.envelopeId != null }
        val known = budget.envelopes.map { it.id }.toSet()
        // An envelope that vanished after a plan import still counts, under "Everything else".
        val spentBy = living.groupBy { e -> e.envelopeId!!.takeIf { it in known } ?: FLEXIBLE }.mapValues { (_, v) -> v.sumOf { it.paise } }
        val moves = transfers.filter { it.month == budget.month }
        return MonthState(
            budget,
            budget.envelopes.map { e ->
                val moved = moves.sumOf { (if (it.to == e.id) it.paise else 0L) - (if (it.from == e.id) it.paise else 0L) }
                EnvelopeState(e.id, e.label, e.paise + moved, spentBy[e.id] ?: 0)
            },
            living.sumOf { it.paise },
            living.filter { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() == today }.sumOf { it.paise },
            today,
        )
    }

    fun judge(state: MonthState?, envelopeId: String, paise: Long): Verdict {
        if (state == null) return Verdict.NoPlan
        if (paise > state.left) return Verdict.MonthEmpty(paise - state.left.coerceAtLeast(0))
        val envLeft = (state.envelope(envelopeId)?.left ?: 0).coerceAtLeast(0)
        if (paise > envLeft) {
            val short = paise - envLeft
            return Verdict.EnvelopeEmpty(short, state.envelopes.filter { it.id != envelopeId && it.left >= short })
        }
        if (paise > state.leftToday) {
            val after = state.daysLeft - 1
            return Verdict.Fast(state.leftToday.coerceAtLeast(0), if (after > 0) (state.left - paise) / after else 0)
        }
        return Verdict.Fine
    }

    /** What the insurance fund really holds, from the deposits and premiums marked done. */
    fun fund(plan: Plan, expenses: List<Expense>): Long = expenses.sumOf { e ->
        when {
            e.commitmentId == Plan.FUND_DEPOSIT || e.commitmentId == Plan.FUND_SEED -> e.paise
            plan.commitments(e.month, 0).any { it.id == e.commitmentId && it.kind == Kind.FUND_OUT } -> -e.paise
            else -> 0
        }
    }
}
