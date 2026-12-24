package app.expenses.core.storage

import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.TagRules
import app.expenses.core.domain.ledger.Account
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.AccountType
import app.expenses.core.domain.ledger.CategoryId
import app.expenses.core.domain.ledger.CategorySplit
import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.Expense
import app.expenses.core.domain.ledger.FriendPaid
import app.expenses.core.domain.ledger.Income
import app.expenses.core.domain.ledger.Ledger
import app.expenses.core.domain.ledger.PersonId
import app.expenses.core.domain.ledger.Refund
import app.expenses.core.domain.ledger.Share
import app.expenses.core.domain.ledger.SpendBasis
import app.expenses.core.domain.ledger.SpendLine
import app.expenses.core.domain.ledger.SpendLines
import app.expenses.core.domain.sync.HlcClock
import app.expenses.core.storage.db.ExpensesDb
import app.expenses.core.domain.ledger.Entry as DomainEntry
import app.expenses.core.storage.db.Entry as EntryRow

/**
 * Saves ledger entries to the database and reads them back.
 *
 * Every write runs in one transaction and is validated by the same [Ledger] rules the app uses in memory,
 * so the database can never hold an entry the ledger would reject. Alongside each entry it keeps the
 * per-category spend lines (from [SpendLines]) that SQL reports read, and it appends one sync-log
 * operation per changed field, stamped by [clock].
 *
 * Not thread-safe: use one instance from one writer at a time.
 */
