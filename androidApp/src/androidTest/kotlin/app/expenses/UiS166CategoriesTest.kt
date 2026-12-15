package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performScrollTo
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
 * Slice 166 (board Categories, decisions 9 to 12): the switch with its counts, each row's "what is inside" (a parent's children, else the payees of the last 90 days, else the entry count) and its
 * total, Reorder before the handles, the Ideas row with Browse; Hide amounts masks the totals; no word is broken at 360 dp and 200% text. Invented data.
 */
@RunWith(AndroidJUnit4::class)
class UiS166CategoriesTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private val inr = Currency.INR
    private val day = 86_400_000L

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1"); it.templates.putSetting("first_week_dismissed", "1"); it.templates.putSetting("tips_seen", "categories") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); compose.waitUntil(15_000) { has("add") } }
    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(15_000) { reveal(tag); has(tag) }
    /** A row not composed yet is scrolled to: in the page's lazy list, or in More's. */
    private fun reveal(tag: String) { if (has(tag)) return; for (list in listOf("categories_list", "more_page")) if (has(list)) runCatching { compose.onNodeWithTag(list, useUnmergedTree = true).performScrollToNode(hasTestTag(tag)) } }
    private fun tap(tag: String) { waitFor(tag); compose.waitForIdle(); compose.onNodeWithTag(tag, useUnmergedTree = true).also { runCatching { it.performScrollTo() } }.performClick() }
    private fun textOf(tag: String): String { waitFor(tag); return compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.let { c -> if (c.contains(SemanticsProperties.Text)) c[SemanticsProperties.Text].joinToString("") { it.text } else "" } }
    private fun open() { compose.openMore(); tap("manage_categories"); waitFor("categories_list") }
    private fun spend(id: String, rupees: Long, cat: String, payee: String, daysAgo: Long = 0) = runBlocking {
        container.write { ok -> ok.store.save(Expense(EntryId(id), System.currentTimeMillis() - daysAgo * day, AccountId("cash"), Money(rupees * 100, inr), listOf(CategorySplit(CategoryId(cat), Money(rupees * 100, inr)))), EntryDetails(merchant = payee)) }
    }

    /** Food paid Swiggy 3 times, Chai Tapri twice, Zomato and Dosa Point once each, and Old Cafe 120 days ago; a parent "Home bills" with three children; Groceries never used. */
    private fun seed(): String {
        repeat(3) { spend("s$it", 300, "Food", "Swiggy") }; repeat(2) { spend("c$it", 20, "Food", "Chai Tapri") }
        spend("z", 400, "Food", "Zomato"); spend("d", 90, "Food", "Dosa Point"); spend("old", 500, "Food", "Old Cafe", daysAgo = 120)
        return runBlocking { container.write { ok ->
            val p = ok.categories.create("Home bills")
            listOf("Electricity", "Internet", "Phone").forEach { ok.categories.create(it, p.id) }
            p.id
        } }!!
    }

    @Test
    fun eachRowSaysWhatIsInsideAndThePeriodsTotalAndTheSwitchCountsBothLists() {
        val parent = seed(); launch(); open()
        val expenses = runBlocking { container.write { ok -> ok.categories.list().count { it.kind.serves(false) } } }!!
        // the segment is one control (its words merged into it)
        compose.onNodeWithTag("cat_tab_expense").assertTextEquals("Expenses \u00B7 $expenses")
        compose.onNodeWithTag("cat_tab_income").assertTextContains("Income \u00B7 ", substring = true)
        compose.waitUntil(15_000) { textOf("cat_note_Food") == "Swiggy, Chai Tapri, Dosa Point" }
        assertEquals("Electricity, Internet, Phone \u00B7 3 inside", textOf("cat_note_$parent"))
        assertEquals("Not used yet", textOf("cat_note_Groceries"))
        assertEquals("₹1,430", textOf("cat_total_Food"), "this month's total, whole rupees")
        assertTrue(!has("drag_Food") && !has("up_Food"), "no handle or arrows until Reorder")
        tap("cat_reorder"); waitFor("up_Food"); assertTrue(has("drag_Food") && has("down_Food"))
        tap("cat_reorder"); compose.waitUntil(5_000) { !has("up_Food") }
        assertTrue(textOf("cat_ideas").startsWith("Ideas: "), textOf("cat_ideas"))
        tap("suggested_categories"); waitFor("suggested_add")
    }

    @Test
    fun withHideAmountsTheTotalsAreMasked() {
        seed(); runBlocking { container.write { it.templates.putSetting("hide_amounts", "1") } }
        launch(); open()
        assertEquals("₹••••", textOf("cat_total_Food"))
    }

    @Test
    fun noWordIsBrokenAt360dpAnd200Percent() {
        seed()
        largeTextAt360 {
            launch(); open(); compose.waitUntil(15_000) { textOf("cat_note_Food").startsWith("Swiggy") }
            compose.assertNoWordBroken("Categories at 360 dp, 200%")
            waitFor("suggested_categories"); compose.assertNoWordBroken("Categories at 360 dp, 200% (Ideas)")
            compose.onNodeWithTag("categories_list", useUnmergedTree = true).performScrollToNode(hasTestTag("cat_tab_expense"))
            tap("cat_reorder"); waitFor("up_Food"); compose.assertNoWordBroken("Categories in Reorder at 360 dp, 200%")
        }
    }
}
