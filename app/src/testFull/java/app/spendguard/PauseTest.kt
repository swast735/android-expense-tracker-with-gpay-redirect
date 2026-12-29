package app.spendguard

import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import app.spendguard.guard.PauseScreen
import app.spendguard.ui.AppTheme
import org.junit.Assert.*
import org.junit.Test

class PauseTest : UiBase() {
    private fun show(hidden: Boolean = false, onContinue: () -> Unit) { val s = store.state()!!
        ui.mainClock.autoAdvance = false
        ui.runOnUiThread { ui.activity.setContentForTest { AppTheme { PauseScreen("Google Pay", s, hidden, {}, {}, onContinue) } } }
        ui.mainClock.advanceTimeBy(100) }

    @Test fun shortPauseWithMoneyLeft() {
        seed(); var go = false; show { go = true }
        ui.onNodeWithText("Open Google Pay in", substring = true).assertIsNotEnabled(); shot("pause")
        ui.mainClock.advanceTimeBy(7000); ui.onNodeWithText("Open Google Pay").performClick(); assertTrue(go)
    }
    @Test fun blockedWhenMonthIsGone() {
        spent(5938, "staples_and_protein"); var go = false; show { go = true }
        assertTrue(sees("Google Pay is blocked")); shot("pause_blocked")
        ui.mainClock.advanceTimeBy(62_000); ui.onNodeWithText("Open for 5 minutes").assertIsNotEnabled()
        ui.onNodeWithTag("reason").performTextInput("hospital"); ui.mainClock.advanceTimeBy(100)
        ui.onNodeWithText("Open for 5 minutes").performClick(); assertTrue(go)
    }
    @Test fun appLockHidesTheAmounts() {
        seed(); show(hidden = true) {}
        assertFalse(sees("₹")); assertTrue(sees("Unlock Spend Guard to see")); shot("pause_hidden")
    }
    private fun androidx.activity.ComponentActivity.setContentForTest(c: @androidx.compose.runtime.Composable () -> Unit) = setContent(content = c)
}
