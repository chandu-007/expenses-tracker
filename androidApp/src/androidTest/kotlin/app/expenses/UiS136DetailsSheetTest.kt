package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Slice 136 (P4 Details + D2): the type switch is Expense, Income, Transfer; "Details" opens the app's one sheet with what the More block held plus "I gave / I got", the way a loan is recorded now.
 * The sheet scrolls at 200% on 360 dp, takes the keyboard, is a short cross-fade under Reduce motion, and Back closes it before it closes the form.
 */
@RunWith(AndroidJUnit4::class)
class UiS136DetailsSheetTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    private fun shell(cmd: String) {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(cmd)).use { it.readBytes() }
        Thread.sleep(if (cmd.startsWith("wm ")) 1_500 else 800)
    }
    @Before fun fresh() {
        shell("settings put system font_scale 1.0")
        runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1"); it.templates.putSetting("first_week_dismissed", "1") } }
    }
    @After fun cleanUp() {
        compose.waitForIdle(); scenario?.close()
        shell("settings put system font_scale 1.0"); shell("wm size reset"); shell("wm density reset")
        runBlocking { container.startFresh() }
    }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(15_000) { has(tag) }
    private fun waitGone(tag: String) = compose.waitUntil(15_000) { !has(tag) }
    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    private fun tap(tag: String) { waitFor(tag); runCatching { node(tag).performScrollTo() }; node(tag).performClick() }
    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun bounds(tag: String) = node(tag).fetchSemanticsNode().boundsInRoot
    private fun said(tag: String) = node(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString(" ")
    private fun openAdd() { launch(); tap("add"); waitFor("number_pad"); waitFor("form_more") }

    @Test
    fun theTypeSwitchIsExpenseIncomeTransferAndDetailsOpensASheetWithTheOldMoreContentAndTheLoan() {
        openAdd()
        assertTrue(has("kind_EXPENSE") && has("kind_INCOME") && has("kind_TRANSFER")); assertFalse(has("kind_LOAN"), "Loan left the type switch")
        assertFalse(has("details_sheet"), "the sheet is not composed until it is opened")
        tap("form_more"); waitFor("details_sheet")
        listOf("form_more_panel", "details_done", "loan_gave", "loan_got", "split_start", "foreign_toggle", "split_toggle", "tag_input", "save_template").forEach { t -> assertTrue(has(t), "$t is in the Details sheet") }
        assertTrue(bounds("details_sheet").height <= context.resources.displayMetrics.heightPixels * 0.9f + 2f, "the sheet is at most nine tenths of the screen"); assertTrue(bounds("details_sheet").bottom >= bounds("save").bottom - 2f, "it rises from the bottom edge, over Save")
        tap("details_done"); waitGone("details_sheet"); compose.waitUntil(10_000) { has("amount") && has("number_pad") }
    }

    @Test
    fun iGaveAndIGotTurnTheEntryIntoALoanAndTappingTheChosenOneTurnsItBackIntoAnExpense() {
        openAdd()
        compose.chooseLoan(gave = true)
        waitFor("new_person_chip"); assertFalse(has("category_chip_Food"), "a loan has no category tiles"); assertTrue(has("account_menu"))
        compose.openFormMore(); node("loan_gave").assertIsSelected(); assertFalse(runCatching { node("loan_got").assertIsSelected() }.isSuccess)
        node("loan_got").performClick(); waitGone("details_sheet")
        compose.openFormMore(); node("loan_got").assertIsSelected(); assertTrue(has("new_person_chip"), "still a loan, now borrowed")
        node("loan_got").performClick(); waitGone("details_sheet")
        waitFor("category_chip_Food"); assertFalse(has("new_person_chip")); assertFalse(has("person_chip_x"))
        compose.openFormMore(); assertFalse(runCatching { node("loan_got").assertIsSelected() }.isSuccess, "back to an expense: neither side is set")
    }

    @Test
    fun theDetailsChipSaysHowManyThingsAreSetInTheSheetAndBackClosesTheSheetBeforeTheForm() {
        openAdd()
        compose.openFormMore(); tap("tag_input"); node("tag_input").performTextInput("#Goa"); tap("tag_add"); waitFor("tag_chip_Goa")
        tap("details_done"); waitGone("details_sheet")
        compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag("form_more").assertTextContains("Details", substring = true); compose.onNodeWithTag("form_more").assertTextContains("1", substring = true) }.isSuccess }
        tap("form_more"); waitFor("details_sheet")
        // a keyboard that is still up (API 26 keeps it after the tag field was used) takes the first Back; the next one is the sheet's
        repeat(2) { if (has("details_sheet")) { instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); Thread.sleep(1_200) } }
        waitGone("details_sheet"); assertTrue(has("amount"), "Back closed the sheet and left the form open")
    }

    @Test
    fun at200PercentOn360DpTheSheetScrollsAndKeepsDoneAndTheLastRowReachable() {
        shell("settings put system font_scale 2.0"); shell("wm density 480")
        openAdd(); tap("form_more"); waitFor("details_sheet")
        val screenH = context.resources.displayMetrics.heightPixels.toFloat()
        assertTrue(bounds("details_sheet").height <= screenH * 0.9f + 2f, "the sheet is at most nine tenths of the screen: ${bounds("details_sheet")}")
        assertTrue(bounds("details_done").top >= 0f && bounds("details_done").bottom <= screenH, "Done stays on the screen")
        val range = node("form_more_panel").fetchSemanticsNode().config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)!!
        assertTrue(range.maxValue() > 0f, "the panel scrolls at 200%: its content is longer than the sheet")
        node("save_template").performScrollTo(); assertTrue(bounds("save_template").bottom <= screenH, "the last row is reachable")
    }

    @Test
    fun theKeyboardDoesNotCoverAFieldInTheSheet() {
        openAdd(); tap("form_more"); waitFor("details_sheet"); tap("tag_input"); node("tag_input").performTextInput("Goa")
        compose.waitUntil(10_000) { val r = android.graphics.Rect(); scenario!!.onActivity { it.window.decorView.getWindowVisibleDisplayFrame(r) }; r.bottom < context.resources.displayMetrics.heightPixels - 100 } // the keyboard is up
        val visible = android.graphics.Rect(); scenario!!.onActivity { it.window.decorView.getWindowVisibleDisplayFrame(visible) }
        val field = node("tag_input").fetchSemanticsNode(); val bottom = field.positionOnScreen.y + field.size.height
        assertTrue(bottom <= visible.bottom + 2f, "the tag field ends at $bottom, above the keyboard at ${visible.bottom}")
        assertTrue(has("details_done"))
    }

    @Test
    fun underReduceMotionTheSheetIsInPlaceAfterTheShortCrossFade() {
        runBlocking { container.write { it.templates.putSetting("reduce_motion", "1") } }
        openAdd(); compose.mainClock.autoAdvance = false
        node("form_more").performClick(); compose.mainClock.advanceTimeByFrame(); compose.mainClock.advanceTimeBy(app.expenses.ui.Motion.REDUCED_MS + 50L)
        compose.waitUntil(5_000) { has("details_sheet") }
        compose.mainClock.advanceTimeBy(app.expenses.ui.Motion.REDUCED_MS + 50L)
        val soon = bounds("details_sheet").top; compose.mainClock.advanceTimeBy(2_000); val settled = bounds("details_sheet").top
        compose.mainClock.autoAdvance = true
        assertEquals(settled, soon, 1f, "under Reduce motion the sheet does not travel")
    }

    private fun hiddenFromReaders(tag: String): Boolean {
        var n: androidx.compose.ui.semantics.SemanticsNode? = node(tag).fetchSemanticsNode()
        while (n != null) { if (n.config.contains(SemanticsProperties.HideFromAccessibility)) return true; n = n.parent }
        return false
    }

    /** TalkBack: while the sheet is up the form behind it is hidden from a screen reader and its pane is the only thing left to read; both are undone when it closes. */
    @Test
    fun whileTheSheetIsUpTheFormBehindItIsHiddenFromAScreenReaderAndItsPaneIsTheOnlyThingToRead() {
        openAdd()
        assertFalse(hiddenFromReaders("save"), "the form is read normally with the sheet closed")
        tap("form_more"); waitFor("details_sheet")
        compose.waitUntil(10_000) { hiddenFromReaders("save") }
        assertTrue(hiddenFromReaders("amount") && hiddenFromReaders("note"), "the whole form is hidden")
        assertFalse(hiddenFromReaders("details_done") || hiddenFromReaders("loan_gave"), "the sheet itself is read")
        fun up(f: (androidx.compose.ui.semantics.SemanticsNode) -> Boolean): Boolean { var n: androidx.compose.ui.semantics.SemanticsNode? = node("details_sheet").fetchSemanticsNode(); while (n != null) { if (f(n)) return true; n = n.parent }; return false }
        assertTrue(up { it.config.getOrNull(SemanticsProperties.PaneTitle) == "Details" }, "the sheet is a pane with a title, announced when it arrives")
        assertTrue(up { it.config.getOrNull(SemanticsProperties.IsTraversalGroup) == true }, "and one group to read")
        tap("details_done"); waitGone("details_sheet")
        compose.waitUntil(10_000) { !hiddenFromReaders("save") }
    }

    /** The sheet's controls are drawn: a chip or button off has the theme's 3:1 outline (not the 1.2:1 hairline) on the white card. */
    @Test
    fun theSheetsControlsHaveAVisibleOutlineOnTheCard() {
        openAdd(); tap("form_more"); waitFor("details_sheet"); Thread.sleep(800)
        val shot = instrumentation.uiAutomation.takeScreenshot()
        fun lum(c: Int): Double { fun f(v: Int): Double { val x = v / 255.0; return if (x <= 0.03928) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4) }; return 0.2126 * f(android.graphics.Color.red(c)) + 0.7152 * f(android.graphics.Color.green(c)) + 0.0722 * f(android.graphics.Color.blue(c)) }
        fun ratio(a: Int, b: Int) = (maxOf(lum(a), lum(b)) + 0.05) / (minOf(lum(a), lum(b)) + 0.05)
        listOf("loan_gave", "loan_got", "split_start", "foreign_toggle").forEach { t ->
            val n = node(t).fetchSemanticsNode(); val x = (n.positionOnScreen.x + n.size.width / 2).toInt(); val top = n.positionOnScreen.y.toInt()
            val card = shot.getPixel(x, top - 10)
            var best = 1.0; for (dy in -5..5) best = maxOf(best, ratio(shot.getPixel(x, top + dy), card))
            assertTrue(best >= 3.0, "$t has an edge of contrast ${"%.1f".format(best)}:1 against the card; it needs 3:1")
        }
    }
}
