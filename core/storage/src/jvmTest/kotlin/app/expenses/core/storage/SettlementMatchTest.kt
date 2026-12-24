package app.expenses.core.storage

import app.expenses.core.domain.Money
import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.PersonId
import app.expenses.core.domain.ledger.Settlement
import app.expenses.core.domain.ledger.SettlementDirection
import kotlin.test.Test
import kotlin.test.assertEquals

/** Release 0.21 (Slice 186, plan decision 12): the entries To review holds a captured text against include settlements, named after the person, each only in its own direction. */
class SettlementMatchTest {
    @Test
    fun aDebitFindsMoneyPaidToAPersonAndACreditMoneyReceivedFromOne() {
        val d = Device("a"); d.populate()
        val people = PeopleStore(d.db)
        val priya = people.create("Priya"); val ravi = people.create("Ravi")
        d.ledger.save(Settlement(EntryId("paid"), 10_000, PersonId(priya.id), app.expenses.core.domain.ledger.AccountId("bank"), Money(65_000, d.inr), SettlementDirection.PAID_TO_PERSON))
        d.ledger.save(Settlement(EntryId("got"), 10_000, PersonId(ravi.id), app.expenses.core.domain.ledger.AccountId("bank"), Money(65_000, d.inr), SettlementDirection.RECEIVED_FROM_PERSON))
        val q = d.db.schemaQueries
        assertEquals(listOf("paid" to "Paid Priya"), q.entriesNearDebit(65_000, 0, 20_000).executeAsList().map { it.id to it.merchant })
        assertEquals(listOf("got" to "From Ravi"), q.entriesNearCredit(65_000, 0, 20_000).executeAsList().map { it.id to it.merchant })
        assertEquals(emptyList(), q.entriesNearDebit(65_000, 20_000, 30_000).executeAsList(), "outside the window")
        // an expense and an income with no merchant beside them: the column stays empty (the iPhone unit run crashed on a non-null column before)
        d.ledger.save(app.expenses.core.domain.ledger.Expense(EntryId("bare"), 11_000, app.expenses.core.domain.ledger.AccountId("bank"), Money(65_000, d.inr)))
        d.ledger.save(app.expenses.core.domain.ledger.Income(EntryId("bareIn"), 11_000, app.expenses.core.domain.ledger.AccountId("bank"), Money(65_000, d.inr)))
        assertEquals(setOf("paid" to "Paid Priya", "bare" to null), q.entriesNearDebit(65_000, 0, 20_000).executeAsList().map { it.id to it.merchant }.toSet())
        assertEquals(setOf("got" to "From Ravi", "bareIn" to null), q.entriesNearCredit(65_000, 0, 20_000).executeAsList().map { it.id to it.merchant }.toSet())
    }
}
