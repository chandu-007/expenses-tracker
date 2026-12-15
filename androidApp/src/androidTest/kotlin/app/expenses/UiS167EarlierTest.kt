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

/** Slice 167 (board Earlier, decisions 33 and 34): the board's question, three numbered cards, the fast form behind "Add an old expense", "How?" for the long words; no word broken at 360 dp and 200%. */
@RunWith(AndroidJUnit4::class)
class UiS167EarlierTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1"); it.templates.putSetting("first_week_dismissed", "1") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); compose.waitUntil(15_000) { has("add") } }
    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(15_000) { reveal(tag); has(tag) }
    private fun reveal(tag: String) { if (!has(tag) && has("more_page")) runCatching { compose.onNodeWithTag("more_page", useUnmergedTree = true).performScrollToNode(hasTestTag(tag)) } }
    private fun tap(tag: String) { waitFor(tag); compose.onNodeWithTag(tag, useUnmergedTree = true).also { runCatching { it.performScrollTo() } }.performClick() }
    private fun textOf(tag: String): String { waitFor(tag); return compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.let { c -> if (c.contains(SemanticsProperties.Text)) c[SemanticsProperties.Text].joinToString("") { it.text } else "" } }
    private fun open() { compose.openMore(); tap("open_earlier_spending"); waitFor("earlier_spending_title") }

    @Test
    fun theThreeCardsComeInOrderAndTheFormUnfoldsFromTheSecond() {
        launch(); open()
        assertEquals("Started after you'd already spent?", textOf("earlier_spending_title"))
        val tops = listOf("statement", "manual", "balances").map { compose.onNodeWithTag("earlier_spending_way_$it", useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y }
        assertTrue(tops[0] < tops[1] && tops[1] < tops[2], "$tops")
        assertTrue(!has("earlier_spending_amount"), "the form is folded")
        tap("earlier_spending_add_open"); waitFor("earlier_spending_amount"); assertTrue(!has("earlier_spending_add_open"))
        tap("earlier_spending_statement_details"); waitFor("earlier_spending_statement_details_ok"); tap("earlier_spending_statement_details_ok")
    }

    @Test
    fun noWordIsBrokenAt360dpAnd200Percent() {
        largeTextAt360 {
            launch(); open()
            compose.assertNoWordBroken("Earlier spending at 360 dp, 200%")
            tap("earlier_spending_add_open"); waitFor("earlier_spending_amount")
            compose.assertNoWordBroken("Earlier spending with the form at 360 dp, 200%")
            tap("earlier_spending_balances"); waitFor("accounts_list")
        }
    }
}
