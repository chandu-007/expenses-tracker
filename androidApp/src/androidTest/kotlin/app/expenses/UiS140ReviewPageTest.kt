package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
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
 * Slice 140, the To review page as the board has it: the headline "N entries to check" over "From bank texts · ₹X out", a bottom bar "Add all N · ₹X" (what Add all adds) under the swipe hint, a last card that
 * is not hidden behind it, and "All caught up" with a way back to Home. The cards are as they were (Slice 141 redesigns them).
 */
@RunWith(AndroidJUnit4::class)
class UiS140ReviewPageTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("first_week_dismissed", "1"); it.templates.putSetting("capture_acct:HDFC Bank:1234", "bank") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun debit(rs: String, vpa: String, ref: Long) = "Rs.$rs debited from A/c XX1234 on 05-10-26 to VPA $vpa (UPI Ref $ref). Not you? Call 18002586161"
    private fun credit(rs: String, from: String, ref: Long) = "Credit Alert!\nRs.$rs credited to HDFC Bank A/c XX1234 on 09-10-26 from VPA $from (UPI $ref)"
    private fun ingest(body: String, at: Long) = runBlocking { Capture.ingest(container, Capture.SMS, "AX-HDFCBK-S", body, at) }
    private fun idAt(at: Long) = runBlocking { container.write { ok -> ok.inbox.list().first { it.receivedAt == at }.id } }!!
    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(15_000) { has(tag) || run { runCatching { compose.onNodeWithTag("inbox_list").performScrollToNode(hasTestTag(tag)) }; has(tag) } }
    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    private fun tap(tag: String) { waitFor(tag); runCatching { node(tag).performScrollTo() }; node(tag).performClick() }
    private fun mergedText(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(" ") { it.text }
    private fun textOf(tag: String) = node(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(" ") { it.text }
    private fun launch() { compose.waitForIdle(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun openInbox() { compose.openMore(); tap("open_inbox"); waitFor("inbox_back") }

    @Test
    fun theHeadlineCountsTheEntriesAndSaysWhatIsWaitingAndMoneyInOnlyWhenThereIsSome() {
        ingest(debit("640.00", "zomato@icici", 100000000201), 1_000); ingest(debit("799.00", "airtel@icici", 100000000202), 2_000)
        launch(); openInbox(); waitFor("inbox_count")
        assertEquals("2 entries to check", textOf("inbox_count"))
        assertEquals("From bank texts · ₹1,439 out", textOf("inbox_summary_line"), "whole rupees; no 'in' with nothing coming in")
        // one more text, and money in
        scenario?.close()
        ingest(credit("500.00", "friend@okaxis", 100000000203), 3_000)
        launch(); openInbox(); waitFor("inbox_count")
        assertEquals("3 entries to check", textOf("inbox_count"))
        assertEquals("From bank texts · ₹1,439 out · ₹500 in", textOf("inbox_summary_line"))
    }

    @Test
    fun oneWaitingTextIsOneEntryAndHasNoAddAllButTheSwipeHint() {
        ingest(debit("250.00", "shop@okhdfc", 100000000211), 1_000)
        launch(); openInbox(); waitFor("inbox_count")
        assertEquals("1 entry to check", textOf("inbox_count"))
        assertTrue(has("inbox_swipe_hint") && !has("inbox_add_all"), "a single clear card is just added with its own button")
    }

    @Test
    fun theBarAtTheBottomSaysAddAllAndWhatItAddsHasTheSwipeHintAboveItAndKeepsTheConfirmation() {
        ingest(debit("640.00", "zomato@icici", 100000000221), 1_000); ingest(debit("799.00", "airtel@icici", 100000000222), 2_000)
        launch(); openInbox(); waitFor("inbox_add_all")
        assertEquals("Add all 2 · ₹1,439", mergedText("inbox_add_all"))
        assertEquals("Swipe a card right to add, left to skip", textOf("inbox_swipe_hint"))
        val bar = node("inbox_add_all").fetchSemanticsNode().boundsInRoot; val hint = node("inbox_swipe_hint").fetchSemanticsNode().boundsInRoot; val list = node("inbox_list").fetchSemanticsNode().boundsInRoot
        assertTrue(hint.bottom <= bar.top + 1f, "the hint is above the button: $hint $bar")
        assertTrue(list.bottom <= hint.top + 1f, "the cards end where the bar begins: $list $hint")
        tap("inbox_add_all"); waitFor("inbox_add_all_text"); tap("inbox_add_all_ok")
        compose.waitUntil(15_000) { has("inbox_empty") }
        assertEquals(2, runBlocking { container.write { it.db.schemaQueries.recentEntries(10).executeAsList().size } })
    }

    @Test
    fun theLastOfManyCardsIsNotHiddenBehindTheBar() {
        repeat(12) { i -> ingest(debit("${100 + i}.00", "shop$i@okhdfc", 100000000300L + i), 1_000L + i) }
        launch(); openInbox(); waitFor("inbox_add_all")
        val last = idAt(1_011L)
        waitFor("inbox_skip_$last")
        compose.onNodeWithTag("inbox_list", useUnmergedTree = true).performScrollToNode(hasTestTag("inbox_skip_$last"))
        compose.waitForIdle()
        val skip = node("inbox_skip_$last").fetchSemanticsNode().boundsInRoot; val hint = node("inbox_swipe_hint").fetchSemanticsNode().boundsInRoot
        assertTrue(skip.bottom <= hint.top + 1f, "the last card's buttons end above the bar: $skip $hint")
    }

    @Test
    fun allCaughtUpHasTheBoardsWordsAndBackToHomeLeavesToHome() {
        launch(); openInbox(); waitFor("review_all_cleared")
        assertEquals("All caught up", textOf("review_all_cleared"))
        assertEquals("New bank texts land here for a quick check.", textOf("inbox_empty_hint").removeSuffix(" You can also paste a message below."))
        assertTrue(has("inbox_empty") && has("inbox_empty_home") && has("inbox_empty_checkup"), "the links stay")
        tap("inbox_empty_home")
        waitFor("add"); compose.waitUntil(10_000) { !has("more_page") && !has("inbox_back") }
    }

    @Test
    fun hideAmountsMasksTheHeadlineAndTheBar() {
        ingest(debit("640.00", "zomato@icici", 100000000231), 1_000); ingest(debit("799.00", "airtel@icici", 100000000232), 2_000)
        runBlocking { container.write { it.templates.putSetting("hide_amounts", "1") } }
        launch(); openInbox(); waitFor("inbox_add_all")
        for (shown in listOf(textOf("inbox_summary_line"), mergedText("inbox_add_all"))) assertFalse(shown.contains("1,439") || shown.contains("640") || shown.contains("799"), "no amount is on screen: '$shown'")
        assertEquals("2 entries to check", textOf("inbox_count"))
    }
}
