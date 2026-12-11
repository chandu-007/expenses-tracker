@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.CategoryId
import app.expenses.core.domain.ledger.CategorySplit
import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.Expense
import app.expenses.core.storage.EntryDetails
import app.expenses.ui.WideLayoutTestHook
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The two-pane layout. The test display cannot be resized from inside a test, so [WideLayoutTestHook] stands in for the window width: the decision to use
 * two panes follows the forced width, and the panes are laid out inside the real (narrow) window, squeezed but complete. What this proves is the wiring
 * (placeholder, editor beside the list, Back, save, the narrow window unchanged); it does not prove how the panes look on a real tablet. The tests that set the real display (`wm size`) do
 * prove the live switch (a fold or unfold under an open screen); Search has the same two panes as Home.
 */
@RunWith(AndroidJUnit4::class)
class WidePaneUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); resetDisplay(); SystemDialogs.dismissAppErrorDialog(); WideLayoutTestHook.features = false; WideLayoutTestHook.widthDp = null; WideLayoutTestHook.heightDp = null; WideLayoutTestHook.rail = false; WideLayoutTestHook.hinge = null; runBlocking { container.startFresh() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) {
        try { compose.waitUntil(10_000) { has(tag) } } catch (e: Throwable) {
            // a picture of what was on the screen when the wait gave up, kept with the test's files (read it with `adb pull`)
            runCatching { val dir = java.io.File(context.getExternalFilesDir(null), "failures").also { it.mkdirs() }; java.io.File(dir, "waiting_for_$tag.png").outputStream().use { o -> InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o) } }
            throw e
        }
    }
    private fun waitGone(tag: String) = compose.waitUntil(10_000) { !has(tag) }
    private fun back() { scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() } }

    private val ua = InstrumentationRegistry.getInstrumentation().uiAutomation
    /** Runs a shell command as the shell user and waits for it to finish (`wm size`, `wm density`). */
    private fun shell(cmd: String) {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(ua.executeShellCommand(cmd)).use { it.readBytes() }
        // a display change takes a moment to reach every window (slowest on Android 8): launching or measuring in the middle of it is a race of the test, not of the app
        if (cmd.startsWith("wm ")) Thread.sleep(1_500)
    }
    private fun resetDisplay() { shell("wm size reset"); shell("wm density reset") }
    private fun windowDp(): Pair<Int, Int> { var r = 0 to 0; scenario!!.onActivity { val m = it.resources.displayMetrics; r = (m.widthPixels / m.density).toInt() to (m.heightPixels / m.density).toInt() }; return r }

    private fun launch(widthDp: Int?, heightDp: Int? = null) {
        WideLayoutTestHook.widthDp = widthDp; WideLayoutTestHook.heightDp = heightDp
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add")
    }

    private fun seed(id: String, merchant: String, minor: Long) = runBlocking {
        container.write { ok -> ok.store.save(Expense(EntryId(id), System.currentTimeMillis(), AccountId("cash"), Money(minor, Currency.INR), listOf(CategorySplit(CategoryId("Food"), Money(minor, Currency.INR)))), EntryDetails(merchant = merchant)) }
    }

    private fun left(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left
    private fun right(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.right

    @Test
    fun aWideWindowShowsHomeWithAPlaceholderBesideItUntilAnEntryIsOpened() {
        seed("e1", "Cafe", 10_000)
        launch(1000); waitFor("row_Cafe")
        waitFor("wide_placeholder"); waitFor("wide_list_pane"); waitFor("wide_detail_pane")
        assertTrue(has("add"), "Home is still whole on the left")
        assertTrue(!has("amount"), "no editor while nothing is open")
        assertTrue(right("wide_list_pane") <= left("wide_detail_pane") + 1f, "the list pane is left of the detail pane")
    }

    @Test
    fun openingARowShowsTheEditorBesideTheListAndCancelOrBackClearsIt() {
        seed("e1", "Cafe", 10_000)
        launch(1000); waitFor("row_Cafe")
        // tapping the row shows the entry's detail in the pane; Edit puts the form there
        compose.onNodeWithTag("row_Cafe", useUnmergedTree = true).performClick()
        waitFor("detail_edit"); waitGone("wide_placeholder")
        assertTrue(has("row_Cafe") && has("add"), "the list stays up while the detail is open")
        compose.onNodeWithTag("detail_edit", useUnmergedTree = true).performClick()
        waitFor("amount")
        compose.onNodeWithTag("amount").assertAmountIs("100.00")
        assertTrue(has("row_Cafe") && has("add"), "the list stays up while the entry is open")
        assertTrue(left("amount") >= right("row_Cafe") - 1f, "the editor is to the right of the row, not over it")

        compose.onNodeWithTag("cancel").performClick()
        waitGone("amount"); waitFor("detail_back") // Cancel in the form comes back to the detail
        compose.onNodeWithTag("detail_back").performClick()
        waitFor("wide_placeholder")

        compose.onNodeWithTag("row_Cafe", useUnmergedTree = true).performClick()
        waitFor("detail_edit")
        back() // Back closes the entry first, it does not leave the app
        waitGone("detail_edit"); waitFor("wide_placeholder")
        assertTrue(has("row_Cafe"), "Home is still there after Back")
    }

    @Test
    fun savingFromThePaneUpdatesTheListAndEmptiesThePane() {
        seed("e1", "Cafe", 10_000)
        launch(1000); waitFor("row_Cafe")
        compose.openEntryEditor("row_Cafe")
        compose.onNodeWithTag("amount").performTextClearance()
        compose.onNodeWithTag("amount").performTextInput("150.5")
        compose.onNodeWithTag("save").performClick()
        waitGone("amount"); waitFor("wide_placeholder")
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag("month_spend"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("month_spend", useUnmergedTree = true).assertTextEquals("₹150.50")
    }

    @Test
    fun aNarrowWindowIsUnchangedTheEditorCoversTheListAndThereIsNoPlaceholder() {
        seed("e1", "Cafe", 10_000)
        launch(500); waitFor("row_Cafe")
        assertTrue(!has("wide_placeholder") && !has("wide_detail_pane") && !has("wide_list_pane"), "no panes on a narrow window")
        compose.openEntryEditor("row_Cafe"); waitGone("row_Cafe")
        compose.onNodeWithTag("cancel").performClick()
        waitFor("detail_back"); compose.onNodeWithTag("detail_back").performClick()
        waitFor("row_Cafe"); assertTrue(!has("wide_placeholder"))
    }

    @Test
    fun otherScreensKeepTheirFullWidthOnAWideWindow() {
        launch(1000)
        compose.openMore(); waitFor("manage_accounts")
        // Accounts is in "Your ledger" since Slice 149, below the first screenful: brought into view before the tap
        compose.onNodeWithTag("manage_accounts", useUnmergedTree = true).performScrollTo().performClick()
        waitFor("account_Cash")
        assertTrue(!has("wide_placeholder"), "a sub-screen is one pane, with no entry placeholder beside it")
        back(); compose.waitUntil(10_000) { !has("account_Cash") } // More stays open under the screen, so Back lands on More
    }

    @Test
    fun theMorePageTakesTheWholeWindowInsteadOfSittingBesideAnEmptyPlaceholderAndHomeComesBack() {
        seed("e1", "Cafe", 10_000)
        launch(1000); waitFor("row_Cafe"); waitFor("wide_placeholder")
        compose.openMore()
        assertTrue(!has("wide_placeholder") && !has("wide_detail_pane"), "More has nothing to put beside it, so there is no empty pane")
        assertTrue(has("wide_list_pane"), "the page keeps its place in the frame, so Home keeps its scroll position when More closes")
        compose.closeMore(); waitFor("wide_placeholder"); waitFor("row_Cafe")
        // an open entry keeps its pane while More is showing
        compose.openEntryEditor("row_Cafe")
        compose.openMore()
        assertTrue(has("amount") && has("wide_detail_pane"), "the entry being edited stays beside More")
    }

    private fun waitWide(wide: Boolean, why: String) {
        try { compose.waitUntil(10_000) { has("wide_list_pane") == wide } } catch (e: Throwable) { throw AssertionError("expected ${if (wide) "two panes" else "one pane"}: $why", e) }
    }

    @Test
    fun theSizesOfRealDevicesDecideTheLayoutLive() {
        // one launch; the forced size changes under the running screen, as a window does when a foldable opens
        launch(344, 882); waitFor("add"); waitWide(false, "Z Fold 5 cover, 344 x 882")
        val cases = listOf(
            Triple(690, 829, true), Triple(829, 690, true), Triple(707, 823, true), Triple(750, 832, true), Triple(832, 750, true),
            Triple(344, 882, false), Triple(411, 1005, false), Triple(851, 393, false), Triple(892, 412, false), Triple(800, 1280, true), Triple(1280, 800, true),
            Triple(414, 690, false), Triple(640, 800, true), Triple(427, 800, false), Triple(1000, 450, false), Triple(600, 480, true), Triple(599, 900, false),
        )
        for ((w, h, wide) in cases) {
            WideLayoutTestHook.widthDp = w; WideLayoutTestHook.heightDp = h
            waitWide(wide, "$w x $h dp")
            if (wide) { assertTrue(has("wide_placeholder"), "the empty pane beside Home at $w x $h") }
        }
    }

    @Test
    fun theRealWindowChoosesTheLayoutAndFoldingOrUnfoldingKeepsTheOpenEntryTheTypedTextAndTheActivity() {
        seed("e1", "Cafe", 10_000)
        // the cover screen of a Galaxy Z Fold 5: 904 x 2316 px at 420 dpi = 344 x 882 dp
        shell("wm size 904x2316"); shell("wm density 420")
        launch(null); waitFor("row_Cafe"); Thread.sleep(800)
        val cover = windowDp(); assertTrue(cover.first in 340..350, "the cover is about 344 dp wide, was ${cover.first}")
        assertTrue(!has("wide_list_pane"), "the cover screen is a phone")
        compose.openEntryEditor("row_Cafe")
        compose.onNodeWithTag("amount").performTextClearance(); compose.onNodeWithTag("amount").performTextInput("77.5")
        compose.onNodeWithTag("amount").assertAmountIs("77.5")
        var before: MainActivity? = null; scenario!!.onActivity { before = it }
        // unfold: the inner screen, 1812 x 2176 px at 420 dpi = 690 x 829 dp
        shell("wm size 1812x2176")
        waitWide(true, "unfolded Z Fold 5, 690 x 829 dp")
        val inner = windowDp(); assertTrue(inner.first in 685..695 && inner.second in 700..835, "the inner screen is about 690 dp wide and up to 829 high (less the taskbar), was $inner")
        waitFor("amount"); waitFor("row_Cafe")
        compose.onNodeWithTag("amount").assertAmountIs("77.5")
        var after: MainActivity? = null; scenario!!.onActivity { after = it }
        assertTrue(before === after, "the activity was not rebuilt by the unfold")
        assertTrue(left("amount") >= right("row_Cafe") - 1f, "the entry is beside the list now")
        // on its side (2176 x 1812 px), then folded again
        shell("wm size 2176x1812"); waitWide(true, "unfolded and turned, 829 x 690 dp"); compose.onNodeWithTag("amount").assertAmountIs("77.5")
        shell("wm size 904x2316")
        waitWide(false, "folded again"); waitFor("amount"); compose.onNodeWithTag("amount").assertAmountIs("77.5")
        scenario!!.onActivity { after = it }; assertTrue(before === after, "nor by the fold")
        // a phone on its side, 2340 x 1080 px at 440 dpi = 851 x 393 dp: wide but short, so still one pane
        shell("wm density 440"); shell("wm size 2340x1080"); Thread.sleep(1500); waitFor("amount")
        assertTrue(!has("wide_list_pane"), "a phone on its side is one pane")
        scenario!!.onActivity { after = it }; assertTrue(before === after, "nor by a turn")
    }

    @Test
    fun unfoldingHomeKeepsItsScrollPositionAndFoldingAgainDoesToo() {
        for (i in 1..40) seed("m$i", "Shop%02d".format(i), 1_000L + i)
        shell("wm size 904x2316"); shell("wm density 420")
        launch(null); waitFor("row_Shop40"); Thread.sleep(600)
        compose.onNodeWithTag("list").performScrollToNode(hasTestTag("row_Shop05")); waitFor("row_Shop05")
        assertTrue(!has("row_Shop40"), "scrolled well away from the top")
        shell("wm size 1812x2176"); waitWide(true, "unfolded"); Thread.sleep(600)
        assertTrue(has("row_Shop05") && !has("row_Shop40"), "still where it was after the unfold")
        shell("wm size 904x2316"); waitWide(false, "folded"); Thread.sleep(600)
        assertTrue(has("row_Shop05") && !has("row_Shop40"), "and after folding again")
    }

    @Test
    fun theKeyboardOpeningOnAShortUnfoldedWindowDoesNotTurnTwoPanesIntoOne() {
        seed("e1", "Cafe", 10_000)
        // a Z Fold 5 unfolded and on its side: 829 dp wide and about 690 high less the taskbar; the keyboard takes about 280 of it
        shell("wm size 2176x1812"); shell("wm density 420")
        shell("settings put secure show_ime_with_hard_keyboard 1")
        launch(null); waitFor("row_Cafe"); Thread.sleep(600); waitWide(true, "unfolded on its side")
        compose.openEntryEditor("row_Cafe")
        var shown = false
        fun imeUp() = scenario!!.onActivity { shown = androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true }.let { shown }
        // the tap is repeated until the keyboard is up; the emulator's own keyboard app may have crashed on the way (see SystemDialogs) and left its dialog on the window focus: that is closed and the field tapped again
        var tries = 0
        while (!shown && tries++ < 4) { compose.onNodeWithTag("amount").performClick(); runCatching { compose.waitUntil(5_000) { imeUp() } }; if (!shown) SystemDialogs.dismissAppErrorDialog() }
        compose.waitUntil(10_000) { imeUp() }
        Thread.sleep(1_200)
        assertTrue(has("wide_list_pane") && has("wide_detail_pane") && has("amount"), "still two panes with the keyboard up")
    }

    @Test
    fun aHalfOpenFoldPutsHomeAndTheEntryEitherSideOfTheHingeAndTableTopKeepsTheAppAboveIt() {
        seed("e1", "Cafe", 10_000)
        shell("wm size 1812x2176"); shell("wm density 420") // a Z Fold 5 unfolded: 690 x 829 dp
        launch(null); waitFor("row_Cafe"); waitWide(true, "unfolded"); Thread.sleep(500)
        val d = 420 / 160f
        // like a book: the fold runs top to bottom at 300 dp and is 10 dp wide
        WideLayoutTestHook.hinge = app.expenses.ui.Hinge(300f, 0f, 310f, 829f, vertical = true)
        compose.waitUntil(10_000) { kotlin.math.abs(right("wide_list_pane") - 300f * d) < 3f }
        assertTrue(left("wide_detail_pane") >= 310f * d - 3f, "the entry pane starts after the hinge, not under it")
        // a fold that leaves a side too narrow is ignored
        WideLayoutTestHook.hinge = app.expenses.ui.Hinge(150f, 0f, 150f, 829f, vertical = true)
        compose.waitUntil(10_000) { kotlin.math.abs(right("wide_list_pane") - 340f * d) < 3f }
        // table-top: the fold runs across at 345 dp; the app is drawn above it, as a phone (a window 345 dp high)
        WideLayoutTestHook.hinge = app.expenses.ui.Hinge(0f, 345f, 690f, 345f, vertical = false)
        waitWide(false, "table-top: only 345 dp are above the fold")
        assertTrue(compose.onNodeWithTag("add").fetchSemanticsNode().boundsInRoot.bottom <= 345f * d + 1f, "nothing below the fold")
        WideLayoutTestHook.hinge = null
        waitWide(true, "flat again")
    }

    // ---- Search on a two-pane window: the results in the list pane, the entry beside them ----

    private fun editable(tag: String): String = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.let { c ->
        if (c.contains(SemanticsProperties.EditableText)) c[SemanticsProperties.EditableText].text else "" }
    private fun waitEditable(tag: String, expected: String, why: String) {
        val ok = runCatching { compose.waitUntil(10_000) { has(tag) && editable(tag) == expected } }.isSuccess
        if (!ok) throw AssertionError("$why: $tag should hold \"$expected\" but holds \"${if (has(tag)) editable(tag) else "(absent)"}\"")
    }
    private fun seedCafes() { seed("e1", "Cafe", 10_000); seed("e2", "Cafe Noir", 25_000); seed("e3", "Dosa", 4_000); seed("e4", "Cafe Roma", 12_000) }
    /** Activity from the tab on every date (it opens on this month: Slice 142), then the words. */
    private fun openSearchAndType(q: String) {
        compose.onNodeWithTag("open_search").performClick(); waitFor("search_text"); compose.activityAllTime()
        compose.onNodeWithTag("search_text").performTextInput(q); waitFor("result_e1")
    }
    private fun tap(tag: String) { waitFor(tag); compose.onNodeWithTag(tag, useUnmergedTree = true).performClick() }

    @Test
    fun searchOnAWideWindowHasTheResultsInTheListPaneAndAPlaceholderBesideThem() {
        seedCafes(); launch(1000); waitFor("row_Cafe Roma")
        openSearchAndType("caf"); waitFor("wide_placeholder")
        assertTrue(has("wide_list_pane") && has("wide_detail_pane"), "two panes on Search")
        assertTrue(right("wide_list_pane") <= left("wide_detail_pane") + 1f && right("result_e1") <= right("wide_list_pane") + 1f, "the results are in the list pane")
        assertTrue(has("search_text") && has("search_results"), "the whole page is in the pane")
    }

    @Test
    fun anEntryOpenedFromSearchIsBesideTheResultsAndTheQueryTheResultsAndTheScrollStayThroughEditSaveAndBack() {
        seedCafes(); launch(1000); waitFor("row_Cafe Roma")
        openSearchAndType("caf")
        tap("result_e2"); compose.continueToForm(); waitGone("wide_placeholder")
        compose.onNodeWithTag("amount").assertAmountIs("250.00")
        assertTrue(left("amount") >= right("result_e1") - 1f, "the editor is to the right of the results, not over them")
        assertEquals("caf", editable("search_text"), "the typed words are still in the box")
        assertTrue(has("result_e1") && has("result_e4") && !has("result_e3"), "the same results are listed")
        // another result replaces the entry (a new editor, not the old one's typed text)
        tap("result_e1"); compose.continueToForm(); compose.waitUntil(10_000) { editable("amount") == "100.00" || runCatching { compose.onNodeWithTag("amount").assertAmountIs("100.00") }.isSuccess }
        // edit and save: the pane empties, the results stay, the line shows the new amount
        compose.onNodeWithTag("amount").performTextClearance(); compose.onNodeWithTag("amount").performTextInput("150.5"); tap("save")
        waitGone("amount"); waitFor("wide_placeholder")
        assertEquals("caf", editable("search_text"), "the words survive a save")
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("150.50", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        // Back closes the entry first, the search second
        tap("result_e4"); compose.continueToForm(); back(); waitGone("amount"); back(); waitGone("detail_edit"); waitFor("result_e4") // Back leaves the form for the detail, then the detail
        assertEquals("caf", editable("search_text")); back(); waitGone("search_text"); waitFor("wide_placeholder")
    }

    @Test
    fun tickingEntriesInSearchOnAWideWindowStillSelectsOnTapAndNeverOpensThePane() {
        seedCafes(); launch(1000); waitFor("row_Cafe Roma")
        openSearchAndType("caf")
        compose.onNodeWithTag("result_e1", useUnmergedTree = true).performTouchInput { longClick() }
        waitFor("search_selection_clear")
        tap("result_e2"); Thread.sleep(500)
        assertTrue(!has("amount") && has("wide_placeholder"), "a tap while choosing ticks, it does not open the entry")
        assertTrue(has("search_selection_clear"), "still choosing")
        tap("search_selection_clear"); waitGone("search_selection_clear")
        tap("result_e2"); compose.continueToForm()
    }

    @Test
    fun theFiltersPanelCoversOnlyTheListPaneAndTheOpenEntryStaysInSight() {
        seedCafes(); launch(1000); waitFor("row_Cafe Roma")
        openSearchAndType("caf"); tap("result_e1"); compose.continueToForm()
        tap("search_filters_button"); waitFor("filters_apply")
        assertTrue(right("filters_panel") <= right("wide_list_pane") + 1f, "the panel stays inside the list pane")
        assertTrue(has("amount") && left("amount") >= right("filters_panel") - 1f, "the entry is still beside it, untouched")
        tap("filters_apply"); waitGone("filters_apply"); assertTrue(has("amount"))
    }

    @Test
    fun onANarrowWindowSearchIsUnchangedTheEntryCoversTheResultsAndBackBringsThemBackWithTheWordsKept() {
        seedCafes(); launch(500); waitFor("row_Cafe Roma")
        openSearchAndType("caf")
        assertTrue(!has("wide_list_pane") && !has("wide_placeholder"), "one pane")
        tap("result_e2"); compose.continueToForm(); waitGone("result_e1")
        back(); waitFor("detail_edit"); back(); waitFor("result_e1") // Back leaves the form for the detail, then the detail
        assertEquals("caf", editable("search_text"), "back from an entry brings the words back with the results")
    }

    @Test
    fun foldingAndUnfoldingUnderAnOpenSearchKeepsTheWordsTheFiltersTheOpenEntryAndItsTypedText() {
        seedCafes()
        shell("wm size 1812x2176"); shell("wm density 420") // a Z Fold 5 unfolded: 690 x 829 dp
        launch(null); waitFor("row_Cafe Roma"); waitWide(true, "unfolded")
        openSearchAndType("caf")
        tap("search_kind_expense")
        waitFor("search_filters_badge") // the filter is on before anything is folded
        tap("result_e2"); compose.continueToForm()
        waitEditable("amount", "250.00", "the entry opened from the results")
        compose.onNodeWithTag("amount").performTextClearance(); compose.onNodeWithTag("amount").performTextInput("77.5")
        waitEditable("amount", "77.5", "typed in the pane")
        var before: MainActivity? = null; scenario!!.onActivity { before = it }
        // fold: one pane, the entry over the results, with what was typed
        shell("wm size 904x2316"); waitWide(false, "folded")
        waitFor("amount"); assertTrue(!has("result_e1"), "the entry is the whole screen now")
        val seenAmounts = StringBuilder()
        val got = runCatching { compose.waitUntil(5_000) { val v = if (has("amount")) editable("amount") else "(absent)"; if (!seenAmounts.endsWith("[$v] ")) seenAmounts.append("[$v] "); v == "77.5" } }.isSuccess
        assertTrue(got, "after the fold the amount held, in order: $seenAmounts")
        var after: MainActivity? = null; scenario!!.onActivity { after = it }; assertTrue(before === after, "the activity was not rebuilt")
        // unfold again: beside the results again, still with the typed amount, the words and the filter
        shell("wm size 1812x2176"); waitWide(true, "unfolded again")
        waitFor("amount"); waitFor("result_e1"); compose.onNodeWithTag("amount").assertAmountIs("77.5")
        assertEquals("caf", editable("search_text")); assertTrue(has("search_filters_badge"), "the filter is still on")
        // fold, then Back: the results with the words and the filter, no entry
        shell("wm size 904x2316"); waitWide(false, "folded for the last time"); waitFor("amount")
        back(); waitGone("amount"); back(); waitFor("result_e1")
        assertEquals("caf", editable("search_text")); assertTrue(has("search_filters_badge"))
    }

    @Test
    fun foldingAndUnfoldingKeepsTheEntriesTickedInSearchAndWhereTheListWasScrolledTo() {
        for (i in 1..30) seed("m$i", "Cab %02d".format(i), 1_000L + i)
        shell("wm size 904x2316"); shell("wm density 420")
        launch(null); waitFor("row_Cab 30")
        compose.onNodeWithTag("open_search").performClick(); waitFor("search_text")
        compose.onNodeWithTag("search_text").performTextInput("cab"); waitFor("result_m30")
        compose.onNodeWithTag("search_results").performScrollToNode(hasTestTag("result_m5")); waitFor("result_m5")
        compose.onNodeWithTag("result_m5", useUnmergedTree = true).performTouchInput { longClick() }; waitFor("search_selection_clear")
        // which result rows are on the screen (a window of another size shows more or fewer, so the sets are compared, not each row)
        fun listed(): Set<String> = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("a result") { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.startsWith("result_") == true }, useUnmergedTree = true)
            .fetchSemanticsNodes().mapNotNull { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag) }.toSet()
        val before = listed()
        assertTrue(before.isNotEmpty() && "result_m30" !in before, "scrolled down before the unfold: $before")
        shell("wm size 1812x2176"); waitWide(true, "unfolded"); Thread.sleep(800)
        assertTrue(has("search_selection_clear"), "still choosing after the unfold")
        val wide = listed(); assertTrue(wide.intersect(before).size >= 2 && "result_m30" !in wide, "still scrolled to the same place after the unfold: $before then $wide")
        shell("wm size 904x2316"); waitWide(false, "folded"); Thread.sleep(800)
        val narrow = listed(); assertTrue(has("search_selection_clear") && narrow.intersect(before).size >= 2 && "result_m30" !in narrow, "and after folding again: $before then $narrow")
    }

    // ---- UI S9 (U-24): the rail from 600 dp, Add beside the list, right-click ----

    private fun count(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size
    private fun entries() = runBlocking { container.write { it.db.schemaQueries.entryCount().executeAsOne() } }!!

    @Test
    fun fromSixHundredDpTheBarIsARailWithEveryPlaceOnceAndTheSameTags() {
        WideLayoutTestHook.features = true // the rail and the Add pane are switched off in the app (WindowLayout.RAIL_ENABLED, ADD_PANE_ENABLED): their code stays under test
        WideLayoutTestHook.rail = true
        launch(600, 800); waitFor("nav_rail")
        assertTrue(!has("bar_glass") && !has("bar_opaque"), "no bar along the bottom as well")
        for (tag in listOf("nav_home", "open_search", "add", "open_reports", "more_menu")) assertEquals(1, count(tag), "$tag is there once")
        assertTrue(right("nav_rail") <= left("wide_list_pane") + 1f, "the rail is left of the list")
        tap("more_menu"); waitFor("more_page")
        tap("nav_home"); waitGone("more_page")
        tap("open_search"); waitFor("search_text"); waitFor("nav_rail")
        assertEquals(1, count("bar_add"), "on Search the rail's Add has the bar's tag")
        tap("open_reports"); waitGone("search_text"); waitFor("nav_rail")
        tap("nav_home"); waitFor("add")
    }

    @Test
    fun underSixHundredDpAndWithABookFoldTheBarStays() {
        WideLayoutTestHook.features = true; WideLayoutTestHook.rail = true
        launch(599, 800)
        assertTrue(!has("nav_rail") && (has("bar_glass") || has("bar_opaque")), "a phone keeps the bar")
        scenario?.close()
        WideLayoutTestHook.hinge = app.expenses.ui.Hinge(345f, 0f, 345f, 829f, vertical = true)
        launch(690, 829); waitFor("wide_list_pane")
        assertTrue(!has("nav_rail"), "half open like a book: the panes sit either side of the hinge and the bar stays")
    }

    @Test
    fun addOpensBesideTheListAndSavingOrBackEmptiesThePane() {
        WideLayoutTestHook.features = true // the rail and the Add pane are switched off in the app (WindowLayout.RAIL_ENABLED, ADD_PANE_ENABLED): their code stays under test
        seed("e1", "Cafe", 10_000)
        launch(1000); waitFor("row_Cafe")
        tap("add"); waitFor("wide_add_pane"); waitFor("amount")
        assertTrue(has("row_Cafe") && has("wide_list_pane"), "the list stays beside the Add form")
        assertTrue(left("amount") >= right("row_Cafe") - 1f, "the form is in the pane, not over the list")
        val before = entries()
        compose.onNodeWithTag("amount", useUnmergedTree = true).performTextInput("250")
        tap("save"); waitGone("wide_add_pane"); waitFor("wide_placeholder")
        compose.waitUntil(10_000) { entries() == before + 1 }
        tap("add"); waitFor("wide_add_pane")
        back(); waitGone("wide_add_pane"); waitFor("wide_placeholder")
        assertTrue(has("row_Cafe"), "Back closes the pane, Home stays")
    }

    @Test
    fun inAWindowTooNarrowForTheFormsHeadingAddCoversTheWindowAndFromAboutSevenHundredDpItOpensBeside() {
        WideLayoutTestHook.features = true; WideLayoutTestHook.rail = true // the rail and the Add pane are switched off in the app (WindowLayout.RAIL_ENABLED, ADD_PANE_ENABLED): their code stays under test; the rule is for the window with the rail
        seed("e1", "Cafe", 10_000)
        // 600 dp: the rail leaves panes of 260 and 259 dp, too narrow for "New expense" and the date chip on one line: Add covers the window, as before the pane existed
        launch(620, 800)
        tap("add"); waitFor("amount")
        assertTrue(!has("wide_add_pane"), "no pane at 620 dp")
        assertTrue(!has("row_Cafe"), "Add covers the list")
        back(); waitGone("amount"); waitFor("row_Cafe")
        // 700 dp: the pane is 300 dp or more
        WideLayoutTestHook.widthDp = 700
        waitFor("row_Cafe"); tap("add"); waitFor("wide_add_pane"); waitFor("amount")
        assertTrue(has("row_Cafe"), "the list stays beside the form at 700 dp")
    }

    @Test
    fun whatIsTypedInAddStaysWhenTheWindowTurnsNarrowAndWideAgain() {
        WideLayoutTestHook.features = true // the rail and the Add pane are switched off in the app (WindowLayout.RAIL_ENABLED, ADD_PANE_ENABLED): their code stays under test
        launch(1000)
        tap("add"); waitFor("wide_add_pane")
        compose.onNodeWithTag("amount", useUnmergedTree = true).performTextInput("250")
        waitEditable("amount", "250", "typed in the pane")
        WideLayoutTestHook.widthDp = null
        waitGone("wide_add_pane"); waitFor("amount"); waitEditable("amount", "250", "the full-screen form on a narrow window starts from what was typed")
        WideLayoutTestHook.widthDp = 1000
        waitFor("wide_add_pane"); waitEditable("amount", "250", "and the pane again")
    }

    @Test
    fun aRightClickOnARowSelectsItAsALongPressDoes() {
        seed("e1", "Cafe", 10_000)
        launch(1000); waitFor("row_Cafe")
        compose.onNodeWithTag("row_Cafe", useUnmergedTree = true).performMouseInput { rightClick() }
        waitFor("bulk_bar")
        assertTrue(!has("detail_edit"), "a right-click selects; it does not open the entry")
    }
}
