package app.spendguard

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.spendguard.model.*
import app.spendguard.upi.Upi
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
abstract class UiBase {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    val app get() = ui.activity.application as SpendGuardApp
    val store get() = app.store
    val jan: YearMonth = YearMonth.of(2027, 1)
    fun at(day: Int, month: Int = 1, year: Int = 2027) = LocalDateTime.of(year, month, day, 12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    open val planFile: String? = "plan_v1.json"
    @Before fun mid() {
        androidx.test.espresso.IdlingPolicies.setMasterPolicyTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
        planFile?.let { f -> ui.runOnUiThread { store.importPlan(File("src/test/resources/$f").readText()) } }; date(12) }
    fun date(day: Int, month: Int = 1, year: Int = 2027) { store.clock = { at(day, month, year) }; ui.activityRule.scenario.recreate(); ui.waitForIdle() }

    fun spent(r: Long, env: String, day: Int = 3, payee: String = "", status: Status = Status.DONE) = ui.runOnUiThread {
        store.add(Expense(paise = rupees(r), payee = payee, bucket = Expense.ENV + env, month = jan, at = at(day), status = status, source = Source.LOG)) }
    fun seed() {
        spent(620, "staples_and_protein", 4, "More Supermarket"); spent(410, "fresh_vegetables_and_basics", 8, "Hopcoms")
        spent(500, "wifi_and_mobile", 5, "Airtel"); spent(280, "daily_transit", 10, "BMTC")
    }
    fun tap(text: String) { ui.onNode(hasText(text, substring = true) and hasClickAction()).performScrollToIfPossible().performClick(); ui.waitForIdle() }
    private fun SemanticsNodeInteraction.performScrollToIfPossible() = apply { runCatching { performScrollTo() } }
    fun type(tag: String, s: String) {
        if (tag == "amount") { s.forEach { ui.onNodeWithTag("key$it").performClick() }; ui.waitForIdle(); return }
        if (tag == "vpa") { ui.onNodeWithTag("payee").performScrollTo().performClick(); ui.waitForIdle() }
        ui.onNodeWithTag(tag).performTextInput(s); ui.waitForIdle()
        if (tag == "vpa") { shot("pay_who"); tap("Done") }
    }
    fun sees(text: String) = ui.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    fun shot(name: String) {
        ui.waitForIdle()
        val v = ui.activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        ui.runOnUiThread { v.draw(android.graphics.Canvas(b)) }
        File("build/shots").mkdirs(); File("build/shots/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    fun installGpay() {
        val cn = android.content.ComponentName(Upi.GPAY, "Pay")
        val pm = shadowOf(app.packageManager)
        pm.addActivityIfNotPresent(cn)
        pm.addIntentFilterForActivity(cn, android.content.IntentFilter(Intent.ACTION_VIEW).apply { addCategory(Intent.CATEGORY_DEFAULT); addDataScheme("upi") })
        shadowOf(app).checkActivities(true)
    }
    fun started() = shadowOf(ui.activity).nextStartedActivityForResult
    fun reply(sent: org.robolectric.shadows.ShadowActivity.IntentForResult, response: String?) {
        ui.runOnUiThread { shadowOf(ui.activity).receiveResult(sent.intent, android.app.Activity.RESULT_OK, response?.let { Intent().putExtra("response", it) }) }
        ui.waitForIdle()
    }
}
