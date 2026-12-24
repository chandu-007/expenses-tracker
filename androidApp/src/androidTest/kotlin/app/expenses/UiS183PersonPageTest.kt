package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.Currency
import app.expenses.core.domain.LoanDue
import app.expenses.core.domain.Money
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.PersonId
import app.expenses.core.domain.ledger.Settlement
import app.expenses.core.domain.ledger.SettlementDirection
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/**
 * Slice 183 (release 0.21, plan decisions 3 to 5): a person's page has their UPI ID (checked, kept clean, removed when emptied) and, while something is owed either way, the day it is due back
 * ("Due back by" / "Pay back by"); the list says "due 15 Jan" or, once past, "overdue since 2 Jan" on its own line; the date goes when the balance is settled. Dates are relative to today.
 */
@RunWith(AndroidJUnit4::class)
class UiS183PersonPageTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private val inr = Currency.INR
    private var scenario: ActivityScenario<MainActivity>? = null
    private val today: LocalDate get() = java.time.LocalDate.now().let { LocalDate(it.year, it.monthValue, it.dayOfMonth) }

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1"); it.templates.putSetting("first_week_dismissed", "1") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun list() = if (has("loans_list")) "loans_list" else "loan_detail"
    private fun reveal(tag: String) { if (!has(tag) && (has("loans_list") || has("loan_detail"))) runCatching { compose.onNodeWithTag(list(), useUnmergedTree = true).performScrollToNode(hasTestTag(tag)) } }
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { reveal(tag); has(tag) }
    private fun tap(tag: String) { waitFor(tag); runCatching { compose.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo() }; compose.onNodeWithTag(tag, useUnmergedTree = true).performClick() }
    private fun textOf(tag: String): String { waitFor(tag); return compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty() }
    private fun open() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add"); compose.openMore(); tap("open_loans"); waitFor("loans_list") }

    private fun lend(name: String, rupees: Long, dueIn: Int?): String = runBlocking { container.write { ok ->
        val p = ok.people.create(name)
        ok.store.save(Settlement(EntryId("l_$name"), System.currentTimeMillis() - 3_600_000, PersonId(p.id), AccountId("cash"), Money(rupees * 100, inr), SettlementDirection.PAID_TO_PERSON))
        if (dueIn != null) ok.people.setDueDay(p.id, today.toEpochDays().toLong() + dueIn)
        p.id
    } }!!
    private fun person(id: String) = runBlocking { container.write { it.people.get(id) } }

    @Test
    fun aUpiIdIsCheckedKeptCleanAndRemovedWhenEmptied() {
        val priya = lend("Priya", 500, null)
        open(); tap("loan_row_Priya"); waitFor("loan_detail")
        assertEquals("Add their UPI ID", textOf("loan_upi_line"))
        tap("loan_upi_row"); waitFor("loan_upi_field")
        compose.onNodeWithTag("loan_upi_field", useUnmergedTree = true).performTextInput("priya")
        tap("loan_upi_save")
        compose.waitUntil(10_000) { textOf("loan_upi_note") == "Enter a UPI ID like name@bank." }
        assertNull(person(priya)!!.upiId, "a refused one is not kept")
        compose.onNodeWithTag("loan_upi_field", useUnmergedTree = true).performTextClearance()
        compose.onNodeWithTag("loan_upi_field", useUnmergedTree = true).performTextInput(" Priya@OKAXIS ")
        tap("loan_upi_save")
        compose.waitUntil(10_000) { !has("loan_upi_dialog") && textOf("loan_upi_line") == "priya@okaxis" }
        assertEquals("priya@okaxis", person(priya)!!.upiId)
        tap("loan_upi_row"); waitFor("loan_upi_field"); compose.onNodeWithTag("loan_upi_field", useUnmergedTree = true).performTextClearance(); tap("loan_upi_save")
        compose.waitUntil(10_000) { textOf("loan_upi_line") == "Add their UPI ID" }
        assertNull(person(priya)!!.upiId)
    }

    @Test
    fun theDueDateShowsOnTheListAndThePageInWordsAndGoesWhenTheBalanceIsSettled() {
        val ravi = lend("Ravi", 2_000, 5)
        lend("Asha", 300, -3)
        val inFive = LocalDate.fromEpochDays(today.toEpochDays() + 5); val threeAgo = LocalDate.fromEpochDays(today.toEpochDays() - 3)
        open()
        assertEquals("due ${LoanDue.dayText(inFive, today)}", textOf("loan_due_Ravi"))
        assertEquals("overdue since ${LoanDue.dayText(threeAgo, today)}", textOf("loan_due_Asha"))
        assertEquals("owes you", textOf("loan_state_Ravi"), "the state line keeps its words")
        tap("loan_row_Ravi"); waitFor("loan_detail")
        assertEquals(LoanDue.dayText(inFive, today), textOf("loan_due_line"), "the date alone under \"Due back by\"")
        // the picker opens on the date; Done keeps it, Remove takes it away
        tap("loan_due_row"); waitFor("loan_due_ok"); tap("loan_due_ok")
        compose.waitUntil(10_000) { !has("loan_due_dialog") }
        assertEquals(today.toEpochDays().toLong() + 5, person(ravi)!!.dueDay)
        tap("loan_due_row"); tap("loan_due_remove")
        compose.waitUntil(10_000) { textOf("loan_due_line") == "Add a date" }
        assertNull(person(ravi)!!.dueDay)
        // Asha pays it all back: her date goes with the balance
        runBlocking { container.write { ok ->
            val asha = ok.people.list().first { it.name == "Asha" }
            ok.store.save(Settlement(EntryId("back"), System.currentTimeMillis(), PersonId(asha.id), AccountId("cash"), Money(30_000, inr), SettlementDirection.RECEIVED_FROM_PERSON))
            assertNull(ok.people.get(asha.id)!!.dueDay)
        } }
        open(); waitFor("loan_row_Asha"); compose.waitForIdle()
        assertFalse(has("loan_due_Asha"), "settled: no due line")
        tap("loan_row_Asha"); waitFor("loan_detail"); compose.waitForIdle()
        assertFalse(has("loan_due_row"), "nothing owed either way: no date to set")
    }
}