class LedgerStore(
    private val db: ExpensesDb,
    private val clock: HlcClock,
    private val nowMillis: () -> Long,
) {
    private val q get() = db.schemaQueries
    private val digits = HashMap<String, Int>().apply { q.selectCurrencies().executeAsList().forEach { put(it.code, it.digits.toInt()) } }

    /** Which entries another entry took the place of (type changes). Brought back to life, an entry loses its record: see [restore]. */
    val replaced = ReplacedEntries(db, clock, nowMillis)

    /**
     * The calendar the days of a trip are read in: the phone's current zone. A test sets it to check a zone, or the edge between two days.
     */
    var zone: () -> kotlinx.datetime.TimeZone = { kotlinx.datetime.TimeZone.currentSystemDefault() }

    /** The trips of Travel mode, and the check [save] makes when it creates an entry with [EntryDetails.tripTag]. */
    val trips = TripStore(db, clock, nowMillis) { zone() }

    // ---- accounts ----

    fun saveAccount(account: Account) {
        db.transaction {
            require(account.id.value.isNotEmpty()) { "Account id must not be empty" }
            ensureCurrency(account.currency)
            val before = q.accountById(account.id.value).executeAsOneOrNull()
            require(before == null || before.currency == account.currency.code) { "The currency of an account cannot be changed." }
            q.insertAccount(account.id.value, account.name, account.type.name, account.currency.code, account.openingMinor, if (account.archived) 1L else 0L)
            val beforeFields = before?.let { mapOf("name" to it.name, "type" to it.type, "currency" to it.currency, "opening_minor" to it.opening_minor.toString(), "archived" to it.archived.toString()) }
            logChanges("account", account.id.value, beforeFields, mapOf(
                "name" to account.name, "type" to account.type.name, "currency" to account.currency.code,
                "opening_minor" to account.openingMinor.toString(), "archived" to (if (account.archived) "1" else "0"),
            ))
        }
    }

    /** Removes an account nothing refers to. Throws [IllegalArgumentException] if anything does (use archiving for those), and when it is the last one. */
    fun deleteAccount(id: AccountId) {
        db.transaction {
            val row = q.accountById(id.value).executeAsOneOrNull()
            require(row != null && row.deleted == 0L) { "That account no longer exists." }
            require(q.accountUsage(id.value).executeAsOne() == 0L) { "This account has entries, so it can be archived but not deleted." }
            require(q.selectAccounts().executeAsList().count { it.archived == 0L && it.id != id.value } > 0) { "Keep at least one active account." }
            q.softDeleteAccount(id.value)
            q.insertOp(clock.now(nowMillis()).encode(), "account", id.value, "deleted", "1")
        }
    }

    /** Every account's balance, from SQL. Equal to [Ledger.balances] for the same data. */
    fun balances(): Map<AccountId, Money> {
        val accounts = q.selectAccounts().executeAsList().associateBy { it.id }
        return q.accountBalances().executeAsList().associate { AccountId(it.id) to Money(((it.balance as Any?) as? Number)?.toLong() ?: 0L, currency(accounts.getValue(it.id).currency)) }
    }

    /** How many entries, quick entries and repeating expenses refer to the account. */
    fun accountUsage(id: AccountId): Long = q.accountUsage(id.value).executeAsOne()

    /** The tags of an entry, alphabetical. */
    fun tagsOf(id: EntryId): List<String> = q.tagsOf(id.value).executeAsList()

    /** Tags on live entries with how many entries use each, most used first. */
    fun tagsInUse(limit: Long = 200): List<Pair<String, Long>> {
        // Counted over every tag row, less the (few) tags on deleted entries; most used first, ties by name ignoring case.
        val deleted = q.tagCountsDeleted().executeAsList().associate { it.tag.lowercase() to it.uses }
        return q.tagCountsAll().executeAsList().asSequence()
            .map { it.tag to it.uses - (deleted[it.tag.lowercase()] ?: 0L) }
            .filter { it.second > 0 }
            .sortedWith(compareBy<Pair<String, Long>>({ -it.second }, { it.first.lowercase() }))
            .take(limit.toInt()).toList()
    }

    /** What [addTag] did. */
    enum class TagAdd { ADDED, ALREADY, FULL, GONE }

    /**
     * Adds one tag to an entry that already exists, without an edit of anything else (the history shows it as a change of tags). [GONE] when the entry is not there, is deleted or, with [expenseOnly], is not an
     * expense; [ALREADY] when it has the tag (ignoring case); [FULL] when it already holds the most tags an entry may. Call inside [atomically] when doing several.
     */
    fun addTag(id: EntryId, tag: String, expenseOnly: Boolean = false): TagAdd {
        val n = TagRules.normalize(tag) ?: return TagAdd.GONE
        val row = q.entryById(id.value).executeAsOneOrNull()
        if (row == null || row.deleted == 1L || expenseOnly && row.kind != "EXPENSE") return TagAdd.GONE
        val before = q.tagsOf(id.value).executeAsList()
        if (before.any { it.equals(n, ignoreCase = true) }) return TagAdd.ALREADY
        if (before.size >= TagRules.MAX_PER_ENTRY) return TagAdd.FULL
        q.insertTag(id.value, q.tagSpelling(n).executeAsOneOrNull() ?: n)
        logChanges("entry", id.value, mapOf("tags" to TagRules.joined(before).ifEmpty { null }), mapOf("tags" to TagRules.joined(q.tagsOf(id.value).executeAsList()).ifEmpty { null }))
        return TagAdd.ADDED
    }

    /** Takes one tag (ignoring case) off an entry, logged like [addTag]. False when the entry did not have it. */
    fun removeTag(id: EntryId, tag: String): Boolean {
        val before = q.tagsOf(id.value).executeAsList()
        val held = before.firstOrNull { it.equals(tag, ignoreCase = true) } ?: return false
        q.deleteTag(id.value, held)
        logChanges("entry", id.value, mapOf("tags" to TagRules.joined(before).ifEmpty { null }), mapOf("tags" to TagRules.joined(q.tagsOf(id.value).executeAsList()).ifEmpty { null }))
        return true
    }

    /** Runs [block] as one all-or-nothing change: if anything in it throws, none of it is kept. */
    fun <T> atomically(block: () -> T): T = db.transactionWithResult { block() }

    // ---- entries ----

    /** Adds or edits an entry. Throws [IllegalArgumentException], leaving the database unchanged, if it breaks a ledger rule. */
    fun save(requested: DomainEntry, details: EntryDetails = EntryDetails()) {
        db.transaction {
            val entry = redirectMergedCategories(requested)
            EntryMapping.currencies(entry).forEach(::ensureCurrency)
            val cols = EntryMapping.columns(entry)
            val before = q.entryById(cols.id).executeAsOneOrNull()
            require(before == null || before.deleted == 0L) { "This entry was deleted. Restore it before editing it." }
            require(before == null || before.kind == cols.kind) { "The type of an entry cannot be changed here." }
            validate(entry)
            val beforeShares = before?.let { sharesOf(it) }
            val beforeFields = before?.let { EntryMapping.fields(it, splitsOf(it), beforeShares!!) }
            // the people the entry named before and names now (no extra read: the shares are read for the history anyway)
            val people = (listOfNotNull(before?.person_id, cols.personId) + beforeShares.orEmpty().mapNotNull { it.person?.value } + cols.shares.mapNotNull { it.person?.value }).toSet()
            // Travel mode: only a NEW entry is ever tagged for a trip, by its own date; an edit never re-adds a tag the person took off.
            val tripTag = if (before == null && details.tripTag) tripTagFor(entry) else null

            q.upsertEntryFull(
                cols.id, cols.kind, cols.occurredAt, cols.accountId, cols.counterAccountId, cols.amountMinor, cols.currency,
                cols.categoryId, cols.personId, cols.toAmountMinor, cols.toCurrency, cols.direction, cols.refundsEntry,
                cols.originalAmountMinor, cols.originalCurrency, details.merchant, details.note, details.source, details.sourceRef,
            )
            q.deleteSplits(cols.id)
            cols.splits.forEachIndexed { i, s -> q.insertSplit(cols.id, i.toLong(), s.category.value, s.amount.minorUnits) }
            q.deleteShares(cols.id)
            cols.shares.forEachIndexed { i, s -> q.insertShare(cols.id, i.toLong(), s.person?.value, s.amount.minorUnits) }

            val row = q.entryById(cols.id).executeAsOne()
            val fieldsAfter = LinkedHashMap(EntryMapping.fields(row, splitsOf(row), sharesOf(row)))
            val tagsBefore = q.tagsOf(cols.id).executeAsList()
            if (details.tags != null || tripTag != null) {
                // the trip's tag goes last: an entry that already holds ten tags is left as it is (the person's own tags come first)
                val wanted = TagRules.clean((details.tags ?: tagsBefore) + listOfNotNull(tripTag)).map { q.tagSpelling(it).executeAsOneOrNull() ?: it }
                q.deleteTags(cols.id)
                wanted.forEach { q.insertTag(cols.id, it) }
            }
            val tagsNow = q.tagsOf(cols.id).executeAsList()
            // Logged as one field so history and sync see a tag change like any other. An entry with no tags logs nothing (as for any empty field).
            fieldsAfter["tags"] = TagRules.joined(tagsNow).ifEmpty { null }
            logChanges("entry", cols.id, beforeFields?.plus("tags" to TagRules.joined(tagsBefore).ifEmpty { null }), fieldsAfter)
            rebuildSpendLines(entry)
            clearSettledDues(people)
        }
    }

    /** The people an entry names: the person of a lent, borrowed or friend-paid entry and the friends of a shared bill (only an expense has shares: nothing is read for another kind). */
    private fun peopleOf(row: EntryRow): Set<String> = (listOfNotNull(row.person_id) + if (row.kind == "EXPENSE") q.sharesOf(row.id).executeAsList().mapNotNull { it.person_id } else emptyList()).toSet()

    /**
     * Release 0.21 (plan decision 4): a person's due date belongs to the balance with them, so it goes once that balance is zero. Run in the transaction of each write of an entry that names
     * people: a key lookup per person, and the sums of one person only for someone who has a date. In the ledger's base currency, the one balances are shown in.
     */
    private fun clearSettledDues(people: Set<String>) {
        for (id in people) {
            if (q.personById(id).executeAsOneOrNull()?.due_day == null) continue
            if (q.balanceOfPerson(app.expenses.core.domain.BaseCurrency.current.code, id).executeAsOne() == 0L) q.setPersonDue(null, id)
        }
    }

    /**
     * Sets (or, with null, clears) the bank reference of an entry outside an edit, and logs it like any field change. Only for a reference that moves from one entry to the one that
     * replaces it ([KindChanges]): the unique index on (source, reference) covers deleted entries too, so the two cannot hold it together. No-op when nothing changes.
     */
    fun setSourceRef(id: EntryId, sourceRef: String?) {
        db.transaction {
            val row = q.entryById(id.value).executeAsOneOrNull() ?: throw IllegalArgumentException("That entry is no longer there.")
            if (row.source_ref == sourceRef) return@transaction
            q.setSourceRef(sourceRef, id.value)
            q.insertOp(clock.now(nowMillis()).encode(), "entry", id.value, "source_ref", sourceRef)
        }
    }

    /** Soft-deletes an entry. An expense that still has refunds cannot be deleted; delete its refunds first. */
    fun delete(id: EntryId) {
        db.transaction {
            val row = q.entryById(id.value).executeAsOneOrNull() ?: throw IllegalArgumentException("That entry is no longer there.")
            if (row.deleted == 1L) return@transaction
            require(row.kind != "EXPENSE" || !q.hasLiveRefunds(id.value).executeAsOne()) {
                "This expense has refunds. Delete them first."
            }
            q.softDeleteEntry(id.value)
            q.deleteSpendLines(id.value)
            logChanges("entry", id.value, mapOf("deleted" to "0"), mapOf("deleted" to "1"))
            if (row.kind == "REFUND") rebuildRefundLines(originalOf(row))
            clearSettledDues(peopleOf(row))
        }
    }

    /**
     * Brings back a deleted entry, if it still obeys the ledger rules (for a refund: the expense is live and has room). An entry that was replaced by another (a type change) and is
     * brought back, which is what Undo of the change does, is no longer "replaced": its record goes, so a backup restored later may bring it back again like any live entry.
     */
    fun restore(id: EntryId) {
        db.transaction {
            val row = q.entryById(id.value).executeAsOneOrNull() ?: throw IllegalArgumentException("That entry is no longer there.")
            if (row.deleted == 0L) return@transaction
            val entry = domain(row)
            validate(entry)
            q.restoreEntry(id.value)
            logChanges("entry", id.value, mapOf("deleted" to "1"), mapOf("deleted" to "0"))
            replaced.clear(id.value)
            rebuildSpendLines(entry)
            clearSettledDues(peopleOf(row))
        }
    }

    // ---- reading ----

    /** Rebuilds the whole in-memory [Ledger] from live rows, in the order they were first saved. */
    fun loadLedger(): Ledger {
        var ledger = Ledger.EMPTY
        for (a in q.selectAccounts().executeAsList()) ledger = ledger.addAccount(accountOf(a))
        val splits = q.allSplits().executeAsList().groupBy { it.entry_id }
        val shares = q.allShares().executeAsList().groupBy { it.entry_id }
        val entries = q.liveEntriesInInsertionOrder().executeAsList().map { row ->
            val cur = currency(row.currency)
            EntryMapping.toDomain(
                row,
                splits[row.id].orEmpty().map { CategorySplit(CategoryId(it.category_id), Money(it.amount_minor, cur)) },
                shares[row.id].orEmpty().map { Share(it.person_id?.let(::PersonId), Money(it.amount_minor, cur)) },
                ::currency,
            )
        }
        return ledger.addAll(entries)
    }

    /** Category totals from the stored spend lines. Matches [Ledger.spendByCategory]: zero totals are omitted. */
    fun spendByCategory(
        currency: Currency,
        basis: SpendBasis = SpendBasis.MY_SHARE,
        from: Long = Long.MIN_VALUE,
        until: Long = Long.MAX_VALUE,
    ): Map<CategoryId?, Money> =
        q.spendByCategory(currency.code, from, until).executeAsList()
            .associate { it.category_id?.let(::CategoryId) to ((if (basis == SpendBasis.MY_SHARE) it.mine else it.cash_out) ?: 0L) }
            .filterValues { it != 0L }
            .mapValues { Money(it.value, currency) }

    // ---- internals ----

    /**
     * The tag a NEW entry gets for Travel mode, or null. An expense dated inside a trip that is on gets the trip's tag; a refund gets the trip tag its expense carries (the trip that covered the expense's day,
     * on or off), so the refund shows with the trip in Search as it already does in the reports. Nothing else is tagged: income, transfers, loans and friends' payments never.
     */
    private fun tripTagFor(entry: DomainEntry): String? = when (entry) {
        is Expense -> trips.tripAt(entry.occurredAt)?.tag
        is Refund -> {
            val expense = q.entryById(entry.refundsEntry.value).executeAsOneOrNull()
            val held = if (expense == null) emptyList() else q.tagsOf(expense.id).executeAsList()
            if (held.isEmpty()) null else trips.tripsCovering(expense!!.occurred_at).firstNotNullOfOrNull { t -> held.firstOrNull { it.equals(t.tag, ignoreCase = true) } }
        }
        else -> null
    }

    /** Points any category that was merged into another at its target, so nothing is ever stored against a removed category. */
    private fun redirectMergedCategories(entry: DomainEntry): DomainEntry {
        fun fix(c: CategoryId) = CategoryId(db.resolveCategory(c.value))
        fun fix(splits: List<CategorySplit>) = splits.map { CategorySplit(fix(it.category), it.amount) }
        return when (entry) {
            is Expense -> entry.copy(splits = fix(entry.splits))
            is FriendPaid -> entry.copy(splits = fix(entry.splits))
            is Income -> entry.copy(category = entry.category?.let(::fix))
            else -> entry
        }
    }

    /** Records the decimal places of [c] (and keeps this store's cache in step) so entries and accounts in it can be read back. */
    fun registerCurrency(c: Currency) = ensureCurrency(c)

    private fun ensureCurrency(c: Currency) {
        val known = digits[c.code]
        if (known == null) {
            q.insertCurrency(c.code, c.minorUnitDigits.toLong())
            digits[c.code] = c.minorUnitDigits
        } else {
            require(known == c.minorUnitDigits) { "${c.code} was stored with $known decimal places, not ${c.minorUnitDigits}" }
        }
    }

    private fun currency(code: String) = Currency(code, digits[code] ?: error("Unknown currency $code"))

    private fun accountOf(a: app.expenses.core.storage.db.Account) =
        Account(AccountId(a.id), a.name, AccountType.valueOf(a.type), currency(a.currency), a.opening_minor, a.archived == 1L)

    private fun splitsOf(row: EntryRow): List<CategorySplit> =
        q.splitsOf(row.id).executeAsList().map { CategorySplit(CategoryId(it.category_id), Money(it.amount_minor, currency(row.currency))) }

    private fun sharesOf(row: EntryRow): List<Share> =
        q.sharesOf(row.id).executeAsList().map { Share(it.person_id?.let(::PersonId), Money(it.amount_minor, currency(row.currency))) }

    private fun domain(row: EntryRow): DomainEntry = EntryMapping.toDomain(row, splitsOf(row), sharesOf(row), ::currency)

    private fun originalOf(refundRow: EntryRow): Expense {
        val orig = q.entryById(refundRow.refunds_entry!!).executeAsOneOrNull()
        require(orig != null && orig.deleted == 0L && orig.kind == "EXPENSE") { "Refund must reference an existing expense" }
        return domain(orig) as Expense
    }

    /** Runs the entry through [Ledger] with just the context it depends on (accounts, and refunds of the same expense). */
    private fun validate(entry: DomainEntry) {
        var ledger = Ledger.EMPTY
        for (a in q.selectAccounts().executeAsList()) ledger = ledger.addAccount(accountOf(a))
        when (entry) {
            is Refund -> {
                val original = originalOf(synthetic(entry))
                ledger = ledger.add(original)
                for (r in q.refundsOf(original.id.value).executeAsList()) if (r.id != entry.id.value) ledger = ledger.add(domain(r))
            }
            is Expense -> {
                ledger = ledger.add(entry) // validates the edit against refunds that already exist
                for (r in q.refundsOf(entry.id.value).executeAsList()) ledger = ledger.add(domain(r))
                return
            }
            else -> Unit
        }
        ledger.add(entry)
    }

    /** A refund row that only carries the id of its expense, so [originalOf] can be reused before the refund is stored. */
    private fun synthetic(refund: Refund): EntryRow = EntryRow(
        seq = 0, id = refund.id.value, kind = "REFUND", occurred_at = refund.occurredAt, account_id = refund.account.value,
        counter_account_id = null, amount_minor = refund.amount.minorUnits, currency = refund.amount.currency.code,
        category_id = null, person_id = null, to_amount_minor = null, to_currency = null, direction = null,
        refunds_entry = refund.refundsEntry.value, original_amount_minor = null, original_currency = null,
        merchant = null, note = null, source = "manual", source_ref = null, deleted = 0,
    )

    private fun rebuildSpendLines(entry: DomainEntry) {
        when (entry) {
            is Expense -> {
                writeLines(entry.id.value, entry.occurredAt, entry.amount.currency, SpendLines.of(entry))
                rebuildRefundLines(entry)
            }
            is FriendPaid -> writeLines(entry.id.value, entry.occurredAt, entry.myShare.currency, SpendLines.of(entry))
            is Refund -> rebuildRefundLines(originalOf(synthetic(entry)))
            else -> Unit
        }
    }

    /** Refunds of one expense share its categories, so they are always recomputed together. */
    private fun rebuildRefundLines(expense: Expense) {
        val refunds = q.refundsOf(expense.id.value).executeAsList().map { domain(it) as Refund }
        val lines = SpendLines.ofRefunds(expense, refunds)
        for (r in refunds) writeLines(r.id.value, r.occurredAt, expense.amount.currency, lines.getValue(r.id))
    }

    private fun writeLines(entryId: String, occurredAt: Long, currency: Currency, lines: List<SpendLine>) {
        q.deleteSpendLines(entryId)
        lines.filter { it.mine != 0L || it.cashOut != 0L }.forEachIndexed { i, l ->
            q.insertSpendLine(entryId, i.toLong(), occurredAt, currency.code, l.category?.value, l.mine, l.cashOut)
        }
    }

    /** One sync-log operation per field whose value changed (all non-null fields for a new row). */
    /** One call is one change: every field it logs shares the same wall-clock time (the counter orders them), so the history can show it as one edit. */
    private fun logChanges(entity: String, rowId: String, before: Map<String, String?>?, after: Map<String, String?>) {
        val at = nowMillis()
        for ((field, value) in after) {
            val changed = if (before == null) value != null else before[field] != value
            if (changed) q.insertOp(clock.now(at).encode(), entity, rowId, field, value)
        }
    }

    /** What happened to an entry over time, oldest first: when it was created, edited, deleted and restored, and what each edit changed. */
    fun history(id: EntryId): List<app.expenses.core.domain.Revision> =
        app.expenses.core.domain.EntryHistory.revisions(q.opsOfRow("entry", id.value).executeAsList().map {
            val h = app.expenses.core.domain.sync.Hlc.decode(it.hlc)
            app.expenses.core.domain.LoggedChange(h.wallMillis, it.field_, it.value_)
        })
}
