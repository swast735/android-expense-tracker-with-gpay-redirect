package app.spendguard.model

import java.math.BigDecimal

/** All money is held as whole paise. */
fun rupees(r: Long): Long = r * 100

/** ₹1,23,456 or ₹62.50, with Indian digit grouping. */
fun Long.inr(): String {
    val abs = kotlin.math.abs(this)
    val whole = (abs / 100).toString()
    val grouped = if (whole.length <= 3) whole else {
        val head = whole.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
        "$head,${whole.takeLast(3)}"
    }
    val paise = (abs % 100).let { if (it == 0L) "" else "." + it.toString().padStart(2, '0') }
    return (if (this < 0) "−" else "") + "₹" + grouped + paise
}

/** Plain "250.00" form used by UPI links. */
fun Long.plainAmount(): String = "${this / 100}.${(this % 100).toString().padStart(2, '0')}"

/** Parses typed or scraped amounts. Null when not a positive amount with at most two decimals. */
fun parsePaise(text: String): Long? {
    val clean = text.replace(",", "").trim()
    if (!Regex("""\d{1,9}(\.\d{0,2})?|\.\d{1,2}""").matches(clean)) return null
    return BigDecimal(if (clean.endsWith(".")) clean + "0" else clean)
        .movePointRight(2).toLong().takeIf { it > 0 }
}
