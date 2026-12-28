package app.spendguard

import androidx.compose.ui.test.*
import app.spendguard.model.*
import app.spendguard.ui.press
import app.spendguard.upi.Upi
import org.junit.Assert.*
import org.junit.Test

class PayFlowTest : UiBase() {
    private fun fill(amount: String, env: String, vpa: String = "shop@ybl") { tap("Pay or record"); type("amount", amount); tap(env); type("vpa", vpa) }

    @Test fun opensGooglePayWithTheAmountAndSettlesOnSuccess() {
        installGpay(); fill("120", "Daily transit"); shot("pay_fine"); tap("Pay ₹120 with Google Pay")
        val sent = started()
        assertEquals(Upi.GPAY, sent.intent.`package`)
        assertEquals("upi://pay?pa=shop@ybl&pn=shop&am=120.00&cu=INR", sent.intent.dataString)
        assertEquals(Status.PENDING, store.expenses.single().status); assertTrue(store.hasPass())
        reply(sent, "Status=SUCCESS&txnId=9&ApprovalRefNo=77")
        assertEquals(Status.DONE, store.expenses.single().status); assertEquals("77", store.expenses.single().ref)
    }

    @Test fun failureGivesTheMoneyBack() {
        installGpay(); fill("120", "Daily transit"); tap("Pay ₹120 with"); reply(started(), "Status=FAILURE")
        assertTrue(store.expenses.isEmpty())
    }

    @Test fun silenceAsksYou() {
        installGpay(); fill("120", "Daily transit"); tap("Pay ₹120 with"); reply(started(), null)
        assertEquals(rupees(5818), store.state()!!.left)
        assertTrue(sees("go through?")); shot("today_pending")
        tap("Yes, paid"); assertEquals(Status.DONE, store.expenses.single().status)
    }

    @Test fun noUpiAppLeavesNoTrace() {
        org.robolectric.Shadows.shadowOf(app).checkActivities(true)
        fill("120", "Daily transit"); tap("Pay ₹120 with")
        assertTrue(store.expenses.isEmpty()); assertTrue(sees("No UPI app found"))
    }

    @Test fun emptyEnvelopeBlocksUntilMoneyIsMoved() {
        seed(); spent(600, "daily_transit"); fill("100", "Daily transit")
        assertTrue(sees("short by ₹80")); shot("pay_envelope")
        ui.onNode(hasText("Pay ₹100 with Google Pay")).assertIsNotEnabled()
        ui.onNode(hasText("Electricity and water") and hasClickAction()).performScrollTo().performClick(); ui.waitForIdle()
        ui.onNode(hasText("Pay ₹100 with Google Pay")).assertIsEnabled()
        assertEquals(rupees(5938 - 2410), store.state()!!.left)
    }

    @Test fun emptyMonthBlocksAndEmergencyNeedsReasonAndWait() {
        installGpay(); spent(5866, "staples_and_protein"); fill("200", "Electricity")
        assertTrue(sees("Blocked: ₹128 over")); assertFalse(sees("move"))
        ui.onNode(hasText("Pay ₹200 with Google Pay")).assertIsNotEnabled()
        ui.onNode(hasText("It's an emergency")).performScrollTo(); ui.waitForIdle(); ui.mainClock.autoAdvance = false
        ui.onNode(hasText("It's an emergency")).performClick()
        // Two steps: the tap is only handled after the first, and drawn in the second.
        repeat(2) { ui.mainClock.advanceTimeBy(500); ui.onRoot().fetchSemanticsNode() }
        ui.onNodeWithTag("reason").performTextInput("medicine for mother"); ui.mainClock.advanceTimeByFrame()
        ui.onNode(hasText("Pay anyway in", substring = true)).assertIsNotEnabled()
        ui.mainClock.advanceTimeBy(32_000); ui.mainClock.autoAdvance = true; ui.waitForIdle(); shot("pay_blocked")
        tap("Pay anyway"); assertNotNull(started()); assertEquals("medicine for mother", store.expenses.first { it.source == Source.PAY }.override)
    }

    @Test fun recordingIsNeverBlocked() {
        spent(5866, "staples_and_protein"); tap("Pay or record"); type("amount", "900"); tap("Daily transit"); tap("Already paid")
        assertEquals(rupees(-828), store.state()!!.left); assertTrue(sees("over your limit"))
    }

    @Test fun keypadRules() {
        fun keys(k: String) = k.fold("") { a, c -> press(a, c) }
        assertEquals("120", keys("120")); assertEquals("5", keys("05")); assertEquals("0.5", keys(".5")); assertEquals("1.25", keys("1.2.56")); assertEquals("1", keys("12<")); assertEquals("", keys("<")); assertEquals(9, keys("1234567890123").length)
    }

    @Test fun scanAndPayOpensTheScanner() {
        tap("Scan & pay"); assertEquals("app.spendguard.upi.ScanActivity", started().intent.component!!.className); assertTrue(sees("Enter an amount"))
    }
}
