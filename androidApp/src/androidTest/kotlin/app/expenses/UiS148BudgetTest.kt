package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.RecurringItem
import app.expenses.core.domain.RepeatUnit
import app.expenses.core.domain.Schedule
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.CategoryId
import app.expenses.core.domain.ledger.CategorySplit
import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.Expense
import app.expenses.core.storage.EntryDetails
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** N-18 (feat-016): "already spoken for" beside what is left, on Home's budget tile and the Budget screen; a tap lists the bills. Invented data only. */
/**
 * Slice 148, the Budget screen (board Budget): the hero names the period and the days to go; the two tiles (a day, and what the bills still due take: owner decision 12) sit side by side; the limits are
 * sorted by attention (over, ahead, on pace, well under).
 */
@RunWith(AndroidJUnit4::class)
class UiS148BudgetTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private val inr = Currency.INR
    private var scenario: ActivityScenario<MainActivity>? = null
    private val today: LocalDate = java.time.LocalDate.now().let { LocalDate(it.year, it.monthValue, it.dayOfMonth) }

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1"); it.templates.putSetting("first_week_dismissed", "1"); it.templates.putSetting("category_look_notice", "1"); it.templates.putSetting("tips_seen", "reports,budget,search,categories,calendar,goals,home_layout,trips") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String, ms: Long = 20_000) = compose.waitUntil(ms) { has(tag) }
    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    private fun tap(tag: String) { waitFor(tag); runCatching { node(tag).performScrollTo() }; node(tag).performClick() }
    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun textOf(tag: String) = node(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
    private fun top(tag: String) = node(tag).fetchSemanticsNode().boundsInRoot.top

    private fun limit(rupees: Long, category: String? = null) = runBlocking { container.write { it.budgets.setLimit(category, Money(rupees * 100, inr)) } }
    private fun spend(id: String, rupees: Long, category: String) = runBlocking {
        container.write { ok -> ok.store.save(Expense(EntryId(id), System.currentTimeMillis(), AccountId("cash"), Money(rupees * 100, inr), listOf(CategorySplit(CategoryId(category), Money(rupees * 100, inr)))), EntryDetails(merchant = id)) }
    }
    private fun repeating(id: String, name: String, rupees: Long) = runBlocking {
        container.write { it.recurring.save(RecurringItem(id, name, Money(rupees * 100, inr), CategoryId("Bills"), AccountId("bank"), null, Schedule(RepeatUnit.MONTH, 1, today))) }
    }

    @Test
    fun theHeroNamesTheMonthAndItsDaysAndTheTwoTilesSitSideBySide() {
        limit(50_000); repeating("net", "Streaming", 500); repeating("mob", "Mobile plan", 1_600)
        launch(); tap("budget_summary"); waitFor("budget_range_line"); waitFor("spoken_for_budget"); compose.waitForIdle()
        val month = java.time.LocalDate.now().month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
        val line = textOf("budget_range_line")
        assertTrue(line.startsWith(month) && (line.contains("days to go") || line.contains("last day")), line)
        val day = node("safe_to_spend").fetchSemanticsNode().boundsInRoot; val bills = node("spoken_for_budget").fetchSemanticsNode().boundsInRoot
        assertTrue(bills.top < day.bottom && day.top < bills.bottom && bills.left >= day.right, "the a-day tile and the bills tile are one row at 100% text: $day, $bills")
        assertTrue(textOf("safe_to_spend").contains("a day"), "the a-day tile keeps its whole sentence: ${textOf("safe_to_spend")}")
    }

    @Test
    fun theLimitsThatNeedAttentionComeFirst() {
        // Food over its limit, Transport well ahead of the month, Groceries barely touched; set up in the reverse order of what the screen shows
        limit(10_000, "Groceries"); limit(1_000, "Transport"); limit(1_000, "Food")
        spend("g", 100, "Groceries"); spend("t", 900, "Transport"); spend("f", 1_200, "Food")
        launch(); tap("budget_summary"); waitFor("budget_row_Food"); waitFor("budget_row_Transport"); waitFor("budget_row_Groceries"); compose.waitForIdle()
        assertTrue(top("budget_row_Food") < top("budget_row_Transport") && top("budget_row_Transport") < top("budget_row_Groceries"), "over, then ahead, then under: ${top("budget_row_Food")}, ${top("budget_row_Transport")}, ${top("budget_row_Groceries")}")
        assertTrue(textOf("budget_row_word_Food").startsWith("Over by"), textOf("budget_row_word_Food"))
    }
}
