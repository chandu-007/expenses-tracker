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

/** Slice 169 (board Goals, decisions 22 and 23): a card with the chip and the bar, Take out | Put in on a goal kept by hand, none on one that follows an account; the bar empties under Hide amounts (the chip stays); no word broken at 360 dp and 200%. */
@RunWith(AndroidJUnit4::class)
class UiS169GoalsTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1"); it.templates.putSetting("first_week_dismissed", "1"); it.templates.putSetting("tips_seen", "goals")
        it.templates.putSetting("goals", app.expenses.core.domain.GoalCodec.encode(listOf(
            app.expenses.core.domain.Goal("g1", "Laptop for college", 9_000_000, 4_200_000, null, null),
            app.expenses.core.domain.Goal("g2", "Emergency fund", 20_000_000, 0, null, "bank"),
            app.expenses.core.domain.Goal("g3", "Goa trip", 3_000_000, 3_000_000, null, null)))) } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); compose.waitUntil(15_000) { has("add") } }
    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(15_000) { reveal(tag); has(tag) }
    private fun reveal(tag: String) { if (has(tag)) return; for (l in listOf("goals_list", "more_page")) if (has(l)) runCatching { compose.onNodeWithTag(l, useUnmergedTree = true).performScrollToNode(hasTestTag(tag)) } }
    private fun tap(tag: String) { waitFor(tag); compose.waitForIdle(); compose.onNodeWithTag(tag, useUnmergedTree = true).also { runCatching { it.performScrollTo() } }.performClick() }
    private fun textOf(tag: String): String { waitFor(tag); return compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.let { c -> if (c.contains(SemanticsProperties.Text)) c[SemanticsProperties.Text].joinToString("") { it.text } else "" } }
    private fun open() { compose.openMore(); tap("open_goals"); waitFor("goals_list") }

    @Test
    fun theCardsShowTheChipTheFigureAndTheRightButtons() {
        launch(); open()
        assertEquals("46%", textOf("goal_percent_Laptop for college")); assertEquals("₹42,000 of ₹90,000", textOf("goal_saved_Laptop for college"))
        waitFor("goal_add_Laptop for college"); waitFor("goal_takeout_Laptop for college")
        assertTrue(!has("goal_add_Emergency fund") && !has("goal_takeout_Emergency fund")); assertTrue(textOf("goal_follows_Emergency fund").startsWith("Follows "))
        assertEquals("Reached", textOf("goal_percent_Goa trip")); assertEquals("Done. Well saved.", textOf("goal_line_Goa trip"))
        tap("goal_takeout_Laptop for college"); waitFor("goal_take"); assertTrue(!has("goal_put"), "the dialog opens in the button's mode")
    }

    @Test
    fun withHideAmountsTheFiguresAreMaskedAndTheChipStays() {
        runBlocking { container.write { it.templates.putSetting("hide_amounts", "1") } }
        launch(); open()
        assertEquals("46%", textOf("goal_percent_Laptop for college")); assertEquals("₹•••• of ₹••••", textOf("goal_saved_Laptop for college"))
    }

    @Test
    fun noWordIsBrokenAt360dpAnd200Percent() {
        largeTextAt360 {
            launch(); open(); waitFor("goal_Laptop for college")
            compose.assertNoWordBroken("Goals at 360 dp, 200%")
            waitFor("goals_footer"); compose.assertNoWordBroken("Goals at 360 dp, 200% (the end)")
            tap("goal_add_Laptop for college"); waitFor("goal_amount"); compose.assertNoWordBroken("Put in at 360 dp, 200%")
        }
    }
}
