package app.expenses.core.storage

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.expenses.core.domain.sync.HlcClock
import app.expenses.core.storage.db.ExpensesDb
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SavedSearchStoreTest {
    private val db = ExpensesDb(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { ExpensesDb.Schema.create(it) })
    private val store = SavedSearchStore(db, HlcClock("n")) { 1L }
    private fun s(id: String, name: String, text: String = "uber") = SavedSearch(id, name, text, "100", "", "Transport", "EXPENSE", "LAST_30_DAYS", "Work")

    @Test
    fun aSearchIsKeptWithEveryConditionAndListedByName() {
        store.save(s("b", "Cabs")); store.save(s("a", "airport", "airport"))
        assertEquals(listOf("airport", "Cabs"), store.list().map { it.name }, "alphabetical, ignoring case")
        assertEquals(s("b", "Cabs"), store.list().last(), "every condition survives")
    }

    @Test
    fun namesAreTidiedAndUniqueIgnoringCaseAndEditingKeepsTheSameId() {
        store.save(s("a", "  Cab   rides "))
        assertEquals("Cab rides", store.list().single().name)
        assertEquals("You already have a saved search called \"Cab rides\".", assertFailsWith<IllegalArgumentException> { store.save(s("b", "cab RIDES")) }.message)
        store.save(s("a", "cab rides", "ola")) // the same search renamed in another case and changed: fine
        assertEquals(1, store.list().size); assertEquals("ola", store.list().single().text)
        assertEquals("Give the search a name.", assertFailsWith<IllegalArgumentException> { store.save(s("c", "  ")) }.message)
        assertTrue(assertFailsWith<IllegalArgumentException> { store.save(s("c", "x".repeat(41))) }.message!!.contains("40"))
    }

    @Test
    fun aSearchWithNothingInItIsRefusedAndDeletingRemovesItAndIsLogged() {
        assertEquals("Type something to search for, or choose a filter, before saving.", assertFailsWith<IllegalArgumentException> { store.save(SavedSearch("e", "Empty")) }.message)
        store.save(s("a", "Cabs")); store.delete("a"); store.delete("a")
        assertEquals(emptyList(), store.list())
        val ops = db.schemaQueries.opsSince("", 1000).executeAsList().filter { it.entity == "saved_search" }.map { it.field_ to it.value_ }
        assertTrue("name" to "Cabs" in ops && "deleted" to "1" in ops, "$ops")
        store.save(s("n", "Cabs")) // the name is free again after a delete
    }

    @Test
    fun chosenDatesAndAnAccountAreKeptWithEitherDateLeftOpenAndSurviveABackup() {
        store.save(SavedSearch("d1", "October", fromDay = 20_362, toDay = 20_376, accountId = "cash"))
        store.save(SavedSearch("d2", "Since", fromDay = 20_362)); store.save(SavedSearch("d3", "Until", toDay = 20_376)); store.save(SavedSearch("d4", "Cash only", accountId = "bank"))
        assertEquals(SavedSearch("d1", "October", fromDay = 20_362, toDay = 20_376, accountId = "cash"), store.list().first { it.id == "d1" })
        assertEquals(listOf(20_362L to null, null to 20_376L), listOf("d2", "d3").map { id -> store.list().first { it.id == id }.let { it.fromDay to it.toDay } }, "either end may be open")
        val clock = HlcClock("n"); val ledger = LedgerStore(db, clock) { 1L }
        val backup = BackupStore(db, clock, { 1L }, ledger, TemplateStore(db, clock) { 1L }, RecurringStore(db, clock, { 1L }, ledger))
        val data = BackupFile.decode(BackupFile.encode(backup.export(), 1L)).second
        val fresh = ExpensesDb(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { ExpensesDb.Schema.create(it) })
        val fl = LedgerStore(fresh, clock) { 1L }
        BackupStore(fresh, clock, { 1L }, fl, TemplateStore(fresh, clock) { 1L }, RecurringStore(fresh, clock, { 1L }, fl)).restore(data)
        assertEquals(store.list(), SavedSearchStore(fresh, clock) { 1L }.list())
    }

    @Test
    fun aBackupMadeBeforeDatesAndAccountsExistedStillRestores() {
        val old = """{"savedSearches":[{"id":"o","name":"Old","text":"uber","minRupees":"100","kind":"EXPENSE","range":"LAST_30_DAYS"}]}"""
        val data = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(BackupData.serializer(), old)
        val clock = HlcClock("n"); val ledger = LedgerStore(db, clock) { 1L }
        BackupStore(db, clock, { 1L }, ledger, TemplateStore(db, clock) { 1L }, RecurringStore(db, clock, { 1L }, ledger)).restore(data)
        assertEquals(SavedSearch("o", "Old", "uber", "100", "", null, "EXPENSE", "LAST_30_DAYS", null), store.list().single())
    }

    @Test
    fun aBackupCarriesSavedSearchesAndRestoringTwiceAddsNothing() {
        store.save(s("a", "Cabs")); store.save(SavedSearch("b", "Big", minRupees = "5000"))
        val clock = HlcClock("n"); val ledger = LedgerStore(db, clock) { 1L }
        val backup = BackupStore(db, clock, { 1L }, ledger, TemplateStore(db, clock) { 1L }, RecurringStore(db, clock, { 1L }, ledger))
        val data = BackupFile.decode(BackupFile.encode(backup.export(), 1L)).second
        assertEquals(2, data.savedSearches.size)
        val fresh = ExpensesDb(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { ExpensesDb.Schema.create(it) })
        val fl = LedgerStore(fresh, clock) { 1L }
        val fb = BackupStore(fresh, clock, { 1L }, fl, TemplateStore(fresh, clock) { 1L }, RecurringStore(fresh, clock, { 1L }, fl))
        fb.restore(data); fb.restore(data)
        assertEquals(store.list(), SavedSearchStore(fresh, clock) { 1L }.list())
    }

    /** Slice 143: a phone from before `kind_detail` keeps its searches through the upgrade, and can then keep a search of refunds. */
    @Test
    fun searchesSavedBeforeKindDetailExistedStillLoadAfterTheUpgrade() {
        val d = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { ExpensesDb.Schema.create(it) }
        d.execute(null, "ALTER TABLE saved_search DROP COLUMN kind_detail", 0)
        d.execute(null, "INSERT INTO saved_search(id, name, text, min_rupees, max_rupees, category_id, kind, range_kind, tag, from_day, to_day, account_id, deleted) VALUES ('o', 'Cabs', 'uber', '', '', NULL, 'EXPENSE', 'THIS_YEAR', NULL, NULL, NULL, NULL, 0)", 0)
        SchemaUpgrade.ensureLatest(d)
        val old = SavedSearchStore(ExpensesDb(d), HlcClock("n")) { 1L }
        assertEquals(SavedSearch("o", "Cabs", "uber", kind = "EXPENSE", range = "THIS_YEAR"), old.list().single())
        old.save(SavedSearch("r", "Returns", kind = "REFUND"))
        assertEquals(listOf("EXPENSE", "REFUND"), old.list().map { it.kind })
    }

    /** Slice 143: Transfers and Refunds are kept where an older app does not look (`kind_detail`), with `kind` ANY there and in the backup, and come back as they were. */
    @Test
    fun aSearchOfTransfersOrRefundsComesBackAsItWasAndAnOlderAppReadsAKindItKnows() {
        store.save(SavedSearch("t", "Moves", kind = "TRANSFER")); store.save(SavedSearch("r", "Refunds", kind = "REFUND", text = "amazon")); store.save(s("e", "Cabs"))
        assertEquals(listOf("EXPENSE", "TRANSFER", "REFUND"), listOf("e", "t", "r").map { id -> store.list().single { it.id == id }.kind })
        val rows = db.schemaQueries.liveSavedSearches().executeAsList().associateBy { it.id }
        assertEquals("ANY" to "TRANSFER", rows.getValue("t").kind to rows.getValue("t").kind_detail, "the kind an older app reads is ANY")
        assertEquals("EXPENSE" to null, rows.getValue("e").kind to rows.getValue("e").kind_detail)
        val clock = HlcClock("n"); val ledger = LedgerStore(db, clock) { 1L }
        val data = BackupFile.decode(BackupFile.encode(BackupStore(db, clock, { 1L }, ledger, TemplateStore(db, clock) { 1L }, RecurringStore(db, clock, { 1L }, ledger)).export(), 1L)).second
        assertEquals("ANY" to "TRANSFER", data.savedSearches.single { it.id == "t" }.let { it.kind to it.kindDetail }, "a backup too: an older app ignores kindDetail and reads ANY")
        val fresh = ExpensesDb(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { ExpensesDb.Schema.create(it) })
        val fl = LedgerStore(fresh, clock) { 1L }
        BackupStore(fresh, clock, { 1L }, fl, TemplateStore(fresh, clock) { 1L }, RecurringStore(fresh, clock, { 1L }, fl)).restore(data)
        assertEquals(store.list(), SavedSearchStore(fresh, clock) { 1L }.list())
    }
}
