package app.expenses.core.storage

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.expenses.core.storage.db.ExpensesDb
import java.io.File
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Slice 163: a database made by 0.18.0 (its CREATE statements are `schema-0.18.0.sql`, taken from main's schema snapshot) gets the index of the bank-reference lookup
 * (`entry_ref_nocase`) when it is opened, keeps every row it had, and the lookup To review runs twice for every waiting text (`entriesWithReference`) reads that index
 * instead of the whole ledger. Rows, references and amounts are invented.
 */
class SchemaFrom0180Test {
    private val statements = checkNotNull(javaClass.classLoader.getResourceAsStream("schema-0.18.0.sql")).readBytes().decodeToString().split("-- @@").drop(1).map { it.trim() }.filter { it.isNotEmpty() }

    private fun baseline(): File = File.createTempFile("expenses-0180", ".db").also { f ->
        f.deleteOnExit()
        DriverManager.getConnection("jdbc:sqlite:${f.path}").use { c -> c.createStatement().use { st -> statements.forEach { st.execute(it) } } }
    }

    private fun names(f: File, type: String): List<String> = DriverManager.getConnection("jdbc:sqlite:${f.path}").use { c ->
        c.createStatement().use { st -> st.executeQuery("SELECT name FROM sqlite_master WHERE type = '$type' AND name NOT LIKE 'sqlite_%' ORDER BY name").use { rs -> buildList { while (rs.next()) add(rs.getString(1)) } } }
    }

    /** The plan SQLite makes for the lookup exactly as `Schema.sq` words it, with the reference bound as the app binds it. */
    private fun planOfTheReferenceLookup(f: File): String = DriverManager.getConnection("jdbc:sqlite:${f.path}").use { c ->
        c.prepareStatement("EXPLAIN QUERY PLAN SELECT id, occurred_at, source_ref, merchant, amount_minor, kind FROM entry WHERE deleted = 0 AND source_ref = ? COLLATE NOCASE").use { st ->
            st.setString(1, "628374650005")
            st.executeQuery().use { rs -> buildList { while (rs.next()) add(rs.getString("detail")) }.joinToString(" | ") }
        }
    }

    @Test
    fun a0180DatabaseGetsTheReferenceIndexOnOpenWithItsRowsIntactAndTheLookupUsesIt() {
        val f = baseline()
        assertTrue("entry_ref_nocase" !in names(f, "index"), "0.18.0 had no such index")
        assertTrue(planOfTheReferenceLookup(f).startsWith("SCAN"), "on 0.18.0 the lookup read the whole table: ${planOfTheReferenceLookup(f)}")
        DriverManager.getConnection("jdbc:sqlite:${f.path}").use { c ->
            c.createStatement().use { st ->
                st.execute("INSERT INTO currency(code, digits) VALUES ('INR', 2)")
                st.execute("INSERT INTO account(id, name, type, currency, deleted, opening_minor, archived) VALUES ('main', 'Main', 'BANK', 'INR', 0, 0, 0)")
                st.execute("INSERT INTO entry(id, kind, occurred_at, account_id, amount_minor, currency, merchant, source, source_ref, deleted) VALUES ('e1', 'EXPENSE', 5000, 'main', 10500, 'INR', 'Shop', 'sms', 'UTR628374650005', 0)")
                st.execute("INSERT INTO entry(id, kind, occurred_at, account_id, amount_minor, currency, merchant, source, source_ref, deleted) VALUES ('e2', 'EXPENSE', 6000, 'main', 10500, 'INR', 'Shop', 'sms', 'utr628374650005/reversal', 0)")
                st.execute("INSERT INTO entry(id, kind, occurred_at, account_id, amount_minor, currency, merchant, source, source_ref, deleted) VALUES ('e3', 'EXPENSE', 7000, 'main', 900, 'INR', 'Cafe', 'manual', NULL, 0)")
                st.execute("INSERT INTO entry(id, kind, occurred_at, account_id, amount_minor, currency, merchant, source, source_ref, deleted) VALUES ('e4', 'EXPENSE', 8000, 'main', 10500, 'INR', 'Gone', 'email', 'utr628374650005', 1)")
            }
        }
        val before = names(f, "table") to names(f, "trigger")
        val driver = JdbcSqliteDriver("jdbc:sqlite:${f.path}")
        SchemaUpgrade.ensureLatest(driver); SchemaUpgrade.ensureLatest(driver)
        val q = ExpensesDb(driver).schemaQueries
        assertTrue("entry_ref_nocase" in names(f, "index"), "the open adds the index")
        assertEquals(before, names(f, "table") to names(f, "trigger"), "nothing else is added or taken away")
        assertEquals(3, q.entryCount().executeAsOne().toInt(), "the three live entries are still there")
        assertEquals(listOf("Cafe", "Shop", "Shop"), q.recentEntries(10).executeAsList().map { it.merchant }.sortedBy { it }, "with their merchants")
        assertEquals(10500L, q.entryById("e1").executeAsOne().amount_minor)
        assertEquals(listOf("e1"), q.entriesWithReference("utr628374650005").executeAsList().map { it.id }, "found whatever the case, the deleted entry not")
        assertEquals(listOf("e2"), q.entriesWithReference("UTR628374650005/REVERSAL").executeAsList().map { it.id })
        val plan = planOfTheReferenceLookup(f)
        assertTrue(plan.startsWith("SEARCH") && "entry_ref_nocase" in plan, "the lookup reads the index: $plan")
        driver.close()
    }

    @Test
    fun aNewDatabaseHasTheIndexAndTheLookupUsesIt() {
        val f = File.createTempFile("expenses-now", ".db").also { it.deleteOnExit() }
        JdbcSqliteDriver("jdbc:sqlite:${f.path}").also { ExpensesDb.Schema.create(it) }.close()
        val plan = planOfTheReferenceLookup(f)
        assertTrue(plan.startsWith("SEARCH") && "entry_ref_nocase" in plan, "a fresh database reads the index too: $plan")
    }
}
