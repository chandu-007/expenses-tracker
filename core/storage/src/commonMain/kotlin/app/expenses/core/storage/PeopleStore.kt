package app.expenses.core.storage

import app.expenses.core.storage.db.ExpensesDb
import kotlin.random.Random

/** [upiId] is their UPI ID, if given; [dueDay] the day the balance with them is due back (days since 1970-01-01), if set. */
data class Person(val id: String, val name: String, val upiId: String? = null, val dueDay: Long? = null)

/** What one person owes the user (positive) or is owed by the user (negative), in minor units of the base currency, from the lent-and-borrowed entries with them. */
data class LoanBalance(val person: Person, val minor: Long, val entries: Int, val lastAt: Long)

/**
 * The people the user lends to and borrows from. A person is a name with an id; the lent and borrowed entries refer to the id, so renaming
 * changes it everywhere. Not thread-safe: use through the process-wide write lock.
 */
class PeopleStore(private val db: ExpensesDb) {
    private val q get() = db.schemaQueries

    fun list(): List<Person> = q.livePeople().executeAsList().map { Person(it.id, it.name, it.upi_id, it.due_day) }

    fun get(id: String): Person? = q.personById(id).executeAsOneOrNull()?.takeIf { it.deleted == 0L }?.let { Person(it.id, it.name, it.upi_id, it.due_day) }

    /** Sets or (with null or blank) removes [id]'s UPI ID; one that is not a UPI ID is refused ([app.expenses.core.domain.UpiId]). */
    fun setUpiId(id: String, text: String?) {
        val clean = text?.takeIf { it.isNotBlank() }?.let { requireNotNull(app.expenses.core.domain.UpiId.normalize(it)) { "Enter a UPI ID like name@bank." } }
        q.setPersonUpi(clean, id)
    }

    /** Sets or (with null) removes the day the balance with [id] is due back. */
    fun setDueDay(id: String, day: Long?) = q.setPersonDue(day, id)

    /** What [id] owes you (positive) or you owe them (negative) in [currency]: the figure of [balances] for one person. */
    fun balanceOf(id: String, currency: String): Long = q.balanceOfPerson(currency, id).executeAsOne()

    /**
     * Removes [id]'s due date once the balance with them is zero (plan decision 4: a date belongs to the balance, so a later loan never inherits an old one).
     * Called in the transaction of every write of an entry that names a person; one person's sums, nothing else.
     */
    fun clearDueIfSettled(id: String, currency: String) {
        val p = q.personById(id).executeAsOneOrNull() ?: return
        if (p.due_day != null && balanceOf(id, currency) == 0L) q.setPersonDue(null, id)
    }

    /** The person with this name (any capitalisation, any spacing), made if there is none yet: typing "chandu" twice is one person. */
    fun create(name: String): Person = db.transactionWithResult {
        val clean = normalize(name)
        require(clean.isNotEmpty()) { "Enter a name." }
        require(clean.length <= MAX_NAME) { "Use a name of at most $MAX_NAME characters." }
        list().firstOrNull { it.name.equals(clean, ignoreCase = true) } ?: Person(newId(), clean).also { q.insertPerson(it.id, it.name) }
    }

    /** Takes a person off the list, only when no entry refers to them: otherwise their history would lose its name. */
    fun remove(id: String) = db.transaction {
        require(q.personUsage(id).executeAsOne() == 0L) { "This person has lent or borrowed entries, so they stay on the list." }
        q.removePerson(id)
    }

    /** Everyone on the list with what they owe or are owed in [currency]: those with the largest balance first, settled-up people after, then by name. */
    fun balances(currency: String): List<LoanBalance> {
        val by = q.loanBalances(currency).executeAsList().associateBy { it.person_id }
        val shared = q.sharesOwed(currency).executeAsList().associateBy { it.person_id } // bills shared with them: their part is owed to you
        val paidForYou = q.friendPaidOwed(currency).executeAsList().associateBy { it.person_id } // bills they paid: your part of it is owed to them
        return list().map { p ->
            val b = by[p.id]; val s = shared[p.id]; val f = paidForYou[p.id]
            LoanBalance(p, (b?.balance ?: 0L) + (s?.owed ?: 0L) - (f?.owed ?: 0L), ((b?.n ?: 0L) + (s?.n ?: 0L) + (f?.n ?: 0L)).toInt(), maxOf(b?.last_at ?: 0L, s?.last_at ?: 0L, f?.last_at ?: 0L))
        }
            .sortedWith(compareByDescending<LoanBalance> { kotlin.math.abs(it.minor) }.thenBy { it.person.name.lowercase() })
    }

    private fun normalize(name: String) = name.trim().replace(Regex("\\s+"), " ")
    private fun newId(): String = Random.nextBytes(8).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    companion object { const val MAX_NAME = 60 }
}
