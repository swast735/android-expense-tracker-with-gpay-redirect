package app.spendguard

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import app.spendguard.capture.Alert
import app.spendguard.data.Store
import app.spendguard.model.*
import app.spendguard.ui.App
import app.spendguard.ui.AppTheme
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.Month
import java.time.YearMonth

class FormTest : UiBase() {
    override val planFile: String? = "plan_year.json"
    private fun file(n: String) = File("src/test/resources/$n").readText()
    private fun ym(m: Int, y: Int = 2027) = YearMonth.of(y, m)
    private fun put(tag: String, text: String) { ui.onNodeWithTag(tag).performScrollTo().performTextReplacement(text); ui.waitForIdle() }
    private fun refused(d: Draft) = runCatching { store.saveDraft(d) }.exceptionOrNull()?.message.orEmpty()

    /** Money, names and history keys must come through the form untouched. */
    private fun same(a: Plan, b: Plan) = (0L until 26).map { a.start.plusMonths(it) }.forEach { m ->
        assertEquals("$m", a.budget(m, a.defaultScenario), b.budget(m, 0)); assertEquals("$m", a.surplus(m, a.defaultScenario), b.surplus(m, 0)); assertEquals("$m", a.plannedFund(m), b.plannedFund(m))
        fun list(p: Plan) = p.commitments(m, p.defaultScenario).map { listOf(it.id, it.paise, it.kind, it.due, it.auto) }.toSet()
        assertEquals("$m", list(a), list(b))
    }

    @Test fun formKeepsEveryFigure() {
        for (f in listOf("plan_year.json", "plan_year_as_sent.json")) file(f).let { same(Plan.parse(it), Plan.parse(Draft.from(it).toJson())) }
        same(Plan.parse(store.samplePlan()), Plan.parse(Draft.from(store.samplePlan()).toJson()))
        val out = JSONObject(Draft.from(file("plan_year.json")).toJson())
        assertTrue(out.has("alert_keywords")); assertEquals(2027, out.getInt("year")); assertEquals("Made-up policy", out.getJSONArray("insurance_policies").getJSONObject(0).getString("plan"))
        assertEquals(rupees(7000), Plan.parse(out.toString()).openingCarry)
    }

    @Test fun olderFormatOpensAsTwelveMonths() {
        val old = Plan.parse(file("plan_v1.json")); val d = Draft.from(file("plan_v1.json")); val new = Plan.parse(d.toJson())
        assertEquals(12, d.months.size)
        for (m in (0L until 14).map { old.start.plusMonths(it) }) {
            assertEquals("$m", old.budget(m, 1), new.budget(m, 0)); assertEquals("$m", old.surplus(m, 1), new.surplus(m, 0)); assertEquals("$m", old.plannedFund(m), new.plannedFund(m))
        }
    }

    @Test fun createFromNothing() {
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().remove("plan").commit()
        val s = Store(app).also { it.clock = store.clock }
        ui.runOnUiThread { ui.activity.setContent { AppTheme { App(s, app.lock, 1) } } }; ui.waitForIdle(); shot("form_setup")
        tap("Fill in a form"); assertTrue(sees("Create your plan")); assertTrue(sees("January 2027"))
        tap("Save plan"); assertTrue(sees("Jan 2027: enter the income")); assertFalse(s.hasPlan)
        tap("+ Add category"); put("cat0name", "Food"); put("cat0amount", "4000"); tap("+ Add category"); put("cat1name", "Pet care"); put("cat1amount", "1500.50")
        put("income", "50000"); tap("Use the categories' total"); ui.onNodeWithTag("limit").assertTextContains("5500.50")
        tap("+ Add payment"); put("fix0name", "Rent"); put("fix0amount", "12000"); assertTrue(sees("₹32,499.50")); shot("form_new")
        tap("Save plan"); assertTrue(s.hasPlan); assertTrue(sees("Pet care")); assertTrue(sees("₹5,500.50"))
        assertEquals("the one month repeats", rupees(12000), s.plan.commitments(ym(6), 0).single().paise)
        assertEquals(550050L, Store(app).plan.budget(ym(1), 0)!!.cap)
        tap("Fixed"); assertFalse(sees("Your year"))
    }

