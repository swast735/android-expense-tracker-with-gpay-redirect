package app.spendguard.guard

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import app.spendguard.SpendGuardApp
import app.spendguard.data.Store

/** Sees only which app came to the front (screen content access is off) and pauses the ones you chose. */
class GuardService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val store = (application as SpendGuardApp).store
        if (Store.PAUSING !in store.agreed) return
        if (pkg == packageName || pkg !in store.guarded || store.hasPass() || store.state() == null) return
        startActivity(Intent(this, PauseActivity::class.java).putExtra(PauseActivity.APP, pkg)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    }
    override fun onInterrupt() = Unit
}
