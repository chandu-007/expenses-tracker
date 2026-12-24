package app.expenses.core.storage

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.expenses.core.storage.db.ExpensesDb
import java.io.File
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Release 0.21 (Slice 181): a database made by 0.20.0 (its CREATE statements are `schema-0.20.0.sql`, from main's schema snapshot at 32271677) gets the person's UPI ID and due day on open,
 * empty, keeps every row, and the balances with people are what they were. Names and amounts are invented.
 */
class SchemaFrom0200Test {
    private val statements = checkNotNull(javaClass.classLoader.getResourceAsStream("schema-0.20.0.sql")).readBytes().decodeToString().split("-- @@").drop(1).map { it.trim() }.filter { it.isNotEmpty() }

    private fun columns(f: File, table: String): List<String> = DriverManager.getConnection("jdbc:sqlite:${f.path}").use { c ->
        c.createStatement().use { st -> st.executeQuery("PRAGMA table_info($table)").use { rs -> buildList { while (rs.next()) add(rs.getString("name")) } } }
    }

    @Test
    fun a0200DatabaseGetsTheTwoPersonColumnsEmptyWithItsPeopleAndBalancesIntact() {
        val f = File.createTempFile("expenses-0200", ".db").also { it.deleteOnExit() }
        DriverManager.getConnection("jdbc:sqlite:${f.path}").use { c ->
            c.createStatement().use { st ->
                statements.forEach { st.execute(it) }
                st.execute("INSERT INTO currency(code, digits) VALUES ('INR', 2)")
                st.execute("INSERT INTO account(id, name, type, currency, deleted, opening_minor, archived) VALUES ('main', 'Main', 'BANK', 'INR', 0, 0, 0)")
                st.execute("INSERT INTO person(id, name, deleted) VALUES ('p1', 'Priya', 0)")
                st.execute("INSERT INTO person(id, name, deleted) VALUES ('p2', 'Arjun', 0)")
                st.execute("INSERT INTO entry(id, kind, occurred_at, account_id, amount_minor, currency, person_id, direction, deleted) VALUES ('l1', 'SETTLEMENT', 5000, 'main', 50000, 'INR', 'p1', 'PAID_TO_PERSON', 0)")
                st.execute("INSERT INTO entry(id, kind, occurred_at, account_id, amount_minor, currency, person_id, direction, deleted) VALUES ('l2', 'SETTLEMENT', 6000, 'main', 20000, 'INR', 'p1', 'RECEIVED_FROM_PERSON', 0)")
                st.execute("INSERT INTO entry(id, kind, occurred_at, account_id, amount_minor, currency, merchant, deleted) VALUES ('s1', 'EXPENSE', 7000, 'main', 90000, 'INR', 'Dinner', 0)")
                st.execute("INSERT INTO entry_share(entry_id, position, person_id, amount_minor) VALUES ('s1', 0, NULL, 30000)")
                st.execute("INSERT INTO entry_share(entry_id, position, person_id, amount_minor) VALUES ('s1', 1, 'p2', 30000)")
                st.execute("INSERT INTO entry_share(entry_id, position, person_id, amount_minor) VALUES ('s1', 2, 'p1', 30000)")
                st.execute("INSERT INTO entry(id, kind, occurred_at, account_id, amount_minor, currency, person_id, deleted) VALUES ('f1', 'FRIEND_PAID', 8000, NULL, 12500, 'INR', 'p2', 0)")
            }
        }
        assertEquals(listOf("id", "name", "deleted"), columns(f, "person"))
        val driver = JdbcSqliteDriver("jdbc:sqlite:${f.path}")
        SchemaUpgrade.ensureLatest(driver); SchemaUpgrade.ensureLatest(driver)
        assertEquals(listOf("id", "name", "deleted", "upi_id", "due_day"), columns(f, "person"), "the two columns are added once, at the end")
        val plan = DriverManager.getConnection("jdbc:sqlite:${f.path}").use { c -> c.createStatement().use { st -> st.executeQuery("EXPLAIN QUERY PLAN SELECT SUM(amount_minor) FROM entry WHERE kind = 'FRIEND_PAID' AND deleted = 0 AND currency = 'INR' AND person_id = 'p2'").use { rs -> buildList { while (rs.next()) add(rs.getString("detail")) }.joinToString(" | ") } } }
        assertTrue("entry_friend_paid" in plan, "one person's friend-paid bills are found through the new index: $plan")
        val people = PeopleStore(ExpensesDb(driver))
        assertEquals(listOf("Arjun", "Priya"), people.list().map { it.name })
        assertTrue(people.list().all { it.upiId == null && it.dueDay == null }, "empty for every person")
        val balances = people.balances("INR").associate { it.person.name to it.minor }
        assertEquals(mapOf("Priya" to 60000L, "Arjun" to 17500L), balances, "300 lent less 200 back plus a 300 share; a 300 share less 125 they paid")
        assertEquals(60000L, people.balanceOf("p1", "INR")); assertEquals(17500L, people.balanceOf("p2", "INR"))
        assertNull(people.get("p1")!!.upiId)
        driver.close()
    }
}
