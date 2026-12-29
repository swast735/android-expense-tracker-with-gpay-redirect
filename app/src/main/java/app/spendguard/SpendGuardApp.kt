package app.spendguard

import android.app.Application
import app.spendguard.data.Store
import app.spendguard.ui.AppLock

class SpendGuardApp : Application() {
    val store by lazy { Store(this) }
    val lock by lazy { AppLock(this, store) }
}