    @Test fun editOneMonthAndRename() {
        spent(120, "daily_transit"); store.move("wifi_and_mobile", "daily_transit", rupees(50)); store.saveVpa("rent", "owner@ybl")
        tap("Settings"); ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Edit in a form")); tap("Edit in a form"); shot("form_top")
        put("cat4name", "Bus and metro"); put("fix2name", "House rent"); put("limit", "6500"); shot("form_month"); tap("Save plan")
        assertEquals(rupees(6500), store.plan.budget(ym(1), 0)!!.cap); assertEquals(rupees(10000), store.plan.budget(ym(2), 0)!!.cap)
        assertEquals("the stated total no longer applied", rupees(6000), store.plan.surplus(ym(1), 0)); assertEquals(store.plan.workedOutSurplus(ym(1), 0), store.plan.surplus(ym(1), 0))
        val e = store.state()!!.envelope("Bus_and_metro")!!
        assertEquals("Bus and metro", e.label); assertEquals(rupees(120), e.spent); assertEquals("moved money follows", rupees(950), e.limit); assertEquals("owner@ybl", store.savedVpa("House_rent"))
        assertTrue("renamed everywhere", (1..12).all { m -> store.plan.commitments(ym(m), 0).any { it.label == "House rent" } && store.plan.commitments(ym(m), 0).none { it.label == "Rent" } })
        assertTrue(store.plan.keywords.containsKey("Bus_and_metro"))
        ui.mainClock.advanceTimeBy(6000) // the message goes away
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Show my plan")); tap("Show my plan"); ui.onNodeWithTag("json").assertTextContains("House_rent", substring = true)
    }

    @Test fun addCopyAndRemoveMonths() {
        val d = Draft.from(file("plan_year.json"))
        tap("Settings"); ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Edit in a form")); tap("Edit in a form")
        ui.onNodeWithTag("income").performScrollTo(); tap("Nov 2027"); assertTrue(sees("November 2027")); put("income", "70000"); tap("Copy to all later months"); assertTrue(sees("copied to later months")); ui.onNodeWithTag("start").performScrollTo(); tap("Dec 2027"); assertTrue(sees("Remove Dec 2027")); ui.onNodeWithTag("income").assertTextContains("70000")
        ui.onNodeWithTag("start").performScrollTo(); tap("+ Add month"); assertTrue(sees("Remove Jan 2028")); tap("Save plan")
        assertEquals(13, store.plan.months.size); assertEquals(rupees(70000), store.plan.month(ym(1, 2028), 0)!!.income); assertEquals(rupees(63000), store.plan.month(ym(10), 0)!!.income)
        assertEquals(12, d.months.size)
    }

    @Test fun leavingAsksFirst() {
        tap("Settings"); ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Edit in a form")); tap("Edit in a form")
        ui.onNodeWithContentDescription("Close").performClick(); ui.waitForIdle(); assertFalse("nothing changed, nothing asked", sees("Leave without saving?"))
        tap("Edit in a form"); put("income", "1"); ui.onNodeWithContentDescription("Close").performClick(); ui.waitForIdle()
        assertTrue(sees("Leave without saving?")); ui.onNodeWithText("Keep editing").performClick(); ui.waitForIdle(); ui.onNodeWithTag("income").assertTextContains("1")
        ui.activityRule.scenario.recreate(); ui.waitForIdle(); ui.onNodeWithTag("income").assertTextContains("1")
        ui.onNodeWithContentDescription("Close").performClick(); ui.waitForIdle(); ui.onNodeWithText("Leave").performClick(); ui.waitForIdle()
        assertEquals(rupees(70000), store.plan.month(ym(1), 0)!!.income)
    }

    @Test fun insuranceInTheForm() {
        val base = Draft.blank(ym(1)).copy(months = listOf(DraftMonth(income = "50000", limit = "5000")))
        val p = DraftPolicy(provider = "Example Life", premium = "9000", dues = "7 Jan, Jul 7, march", auto = true)
        store.saveDraft(base.copy(policies = listOf(p)))
        assertEquals(rupees(36000), store.plan.surplus(ym(1), 0)); assertTrue(store.commitments().single().auto)
        assertEquals(listOf(DueDate(Month.JANUARY, 7), DueDate(Month.JULY, 7), DueDate(Month.MARCH, null)), store.plan.policies[0].dues)
        assertEquals("no fund, so July pays it too", Kind.PAY, store.plan.commitments(ym(7), 0).single().kind); assertEquals(rupees(36000), store.plan.surplus(ym(7), 0)); assertEquals(0L, store.plan.plannedFund(ym(12)))
        // Removing one policy must not hand its history to the next.
        store.saveDraft(base.copy(policies = listOf(p, p.copy(provider = "Second"))))
        store.saveDraft(Draft.from(store.planText()!!).let { it.copy(policies = it.policies.drop(1)) })
        assertEquals("premium_1", store.plan.policies.single().id)
        store.saveDraft(Draft.from(store.planText()!!).let { it.copy(policies = it.policies + p) }); assertEquals(listOf("premium_1", "premium_0"), store.plan.policies.map { it.id })
    }

