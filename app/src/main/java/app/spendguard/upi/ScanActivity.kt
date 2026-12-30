package app.spendguard.upi

import app.spendguard.SpendGuardApp
import com.journeyapps.barcodescanner.CaptureActivity

/** Portrait QR scanner. Decoding happens on the phone. */
class ScanActivity : CaptureActivity() {
    private val lock get() = (application as SpendGuardApp).lock
    override fun onStart() { super.onStart(); lock.shown() }
    override fun onStop() { lock.gone(isChangingConfigurations); super.onStop() }
}
