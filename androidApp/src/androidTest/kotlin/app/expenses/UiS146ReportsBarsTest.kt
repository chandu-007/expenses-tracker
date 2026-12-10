package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Slice 146, the bars of Reports (board Reports): a card with the line read above the bars ("December · ₹500", "So far · heading for about … at this pace"), a tap that selects a bar (owner decision
 * 10) and "See entries", which opens Activity on that period; under Hide amounts the bars carry no figure and the line is masked.
 */
@RunWith(AndroidJUnit4::class)
class UiS146ReportsBarsTest {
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
    private fun texts(tag: String): List<String> = node(tag).fetchSemanticsNode().let { n ->
        fun walk(x: androidx.compose.ui.semantics.SemanticsNode): List<String> = (x.config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()) + x.children.flatMap { walk(it) }
        walk(n)
    }
    private fun spend() = runBlocking {
        container.write { ok -> ok.store.save(Expense(EntryId("now"), System.currentTimeMillis(), AccountId("cash"), Money(50_000, inr), listOf(CategorySplit(CategoryId("Food"), Money(50_000, inr)))), EntryDetails(merchant = "Lunch")) }
    }
    private fun openReports() { scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add"); node("open_reports").performClick(); waitFor("report_spent") }

    @Test
    fun theLineAboveTheBarsReadsThisPeriodAndSeeEntriesOpensActivityOnIt() {
        spend(); openReports(); waitFor("trend_read")
        val month = LocalDate.now().month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
        assertTrue(texts("trend_read_title").joinToString(" ").let { it.startsWith(month) && it.contains("₹500.00") }, texts("trend_read_title").toString())
        assertTrue(texts("trend_read_sub").joinToString(" ").startsWith("So far"), texts("trend_read_sub").toString())
        assertEquals(true, node("trend_bar_5").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected), "this period is read first")
        node("trend_read_open").performClick()
        compose.waitUntil(10_000) { has("search_text") && has("search_chip_month") }
        assertEquals(month, texts("search_chip_month").first(), "Activity on this month")
        compose.waitUntil(10_000) { has("result_now") }
    }

    @Test
    fun underHideAmountsTheBarsCarryNoFigureAndTheLineIsMasked() {
        spend(); runBlocking { container.write { it.templates.putSetting("hide_amounts", "1") } }
        openReports(); waitFor("trend_read")
        assertTrue(!Regex("₹\\s*[0-9]").containsMatchIn(texts("trend_read").joinToString(" ")), "masked: ${texts("trend_read")}")
        compose.waitForIdle()
        assertTrue((0 until 6).none { has("trend_value_$it") }, "no figure on any bar: their lengths are the same too, and the figures would tell them")
    }
}
