package app.spendguard

import android.view.WindowManager
import androidx.compose.ui.test.*
import app.spendguard.data.Store
import org.junit.Assert.*
import org.junit.Test

class PrivacyTest : UiBase() {
    private fun bottom() { tap("Settings"); ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Delete all my data")); ui.waitForIdle() }

    @Test fun deletingNeedsAYesAndLeavesNothing() {
        seed(); ui.runOnUiThread { store.move("daily_transit", "staples_and_protein", 1000); store.saveVpa("rent", "owner@ybl"); store.agree(Store.ALERTS, true); store.changeLock(true) }
        bottom(); shot("privacy_settings"); tap("Delete all my data"); assertTrue(sees("can't be undone")); tap("Keep my data")
        assertEquals(4, store.expenses.size)
        tap("Delete all my data"); tap("Delete everything")
        assertTrue(sees("Set up your plan"))
        val again = Store(app) // read back from storage
        for (s in listOf(store, again)) {
            assertTrue(s.expenses.isEmpty()); assertTrue(s.transfers.isEmpty()); assertFalse(s.hasPlan); assertTrue(s.agreed.isEmpty()); assertFalse(s.appLock); assertEquals("", s.savedVpa("rent"))
        }
        assertEquals(0, ui.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)
        val files = app.dataDir.walk().filter { it.isFile }.map { it.readBytes().toString(Charsets.ISO_8859_1) }
        assertTrue("no trace in the files", files.none { "Hopcoms" in it || "owner@ybl" in it })
    }

    @Test fun noticeIsThereBeforeAndAfterSetup() {
        bottom(); tap("Privacy notice"); assertTrue(sees("Everything stays on this phone")); assertTrue(sees("Questions or complaints")); tap("Close")
        ui.runOnUiThread { store.deleteEverything() }; ui.waitForIdle(); tap("Privacy notice"); assertTrue(sees("Everything stays on this phone"))
    }
}
