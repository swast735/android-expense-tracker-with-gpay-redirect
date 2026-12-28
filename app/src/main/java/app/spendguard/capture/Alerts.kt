package app.spendguard.capture

import app.spendguard.model.*

data class Alert(val paise: Long, val payee: String, val ref: String?)

/** Reads "money left your account" messages from Indian banks and UPI apps. Runs entirely on the phone. */
object Alerts {
    private const val NUM = """(\d[\d,]*(?:\.\d{1,2})?)"""
    private val I = RegexOption.IGNORE_CASE
    private val DEBIT = Regex("""\b(debited|spent|sent|paid|withdrawn|purchase|deducted)\b""", I)
    private val NOT_A_DEBIT = Regex(
        """\botp\b|one.time password|\bwill be\b|\bis due\b|\bdue (?:on|date)\b|requested|requesting|collect request|declined|failed|unsuccessful|reversed|refund|cashback|paid you|sent you|received (?:rs|inr|₹)|has been received|\bnot (?:be )?debited""", I)
    private val CREDIT_ONLY = Regex("""credited (?:to|in|into) (?:your|ur|a/c|ac\b|acct|account)|(?:your|ur) (?:a/c|ac|acct|account)[^.]{0,30} (?:is |has been )?credited""", I)
    private val AMOUNT = Regex("""(?:₹|\brs\b\.?|\binr\b\.?)\s*$NUM""", I)
    private val BARE = Regex("""debited (?:by|for|with)\s+$NUM""", I)
    private val BALANCE = Regex("""(?:bal(?:ance)?|limit|lmt)\b[^\d₹]{0,20}$""", I)
    private val REF = Regex("""(?:upi|ref|rrn|refno|utr|txn)[\s.:#/a-z\-]{0,14}(\d{9,16})""", I)
    private val STOP = """(?=\s+(?:on|ref|refno|via|using|from|at|for|upi|avl|bal|not|if)\b|\s*[.;,(\n]|\s*$)"""
    private val PAYEES = listOf(
        Regex(""";\s*([A-Za-z][^;.\n]{1,40}?)\s+credited""", I),
        Regex("""\b(?:trf|transfer(?:red)?|paid|sent) to\s+(?:vpa\s+)?(\S+@[a-z0-9]+|.{2,40}?)$STOP""", I),
        Regex("""\bto\s+(?:vpa\s+)?(\S+@[a-z0-9]+)""", I),
        Regex("""(?:₹|rs\.?|inr)\s*[\d,.]+\s+to\s+(.{2,40}?)$STOP""", I),
        Regex("""(?:^|\n)\s*to\s+(.{2,40}?)$STOP""", I),
        Regex("""\bat\s+(.{2,40}?)$STOP""", I),
    )

    fun parse(title: String, body: String): Alert? {
        val text = if (body.contains(title)) body else "$title\n$body"
        if (!DEBIT.containsMatchIn(text) || NOT_A_DEBIT.containsMatchIn(text)) return null
        val credit = CREDIT_ONLY.find(text)
        val debit = DEBIT.find(text)!!
        if (credit != null && credit.range.first < debit.range.first) return null
        val amount = AMOUNT.findAll(text)
            .firstOrNull { !BALANCE.containsMatchIn(text.substring(0, it.range.first)) }?.groupValues?.get(1)
            ?: BARE.find(text)?.groupValues?.get(1) ?: return null
        val paise = parsePaise(amount) ?: return null
        val payee = PAYEES.firstNotNullOfOrNull { it.find(text)?.groupValues?.get(1)?.trim() }.orEmpty()
        return Alert(paise, payee, REF.find(text)?.groupValues?.get(1))
    }

    sealed interface Merge {
        data object Skip : Merge
        data class Update(val expense: Expense) : Merge
        data object New : Merge
    }

    private const val WINDOW = 10 * 60_000L

    /** One payment often raises two alerts (bank and UPI app), and payments made here raise them too. */
    fun merge(existing: List<Expense>, a: Alert, fingerprint: String, at: Long): Merge {
        if (existing.any { it.fingerprint == fingerprint || (a.ref != null && it.ref == a.ref) }) return Merge.Skip
        val twin = existing.filter {
            it.paise == a.paise && kotlin.math.abs(it.at - at) <= WINDOW && (it.ref == null || a.ref == null || it.source != Source.CAPTURE)
        }.minByOrNull { kotlin.math.abs(it.at - at) } ?: return Merge.New
        return Merge.Update(twin.copy(
            status = if (twin.status == Status.PENDING) Status.DONE else twin.status,
            ref = a.ref ?: twin.ref,
            payee = twin.payee.ifBlank { a.payee },
        ))
    }

    /** Short words must stand alone, so "ola" doesn't match "Olam"; longer ones may start a word, so "electric" finds "Electricity". */
    private fun hits(word: String, payee: String) = Regex("\\b" + Regex.escape(word) + if (word.length <= 4) "\\b" else "", I).containsMatchIn(payee)

    /** Your own last choice for this payee wins; then the plan's words, or without any the category's own name; otherwise "Everything else". */
    fun guessEnvelope(payee: String, past: List<Expense>, categories: List<Envelope>, keywords: Map<String, List<String>>): String {
        val known = categories.map { it.id }.toSet() + FLEXIBLE
        if (payee.isNotBlank()) past.filter { it.status == Status.DONE && it.payee.equals(payee, true) && it.envelopeId in known }
            .maxByOrNull { it.at }?.let { return it.envelopeId!! }
        return categories.firstOrNull { c -> (keywords[c.id] ?: c.id.split('_').filter { it.length > 3 }).any { hits(it, payee) } }?.id
            ?: categories.singleOrNull()?.id ?: FLEXIBLE
    }
}
