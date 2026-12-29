package app.spendguard

import android.content.ComponentName
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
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
        assertEquals(ComponentName(app, PauseActivity::class.java), opened(Upi.GPAY)?.component)
        assertNull(opened("com.android.dialer")); assertNull(opened(app.packageName))
        store.grantPass(); assertNull(opened(Upi.GPAY))
        store.passUntil = 0; store.clock = { at(28, 12, 2026) }; assertNull("nothing enforced before the plan", opened(Upi.GPAY))
    }

    @Test fun settingsOfferBoth() { tap("Settings"); assertTrue(sees("Pause spending apps")); assertTrue(sees("Read payment alerts")) }
}
