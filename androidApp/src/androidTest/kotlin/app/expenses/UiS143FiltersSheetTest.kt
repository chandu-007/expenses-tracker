package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import app.expenses.core.domain.ledger.Transfer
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
 * Slice 143, the Filters sheet (board Filters): chip rows for Dates, Kind (with Transfers and Refunds), Account, Category and Tag ("More…" is the full list), and one button that says how many entries
 * the search shows, counted over everything (not the 100 listed). A search of transfers is saved and used again. There is no Reset (owner decision 7).
 */
@RunWith(AndroidJUnit4::class)
class UiS143FiltersSheetTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private val inr = Currency.INR
    private var t = System.currentTimeMillis() - 200_000

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("tips_seen", "reports,budget,search,categories,calendar,goals,home_layout,trips") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { has(tag) }
    private fun waitGone(tag: String) = compose.waitUntil(10_000) { !has(tag) }
    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    private fun tap(tag: String) { waitFor(tag); runCatching { node(tag).performScrollTo() }; node(tag).performClick() }
    private fun textOf(tag: String) = node(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(" ") { it.text }
    private fun waitText(tag: String, text: String) = compose.waitUntil(10_000) { has(tag) && textOf(tag) == text }
    private fun selected(tag: String) = compose.onAllNodes(hasTestTag(tag) and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun spend(id: String, merchant: String, rupees: Long = 100, category: String = "Food") = runBlocking {
        container.write { ok -> ok.store.save(Expense(EntryId(id), t++, AccountId("cash"), Money(rupees * 100, inr), listOf(CategorySplit(CategoryId(category), Money(rupees * 100, inr)))), EntryDetails(merchant = merchant)) }
    }
    private fun move(id: String) = runBlocking { container.write { ok -> ok.store.save(Transfer(EntryId(id), t++, AccountId("bank"), AccountId("cash"), Money(50_000, inr)), EntryDetails(merchant = "To cash")) } }
    private fun openSheet() {
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add")
        tap("open_search"); waitFor("search_text"); compose.activityAllTime()
        tap("search_filters_button"); waitFor("filters_apply")
    }

    @Test
    fun transfersAreAKindOfTheirOwnAndTheButtonCountsEveryEntryFound() {
        repeat(3) { spend("e$it", "Chai $it") }; move("m1"); move("m2")
        openSheet()
        tap("filters_kind_transfer"); waitText("filters_count", "Show 2 entries")
        assertTrue(selected("filters_kind_transfer") && !selected("filters_kind_any"))
        tap("filters_apply"); waitGone("filters_apply"); waitFor("result_m1"); waitFor("result_m2")
        assertTrue(!has("result_e0"), "only the transfers")
        // the page's row says so, as a chip that takes it off (Expenses and Income stay the row's own switches)
        assertEquals("Transfers", textOf("search_active_chip_kind")); assertTrue(!selected("search_kind_expense") && !selected("search_kind_income"))
        tap("search_active_chip_kind"); waitGone("search_active_chip_kind"); waitFor("search_hint") // every kind on every date, no words: the start page
        tap("search_filters_button"); tap("filters_kind_transfer"); waitText("filters_count", "Show 2 entries")
        tap("filters_kind_any"); waitText("filters_count", "Show entries") // every kind, nothing else chosen: the start page
    }

    @Test
    fun refundsAreAKindOfTheirOwn() {
        spend("shoes", "Shoes", 2_000); spend("chai", "Chai")
        runBlocking { container.write { ok -> ok.store.save(app.expenses.core.domain.ledger.Refund(EntryId("back"), t++, AccountId("cash"), Money(50_000, inr), EntryId("shoes")), EntryDetails(merchant = "Shoes")) } }
        openSheet()
        tap("filters_kind_refund"); waitText("filters_count", "Show 1 entry"); assertTrue(selected("filters_kind_refund"))
        tap("filters_apply"); waitGone("filters_apply"); waitFor("result_back")
        assertTrue(!has("result_shoes") && !has("result_chai"), "only the refund")
        assertEquals("Refunds", textOf("search_active_chip_kind"))
    }

    @Test
    fun aCategoryChipAndMoreChooseTheSameWayAndThereIsNoReset() {
        spend("f", "Lunch", category = "Food"); spend("b", "Power", category = "Bills")
        openSheet()
        assertTrue(!has("filters_reset"), "no Reset (owner decision 7)")
        tap("filters_cat_Food"); waitText("filters_count", "Show 1 entry"); assertTrue(selected("filters_cat_Food"))
        // More… is the full list, as before
        tap("search_category"); tap("search_cat_Bills"); waitText("filters_count", "Show 1 entry"); assertTrue(selected("filters_cat_Bills"), "the chosen one is a chip of the row")
        tap("filters_clear"); waitText("filters_count", "Show entries")
    }

    @Test
    fun theButtonCountsBeyondTheHundredListed() {
        runBlocking { container.write { ok -> repeat(120) { i -> ok.store.save(Expense(EntryId("x$i"), t++, AccountId("cash"), Money(1_000, inr), listOf(CategorySplit(CategoryId("Food"), Money(1_000, inr)))), EntryDetails(merchant = "Tea")) } } }
        openSheet()
        // within dates (here the last 30 days) the totals count all 120 though the list stops at 100
        tap("filters_kind_expense"); tap("search_range_LAST_30_DAYS"); waitText("filters_count", "Show 120 entries")
        // on every date with no words they are not counted (Slice 142's bound): the button does not pretend
        tap("search_range_LAST_30_DAYS"); waitText("filters_count", "Show 100+ entries")
    }

    @Test
    fun aSavedSearchOfTransfersComesBackWithItsKind() {
        move("m1"); spend("e", "Chai")
        openSheet()
        tap("filters_kind_transfer"); waitText("filters_count", "Show 1 entry")
        tap("save_search"); waitFor("saved_name"); node("saved_name").performTextInput("Moves"); tap("saved_ok"); waitFor("filters_saved_Moves")
        tap("filters_kind_any"); tap("filters_apply"); waitGone("filters_apply")
        tap("search_text"); tap("saved_Moves") // the saved searches are under the box while it has the cursor (Slice 144; they were in the sheet)
        waitFor("result_m1"); assertTrue(!has("result_e"))
        tap("search_filters_button"); waitFor("filters_apply"); assertTrue(selected("filters_kind_transfer"), "the saved kind came back")
        assertEquals("TRANSFER", runBlocking { container.write { it.savedSearches.list().single().kind } })
    }
}
