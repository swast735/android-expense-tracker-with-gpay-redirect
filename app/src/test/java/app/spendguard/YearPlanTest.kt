package app.spendguard

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import app.spendguard.data.Store
import app.spendguard.model.*
import app.spendguard.ui.App
import app.spendguard.ui.AppTheme
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

/** Runs on the yearly plan, with categories. */
class YearPlanTest : UiBase() {
    override val planFile: String? = "plan_year.json"
    private val sent = File("src/test/resources/plan_year_as_sent.json").readText()
    private fun ym(m: Int, y: Int = 2027) = YearMonth.of(y, m)

    @Test fun everyMonthMatchesThePlanAsSent() {
        val rows = JSONObject(sent).getJSONArray("monthly_breakdown")
        assertEquals(12, rows.length())
        var saved = 0L
        for (i in 0 until 12) rows.getJSONObject(i).let { r ->
            val m = ym(i + 1); val e = r.getJSONObject("expenses"); val n = r.getString("month")
            assertEquals(n, rupees(e.getLong("living_essentials")), store.plan.budget(m, 0)!!.cap)
            assertEquals(n, rupees(r.getLong("monthly_surplus")), store.plan.surplus(m, 0))
            assertEquals(n, rupees(r.getJSONObject("insurance_sinking_fund").getLong("ending_balance")), store.plan.plannedFund(m))
            assertEquals(n, store.plan.surplus(m, 0), store.plan.workedOutSurplus(m, 0)); saved += store.plan.surplus(m, 0)
        }
        assertEquals(rupees(228000), saved)
        assertEquals("carries on into the next year", rupees(8000), store.plan.plannedFund(ym(1, 2028)))
        assertEquals(rupees(20500), store.plan.surplus(ym(1, 2028), 0)); assertEquals(rupees(7000), store.plan.openingCarry)
    }

    @Test fun datesSeedAndAutoPay() {
        val jan = store.plan.commitments(ym(1), 0).associateBy { it.id }; val feb = store.plan.commitments(ym(2), 0).associateBy { it.id }
        assertEquals(LocalDate.of(2027, 1, 7), jan["premium_0"]!!.due); assertTrue(jan["premium_0"]!!.auto); assertEquals(Kind.PAY, jan["premium_0"]!!.kind)
        assertEquals(rupees(4000), jan["carry"]!!.paise); assertEquals(rupees(8000), feb["fund_seed"]!!.paise); assertTrue("4,000 held back" in feb["fund_seed"]!!.note)
        val second = store.plan.commitments(ym(3), 0).first { it.id == "premium_1" }
        assertEquals(LocalDate.of(2027, 3, 17), second.due); assertFalse(second.auto); assertEquals(Kind.FUND_OUT, second.kind)
    }

    @Test fun spareIsAlwaysSavedAndNotOffered() {
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putInt("scenario", 1).commit() // left over from 1.1, "Allow it for living"
        assertEquals(rupees(6000), Store(app).also { it.clock = store.clock }.state()!!.budget.cap)
        assertEquals(rupees(6000), store.state()!!.budget.cap); assertEquals(rupees(6500), store.plan.surplus(ym(1), store.scenario))
        tap("Settings"); ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Export history")); shot("y_settings")
        for (t in listOf("spare", "Allow it for living", "Save it")) assertFalse(t, sees(t))
    }

