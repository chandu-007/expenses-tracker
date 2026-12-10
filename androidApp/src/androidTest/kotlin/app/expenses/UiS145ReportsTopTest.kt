package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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
import app.expenses.core.domain.ledger.Income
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
 * Slice 145, the top of Reports (board Reports): a tab header like Activity's (the title, no back arrow) with the "Month ▾" menu as the one mode control at every text size, the period centred with
 * "So far · day N of M", and the summary card: Spent with Home's comparison words (owner decision 9), Income and Saved side by side (one under the other from 150% text), the budget line kept (decision 8).
 */
@RunWith(AndroidJUnit4::class)
class UiS145ReportsTopTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private val inr = Currency.INR

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("tips_seen", "reports,budget,search,categories,calendar,goals,home_layout,trips") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); shell("settings put system font_scale 1.0"); runBlocking { container.startFresh() } }

    private fun shell(c: String) = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(c).close()
    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { has(tag) }
    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    private fun textOf(tag: String) = node(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(" ") { it.text }
    private fun describe(tag: String) = node(tag).fetchSemanticsNode().config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.joinToString(" ")
    private fun bounds(tag: String) = node(tag).fetchSemanticsNode().boundsInRoot
    private fun spendAndEarn() = runBlocking {
        container.write { ok ->
            ok.store.save(Expense(EntryId("e"), System.currentTimeMillis(), AccountId("cash"), Money(50_000, inr), listOf(CategorySplit(CategoryId("Food"), Money(50_000, inr)))), EntryDetails(merchant = "Lunch"))
            ok.store.save(Income(EntryId("i"), System.currentTimeMillis(), AccountId("cash"), Money(200_000, inr), CategoryId("income:salary")), EntryDetails(merchant = "Pay"))
        }
    }
    private fun openReports() { scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add"); node("open_reports").performClick(); waitFor("report_spent") }

    @Test
    fun aTabHeaderWithNoBackArrowAndTheMonthMenuAsTheOneModeControl() {
        spendAndEarn(); openReports()
        waitFor("reports_title"); assertEquals("Reports", textOf("reports_title"))
        assertTrue(!has("reports_back"), "a tab has no back arrow")
        assertTrue(describe("mode_menu").startsWith("Report by: Month"), describe("mode_menu"))
        assertTrue(!has("mode_year"), "no segments: the menu is the control")
        node("mode_menu").performClick(); waitFor("mode_year"); node("mode_year").performClick()
        compose.waitUntil(10_000) { describe("mode_menu").startsWith("Report by: Year") }
        // the phone's Back still leaves the tab
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(10_000) { !has("report_spent") }; waitFor("add")
    }

    @Test
    fun theSummarySaysSpentSoFarAndIncomeAndSavedSideBySide() {
        spendAndEarn(); openReports()
        waitFor("report_open_note"); assertTrue(textOf("report_open_note").startsWith("So far · day "), textOf("report_open_note"))
        compose.waitUntil(10_000) { has("report_net") }
        assertEquals("₹1,500.00", textOf("report_net"))
        val income = bounds("report_income"); val net = bounds("report_net")
        assertTrue(net.left > income.right && kotlin.math.abs(net.top - income.top) < 8f, "Income and Saved side by side: $income / $net")
    }

    @Test
    fun at200PercentTheSummaryStacksAndTheMenuStaysInTheHeader() {
        shell("settings put system font_scale 2.0")
        spendAndEarn(); openReports()
        compose.waitUntil(10_000) { has("report_net") }
        val income = bounds("report_income"); val net = bounds("report_net")
        assertTrue(net.top >= income.bottom - 1f, "one under the other at 200%: $income / $net")
        val menu = bounds("mode_menu"); val title = bounds("reports_title")
        assertTrue(menu.left >= title.right - 1f && menu.height >= 48f * context.resources.displayMetrics.density - 1f, "the menu sits beside the title and is 48 dp: $menu / $title")
    }
}
