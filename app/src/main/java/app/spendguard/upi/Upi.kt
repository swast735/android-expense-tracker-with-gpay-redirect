package app.spendguard.upi

import app.spendguard.model.parsePaise
import app.spendguard.model.plainAmount
import java.net.URLDecoder
import java.net.URLEncoder

/** Who to pay. [params] keeps everything a scanned merchant QR carried, so its signature and merchant code survive. */
data class Payee(val vpa: String, val name: String = "", val fixedPaise: Long? = null, val params: Map<String, String> = emptyMap())

object Upi {
    const val GPAY = "com.google.android.apps.nbu.paisa.user"
    private val VPA = Regex("""[A-Za-z0-9._\-]{2,256}@[A-Za-z][A-Za-z0-9.\-]{1,64}""")

    fun isVpa(s: String) = VPA.matches(s.trim())

    /** Reads a UPI QR. Null when it is not a rupee UPI payment code. */
    fun parseQr(text: String): Payee? {
        val t = text.trim()
        if (!t.startsWith("upi://pay?", ignoreCase = true)) return null
        val raw = LinkedHashMap<String, String>()
        t.substringAfter('?').split('&').forEach { p ->
            val k = p.substringBefore('=')
            if (k.isNotEmpty()) raw[k] = p.substringAfter('=', "")
        }
        val vpa = decode(raw["pa"].orEmpty())
        if (!isVpa(vpa)) return null
        val cu = decode(raw["cu"].orEmpty())
        if (cu.isNotEmpty() && !cu.equals("INR", true)) return null
        return Payee(vpa, decode(raw["pn"].orEmpty()), parsePaise(decode(raw["am"].orEmpty())), raw)
    }

    fun link(payee: Payee, paise: Long, note: String): String {
        val p = LinkedHashMap(payee.params)
        if (p.isEmpty()) {
            p["pa"] = payee.vpa.trim()
            p["pn"] = encode(payee.name.ifBlank { payee.vpa.substringBefore('@') })
        }
        if (payee.fixedPaise == null) p["am"] = paise.plainAmount()
        if (p["cu"].isNullOrEmpty()) p["cu"] = "INR"
        if (p["tn"].isNullOrEmpty() && note.isNotBlank()) p["tn"] = encode(note.trim().take(50))
        return "upi://pay?" + p.entries.joinToString("&") { "${it.key}=${it.value}" }
    }

    enum class Outcome { SUCCESS, FAILED, UNKNOWN }

    /** The app's reply is only a hint: anything but a clear answer leaves the payment for you to confirm. */
    fun outcome(response: String?): Pair<Outcome, String?> {
        val f = response.orEmpty().split('&').associate { it.substringBefore('=').lowercase() to it.substringAfter('=', "") }
        val ref = (f["approvalrefno"] ?: f["txnid"])?.takeIf { it.isNotBlank() && !it.equals("null", true) && !it.equals("undefined", true) }
        return when (f["status"]?.lowercase()) {
            "success" -> Outcome.SUCCESS
            "failure", "failed" -> Outcome.FAILED
            else -> Outcome.UNKNOWN
        } to ref
    }

    private fun encode(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    private fun decode(s: String) = try { URLDecoder.decode(s, "UTF-8") } catch (_: IllegalArgumentException) { s }
}
