package app.spendguard

import android.app.Activity
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.view.WindowManager
import app.spendguard.model.Status
import app.spendguard.ui.AppLock
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.test.*
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

class LockTest : UiBase() {
    private fun secure(on: Boolean) = shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(on)
    private fun hidden() = ui.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
    private fun answer(result: Int) {
        val q = started(); assertNotNull("asked", q)
        ui.runOnUiThread { shadowOf(ui.activity).receiveResult(q.intent, result, null) }; ui.waitForIdle()
    }
    private fun away(seconds: Long) {
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED); ShadowSystemClock.advanceBy(Duration.ofSeconds(seconds))
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); ui.waitForIdle()
    }
    private fun flip() { ui.onNode(isToggleable()).performClick(); ui.waitForIdle() }
    private fun turnOn() { secure(true); away(1); tap("Settings"); flip(); answer(Activity.RESULT_OK); ui.mainClock.advanceTimeBy(6000); ui.waitForIdle() }
    private val locked get() = sees("Spend Guard is locked")

    @Test fun offUntilYouProveItIsYou() {
        secure(true); away(1); tap("Settings"); shot("lock_setting"); flip(); answer(Activity.RESULT_CANCELED)
        assertFalse(store.appLock); assertFalse(hidden())
        flip(); answer(Activity.RESULT_OK)
        assertTrue(store.appLock); assertTrue(hidden()); assertFalse(locked)
    }

    @Test fun locksAfterAMinuteOnly() {
        turnOn(); shot("lock_on"); tap("After 1 minute"); away(50); assertFalse(locked)
        away(61); assertTrue(locked); shot("locked")
        assertFalse("nothing behind it", sees("Your plan"))
        answer(Activity.RESULT_CANCELED); assertTrue(locked)
        away(5); assertTrue("still locked after a short trip", locked)
        tap("Unlock"); answer(Activity.RESULT_OK); assertFalse(locked); assertTrue("back where you were", sees("Your plan"))
    }

    @Test fun locksRightAwayByDefault() {
        turnOn(); away(1); assertTrue(locked); answer(Activity.RESULT_OK); assertFalse(locked)
        ui.activityRule.scenario.recreate(); ui.waitForIdle(); assertFalse("turning the phone isn't leaving", locked)
        away(1); assertTrue(locked)
    }

    @Test fun ownScannerIsNotLeaving() {
        turnOn(); val l = app.lock
        l.shown(); l.gone(false); assertFalse(l.locked)                      // scanner opens, main screen hides
        l.shown(); l.gone(false); assertFalse("back from the scanner", l.locked)
        l.shown(); l.gone(false); l.gone(false); l.shown(); assertTrue("left from the scanner", l.locked)
    }

    @Test fun leavingTheScannerLocksEvenIfAndroidSaysSoLate() {
        turnOn(); val l = app.lock
        l.shown(); l.gone(false)                                  // scanner open
        l.leaving(); l.shown(); assertTrue(l.locked); l.gone(false) // reopened before the scanner's stop arrives
        assertTrue(l.locked)
    }

    @Test fun turningOffWorksWhenItLocksRightAway() {
        turnOn(); flip(); val q = started()
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED); ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        ui.runOnUiThread { shadowOf(ui.activity).receiveResult(q.intent, Activity.RESULT_OK, null) }
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); ui.waitForIdle()
        assertFalse(store.appLock); assertFalse(locked)
    }

    @Test fun keepsWhatYouWereTyping() {
        turnOn(); tap("Edit in a form"); ui.onNodeWithTag("cat0name").performTextReplacement("Half typed"); away(90)
        assertTrue(locked); answer(Activity.RESULT_OK); assertTrue(sees("Half typed"))
    }

    @Test fun paymentReplyIsNotLost() {
        installGpay()
        val screen = ComponentName("com.android.settings", "Confirm")
        shadowOf(app.packageManager).run { addActivityIfNotPresent(screen); addIntentFilterForActivity(screen, IntentFilter("android.app.action.CONFIRM_DEVICE_CREDENTIAL").apply { addCategory(Intent.CATEGORY_DEFAULT) }) }
        turnOn(); tap("Today"); tap("Pay or record")
        type("amount", "100"); tap("Staples"); type("vpa", "shop@ybl"); tap("with Google Pay")
        val sent = started(); away(120); assertTrue(locked)
        reply(sent, "Status=SUCCESS&txnId=T1"); answer(Activity.RESULT_OK)
        assertEquals(Status.DONE, store.expenses.single().status)
    }

    @Test fun turningOffNeedsYouToo() {
        turnOn(); flip(); answer(Activity.RESULT_CANCELED); assertTrue(store.appLock)
        flip(); answer(Activity.RESULT_OK); assertFalse(store.appLock); assertFalse(hidden()); away(90); assertFalse(locked)
    }

    @Test fun neverLocksYouOutWithoutAPhoneLock() {
        turnOn(); secure(false); away(90); assertFalse(locked)
        ui.onNode(isToggleable()).assertIsNotEnabled()
    }

    @Test fun aNewStartIsLocked() {
        turnOn(); assertFalse(locked)
        val fresh = AppLock(app, store); fresh.shown(); assertTrue(fresh.locked)
    }
}
