package app.spendguard

import app.spendguard.capture.Alert
import app.spendguard.capture.Alerts
import app.spendguard.model.*
import app.spendguard.upi.Upi
import app.spendguard.upi.Payee
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LogicTest {
    private val text = File("src/test/resources/plan_v1.json").readText()
    private val json = JSONObject(text)
    private val plan = Plan.parse(text)
    private val jan = YearMonth.of(2027, 1)
    private val feb = YearMonth.of(2027, 2)
    private val utc = ZoneId.of("UTC")

    private fun spend(r: Long, env: String, day: Int, ref: String? = null, source: Source = Source.LOG, status: Status = Status.DONE) = Expense(
        paise = rupees(r), bucket = Expense.ENV + env, month = jan, status = status, source = source, ref = ref,
        at = LocalDate.of(2027, 1, day).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli())
    private fun state(vararg e: Expense, day: Int = 11, moves: List<Transfer> = emptyList()) =
        Budget.state(plan.budget(jan, 1)!!, e.toList(), moves, LocalDate.of(2027, 1, day), utc)

    @Test fun fundMatchesEveryRowOfTheCalendar() {
        val cal = json.getJSONArray("sinking_fund_calendar_12_months")
        assertEquals(13, cal.length())
        for (i in 0 until cal.length()) cal.getJSONObject(i).let {
            val m = YearMonth.parse(it.getString("month"), DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH))
            assertEquals(it.getString("month"), rupees(it.getLong("ending_balance")), plan.plannedFund(m))
        }
    }

    @Test fun scenariosMatchThePlan() {
        val s = json.getJSONObject("january_2027_plan").getJSONArray("carryover_scenarios")
        for (i in 0 until s.length()) s.getJSONObject(i).let {
            assertEquals(rupees(it.getLong("left_for_jan_living")), plan.budget(jan, i)!!.cap)
            assertEquals(rupees(it.getLong("feb_surplus_left")), plan.surplus(feb, i))
            assertEquals(0L, plan.surplus(jan, i))
        }
        assertEquals(rupees(20500), plan.surplus(YearMonth.of(2027, 3), 1))
        assertEquals(rupees(53500), plan.commitments(jan, 1).filter { it.kind == Kind.PAY }.sumOf { it.paise })
        assertNull(plan.budget(YearMonth.of(2026, 12), 1))
        assertEquals(rupees(10000), plan.budget(feb, 1)!!.envelopes.sumOf { it.paise })
    }

    @Test fun badPlansAreRefused() {
        for (bad in listOf("nope", "{}", text.replace("\"rent\": 6500", "\"rent\": -1"), text.replace("carryover_scenarios", "x")))
            try { Plan.parse(bad); fail(bad.take(20)) } catch (_: IllegalArgumentException) {}
    }

    @Test fun moneyFormatting() {
        assertEquals("₹1,23,456", rupees(123456).inr()); assertEquals("₹999", rupees(999).inr()); assertEquals("−₹62.05", (-6205L).inr())
        assertEquals(25050L, parsePaise("250.5")); assertEquals(100000L, parsePaise("1,000"))
        for (b in listOf("", "0", "-5", "1.234", "abc", ".")) assertNull(b, parsePaise(b))
    }

    @Test fun blocksOnMonthThenEnvelopeThenPace() {
        assertEquals(Verdict.Fine, Budget.judge(state(), "daily_transit", rupees(200)))
        assertTrue(Budget.judge(state(), "daily_transit", rupees(800)) is Verdict.Fast)
        val e = Budget.judge(state(spend(800, "daily_transit", 3)), "daily_transit", rupees(150)) as Verdict.EnvelopeEmpty
        assertEquals(rupees(50), e.short); assertFalse(e.donors.any { it.id == "daily_transit" || it.id == FLEXIBLE })
        // Envelopes add up to 6000 but the month only has 5938, so the month wins.
        val s = state(spend(1700, "staples_and_protein", 2), spend(1400, "fresh_vegetables_and_basics", 2), spend(1500, "electricity_and_water", 2), spend(500, "wifi_and_mobile", 2))
        assertEquals(rupees(838), s.left)
        assertEquals(Verdict.MonthEmpty(rupees(62)), Budget.judge(s, "daily_transit", rupees(900)))
        assertEquals(rupees(838), s.available("daily_transit"))
        assertEquals(Verdict.NoPlan, Budget.judge(null, "x", 1))
    }

    @Test fun movingMoneyUnblocksWithoutRaisingTheMonth() {
        val t = Transfer(jan, "wifi_and_mobile", "daily_transit", rupees(100))
        val s = state(spend(900, "daily_transit", 2), moves = listOf(t))
        assertEquals(rupees(100), s.envelope("daily_transit")!!.left); assertEquals(rupees(400), s.envelope("wifi_and_mobile")!!.left)
        assertEquals(rupees(5038), s.left)
    }

    @Test fun dayShareUsesMorningBalance() {
        val s = state(spend(100, "daily_transit", 11))
        assertEquals(21, s.daysLeft); assertEquals(rupees(5938) / 21, s.dayShare); assertEquals(rupees(100), s.spentToday)
        assertEquals(1, state(day = 31).daysLeft)
    }

    @Test fun upiLinks() {
        assertEquals("upi://pay?pa=ravi.k@okaxis&pn=Ravi%20K&am=250.00&cu=INR&tn=Rent%20%26%20bills", Upi.link(Payee("ravi.k@okaxis", "Ravi K"), 25000, "Rent & bills"))
        val q = Upi.parseQr("upi://pay?pa=shop@ybl&pn=My%20Shop&mc=5411&mode=02&sign=AbC%2B1%3D")!!
        assertEquals("My Shop", q.name)
        assertEquals("upi://pay?pa=shop@ybl&pn=My%20Shop&mc=5411&mode=02&sign=AbC%2B1%3D&am=99.50&cu=INR", Upi.link(q, 9950, ""))
        val f = Upi.parseQr("upi://pay?pa=shop@ybl&am=120&cu=INR")!!
        assertEquals(12000L, f.fixedPaise); assertTrue(Upi.link(f, 12000, "").contains("am=120&"))
        for (b in listOf("https://x.com", "upi://pay?pn=x", "upi://pay?pa=shop@ybl&cu=USD")) assertNull(Upi.parseQr(b))
        assertFalse(Upi.isVpa("9876543210")); assertTrue(Upi.isVpa("9876543210@ybl"))
    }

    @Test fun upiReplies() {
        assertEquals(Upi.Outcome.SUCCESS to "4001", Upi.outcome("txnId=T1&responseCode=00&Status=SUCCESS&txnRef=&ApprovalRefNo=4001"))
        assertEquals(Upi.Outcome.FAILED, Upi.outcome("Status=FAILURE&txnId=undefined").first)
        for (r in listOf(null, "", "Status=SUBMITTED", "junk")) assertEquals(Upi.Outcome.UNKNOWN, Upi.outcome(r).first)
    }

    private fun a(body: String, title: String = "VM-BANK") = Alerts.parse(title, body)

    @Test fun readsDebits() {
        assertEquals(Alert(25000, "SHOP NAME", "412345678901"), a("Sent Rs.250.00\nFrom HDFC Bank A/C *1234\nTo SHOP NAME\nOn 01/01/27\nRef 412345678901\nNot You?"))
        assertEquals(Alert(12050, "RAVI STORE", "412345678902"), a("ICICI Bank Acct XX123 debited for Rs 120.50 on 01-Jan-27; RAVI STORE credited. UPI:412345678902. Call 18002662 for dispute"))
        assertEquals(Alert(25000, "BMTC BUS", "412345678903"), a("Dear UPI user A/C X1234 debited by 250.0 on date 01Jan27 trf to BMTC BUS Refno 412345678903. If not u? call 1800111109 -SBI"))
        assertEquals(Alert(150000, "AMAZON", null), a("Rs 1,500 spent on HDFC Bank Card x1234 at AMAZON on 2027-01-02. Avl Lmt: Rs 50,000"))
        assertEquals(Alert(5000, "tea@ybl", "412345678904"), a("Avl Bal Rs 900. Rs.50.00 debited from A/c XX12 to VPA tea@ybl (UPI Ref No 412345678904)"))
        assertEquals(4000L, a("You paid ₹40 to Anil Kumar", "Google Pay")!!.paise)
        assertEquals("Anil Kumar", a("You paid ₹40 to Anil Kumar", "Google Pay")!!.payee)
        assertEquals(200000L, a("Rs.2000 withdrawn from A/c X1 at ATM on 01-01-27")!!.paise)
    }

    @Test fun ignoresEverythingElse() {
        for (m in listOf(
            "123456 is your OTP for txn of Rs 500 at AMAZON", "Rs 500.00 credited to your A/c XX12 by UPI", "Ravi paid you ₹500",
            "Your A/c XX12 is credited with Rs 40,000 salary", "Rs 999 will be debited on 05-Jan for Netflix", "Your bill of Rs 700 is due on 5 Jan. Paid already? Ignore",
            "Txn of Rs 500 declined. Amount not debited", "Ravi requested ₹200", "Flat Rs 100 off on orders", "Refund of Rs 300 for amount debited", "Hi, I sent the files")) assertNull(m, a(m))
    }

    @Test fun mergesTwinAlerts() {
        val mine = spend(250, "daily_transit", 2, source = Source.PAY, status = Status.PENDING)
        val m = Alerts.merge(listOf(mine), Alert(25000, "X", "1"), "f", mine.at + 60_000) as Alerts.Merge.Update
        assertEquals(Status.DONE, m.expense.status); assertEquals("1", m.expense.ref)
        val seen = spend(250, "daily_transit", 2, ref = "1", source = Source.CAPTURE)
        assertEquals(Alerts.Merge.Skip, Alerts.merge(listOf(seen), Alert(25000, "", "1"), "f", seen.at + 99_999_999))
        assertEquals(Alerts.Merge.New, Alerts.merge(listOf(seen), Alert(25000, "", "2"), "f", seen.at + 1000))
        assertTrue(Alerts.merge(listOf(seen), Alert(25000, "", null), "f", seen.at + 1000) is Alerts.Merge.Update)
        assertEquals(Alerts.Merge.New, Alerts.merge(listOf(seen), Alert(25000, "", null), "f", seen.at + 3_600_000))
    }

    @Test fun guessesEnvelopes() {
        val known = plan.essentials; val words = Plan.parse(File("src/test/resources/plan_year.json").readText()).keywords
        fun g(p: String, k: Map<String, List<String>> = words) = Alerts.guessEnvelope(p, emptyList(), known, k)
        assertEquals("daily_transit", g("BMTC BUS")); assertEquals("staples_and_protein", g("Ravi Stores")); assertEquals("electricity_and_water", g("BESCOM Electricity")); assertEquals(FLEXIBLE, g("Vijay"))
        assertEquals("only the plan's words count", FLEXIBLE, g("BMTC BUS", emptyMap())); assertEquals("the category's own name", "daily_transit", g("City Transit", emptyMap()))
        assertEquals("wifi_and_mobile", g("BMTC BUS", mapOf("wifi_and_mobile" to listOf("bmtc"))))
        assertEquals(FLEXIBLE, g("Anil"))
        assertEquals("staples_and_protein", Alerts.guessEnvelope("Anil", listOf(spend(1, "staples_and_protein", 1).copy(payee = "ANIL")), known, words))
    }
}
