package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.Guide
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Slice 176 (decision 42, REDESIGN §6 row 6): an empty page is one line and at most one action, no picture: Home ("No expenses yet" · Add an expense), Bills ("No bills yet" · Set up reading texts),
 * Reports ("Nothing spent in this period"), Search ("No entries match" · the one way out); the old second sentences are gone. At 360 dp and 200% text no word of them breaks.
 */
@RunWith(AndroidJUnit4::class)
class UiS176EmptyStatesTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    // an empty ledger that has been used: no welcome, no checklist, no tips or tour
    @Before fun fresh() {
        runBlocking {
            container.startFresh()
            container.write { ok ->
                ok.templates.putSetting("welcome_dismissed", "1"); ok.templates.putSetting("first_week_dismissed", "1")
                ok.templates.putSetting(GuideSettings.SEEN, Guide.VERSION.toString()); ok.templates.putSetting("tips_seen", "reports,budget,search,categories,calendar,goals,home_layout,trips")
            }
        }
    }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String, ms: Long = 20_000) = compose.waitUntil(ms) { has(tag) }
    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    private fun tap(tag: String) { waitFor(tag); runCatching { node(tag).performScrollTo() }; node(tag).performClick() }
    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun textOf(tag: String) = node(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
    private fun anyText(words: String) = compose.onAllNodes(androidx.compose.ui.test.hasText(words, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** The line says [words] and the second sentence of the old page is gone. */
    private fun assertOneLine(tag: String, words: String, oldSecond: String) {
        assertEquals(words, textOf(tag))
        assertTrue(!anyText(oldSecond), "$tag: one line, no second sentence")
    }

    @Test
    fun homeBillsReportsAndSearchSayOneLineWithOneAction() {
        launch(); waitFor("home_empty_line")
        assertOneLine("home_empty_line", "No expenses yet", "Tap Add")
        tap("home_empty_add"); waitFor("amount")
        compose.backUntilGone("amount"); waitFor("home_empty_line")

        compose.openMore(); tap("open_bills"); waitFor("bills_empty")
        assertOneLine("bills_empty", "No bills yet", "Bills found in your bank texts")
        tap("bills_empty_setup"); waitFor("capture_back")
        compose.backUntilGone("capture_back"); compose.backUntilGone("bills_empty")

        launch(); tap("open_reports"); waitFor("report_list"); runCatching { node("report_list").performScrollToNode(hasTestTag("report_empty")) }; waitFor("report_empty")
        assertOneLine("report_empty", "Nothing spent in this period", "Pick another period")

        launch(); tap("open_search"); waitFor("search_text")
        node("search_text").performTextInput("zzzqqq")
        waitFor("search_none")
        assertOneLine("search_none", "No entries match", "Try fewer words")
        assertTrue(has("search_none_clear") && !has("search_none_clear_filters"), "with only words typed the one action is Clear the search")
    }

    @Test
    fun at360dpAnd200PercentNoWordOfAnEmptyPageBreaks() = largeTextAt360 {
        launch(); waitFor("home_empty_line"); compose.assertNoWordBroken("Home empty, 360 dp 200%")
        compose.openMore(); tap("open_bills"); waitFor("bills_empty"); compose.assertNoWordBroken("Bills empty, 360 dp 200%")
        launch(); tap("open_reports"); waitFor("report_list"); runCatching { node("report_list").performScrollToNode(hasTestTag("report_empty")) }; waitFor("report_empty"); node("report_empty").performScrollTo(); compose.assertNoWordBroken("Reports empty, 360 dp 200%")
        launch(); compose.openMore(); tap("open_inbox"); waitFor("inbox_empty"); compose.assertNoWordBroken("To review empty, 360 dp 200%")
        launch(); tap("open_search"); waitFor("search_text"); node("search_text").performTextInput("zzzqqq"); waitFor("search_none"); compose.assertNoWordBroken("Search empty, 360 dp 200%")
    }
}
