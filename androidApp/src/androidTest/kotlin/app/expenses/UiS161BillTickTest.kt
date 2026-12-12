package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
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
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.CategoryId
import app.expenses.core.storage.BillStatus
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
 * Slice 161 (owner decision 32): the round tick records a bill's payment in one tap when its amount and its account are known, says "Paid · added to your expenses" with Undo, and a second tap takes
 * it back; anything else (no account of its own, a card's statement, an amount that differs each time) opens what asks. Seeded relative to today.
 */
@RunWith(AndroidJUnit4::class)
class UiS161BillTickTest {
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
    private fun reveal(tag: String) { if (has("bills_list") && !has(tag)) runCatching { compose.onNodeWithTag("bills_list", useUnmergedTree = true).performScrollToNode(hasTestTag(tag)) } }
    private fun tap(tag: String) { waitFor(tag); compose.onNodeWithTag(tag, useUnmergedTree = true).performClick() }
    private fun ticked(tag: String) = has(tag) && compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ToggleableState) == ToggleableState.On
    private fun words(text: String) = compose.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun tapUndo() { compose.waitUntil(10_000) { words("Undo") }; compose.onAllNodes(hasText("Undo"), useUnmergedTree = true)[0].performClick() }
    private fun openBills() { compose.openMore(); tap("open_bills"); waitFor("bills_list") }
    private fun entries() = runBlocking { container.write { it.db.schemaQueries.liveEntriesInInsertionOrder().executeAsList() } }!!
    private fun bill(id: String) = runBlocking { container.write { it.bills.get(id) } }!!

    private val rent = "rec:rent_${kToday.toEpochDays()}"
    private fun seedRent() = runBlocking { container.write { ok ->
        ok.recurring.save(RecurringItem("rent", "Rent", Money(1_500_000, Currency.INR), CategoryId("Bills"), AccountId("bank"), null, Schedule(RepeatUnit.MONTH, 1, kToday, ScheduleEnd.Never), false, RecurringKind.EXPENSE))
    } }

    /** An electricity bill due in 5 days, tracked; [remembered]: its issuer is remembered on the Bank account, so the payment's account is the bill's own. */
    private fun seedPower(remembered: Boolean): String {
        val due = today.plusDays(5).format(DateTimeFormatter.ofPattern("dd-MM-yyyy"))
        runBlocking { Capture.ingest(container, Capture.SMS, "AX-HDFCBK-S", "Dear Customer, your BESCOM electricity bill of Rs 1,842.50 for consumer no 1234567890 is due on $due. Pay online to avoid disconnection.", System.currentTimeMillis()) }
        return runBlocking { container.write { ok ->
            val b = ok.bills.list(BillStatus.FOUND).single(); ok.bills.track(b.id)
            if (remembered) ok.templates.putSetting(app.expenses.core.storage.CaptureAccounts.key(b.issuer, b.accountLast4), "bank")
            b.id
        } }!!
    }

    @Test
    fun oneTapRecordsABillWithItsOwnAccountAndUndoTakesItAllBack() {
        val id = seedPower(remembered = true)
        launch(); openBills()
        assertTrue(compose.onNodeWithTag("bill_due_$id", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }.contains("from Bank"), "the row says where the tick takes it from")
        tap("bill_tick_$id")
        compose.waitUntil(10_000) { words("Paid · added to your expenses") }
        assertFalse(has("bill_pay_amount"), "no dialog: the amount and the account are the bill's own")
        val e = entries().single()
        assertEquals("EXPENSE", e.kind); assertEquals(184_250L, e.amount_minor); assertEquals("bank", e.account_id)
        assertEquals(BillStatus.PAID, bill(id).status); assertEquals(e.id, bill(id).entryId)
        compose.waitUntil(10_000) { ticked("bill_tick_$id") }
        tapUndo()
        compose.waitUntil(10_000) { bill(id).status == BillStatus.TRACKED }
        assertEquals(emptyList(), entries(), "what the tick recorded is gone")
        assertTrue(bill(id).body!!.contains("BESCOM"), "the bill keeps its words")
        compose.waitUntil(10_000) { has("bill_tick_$id") && !ticked("bill_tick_$id") }
    }

    @Test
    fun aSecondTapIsNotPaidAfterAllAndTakesBackTheEntryOfARepeatingItem() {
        seedRent()
        launch(); openBills()
        tap("bill_tick_$rent")
        compose.waitUntil(10_000) { entries().size == 1 && ticked("bill_tick_$rent") }
        assertEquals("rec:rent:${kToday.toEpochDays()}", entries().single().id)
        assertEquals("Not paid after all: Rent", compose.onNodeWithTag("bill_tick_$rent", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single())
        tap("bill_tick_$rent")
        compose.waitUntil(10_000) { entries().isEmpty() }
        compose.waitUntil(10_000) { has("bill_tick_$rent") && !ticked("bill_tick_$rent") }
        assertEquals(1, runBlocking { container.write { it.recurring.unhandled(kToday, kotlinx.datetime.LocalDate.fromEpochDays(kToday.toEpochDays() + 1)).size } }, "the occurrence waits again")
    }

    @Test
    fun withoutAnAccountOfItsOwnTheTickOpensTheDialogAndTheMenuKeepsTheDialogsWayIn() {
        val id = seedPower(remembered = false) // Bank and Cash: which one paid it is the person's to say
        launch(); openBills()
        tap("bill_tick_$id"); waitFor("bill_pay_amount")
        assertEquals(emptyList(), entries(), "nothing recorded until the dialog says so")
        compose.onAllNodes(hasText("Cancel"), useUnmergedTree = true)[0].performClick()
        compose.waitUntil(10_000) { !has("bill_pay_amount") }
        tap("bill_menu_$id"); tap("bill_pay_$id"); waitFor("bill_pay_amount") // "Change amount or account"
    }
}
