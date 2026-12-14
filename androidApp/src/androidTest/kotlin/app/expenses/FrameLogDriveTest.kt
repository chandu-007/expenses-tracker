package app.expenses

import android.content.Intent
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
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.FrameStats
import app.expenses.core.domain.Trip
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertTrue

/**
 * The measurement behind the S0 frame-logger numbers (docs/PERFORMANCE.md): the six interactions of the UI plan, each repeated [REPS] times on a seeded 1,500-entry ledger, every frame of
 * each interaction taken from [FrameLog] (so this runs on the debug build only) and the totals written to the log under the tag `FRAMELOG_RESULT`, one line per interaction in
 * the same fields as the logger's. It asserts nothing about speed (an emulator draws in software: only the same device with another build is a fair comparison); it fails only when the logger saw no frames.
 *
 * Run it alone, on a cold-booted emulator, like the timing classes: `-Pandroid.testInstrumentationRunnerArguments.class=app.expenses.FrameLogDriveTest`, then `adb logcat -d -s FRAMELOG_RESULT`.
 * It is left out of the functional suites (see tools/verify.sh) because its numbers mean something only when the host is quiet.
 */
@RunWith(AndroidJUnit4::class)
class FrameLogDriveTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private val results = linkedMapOf<String, FrameStats>()

    @Before fun fresh() {
        runBlocking {
            container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1") }
            // a trip that ended last week, with a daily budget, for "Trip open" (0.20, Slice 164): its page reads the seeded entries of those days; a past trip leaves Home and Add as before
            val today = LocalDate.now().toEpochDay()
            container.write { it.trips.save(Trip("goa", "Goa", "Trip: Goa", today - 12, today - 7, true, 4_000_00L)) }
        }
    }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String, ms: Long = 20_000) = compose.waitUntil(ms) { has(tag) }
    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    private val aRow = SemanticsMatcher("a Home row") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("row_") == true }

    /** One interaction: its frames are added to [label]'s total. */
    private fun measure(label: String, action: () -> Unit) {
        compose.waitForIdle(); Thread.sleep(400)
        FrameLog.begin(label)
        action()
        compose.waitForIdle(); Thread.sleep(500) // the frame metrics of the last frames arrive a little after they were drawn
        val s = FrameLog.end()
        // every repetition on its own, so the worst frame of each can be told apart from the totals below
        Log.i("FRAMELOG_REP", s.line(label))
        results[label] = (results[label] ?: FrameStats()).plus(s)
    }

    private fun flingHome(times: Int) {
        repeat(times) { node("list").performTouchInput { swipeUp(startY = bottom - 50f, endY = top + 50f, durationMillis = 120) } }
        repeat(times) { node("list").performTouchInput { swipeDown(startY = top + 50f, endY = bottom - 50f, durationMillis = 120) } }
    }

    @Test
    fun theSixInteractions() {
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java).putExtra("seed_rows", 1_500).putExtra("seed_full", true))
        waitFor("add"); compose.waitUntil(60_000) { compose.onAllNodes(aRow, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle(); Thread.sleep(1_500)
        measure("warm-up Home fling") { flingHome(3) }; results.clear()

        var reviewSeeded = false
        repeat(REPS) {
            measure("Home fling") { flingHome(5) }
            // Home to entry: a tap on the first row opens the entry (from UI S2 its read-only detail; before it, the form: the base builds wait for "save"); the close is not part of the measurement
            measure("Home to entry") { compose.onAllNodes(aRow, useUnmergedTree = true).onFirst().performClick(); compose.waitUntil(20_000) { has("detail_edit") || has("save") } }
            // the detail's Edit opens the form (UI S2; a build before it has no detail and skips this)
            if (has("detail_edit")) {
                measure("Detail to Edit") { node("detail_edit").performClick(); waitFor("save") }
                node("cancel").performClick(); waitFor("detail_back"); node("detail_back").performClick(); waitFor("add"); compose.waitForIdle()
            } else { node("cancel").performClick(); waitFor("add"); compose.waitForIdle() }
            measure("Add open") { node("add").performClick(); waitFor("amount") }
            measure("Add close") { node("cancel").performClick(); waitFor("add") }
            // the bar's tabs, one after the other and back (Search is left out here: it raises the keyboard, which is measured by its own scroll below)
            measure("tab switch: Home to Reports") { node("open_reports").performClick(); waitFor("report_list") }
            measure("Reports mode switches") {
                // the mode is the header's menu since Slice 145 (it was a row of segments): open it, when there is one, before each choice
                for (tag in listOf("mode_year", "mode_period")) { if (has("mode_menu") && !has(tag)) { node("mode_menu").performClick(); waitFor(tag) }; node(tag).performClick(); compose.waitForIdle(); Thread.sleep(250) }
            }
            // the grouping sits above the ring, below the bars: scroll to it first (not measured; the scroll of the page has its own row below)
            node("report_list").performScrollToNode(hasTestTag("group_ACCOUNT")); compose.waitForIdle()
            measure("Reports grouping switches") {
                for (tag in listOf("group_ACCOUNT", "group_MERCHANT", "group_CATEGORY")) { node(tag).performClick(); compose.waitForIdle(); Thread.sleep(250) }
            }
            measure("Reports scroll") {
                repeat(3) { node("report_list").performTouchInput { swipeUp(startY = bottom - 50f, endY = top + 50f, durationMillis = 120) } }
                repeat(3) { node("report_list").performTouchInput { swipeDown(startY = top + 50f, endY = bottom - 50f, durationMillis = 120) } }
            }
            measure("tab switch: Reports to Home") { node("nav_home").performClick(); waitFor("add"); waitFor("list") }
            measure("tab switch: Home to More") { node("more_menu").performClick(); waitFor("more_page") }
            measure("tab switch: More to Home") { node("more_menu").performClick(); compose.waitUntil(10_000) { !has("more_page") } }
            // Activity open (Slice 142): from the tab to its first page and the frames after it (this month's list since Slice 142, its summary counted a moment later; the start page and its keyboard before)
            measure("Activity open") { node("open_search").performClick(); waitFor("search_text") }
            // Search: on every date (Activity opens on this month since Slice 142: the same search as before), type a word many of the seeded merchants contain, then scroll the results
            compose.activityAllTime()
            node("search_text").performTextInput("Merchant 1"); compose.waitUntil(30_000) { has("search_count") }; compose.waitForIdle(); Thread.sleep(500)
            measure("Search results scroll") {
                repeat(4) { node("search_results").performTouchInput { swipeUp(startY = bottom - 50f, endY = top + 50f, durationMillis = 120) } }
                repeat(4) { node("search_results").performTouchInput { swipeDown(startY = top + 50f, endY = bottom - 50f, durationMillis = 120) } }
            }
            compose.backUntilGone("search_text"); waitFor("add"); compose.waitForIdle() // a tab: no back arrow (Slice 142)
            // To review open (Slice 140): thirty bank texts are waiting (put there once, after everything above was measured in its first round); opening the page from More is measured to its list
            if (!reviewSeeded) {
                runBlocking { repeat(30) { i -> Capture.ingest(container, Capture.SMS, "AX-HDFCBK-S", "Rs.${100 + i * 7}.00 debited from A/c XX4821 on 05-10-26 to VPA shop$i@okhdfc (UPI Ref ${628374659283L + i}). Not you? Call 18002586161", 5_000L + i) } }
                reviewSeeded = true
            }
            node("more_menu").performClick(); waitFor("more_page")
            runCatching { node("open_inbox").performScrollTo() }
            measure("To review open") { node("open_inbox").performClick(); waitFor("inbox_list") }
            compose.waitForIdle(); Thread.sleep(500)
            node("inbox_back").performClick(); compose.waitUntil(10_000) { !has("inbox_list") }
            // Capture open and Bills open (0.19: both pages redesigned): from More to the page's first content, then Back to More (not measured). The same driver runs against every build
            waitFor("more_page"); runCatching { node("open_capture").performScrollTo() }
            measure("Capture open") { node("open_capture").performClick(); waitFor("capture_sms_switch") }
            compose.waitForIdle(); Thread.sleep(500); compose.backUntilGone("capture_sms_switch"); waitFor("more_page")
            runCatching { node("open_bills").performScrollTo() }
            // the page's header: the seeded ledger has no bill, so the page may show its empty state rather than the list
            measure("Bills open") { node("open_bills").performClick(); waitFor("bills_back"); compose.waitForIdle() }
            compose.waitForIdle(); Thread.sleep(500); compose.backUntilGone("bills_back"); waitFor("more_page")
            // the money tools of 0.20 (Slice 164, committed before any of their slices so every build runs the same driver): Accounts open, a Calendar month switch, Trip open; each from More,
            // then Back to More (not measured)
            runCatching { node("manage_accounts").performScrollTo() }
            measure("Accounts open") { node("manage_accounts").performClick(); waitFor("accounts_list"); compose.waitForIdle() }
            compose.waitForIdle(); Thread.sleep(500); compose.backUntilGone("accounts_list"); waitFor("more_page")
            runCatching { node("open_calendar").performScrollTo() }
            node("open_calendar").performClick(); waitFor("cal_prev"); compose.waitForIdle(); Thread.sleep(500)
            measure("Calendar month switch") { repeat(2) { node("cal_prev").performClick(); compose.waitForIdle(); Thread.sleep(250) }; repeat(2) { node("cal_next").performClick(); compose.waitForIdle(); Thread.sleep(250) } }
            compose.backUntilGone("cal_prev"); waitFor("more_page")
            runCatching { node("open_trips").performScrollTo() }
            node("open_trips").performClick(); waitFor("trip_open_Goa"); compose.waitForIdle(); Thread.sleep(500)
            measure("Trip open") { node("trip_open_Goa").performClick(); waitFor("trip_summary"); compose.waitForIdle() }
            compose.waitForIdle(); Thread.sleep(500); compose.backUntilGone("trip_summary"); compose.backUntilGone("trips_list"); waitFor("more_page")
            node("more_menu").performClick(); compose.waitUntil(10_000) { !has("more_page") }; waitFor("add"); compose.waitForIdle()
        }
        var any = false
        results["tab switch (the four: Home, Reports, Home, More, Home)"] = results.filterKeys { it.startsWith("tab switch: ") }.values.fold(FrameStats()) { a, b -> a.plus(b) }
        for ((label, stats) in results) { Log.i("FRAMELOG_RESULT", stats.line(label)); if (stats.count > 0) any = true }
        assertTrue(any, "the frame logger saw no frames (is this the debug build?)")
    }

    private companion object { const val REPS = 5 }
}
