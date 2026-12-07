package app.expenses

import android.content.Intent
import android.os.Debug
import android.os.Process
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * CPU time of the main thread and of the whole process, and wall time, of four interactions (Add open, Home to entry, To review open with 30 waiting texts, a scroll of To review), each repeated
 * `reps` times (instrumentation argument, 10 by default) on the seeded 1,500-entry ledger, one line per repetition under the log tag `CPUROW`
 * (`adb logcat -d -s CPUROW`). Repetition 0 (class loading) is labelled "warm-" and is left out of any comparison.
 *
 * Why it exists next to [FrameLogDriveTest]: the frame logger's totals include the time a frame waits for the host, so on a busy Mac a median of frame times says more about the Mac than about
 * the build (Slice 141: the same build's "Home fling" p50 moved from 34 to 89 ms between runs). CPU time suffers from the host too (a descheduled emulator is counted as running), but the
 * LOWEST values of many repetitions (min and the 10th percentile) do not: compare those between builds, cold-booted and alternated like the frame runs. It asserts nothing; run it alone.
 */
@RunWith(AndroidJUnit4::class)
class OpenCpuDriveTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context = inst.targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }
    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String, ms: Long = 20_000) = compose.waitUntil(ms) { has(tag) }
    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    private val aRow = SemanticsMatcher("a Home row") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("row_") == true }
    private fun mainCpuNs(): Long { var t = 0L; inst.runOnMainSync { t = Debug.threadCpuTimeNanos() }; return t }

    private fun measure(label: String, rep: Int, action: () -> Unit) {
        compose.waitForIdle(); Thread.sleep(600)
        val c0 = mainCpuNs(); val p0 = Process.getElapsedCpuTime(); val w0 = System.nanoTime()
        action()
        compose.waitForIdle()
        val w1 = System.nanoTime(); val p1 = Process.getElapsedCpuTime(); val c1 = mainCpuNs()
        Log.i("CPUROW", "$label rep=$rep mainCpuMs=${(c1 - c0) / 1_000_000.0} procCpuMs=${p1 - p0} wallMs=${(w1 - w0) / 1_000_000.0}")
    }

    @Test
    fun rows() {
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java).putExtra("seed_rows", 1_500).putExtra("seed_full", true))
        waitFor("add"); compose.waitUntil(60_000) { compose.onAllNodes(aRow, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle(); Thread.sleep(1_500)
        runBlocking { repeat(30) { i -> Capture.ingest(container, Capture.SMS, "AX-HDFCBK-S", "Rs.${100 + i * 7}.00 debited from A/c XX4821 on 05-10-26 to VPA shop$i@okhdfc (UPI Ref ${628374659283L + i}). Not you? Call 18002586161", 5_000L + i) } }
        // warm-up round (not logged under the names below)
        val reps = InstrumentationRegistry.getArguments().getString("reps")?.toInt() ?: 10
        for (rep in 0 until reps) {
            val tag = if (rep == 0) "warm-" else ""
            measure(tag + "Add open", rep) { node("add").performClick(); waitFor("amount") }
            node("cancel").performClick(); waitFor("add")
            measure(tag + "Home to entry", rep) { compose.onAllNodes(aRow, useUnmergedTree = true).onFirst().performClick(); compose.waitUntil(20_000) { has("detail_edit") || has("save") } }
            if (has("detail_back")) { node("detail_back").performClick() } else if (has("cancel")) { node("cancel").performClick() }
            waitFor("add"); compose.waitForIdle()
            node("more_menu").performClick(); waitFor("more_page")
            runCatching { node("open_inbox").performScrollTo() }
            measure(tag + "To review open", rep) { node("open_inbox").performClick(); waitFor("inbox_list") }
            measure(tag + "To review scroll", rep) { repeat(3) { node("inbox_list").performTouchInput { swipeUp(startY = bottom - 50f, endY = top + 50f, durationMillis = 150) } } }
            node("inbox_back").performClick(); compose.waitUntil(10_000) { !has("inbox_list") }
            node("more_menu").performClick(); compose.waitUntil(10_000) { !has("more_page") }; waitFor("add")
        }
    }
}