    @Test fun mistakesAreExplained() {
        val ok = Draft.blank(ym(1)).copy(months = listOf(DraftMonth(income = "50000", limit = "5000")))
        fun fix(vararg r: DraftRow) = ok.copy(months = listOf(ok.months[0].copy(fixed = r.toList())))
        assertTrue("twice" in refused(fix(DraftRow(name = "Rent", amount = "1"), DraftRow(name = "rent", amount = "2"))))
        assertTrue("no name" in refused(fix(DraftRow(amount = "1")))); assertTrue("another name" in refused(fix(DraftRow(name = "Living essentials", amount = "1"))))
        assertTrue("isn't a number" in refused(fix(DraftRow(name = "Rent", amount = "1.2.3")))); assertEquals("", refused(fix(DraftRow())))
        assertTrue("spends" in refused(fix(DraftRow(name = "Rent", amount = "60000"))))
        assertTrue("another name" in refused(ok.copy(categories = listOf(DraftRow(name = "flexible", amount = "1")))))
        for (bad in listOf("7", "32 Jan", "7 Foo", "7 8 Jan", "30 Feb")) assertTrue(bad, "isn't a date" in refused(ok.copy(policies = listOf(DraftPolicy(provider = "X", premium = "1", dues = bad)))))
        assertTrue("due date" in refused(ok.copy(policies = listOf(DraftPolicy(provider = "X", premium = "1")))))
    }

    @Test fun emisRunAndEnd() {
        val j = JSONObject(file("plan_year.json")).put("emis", org.json.JSONArray("""[{"name":"Phone","amount":1000,"first_month":"Nov 2026","instalments":4,"due_day":31,"auto_pay":"Auto debit"},{"name":"Bike","amount":2500.5,"first_month":"March 2027","instalments":24}]"""))
        store.importPlan(j.toString()); val p = store.plan
        fun emi(m: YearMonth) = p.commitments(m, 0).filter { it.id.startsWith("emi_") }
        val jan = emi(ym(1)).single(); assertEquals("Phone", jan.label); assertTrue(jan.auto); assertEquals("2027-01-31", jan.due.toString()); assertTrue(jan.note, "EMI 3 of 4, ₹1,000 left" in jan.note)
        assertEquals("2027-02-28", emi(ym(2)).single().due.toString()); assertTrue("the last one" in emi(ym(2)).single().note)
        assertEquals(listOf("Bike"), emi(ym(3)).map { it.label }); assertNull(emi(ym(3)).single().due)
        assertEquals("goes on after the plan's last month", 1, emi(ym(2, 2029)).size); assertTrue(emi(ym(3, 2029)).isEmpty())
        assertEquals(rupees(20500) - 250050, p.workedOutSurplus(ym(6), 0)); assertEquals("living money is separate", rupees(10000), p.budget(ym(6), 0)!!.cap)
        same(Plan.parse(Draft.from(j.toString()).toJson()), Plan.parse(Draft.from(Draft.from(j.toString()).toJson()).toJson()))
        ui.runOnUiThread { store.capture(Alert(rupees(1000), "NBFC", null), "x", at(12)) }; assertEquals("emi_0", store.expenses.single().commitmentId)
        for ((k, v) in listOf("amount" to 0, "instalments" to 0, "due_day" to 32, "first_month" to "soon")) {
            val bad = JSONObject(j.toString()).also { it.getJSONArray("emis").getJSONObject(0).put(k, v) }
            assertTrue(k, "EMI \"Phone\"" in runCatching { store.importPlan(bad.toString()) }.exceptionOrNull()!!.message!!)
        }
    }

    @Test fun emiCalculator() {
        fun e(loan: String, rate: String, n: String) = DraftEmi(ym(1), loan = loan, rate = rate, count = n).workedOut()
        assertEquals("standard textbook figure", rupees(8885), e("100000", "12", "12")); assertEquals(rupees(43391), e("5000000", "8.5", "240"))
        assertEquals("no-cost EMI", rupees(2500), e("30000", "", "12")); assertEquals(rupees(2500), e("30000", "0", "12"))
        for (x in listOf(e("", "12", "12"), e("1000", "12", ""), e("1000", "1.2.3", "12"), e("1000", "12", "0"))) assertNull(x)
    }

    @Test fun addAnEmiInTheForm() {
        tap("Settings"); ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Edit in a form")); tap("Edit in a form")
        tap("+ Add EMI"); tap("Save plan"); assertTrue(sees("An EMI has no name"))
        put("emi0name", "Phone"); put("emi0count", "12"); put("emi0day", "5"); put("emi0loan", "30000"); put("emi0rate", "14"); assertTrue(sees("Works out to ₹2,694 a month")); assertTrue(sees("Last one in December 2027"))
        tap("Use ₹2,694"); ui.onNodeWithTag("emi0firstBack").performScrollTo().performClick(); ui.waitForIdle(); ui.onNodeWithTag("emi0name").performScrollTo(); shot("form_emi")
        ui.onNodeWithTag("income").performScrollTo(); assertTrue(sees("EMIs this month: ₹2,694")); tap("Save plan")
        assertEquals(rupees(6500 - 2694), store.plan.surplus(ym(1), 0)); assertEquals(ym(11), store.plan.emis.single().last)
        ui.mainClock.advanceTimeBy(6000); tap("Fixed"); assertTrue(sees("EMI 2 of 12, ₹26,940 left after this")); shot("fixed_emi")
        val again = Draft.from(store.planText()!!).emis.single(); assertEquals("30000", again.loan); assertEquals("14", again.rate)
    }
}
