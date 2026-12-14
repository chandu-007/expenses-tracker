package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.RecurringItem
import app.expenses.core.domain.RepeatUnit
import app.expenses.core.domain.Schedule
import app.expenses.core.domain.ScheduleEnd
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.CategoryId
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Slice 170 (board Recurring): the head says what the repeating expenses come to in a month and, with a monthly limit, the share of it spoken for; what is due waits in the amber "Waiting for you"
 * card with "Skip this time | Post ₹X"; the rest is under "Coming up" with the next date; yearly bills are one sentence with the switch; nothing breaks inside a word at 360 dp and 200% text; Hide
 * amounts leaves no figure. Dates are relative to today.
 */
@RunWith(AndroidJUnit4::class)
class UiS170RepeatingTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private val inr = Currency.INR
    private var scenario: ActivityScenario<MainActivity>? = null
    private val today: LocalDate = java.time.LocalDate.now().let { LocalDate(it.year, it.monthValue, it.dayOfMonth) }

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1"); it.templates.putSetting("first_week_dismissed", "1") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun reveal(tag: String) { if (has("recurring_list") && !has(tag)) runCatching { compose.onNodeWithTag("recurring_list", useUnmergedTree = true).performScrollToNode(hasTestTag(tag)) } }
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { reveal(tag); has(tag) }
    private fun tap(tag: String) {
        waitFor(tag)
        // into view first: a row half under the bottom edge, or a More row at 200%
        if (has("recurring_list")) runCatching { compose.onNodeWithTag("recurring_list", useUnmergedTree = true).performScrollToNode(hasTestTag(tag)) } else runCatching { compose.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo() }
        compose.onNodeWithTag(tag, useUnmergedTree = true).performClick()
    }
    private fun textOf(tag: String): String { waitFor(tag); return compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.let { c -> if (c.contains(SemanticsProperties.Text)) c[SemanticsProperties.Text].joinToString("") { it.text } else "" } }
    private fun open() { compose.openMore(); tap("open_recurring"); waitFor("recurring_list") }

    private fun item(id: String, name: String, rupees: Long?, start: LocalDate, unit: RepeatUnit = RepeatUnit.MONTH, account: String = "bank", auto: Boolean = false) =
        RecurringItem(id, name, rupees?.let { Money(it * 100, inr) }, CategoryId("Bills"), AccountId(account), null, Schedule(unit, 1, start, ScheduleEnd.Never), auto)

    /** Maid salary ₹4,000 due today from Cash, Rent ₹18,000 in 12 days (posts by itself), Car insurance ₹14,400 a year in 3 months, electricity that changes each time in 10 days. */
    private fun seed(limitRupees: Long? = 75_000) = runBlocking { container.write { ok ->
        ok.recurring.save(item("maid", "Maid salary", 4_000, today, account = "cash"))
        ok.recurring.save(item("rent", "Rent", 18_000, today.plus(12, DateTimeUnit.DAY), auto = true))
        ok.recurring.save(item("ins", "Car insurance", 14_400, today.plus(3, DateTimeUnit.MONTH), unit = RepeatUnit.YEAR))
        ok.recurring.save(item("power", "Electricity", null, today.plus(10, DateTimeUnit.DAY)))
        if (limitRupees != null) ok.budgets.setLimit(null, Money(limitRupees * 100, inr))
    } }

    @Test
    fun theHeadSaysTheMonthAndTheShareOfAMonthlyBudgetAndTheRowsSayWhatAndWhen() {
        seed()
        launch(); open()
        // 4,000 + 18,000 + 14,400 / 12 = 23,200 a month; the electricity is not counted
        assertEquals("₹23,200.00", textOf("recurring_total"), "a screen reader hears the exact figure")
        assertEquals("31% of your ₹75,000 budget is spoken for before you spend a rupee", textOf("recurring_share"))
        assertEquals("Not counting 1 that changes each time", textOf("recurring_varying"))
        // the one due today waits in the amber card, with the board's words
        val maid = "maid_${today.toEpochDays()}"
        assertEquals("Due today · Cash · you post this one yourself", textOf("due_when_$maid"))
        compose.onNodeWithTag("due_post_$maid", useUnmergedTree = false).assertExists().fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }.let { assertEquals("Post ₹4,000", it) }
        assertEquals("COMING UP", textOf("recurring_coming"))
        assertTrue(compose.onAllNodes(hasTestTag("rec_row_Rent") and hasText("Bills · Bank · posts by itself", substring = true), useUnmergedTree = false).fetchSemanticsNodes().isNotEmpty(), "the rent's line")
        assertTrue(compose.onAllNodes(hasTestTag("rec_row_Electricity") and hasText("amount changes", substring = true), useUnmergedTree = false).fetchSemanticsNodes().isNotEmpty(), "a bill that changes says so")
        assertTrue(compose.onAllNodes(hasTestTag("rec_row_Car insurance") and hasText("every year", substring = true), useUnmergedTree = false).fetchSemanticsNodes().isNotEmpty(), "and how often when it is not monthly")
        // yearly bills: one sentence, the switch at its right; on, the sentence says what the app does
        val month = today.plus(3, DateTimeUnit.MONTH).month.name.lowercase().replaceFirstChar { it.uppercase() }
        assertTrue(textOf("sinking_funds_sentence").startsWith("Car insurance (₹14,400 in $month) costs "), textOf("sinking_funds_sentence"))
        assertTrue(textOf("sinking_funds_sentence").endsWith("if you set money aside now."))
        tap("sinking_funds_switch")
        compose.waitUntil(10_000) { has("sinking_funds_sentence") && textOf("sinking_funds_sentence").endsWith("taken off safe to spend.") }
        tap("sinking_funds_how"); assertTrue(textOf("sinking_funds_note").contains("off safe to spend")); tap("sinking_funds_how_ok")
        // posting from the card takes it out of the card
        tap("due_post_$maid")
        compose.waitUntil(10_000) { !has("due_card_$maid") }
        assertFalse(has("recurring_waiting"), "nothing else is waiting: the card goes")
    }

    @Test
    fun withoutAMonthlyLimitTheLineHasNoShare() {
        seed(limitRupees = null)
        launch(); open()
        assertEquals("Spoken for before you spend a rupee", textOf("recurring_share"))
    }

    @Test
    fun withHideAmountsTheHeadTheCardAndTheRowsShowNoFigure() {
        seed()
        runBlocking { container.write { it.templates.putSetting("hide_amounts", "1") } }
        launch(); open(); waitFor("recurring_total"); waitFor("rec_row_Rent")
        for (figure in listOf("23,200", "75,000", "4,000", "18,000", "14,400")) {
            assertTrue(compose.onAllNodes(hasText(figure, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isEmpty(), "$figure is masked")
        }
        assertTrue(textOf("recurring_share").startsWith("31% of your"), "a share is not an amount: it stays")
    }

    @Test
    fun at360dpAnd200PercentNoWordIsBroken() {
        seed()
        largeTextAt360 {
            launch(); open(); waitFor("recurring_total")
            compose.assertNoWordBroken("Repeating, the head and the waiting card")
            reveal("rec_row_Car insurance"); compose.assertNoWordBroken("Repeating, coming up")
            reveal("sinking_funds_sentence"); compose.assertNoWordBroken("Repeating, put yearly bills aside")
        }
    }
}
