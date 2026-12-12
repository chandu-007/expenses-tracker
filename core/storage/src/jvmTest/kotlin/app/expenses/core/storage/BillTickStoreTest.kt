package app.expenses.core.storage

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.RecurringItem
import app.expenses.core.domain.RepeatUnit
import app.expenses.core.domain.Schedule
import app.expenses.core.domain.ledger.Account
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.AccountType
import app.expenses.core.domain.ledger.CategoryId
import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.Expense
import app.expenses.core.domain.sync.HlcClock
import app.expenses.core.storage.db.ExpensesDb
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The stores' side of a tick on the Bills page (Slice 161): the payment recorded with the bill marked paid, and its take-back (Undo, or the second tap) that deletes the entry and puts the bill back
 * exactly as it was, so that nothing reconciles it into paid again; the same for a repeating item posted by its tick.
 */
class BillTickStoreTest {
    private val inr = Currency.INR
    private val db = ExpensesDb(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { ExpensesDb.Schema.create(it) })
    private val clock = HlcClock("n1")
    private val ledger = LedgerStore(db, clock) { 1_000L }
    private val bills = BillStore(db)
    private val recurring = RecurringStore(db, clock, { 1_000L }, ledger)
    init { ledger.saveAccount(Account(AccountId("bank"), "Bank", AccountType.BANK, inr)) }

    private fun live(id: String) = db.schemaQueries.entryById(id).executeAsOneOrNull()?.deleted == 0L

    @Test
    fun aTickRecordsAndMarksPaidAndItsTakeBackDeletesTheEntryAndRestoresTheBillForGood() {
        bills.add(Bill("power", "SMS", "AX-BESCOM", "BESCOM", "ELECTRICITY", "BESCOM electricity bill", 184_250, null, "INR", "2026-12-20", null, null, false, 1_000, "the bill's text", BillStatus.FOUND, null, null, "k"))
        bills.track("power")
        val before = bills.get("power")!!
        // the tick: one entry and the bill paid by it, together
        db.transaction {
            ledger.save(Expense(EntryId("pay"), 2_000, AccountId("bank"), Money(184_250, inr)))
            bills.markPaid("power", "pay", 2_000)
        }
        assertEquals(BillStatus.PAID, bills.get("power")!!.status); assertEquals("pay", bills.get("power")!!.entryId); assertTrue(live("pay"))
        // the take-back: the entry goes and the bill is what it was, words included
        db.transaction {
            ledger.delete(EntryId("pay"))
            assertTrue(bills.unpayTo("power", before.status, before.body))
        }
        val back = bills.get("power")!!
        assertEquals(BillStatus.TRACKED, back.status); assertEquals("the bill's text", back.body); assertNull(back.entryId); assertNull(back.paidAt)
        assertFalse(live("pay"), "what the tick recorded is gone")
        assertFalse(bills.reconcileWithEntries(), "nothing links the bill to the deleted entry, so nothing pays or releases it later")
        assertEquals(BillStatus.TRACKED, bills.get("power")!!.status)
        assertFalse(bills.unpayTo("power", BillStatus.TRACKED, null), "a second take-back finds nothing paid")
    }

    @Test
    fun aRepeatingItemPostedByItsTickIsDueAgainAfterTheTakeBackAndCanBePostedAgain() {
        val day = LocalDate(2026, 12, 1)
        recurring.save(RecurringItem("rent", "Rent", Money(1_500_000, inr), CategoryId("Bills"), AccountId("bank"), null, Schedule(RepeatUnit.MONTH, 1, day), false))
        val zone = TimeZone.of("Asia/Kolkata")
        val next = LocalDate.fromEpochDays(day.toEpochDays() + 1) // the window's end is not in it
        val entry = recurring.post("rent", day, zone)!!
        assertTrue(live(entry)); assertTrue(recurring.unhandled(day, next).isEmpty())
        recurring.undo("rent", day)
        assertFalse(live(entry)); assertEquals(listOf(day), recurring.unhandled(day, next).map { it.date }, "due again")
        assertEquals(entry, recurring.post("rent", day, zone), "posted again: the same entry, brought back")
        assertTrue(live(entry))
    }
}