    @Test fun autoPaidPremiumHasNoPayButton() {
        tap("Fixed"); shot("y_fixed"); ui.onAllNodesWithText("Pay").assertCountEquals(3)
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Aug 2027")); shot("y_year"); ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Dec 2027")); assertTrue(sees("₹29,000"))
    }

    @Test fun nothingIsBorrowedWhenTheFileHasNoCategories() {
        ui.runOnUiThread { store.importPlan(sent) }
        for (s in listOf(store, Store(app).also { it.clock = store.clock })) {
            assertEquals(listOf("Living essentials" to rupees(6000), "Everything else" to 0L), s.state()!!.envelopes.map { it.label to it.limit })
            assertEquals(rupees(10000), s.plan.budget(ym(2), 0)!!.envelopes[0].paise); assertTrue(s.plan.keywords.isEmpty())
        }
    }

    @Test fun figuresInTheFileAreShownAsWritten() {
        val j = JSONObject(sent); val r = j.getJSONArray("monthly_breakdown").getJSONObject(0)
        r.put("monthly_surplus", 1234).put("note", "My own note").getJSONObject("insurance_sinking_fund").put("ending_balance", 777)
        r.put("adjusted_living_essentials", JSONObject("""{"any":{"pet_food":3000}}""")); j.getJSONObject("annual_summary").put("total_unallocated_surplus", 55555)
        ui.runOnUiThread { store.importPlan(j.toString()) }
        assertEquals(rupees(1234), store.plan.surplus(ym(1), 0)); assertEquals(rupees(777), store.plan.plannedFund(ym(1)))
        assertEquals("only January has its own", listOf("Pet food", "Everything else"), store.state()!!.envelopes.map { it.label }); assertTrue(store.plan.budget(ym(2), 0)!!.envelopes.none { it.label == "Pet food" })
        ui.waitForIdle(); tap("Fixed"); assertTrue(sees("My own note")); shot("y_own")
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("but its income and payments leave ₹6,500", substring = true))
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("₹55,555")); assertTrue(sees("₹55,555"))
    }

    @Test fun smallestPlanWorks() {
        ui.runOnUiThread { store.importPlan("""{"monthly_breakdown":[{"month":"January 2027","income":20000,"expenses":{"hostel_fees":9000,"living_essentials":5000}}]}""") }
        assertEquals(rupees(6000), store.plan.surplus(ym(1), 0)); assertEquals(listOf("Hostel fees"), store.commitments().map { it.label })
        ui.waitForIdle(); tap("Fixed"); assertFalse(sees("nsurance")); assertFalse(sees("Rent"))
    }

    @Test fun startsEmptyAndAsksForThePlan() {
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().remove("plan").commit()
        val s = Store(app).also { it.clock = store.clock }
        assertFalse(s.hasPlan); assertNull(s.state()); assertTrue(s.commitments().isEmpty()); assertTrue(s.plan.essentials.isEmpty())
        assertEquals("only the sample ships in the app", listOf("sample_plan.json"), app.assets.list("")!!.filter { it.endsWith(".json") })
        ui.runOnUiThread { ui.activity.setContent { AppTheme { App(s, app.lock, 1) } } }; ui.waitForIdle()
        assertTrue(sees("Set up your plan")); assertFalse(sees("Show my plan")); assertFalse(sees("₹")); shot("setup")
        paste("{"); tap("Use this plan"); assertFalse(s.hasPlan); assertFalse(sees("old plan"))
        paste(sent); tap("Use this plan"); assertTrue(s.hasPlan); assertTrue(sees("₹6,000")); assertTrue(sees("Living essentials")); shot("setup_done")
    }

    @Test fun monthsCanDifferAndMistakesAreExplained() {
        val j = JSONObject(sent); val oct = j.getJSONArray("monthly_breakdown").getJSONObject(9)
        oct.put("income", 68500).getJSONObject("expenses").put("living_essentials", 15000).put("school_fees", 6000)
        ui.runOnUiThread { store.importPlan(j.toString()) }
        assertEquals(rupees(15000), store.plan.budget(ym(10), 0)!!.cap); assertEquals(rupees(10000), store.plan.budget(ym(11), 0)!!.cap)
        assertEquals(rupees(15000), store.plan.workedOutSurplus(ym(10), 0)); assertTrue(store.plan.commitments(ym(10), 0).any { it.label == "School fees" })
        fun refused(edit: (JSONObject) -> Unit) = JSONObject(sent).also(edit).toString().let { t -> runCatching { store.importPlan(t) }.exceptionOrNull()!!.message!! }
        assertTrue("Mar 2027" in refused { it.getJSONArray("monthly_breakdown").getJSONObject(2).getJSONObject("insurance_sinking_fund").put("premium_paid_from_fund", 1) })
        assertTrue("missing" in refused { it.getJSONArray("monthly_breakdown").remove(4) })
        assertEquals(rupees(15000), store.plan.budget(ym(10), 0)!!.cap)
    }

    @Test fun updateKeepsThePlanYouPasted() {
        spent(120, "daily_transit")
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putInt("shipped_plan", 2).commit() // left over from 2.0
        val s = Store(app); assertTrue(s.hasPlan); assertEquals(6, s.plan.budget(ym(1), 0)!!.envelopes.size); assertEquals(1, s.expenses.size)
    }

    @Test fun fundFollowsPremiumsPaidFromIt() {
        fun e(id: String, r: Long, m: Int) = Expense(paise = rupees(r), bucket = Expense.FIX + id, month = ym(m), at = 0, status = Status.DONE, source = Source.LOG)
        assertEquals(rupees(2000), Budget.fund(store.plan, listOf(e("premium_0", 30000, 1), e("fund_seed", 8000, 2), e("fund_deposit", 9000, 2), e("fund_deposit", 9000, 3), e("premium_1", 24000, 3))))
    }

    @Test fun sampleLoadsAndYourPlanCanComeBack() {
        val mine = store.currentPlan()
        ui.runOnUiThread { store.importPlan(store.samplePlan()) }
        assertEquals(ym(4), store.plan.start); assertNull(store.state())
        assertEquals(listOf(6000L, 12000L, 5000L, 13000L).map(::rupees), (4..7).map { store.plan.surplus(ym(it), 0) })
        assertTrue(store.plan.commitments(ym(6), 0).any { it.label == "School fees" }); assertFalse(store.plan.commitments(ym(7), 0).any { it.label == "School fees" })
        assertEquals(rupees(2000), store.plan.plannedFund(ym(6)))
        assertFalse("the sample is separate from your plan", "DEMO-1111A" in store.samplePlan() || "DEMO-2222B" in store.samplePlan())
        ui.runOnUiThread { store.importPlan(mine) }
        assertEquals(rupees(6000), store.state()!!.budget.cap); assertEquals(rupees(16500), store.plan.surplus(ym(2), 0))
    }

    private fun openPlanBox() { tap("Settings"); ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Show my plan")) }
    private fun paste(text: String) { ui.onNodeWithTag("json").performTextReplacement(text); ui.waitForIdle() }

    @Test fun pasteAPlanAsSent() {
        openPlanBox(); shot("box_empty"); ui.onNode(hasText("Use this plan")).assertIsNotEnabled()
        paste("document:\n" + sent.replace("\"living_essentials\": 10000", "\"living_essentials\": 9000")); tap("Use this plan")
        assertEquals(rupees(9000), store.plan.budget(ym(2), 0)!!.cap); assertEquals(rupees(17500), store.plan.workedOutSurplus(ym(2), 0))
        assertTrue(sees("New plan in use"))
    }

    @Test fun sampleAndOwnPlanFillTheBox() {
        val mine = store.currentPlan()
        openPlanBox(); tap("Show sample"); shot("box_sample"); tap("Use this plan"); assertEquals(ym(4), store.plan.start); assertTrue(sees("Apr 2027 to Jul 2027"))
        paste(mine); tap("Use this plan"); assertEquals(ym(1), store.plan.start)
        ui.mainClock.advanceTimeBy(6000) // the message goes away
        tap("Show my plan"); ui.onNodeWithTag("json").assertTextContains("DEMO-1111A", substring = true); tap("Clear"); ui.onNode(hasText("Use this plan")).assertIsNotEnabled()
    }

    @Test fun badTextIsExplainedAndKept() {
        openPlanBox(); paste("not json"); tap("Use this plan"); assertTrue(sees("It should start with {"))
        ui.onNodeWithTag("json").assertTextContains("not json"); assertEquals(rupees(6000), store.state()!!.budget.cap)
        paste(sent.dropLast(sent.length - 40)); tap("Use this plan"); assertTrue(sees("the end is missing"))
        val bad = sent.lines().toMutableList().also { it[1] = it[1].removeSuffix(",") }.joinToString("\n")
        paste(bad); tap("Use this plan"); assertTrue(sees("mistake on or just before line 3")); assertFalse(ui.onNodeWithTag("problem").fetchSemanticsNode().config.toString().contains("DEMO-1")); shot("box_error")
        paste(sent.replace("\"premium_paid_from_fund\": 24000", "\"premium_paid_from_fund\": 1")); tap("Use this plan"); assertTrue(sees("Mar 2027"))
    }

    @Test fun textSurvivesLeavingToCopy() {
        openPlanBox(); paste("half typed")
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED); ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); ui.waitForIdle()
        ui.onNodeWithTag("json").assertTextContains("half typed")
    }

    @Test fun curlyQuotesAreAccepted() {
        ui.runOnUiThread { store.importPlan(store.samplePlan().replace(Regex("\"([^\"]*)\""), "“$1”")) }; assertEquals(ym(4), store.plan.start)
    }

    @Test fun exportWritesAFile() {
        spent(120, "daily_transit"); tap("Settings"); ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Export history")); tap("Export history")
        val f = File.createTempFile("history", ".csv"); val sentIntent = started()
        ui.runOnUiThread { org.robolectric.Shadows.shadowOf(ui.activity).receiveResult(sentIntent.intent, android.app.Activity.RESULT_OK, android.content.Intent().setData(android.net.Uri.fromFile(f))) }
        ui.waitForIdle(); assertEquals(store.csv(), f.readText())
        ui.mainClock.advanceTimeBy(6000)
        org.robolectric.Shadows.shadowOf(app).checkActivities(true); tap("Export history"); assertTrue(sees("no app for choosing files"))
    }
}
