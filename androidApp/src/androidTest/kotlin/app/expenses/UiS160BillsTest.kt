package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.RecurringItem
import app.expenses.core.domain.RecurringKind
import app.expenses.core.domain.RepeatUnit
import app.expenses.core.domain.Schedule
import app.expenses.core.domain.ScheduleEnd
import app.expenses.core.domain.ledger.Account
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.AccountType
import app.expenses.core.domain.ledger.CategoryId
import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.Expense
import app.expenses.core.storage.BillStatus
import app.expenses.core.storage.EntryDetails
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.format.DateTimeFormatter
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Slice 160 (board Bills): the headline says what Home's Bills card says, the groups are Due this week, Later, Card statements and Found in your texts, the row actions the board leaves out are in a ⋯
 * menu, a card's statement shows the share of its limit used, a bill paid on the page stays struck through until the page is left, and "Paid this month" unfolds the paid bills. Dates are seeded
 * relative to today (rule 8 of the 0.19 plan).
 */
@RunWith(AndroidJUnit4::class)
class UiS160BillsTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private val today = java.time.LocalDate.now()
    private val kToday = kotlinx.datetime.LocalDate(today.year, today.monthValue, today.dayOfMonth)

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("first_week_dismissed", "1") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { reveal(tag); has(tag) }
    private fun gone(tag: String) = compose.waitUntil(10_000) { !has(tag) }
    private fun reveal(tag: String) { if (has("bills_list") && !has(tag)) runCatching { compose.onNodeWithTag("bills_list", useUnmergedTree = true).performScrollToNode(hasTestTag(tag)) } }
    private fun tap(tag: String) { waitFor(tag); compose.onNodeWithTag(tag, useUnmergedTree = true).performClick() }
    private fun textOf(tag: String): String { waitFor(tag); return compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.let { c -> if (c.contains(SemanticsProperties.Text)) c[SemanticsProperties.Text].joinToString("") { it.text } else "" } }
    private fun openBills() { compose.openMore(); tap("open_bills"); waitFor("bills_list") }
    private fun ingest(body: String, sender: String = "AX-HDFCBK-S") = runBlocking { Capture.ingest(container, Capture.SMS, sender, body, System.currentTimeMillis()) }
    private fun bills(s: BillStatus) = runBlocking { container.write { it.bills.list(s) } }!!

    private val rent = "rec:rent_${kToday.toEpochDays()}"

    /** Rent due today (a repeating item: due this week), an electricity bill due in 12 days (later), a card with ₹400 on its statement and a ₹1,000 limit, and a water bill found in a text. */
    private val waterText = "Your water bill of Rs 300 is due. Please pay."

    private fun seed(found: Boolean = true): String {
        runBlocking { container.write { ok ->
            ok.recurring.save(RecurringItem("rent", "Rent", Money(1_500_000, Currency.INR), CategoryId("Bills"), AccountId("bank"), null, Schedule(RepeatUnit.MONTH, 1, kToday, ScheduleEnd.Never), false, RecurringKind.EXPENSE))
            ok.store.saveAccount(Account(AccountId("amex"), "Amex", AccountType.CREDIT_CARD, Currency.INR))
            ok.store.save(Expense(EntryId("big"), System.currentTimeMillis() - 60L * 86_400_000, AccountId("amex"), Money(40_000, Currency.INR)), EntryDetails(merchant = "Phone"))
            ok.cards.save(app.expenses.core.domain.CardTerms("amex", statementDay = 1, dueDay = today.plusDays(3).dayOfMonth.coerceAtMost(28)))
            ok.cards.setCreditLimit("amex", 100_000)
        } }
        val due = today.plusDays(12).format(DateTimeFormatter.ofPattern("dd-MM-yyyy"))
        ingest("Dear Customer, your BESCOM electricity bill of Rs 1,842.50 for consumer no 1234567890 is due on $due. Pay online to avoid disconnection.")
        val power = bills(BillStatus.FOUND).single().id
        runBlocking { container.write { it.bills.track(power) } }
        if (found) ingest(waterText)
        return power
    }

    @Test
    fun theHeadlineAgreesWithHomeAndTheBillsAreGroupedByWhenTheyAreDue() {
        val power = seed(found = false) // Home's card counts what is due only while no new bill is found (a new one is its first line)
        launch(); waitFor("bills_banner")
        val home = Regex("""^(\d+) bills? due this week""").find(textOf("bills_banner_title"))!!.groupValues[1].toInt()
        val homeTotal = textOf("bills_banner_line").substringBefore(" in all")
        ingest(waterText)
        val water = bills(BillStatus.FOUND).single().id
        openBills()
        assertEquals("$home ${if (home == 1) "bill" else "bills"} left this week", textOf("bills_week_line"), "the page counts what Home's card counts")
        // the rent always, the card's ₹400 when its statement falls within the week (its due day follows the calendar)
        assertEquals(if (home == 2) "₹15,400.00" else "₹15,000.00", textOf("bills_week_total"), "the exact total is what a screen reader hears")
        assertEquals(homeTotal, textOf("bills_week_total"), "and what Home's card says")
        assertEquals("DUE THIS WEEK", textOf("bills_coming_title"))
        waitFor("bill_$rent"); assertTrue(textOf("bill_due_$rent").startsWith("Due today · from Bank"), textOf("bill_due_$rent"))
        assertEquals("LATER", textOf("bills_later_title"))
        waitFor("bill_$power"); assertTrue(textOf("bill_due_$power").startsWith("Due in 12 days"), textOf("bill_due_$power"))
        assertEquals("CARD STATEMENTS", textOf("bills_cards_title"))
        assertEquals("40% of ₹1,000 limit used", textOf("bill_limit_card:amex"))
        assertEquals("₹400.00", textOf("bill_amount_card:amex"))
        assertEquals("FOUND IN YOUR TEXTS", textOf("bills_found_title"))
        compose.onNodeWithTag("bill_add_$water", useUnmergedTree = false).assertTextContains("Track it")
        assertFalse(has("bills_paid_title"), "nothing paid, no paid line")
        // what the board leaves out is in the row's ⋯ menu, with the tags the buttons had
        assertFalse(has("bill_remove_$power"))
        tap("bill_menu_$power"); tap("bill_remove_$power")
        compose.waitUntil(10_000) { bills(BillStatus.DISMISSED).size == 1 }
    }

    @Test
    fun aBillPaidOnThePageStaysStruckThroughUntilThePageIsLeftAndThenIsUnderPaidThisMonth() {
        val power = seed()
        val title = bills(BillStatus.TRACKED).single().title
        launch(); openBills()
        tap("bill_tick_$power"); waitFor("bill_pay_amount"); tap("bill_pay_ok"); gone("bill_pay_ok") // no account of its own: the tick opens the dialog (Slice 161)
        // still in its place: struck through, its tick filled; the tick now takes it back ("Not paid after all")
        compose.waitUntil(10_000) { has("bill_tick_$power") && compose.onNodeWithTag("bill_tick_$power", useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ToggleableState) == androidx.compose.ui.state.ToggleableState.On }
        assertEquals("Paid this month: $title", textOf("bills_paid_title"))
        assertFalse(has("bills_paid_all"), "the only paid bill is the one struck through above: nothing to unfold")
        tap("bills_back"); gone("bills_list")
        openBills()
        waitFor("bills_paid_title"); assertFalse(has("bill_tick_$power"), "back on the page, it is no longer among the bills due")
        tap("bills_paid_all"); tap("bill_unpay_$power")
        compose.waitUntil(10_000) { bills(BillStatus.TRACKED).any { it.id == power } }
    }

    @Test
    fun withHideAmountsTheHeadlineTheRowsAndTheCardShowNoFigure() {
        seed()
        runBlocking { container.write { it.templates.putSetting("hide_amounts", "1") } }
        launch(); openBills()
        waitFor("bills_week_total"); waitFor("bill_limit_card:amex")
        for (figure in listOf("15,000", "15,400", "1,842", "400.00", "1,000")) {
            assertTrue(compose.onAllNodes(hasText(figure, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isEmpty(), "$figure is masked")
        }
        assertTrue(textOf("bill_limit_card:amex").startsWith("40% of"), "a share is not an amount: it stays")
    }
}
