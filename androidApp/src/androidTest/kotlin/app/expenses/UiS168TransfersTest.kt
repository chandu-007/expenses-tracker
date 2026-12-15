package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.test.performScrollTo
import app.expenses.core.domain.Money
import app.expenses.core.domain.Currency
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

/** Slice 168 (board Transfers, decisions 35 to 37): the header, the total, one card each with Real spending and Move to Cash; Mark all for three or more; no word broken at 360 dp and 200%. */
@RunWith(AndroidJUnit4::class)
class UiS168TransfersTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private val inr = Currency.INR
    private val day = 86_400_000L

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1"); it.templates.putSetting("first_week_dismissed", "1") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); compose.waitUntil(15_000) { has("add") } }
    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(15_000) { reveal(tag); has(tag) }
    private fun reveal(tag: String) { if (has(tag)) return; for (l in listOf("transfer_candidates_list", "more_page")) if (has(l)) runCatching { compose.onNodeWithTag(l, useUnmergedTree = true).performScrollToNode(hasTestTag(tag)) } }
    private fun tap(tag: String) { waitFor(tag); compose.waitForIdle(); compose.onNodeWithTag(tag, useUnmergedTree = true).also { runCatching { it.performScrollTo() } }.performClick() }
    private fun textOf(tag: String): String { waitFor(tag); return compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.let { c -> if (c.contains(SemanticsProperties.Text)) c[SemanticsProperties.Text].joinToString("") { it.text } else "" } }
    private fun open() { compose.openMore(); tap("open_transfer_candidates"); waitFor("transfer_candidates_list"); compose.waitUntil(15_000) { !has("transfer_candidates_loading") } }
    private fun atm(id: String, rupees: Long, ago: Int) = runBlocking { container.write { ok -> ok.store.save(Expense(EntryId(id), System.currentTimeMillis() - ago * day, AccountId("bank"), Money(rupees * 100, inr)), EntryDetails(merchant = "ATM cash withdrawal")) } }

    @Test
    fun theTotalThenOneCardEachAndMarkAllForThreeOrMore() {
        atm("a", 2_000, 3); atm("b", 5_000, 4); atm("c", 20_000, 5)
        launch(); open()
        assertEquals("₹27,000", textOf("transfer_candidates_total"))
        assertTrue(textOf("transfer_candidates_intro").startsWith("may be counted as spending"))
        for (id in listOf("a", "b", "c")) { waitFor("transfer_candidates_not_$id"); waitFor("transfer_candidates_do_$id") }
        waitFor("transfer_candidates_make_cash")
        tap("transfer_candidates_do_a"); compose.waitUntil(10_000) { has("transfer_candidates_notice") }
        assertEquals("Made 1 transfer.", textOf("transfer_candidates_notice"))
        compose.waitUntil(10_000) { !has("transfer_candidates_make_cash") } // two left: no Mark all
    }

    @Test
    fun noWordIsBrokenAt360dpAnd200Percent() {
        atm("a", 2_000, 3); atm("b", 5_000, 4); atm("c", 20_000, 5)
        largeTextAt360 {
            launch(); open(); waitFor("transfer_candidates_do_a")
            compose.assertNoWordBroken("Transfers at 360 dp, 200%")
            waitFor("transfer_candidates_do_c"); compose.assertNoWordBroken("Transfers at 360 dp, 200% (the end)")
        }
    }
}
