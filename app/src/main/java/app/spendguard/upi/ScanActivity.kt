package app.spendguard.upi

import android.Manifest
import android.content.pm.PackageManager
import app.spendguard.SpendGuardApp
import com.journeyapps.barcodescanner.CaptureActivity

/** Portrait QR scanner. Decoding happens on the phone. */
class ScanActivity : CaptureActivity() {
    private val lock get() = (application as SpendGuardApp).lock
    override fun onStart() { super.onStart(); lock.shown() }
    // The first scan opens Android's camera question, which isn't leaving.
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) lock.leaving()
    }
    override fun onStop() { lock.gone(isChangingConfigurations); super.onStop() }
}
