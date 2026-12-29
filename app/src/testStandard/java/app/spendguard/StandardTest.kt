package app.spendguard

import android.content.pm.PackageManager
import org.junit.Assert.*
import org.junit.Test

class StandardTest : UiBase() {
    /** Play Protect blocks apps from outside the Play Store that declare accessibility or notification access. */
    @Test fun declaresNothingThatWatchesOtherApps() {
        val p = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_SERVICES or PackageManager.GET_PERMISSIONS)
        assertTrue(p.services.orEmpty().none { it.permission.orEmpty().startsWith("android.permission.BIND_") })
        assertEquals(listOf("android.permission.CAMERA"), p.requestedPermissions.orEmpty().filter { it.startsWith("android.") })
        for (c in listOf("guard.GuardService", "capture.CaptureService")) assertTrue(c, runCatching { Class.forName("app.spendguard.$c") }.isFailure)
    }

    @Test fun settingsSayWhatIsMissing() { tap("Settings"); shot("standard_settings"); assertTrue(sees("Standard edition")); assertFalse(sees("Pause spending apps")) }
}
