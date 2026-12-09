package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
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
import app.expenses.core.domain.ledger.Transfer
import app.expenses.core.storage.EntryDetails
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
 * Slice 139: "At Barbeque Nation this year · 4 visits · ₹4,860.00 · See all" on an expense's detail. It counts the expenses of this calendar year that read like the entry, is asked once the detail is up, says nothing
 * for fewer than two visits, for income, a transfer, an expense split across categories, a name under three letters or an entry of another year, is masked by Hide amounts, and "See all" lists exactly those entries on Activity.
 */
@RunWith(AndroidJUnit4::class)
class UiS139YearLineTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private val inr = Currency.INR
    private val hour = 3_600_000L

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1"); it.templates.putSetting("first_week_dismissed", "1") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(15_000) { has(tag) }
    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    private fun tap(tag: String) { waitFor(tag); runCatching { node(tag).performScrollTo() }; node(tag).performClick() }
    private fun textOf(tag: String) = node(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(" ") { it.text }
    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun openDetail(id: String) { scenario!!.onActivity { ViewModelProvider(it)[LedgerViewModel::class.java].openEditor(id) }; waitFor("detail_edit"); compose.waitForIdle() }
    /** The detail is up and has had time to ask: a line that is not coming has not come. */
    private fun settle() { compose.waitForIdle(); Thread.sleep(1_500); compose.waitForIdle() }

    private fun spend(id: String, rupees: Long, name: String, agoMillis: Long = 0L, category: String = "Food") = runBlocking {
        container.write { ok -> ok.store.save(Expense(EntryId(id), System.currentTimeMillis() - agoMillis, AccountId("cash"), Money(rupees * 100, inr), listOf(CategorySplit(CategoryId(category), Money(rupees * 100, inr)))), EntryDetails(merchant = name)) }
    }
    private fun fourVisits() { spend("b1", 1_240, "Barbeque Nation", hour); spend("b2", 1_000, "Barbeque Nation", 2 * hour); spend("b3", 1_500, "Barbeque Nation", 3 * hour); spend("b4", 1_120, "Barbeque Nation", 4 * hour); spend("o1", 300, "Chai Tapri", 5 * hour) }

    @Test
    fun anExpenseSaysHowOftenThisYearAndWhatItCameToAndSeeAllListsExactlyThose() {
        fourVisits()
        // two visits last year are not this year's
        spend("old1", 900, "Barbeque Nation", 400 * 24 * hour); spend("old2", 800, "Barbeque Nation", 420 * 24 * hour)
        launch(); openDetail("b1")
        compose.waitUntil(15_000) { has("detail_year") }
        assertEquals("At Barbeque Nation this year", textOf("detail_year_title"))
        assertEquals("4 visits · ₹4,860.00", textOf("detail_year_text"))
        // See all: Activity with the words, expenses, this year; its count and sum are the line's
        tap("detail_year"); waitFor("search_text")
        compose.waitUntil(15_000) { has("search_count") && textOf("search_count").contains("4 entries") } // Activity's summary line (Slice 142; it said "4 results")
        assertTrue(textOf("search_count").contains("₹4,860.00"), textOf("search_count"))
        assertEquals("Barbeque Nation", node("search_text").fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        for (id in listOf("b1", "b2", "b3", "b4")) waitFor("result_$id")
        assertFalse(has("result_o1") || has("result_old1"), "only this year's visits to it")
        assertFalse(has("detail_edit"), "the detail is left for the list")
    }

    @Test
    fun theLineIsHiddenWithFewerThanTwoVisitsAndForIncomeTransferSplitShortNamesAndOtherYears() {
        spend("solo", 500, "Toit Brewpub", hour)
        spend("c1", 100, "Combo Meal", hour); spend("c2", 100, "Combo Meal", 2 * hour)
        runBlocking { container.write { ok -> ok.store.save(Expense(EntryId("split"), System.currentTimeMillis(), AccountId("cash"), Money(10_000, inr), listOf(CategorySplit(CategoryId("Food"), Money(6_000, inr)), CategorySplit(CategoryId("Transport"), Money(4_000, inr)))), EntryDetails(merchant = "Combo Meal")) } }
        spend("s1", 50, "Tx", hour); spend("s2", 50, "Tx", 2 * hour)
        spend("y1", 700, "Old Place", 400 * 24 * hour); spend("y2", 700, "Old Place", 401 * 24 * hour); spend("y3", 700, "Old Place", hour)
        val other = runBlocking { container.write { it.db.schemaQueries.allAccounts().executeAsList().first { a -> a.id != "cash" && a.archived == 0L }.id } }!!
        runBlocking { container.write { ok ->
            ok.store.save(Income(EntryId("inc"), System.currentTimeMillis(), AccountId("cash"), Money(500_000, inr), CategoryId("income:salary")), EntryDetails(merchant = "Combo Meal"))
            ok.store.save(Transfer(EntryId("tr"), System.currentTimeMillis(), AccountId("cash"), AccountId(other), Money(300_000, inr)))
        } }
        launch()
        for (id in listOf("solo", "split", "s1", "y1", "inc", "tr")) {
            openDetail(id); settle()
            assertFalse(has("detail_year"), "$id has no year line")
            tap("detail_back"); waitFor("add")
        }
        // and the ones that do count come: a sibling of the split one (two plain visits to the same name)
        openDetail("c1"); compose.waitUntil(15_000) { has("detail_year") }
        assertTrue(textOf("detail_year_text").startsWith("3 visits"), "the split expense of that name is a visit too: ${textOf("detail_year_text")}")
    }

    @Test
    fun hideAmountsMasksTheSumOfTheYearLine() {
        fourVisits()
        runBlocking { container.write { it.templates.putSetting("hide_amounts", "1") } }
        launch(); openDetail("b1")
        compose.waitUntil(15_000) { has("detail_year") }
        val shown = textOf("detail_year_text")
        assertFalse(shown.contains("4,860") || shown.contains("860"), "the sum is not on screen: '$shown'")
        assertTrue(shown.startsWith("4 visits"), shown)
    }
}
