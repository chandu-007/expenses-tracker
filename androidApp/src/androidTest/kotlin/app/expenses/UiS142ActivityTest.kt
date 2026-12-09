package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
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
import app.expenses.core.domain.ledger.Income
import app.expenses.core.storage.EntryDetails
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Slice 142, the Activity page (board Activity): it opens on this calendar month; its summary line ("₹X out ₹Y in", "N entries") and the totals beside its days count EVERYTHING the search
 * finds, not the 100 rows listed; the tab has no back arrow (a page opened from an account has one); Hide amounts masks the line and the day totals.
 */
@RunWith(AndroidJUnit4::class)
class UiS142ActivityTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private val inr = Currency.INR
    private val today = LocalDate.now()
    private fun at(d: LocalDate, hour: Int = 12) = d.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("tips_seen", "reports,budget,search,categories,calendar,goals,home_layout,trips") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { has(tag) }
    private fun waitText(tag: String, text: String) = compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(tag) and hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    private fun textOf(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(" ") { it.text }
    private fun spend(id: String, whenAt: Long, rupees: Long, merchant: String, account: String = "cash") = runBlocking {
        container.write { ok -> ok.store.save(Expense(EntryId(id), whenAt, AccountId(account), Money(rupees * 100, inr), listOf(CategorySplit(CategoryId("Food"), Money(rupees * 100, inr)))), EntryDetails(merchant = merchant)) }
    }
    private fun income(id: String, whenAt: Long, rupees: Long) = runBlocking {
        container.write { ok -> ok.store.save(Income(EntryId(id), whenAt, AccountId("bank"), Money(rupees * 100, inr), CategoryId("income:salary")), EntryDetails(merchant = "Salary")) }
    }
    private fun openActivity() { scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add"); compose.onNodeWithTag("open_search").performClick(); waitFor("search_text") }

    @Test
    fun theTabOpensOnThisMonthWithItsTotalsAndNoBackArrow() {
        spend("now", at(today), 120, "Chai"); income("pay", at(today), 5_000)
        spend("old", at(today.withDayOfMonth(1).minusMonths(1)), 999, "Old shop") // last month: not on the first page
        openActivity()
        waitFor("result_now"); waitFor("result_pay")
        assertTrue(!has("result_old"), "only this month")
        assertEquals(today.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH), textOf("search_chip_month"))
        waitText("search_count", "₹120.00 out"); waitText("search_count", "₹5,000.00 in"); waitText("search_count", "2 entries")
        waitFor("search_title"); assertTrue(!has("search_back"), "a tab has no back arrow")
        // the day's total is its expenses only (the income is left out), like Home's
        val day = today.toEpochDay()
        waitText("day_total_$day", "₹120.00")
        // All time: the start page, as before
        compose.activityAllTime(); waitFor("search_hint")
    }

    @Test
    fun theTotalsCountEveryEntryFoundNotOnlyTheHundredListed() {
        // 130 expenses of ₹10 today and the day before: the list shows 100, the line and the day totals all 130
        runBlocking { container.write { ok -> repeat(130) { i -> ok.store.save(Expense(EntryId("e$i"), at(if (i < 70) today else today.minusDays(1), 9) + i * 1_000L, AccountId("cash"), Money(1_000, inr), listOf(CategorySplit(CategoryId("Food"), Money(1_000, inr)))), EntryDetails(merchant = "Tea stall")) } } }
        openActivity(); compose.activityAllTime()
        compose.onNodeWithTag("search_text").performTextInput("tea")
        waitText("search_count", "130 entries"); waitText("search_count", "₹1,300.00 out")
        waitText("day_total_${today.toEpochDay()}", "₹700.00")
        // the day before is cut short by the list (30 of its 60 rows are listed) but its total is the whole day's
        compose.onNodeWithTag("search_results").performScrollToNode(hasTestTag("day_header_${today.minusDays(1).toEpochDay()}"))
        waitText("day_total_${today.minusDays(1).toEpochDay()}", "₹600.00")
        // and the list's end says it is cut short
        compose.onNodeWithTag("search_results").performScrollToNode(hasTestTag("search_more"))
        waitText("search_more", "newest 100 of 130")
    }

    @Test
    fun aSearchTooLargeToCountShowsTheListAndNoTotals() {
        // 1,600 matches and no dates: more than the totals read inside the one write lock (searchSums), so the line says "100+ entries" and gives no amounts; with this month it counts again
        runBlocking { container.write { ok -> ok.db.transaction { repeat(1_600) { i -> ok.store.save(Expense(EntryId("t$i"), at(today.minusDays((i / 4).toLong()), 9) + i * 1_000L, AccountId("cash"), Money(1_000, inr), listOf(CategorySplit(CategoryId("Food"), Money(1_000, inr)))), EntryDetails(merchant = "Tea stall")) } } } }
        openActivity(); compose.activityAllTime()
        compose.onNodeWithTag("search_text").performTextInput("tea")
        compose.waitUntil(20_000) { has("search_count") && textOf("search_count") == "100+ entries" }
        assertTrue(!has("day_total_${today.toEpochDay()}"), "no day totals either")
        compose.chooseDates("search_month_0")
        waitText("search_count", "₹"); assertTrue(textOf("search_count").contains(" out"), textOf("search_count"))
    }

    @Test
    fun hideAmountsMasksTheLineAndTheDayTotalsButNotTheDates() {
        spend("now", at(today), 120, "Chai")
        runBlocking { container.write { it.templates.putSetting("hide_amounts", "1") } }
        // the day heading is a date, not an amount: "TODAY · WED 9" stays readable on Home and on Activity, only its total is masked (Slice 142 follow-up)
        val dayText = today.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH).uppercase() + " " + today.dayOfMonth
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add")
        waitFor("day_label_${today.toEpochDay()}"); assertTrue(textOf("day_label_${today.toEpochDay()}").contains(dayText), "Home: " + textOf("day_label_${today.toEpochDay()}"))
        compose.onNodeWithTag("open_search").performClick(); waitFor("search_text")
        waitFor("result_now"); waitText("search_count", "1 entry")
        assertTrue(!textOf("search_count").contains("120"), textOf("search_count"))
        val total = textOf("day_total_${today.toEpochDay()}")
        assertTrue(!total.contains("120") && total.contains("•"), total)
        assertTrue(textOf("day_label_${today.toEpochDay()}").contains(dayText), "Activity: " + textOf("day_label_${today.toEpochDay()}"))
    }

    @Test
    fun wordsTypedOnTheMonthTheTabOpenedOnSearchEveryDateAndClearingThemBringsTheMonthBack() {
        spend("now", at(today), 50, "Chai"); spend("old", at(today.withDayOfMonth(1).minusMonths(1)), 70, "Swiggy")
        openActivity(); waitFor("result_now"); assertTrue(!has("result_old"))
        compose.onNodeWithTag("search_text").performTextInput("Swiggy")
        waitFor("result_old"); waitText("search_chip_month", "All time")
        compose.onNodeWithTag("search_clear", useUnmergedTree = true).performClick()
        waitFor("result_now"); compose.waitUntil(10_000) { !has("result_old") }
        assertEquals(today.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH), textOf("search_chip_month"))
    }

    @Test
    fun aMonthThePersonChoseStaysWhenWordsAreTyped() {
        spend("now", at(today), 50, "Chai"); spend("old", at(today.withDayOfMonth(1).minusMonths(1)), 70, "Swiggy")
        openActivity(); compose.chooseDates("search_month_0")
        compose.onNodeWithTag("search_text").performTextInput("Swiggy")
        waitFor("search_none"); assertTrue(!has("result_old"), "the chosen month keeps the search to this month")
        assertEquals(today.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH), textOf("search_chip_month"))
    }

    @Test
    fun openedFromAnAccountItHasABackArrowAndTheAccountChip() {
        spend("c", at(today), 50, "CashShop"); spend("b", at(today), 70, "BankShop", "bank")
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add")
        compose.onNodeWithTag("balance_chip_Cash", useUnmergedTree = true).performClick(); compose.onNodeWithTag("account_search", useUnmergedTree = true).also { waitFor("account_search") }.performClick()
        waitFor("result_c"); waitFor("search_back")
        assertEquals("Cash", textOf("search_chip_account")); assertTrue(!has("result_b"))
        compose.chooseSearchAccount("search_chip_account_Bank"); waitFor("result_b"); compose.waitUntil(10_000) { !has("result_c") }
        compose.onNodeWithTag("search_back", useUnmergedTree = true).performClick(); waitFor("add")
    }
}
