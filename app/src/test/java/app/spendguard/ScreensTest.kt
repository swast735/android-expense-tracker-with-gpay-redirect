package app.spendguard

import android.app.Notification
import android.content.ComponentName
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.test.*
import app.spendguard.capture.Alert
import app.spendguard.guard.GuardService
import app.spendguard.guard.PauseActivity
import app.spendguard.model.*
import app.spendguard.upi.Upi
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

class ScreensTest : UiBase() {
    @Test fun today() { seed(); shot("today"); assertTrue(sees("₹4,128")) }
    @Test @Config(qualifiers = "+night") fun todayDark() { seed(); shot("today_dark") }
    @Test fun beforeStart() { date(28, 12, 2026); shot("before_start"); assertTrue(sees("Your plan starts 1 January")); assertNull(store.state()) }

    @Test fun fixedPayments() {
        tap("Fixed"); shot("fixed")
        ui.onAllNodesWithText("Mark as paid")[0].performClick(); ui.waitForIdle()
        assertEquals("premium_0", store.expenses.single().commitmentId)
        assertEquals("commitments never touch living money", rupees(5938), store.state()!!.left)
        date(3, 2); shot("fixed_feb"); assertTrue(sees("Insurance fund deposit"))
    }

    @Test fun fixedPaymentGoesThroughGooglePay() {
        installGpay(); tap("Fixed"); ui.onAllNodesWithText("Pay")[2].performClick(); ui.waitForIdle()
        type("vpa", "home@okaxis"); tap("Pay ₹5,000 with"); assertTrue(started().intent.dataString!!.contains("am=5000.00"))
        assertEquals("home@okaxis", store.savedVpa("gold_commitment"))
    }

    @Test fun capturedAlertsCountAndCanBeRefiled() {
        seed()
        ui.runOnUiThread {
            store.capture(Alert(15000, "Anil Kumar", "111122223333"), "a", at(11)); store.capture(Alert(15000, "Anil Kumar", "111122223333"), "b", at(11))
            store.capture(Alert(rupees(6500), "Landlord", "999922223333"), "c", at(11))
        }
        assertEquals(rupees(4128 - 150), store.state()!!.left)
        assertEquals("rent", store.expenses.first { it.payee == "Landlord" }.commitmentId)
        tap("History"); shot("history"); tap("Anil Kumar"); shot("edit"); ui.onNode(hasText("Daily transit") and hasAnyAncestor(isDialog())).performClick(); tap("Confirm")
        assertEquals("env:daily_transit" to Status.DONE, store.expenses.first { it.payee == "Anil Kumar" }.let { it.bucket to it.status })
    }

    @Test fun settings() {
        tap("Settings"); shot("settings"); ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Export history"))
        assertFalse(sees("Hold back")); assertTrue(runCatching { store.importPlan("{}") }.isFailure); assertEquals(rupees(5938), store.state()!!.budget.cap)
    }

    private fun opened(pkg: String): Intent? {
        val s = Robolectric.buildService(GuardService::class.java).create().get()
        while (shadowOf(app).nextStartedActivity != null) Unit
        ui.runOnUiThread { s.onAccessibilityEvent(AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply { packageName = pkg }) }
        return shadowOf(app).nextStartedActivity
    }

    @Test fun guardPausesOnlyChosenApps() {
        assertEquals(ComponentName(app, PauseActivity::class.java), opened(Upi.GPAY)?.component)
        assertNull(opened("com.android.dialer")); assertNull(opened(app.packageName))
        store.grantPass(); assertNull(opened(Upi.GPAY))
        store.passUntil = 0; store.clock = { at(28, 12, 2026) }; assertNull("nothing enforced before the plan", opened(Upi.GPAY))
    }

    @Test fun csvIsSafe() {
        spent(10, "daily_transit", payee = "=HYPERLINK(\"x\"),y")
        assertTrue(store.csv(), store.csv().contains("\"'=HYPERLINK(\"\"x\"\"),y\""))
    }

    @Test fun appCannotGoOnline() {
        val p = app.packageManager.getPackageInfo(app.packageName, android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toList()
        assertFalse(p.toString(), p.any { "INTERNET" in it || "NETWORK" in it })
    }
}
