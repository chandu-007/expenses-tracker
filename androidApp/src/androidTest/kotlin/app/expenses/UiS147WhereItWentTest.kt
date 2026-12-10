package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollToNode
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
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Slice 147, "Where it went" (board Reports): one 100% stacked bar in place of the ring. Each part is as long as its share and touching it marks it; Hide amounts takes the lengths away (rule 6);
 * "All N" opens the rest of the list and goes to it, found by the bar's item and not by a fixed place on the page. Over the bar, a label: the biggest part with its share, and the total (147 follow-up).
 */
@RunWith(AndroidJUnit4::class)
class UiS147WhereItWentTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private val inr = Currency.INR

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("tips_seen", "reports,budget,search,categories,calendar,goals,home_layout,trips") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(10_000) {
        if (!has(tag) && has("report_list")) runCatching { compose.onNodeWithTag("report_list", useUnmergedTree = true).performScrollToNode(hasTestTag(tag)) }
        has(tag)
    }
    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    private fun texts(tag: String): List<String> = node(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()
    private fun width(tag: String) = node(tag).fetchSemanticsNode().boundsInRoot.width
    private fun spend(vararg parts: Pair<String, Long>) = runBlocking {
        container.write { ok ->
            parts.forEachIndexed { i, (c, rupees) -> ok.store.save(Expense(EntryId("e$i"), System.currentTimeMillis(), AccountId("cash"), Money(rupees * 100, inr), listOf(CategorySplit(CategoryId(c), Money(rupees * 100, inr)))), EntryDetails(merchant = "m$i")) }
        }
    }
    private fun openReports() { scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add"); node("open_reports").performClick(); waitFor("report_spent") }

    @Test
    fun eachPartIsAsLongAsItsShareATouchMarksItAndHideAmountsTakesTheLengthsAway() {
        spend("Food" to 700, "Fun" to 300); openReports(); waitFor("breakdown_Fun"); compose.waitForIdle()
        assertEquals(listOf("Food 70%"), texts("breakdown_label_top"), "the label over the bar names the biggest part and its share")
        assertEquals(listOf("₹1,000.00"), texts("breakdown_label_total"), "and the total (drawn in whole rupees, said exactly)")
        val ratio = width("breakdown_Food") / width("breakdown_Fun")
        assertTrue(ratio in 2.0f..2.7f, "70% against 30% (less the 2 dp gap): $ratio")
        node("breakdown_Fun").performTouchInput { click() }
        compose.waitUntil(5_000) { node("breakdown_Fun").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true }
        assertEquals(false, node("breakdown_Food").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected), "one part at a time")
        assertEquals(listOf("Fun 30%"), texts("breakdown_label_top"), "the label names the part touched")
        node("breakdown_Fun").performTouchInput { click() }
        compose.waitUntil(5_000) { node("breakdown_Fun").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == false }
        assertEquals(listOf("Food 70%"), texts("breakdown_label_top"), "touched again, it clears and the label is back on the biggest")
        scenario!!.close()
        runBlocking { container.write { it.templates.putSetting("hide_amounts", "1") } }
        openReports(); waitFor("breakdown_Fun"); compose.waitForIdle()
        assertEquals(width("breakdown_Food"), width("breakdown_Fun"), 1f, "hidden: no part is longer than another")
        assertEquals(listOf("Food 70%"), texts("breakdown_label_top"), "the share stays under Hide amounts")
        assertTrue(!Regex("₹\\s*[0-9]").containsMatchIn(texts("breakdown_label_total").joinToString(" ")), "the total is masked: ${texts("breakdown_label_total")}")
        val said = node("report_headline").fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString(" ")
        assertTrue(said.startsWith("Food took") && !Regex("₹\\s*[0-9]").containsMatchIn(said), "the sentence is still said first, masked: $said")
    }

    @Test
    fun allNOpensTheWholeListAndGoesToIt() {
        spend("Food" to 800, "Groceries" to 700, "Transport" to 600, "Bills" to 500, "Shopping" to 400, "Health" to 300, "Fun" to 200, "Other" to 100)
        openReports(); waitFor("breakdown_all")
        assertTrue(!has("report_row_Other"), "the eighth is behind the link")
        node("breakdown_all").performClick()
        compose.waitUntil(5_000) { has("report_row_Other") }
        compose.waitForIdle()
        node("report_row_Food").assertIsDisplayed()
        assertTrue(!has("breakdown_all"), "the whole list is open: the link is gone")
        val listTop = node("report_row_Food").fetchSemanticsNode().boundsInRoot.top
        val page = node("report_list").fetchSemanticsNode().boundsInRoot
        assertTrue(listTop < page.top + page.height / 2, "the page went down to the list: its first row is in the top half ($listTop of ${page.top}..${page.bottom})")
    }
}
