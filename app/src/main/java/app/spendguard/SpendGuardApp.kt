package app.spendguard

import android.app.Application
import app.spendguard.data.Store

class SpendGuardApp : Application() {
    val store by lazy { Store(this) }
}
