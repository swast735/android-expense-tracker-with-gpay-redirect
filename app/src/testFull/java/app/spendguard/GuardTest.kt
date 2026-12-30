package app.spendguard

import android.app.Notification
import android.content.ComponentName
import android.content.Intent
import android.os.Process
import android.provider.Settings
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.test.*
import app.spendguard.capture.CaptureService
import app.spendguard.data.Store
import app.spendguard.guard.GuardService
import app.spendguard.guard.PauseActivity
import app.spendguard.upi.Upi
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

class GuardTest : UiBase() {
    private fun opened(pkg: String): Intent? {
        val s = Robolectric.buildService(GuardService::class.java).create().get()
        while (shadowOf(app).nextStartedActivity != null) Unit
        ui.runOnUiThread { s.onAccessibilityEvent(AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply { packageName = pkg }) }
        return shadowOf(app).nextStartedActivity
    }

    @Test fun guardPausesOnlyChosenApps() {
        assertNull("nothing before you agree", opened(Upi.GPAY)); ui.runOnUiThread { store.agree(Store.PAUSING, true) }
        assertEquals(ComponentName(app, PauseActivity::class.java), opened(Upi.GPAY)?.component)
        assertNull(opened("com.android.dialer")); assertNull(opened(app.packageName))
        store.grantPass(); assertNull(opened(Upi.GPAY))
        store.passUntil = 0; store.clock = { at(28, 12, 2026) }; assertNull("nothing enforced before the plan", opened(Upi.GPAY))
    }

    private fun allow(setting: String, service: Class<*>) = Settings.Secure.putString(app.contentResolver, setting, ComponentName(app, service).flattenToString())
    private fun notify(text: String, at: Long) {
        val n = Notification.Builder(app, "c").setContentTitle("Bank").setContentText(text).setWhen(at).build()
        val s = Robolectric.buildService(CaptureService::class.java).create().get()
        ui.runOnUiThread { s.onNotificationPosted(StatusBarNotification(Upi.GPAY, Upi.GPAY, 1, null, 1, 0, 0, n, Process.myUserHandle(), at)) }
    }

    @Test fun alertsAreReadOnlyWhileYouAgree() {
        val sms = "Rs.120.00 debited from a/c XX12 to shop@ybl UPI Ref 512345678901"
        notify(sms, at(12)); assertEquals(0, store.expenses.size)
        ui.runOnUiThread { store.agree(Store.ALERTS, true) }; notify(sms, at(12)); assertEquals(1, store.expenses.size)
        ui.runOnUiThread { store.agree(Store.ALERTS, false) }; notify(sms.replace("120", "130").replace("901", "902"), at(12)); assertEquals(1, store.expenses.size)
    }

    @Test fun turningOnExplainsFirst() {
        tap("Settings"); ui.onAllNodesWithText("Turn on")[1].performScrollTo().performClick(); ui.waitForIdle()
        assertTrue(sees("not the message")); assertNull(shadowOf(ui.activity).nextStartedActivity)
        tap("No thanks"); assertTrue(store.agreed.isEmpty())
        ui.onAllNodesWithText("Turn on")[1].performClick(); tap("I agree")
        assertEquals(setOf(Store.ALERTS), store.agreed); assertEquals("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS", shadowOf(ui.activity).nextStartedActivity.action)
    }

    @Test fun anUpdateAsksInsteadOfAssuming() {
        allow("enabled_notification_listeners", CaptureService::class.java); date(12)
        assertTrue(sees("Read payment alerts: off until you agree")); shot("agree_reminder")
        tap("Settings"); shot("agree_settings"); ui.onAllNodesWithText("Turn on")[1].performClick(); tap("I agree"); assertTrue(sees("Turn off"))
        assertNull("already allowed", shadowOf(ui.activity).nextStartedActivity)
        tap("Turn off"); assertTrue(store.agreed.isEmpty())
    }

    @Test fun settingsOfferBoth() { tap("Settings"); assertTrue(sees("Pause spending apps")); assertTrue(sees("Read payment alerts")) }
}
