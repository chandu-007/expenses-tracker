package app.expenses

import android.content.Intent
import android.util.Log
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.sqldelight.db.QueryResult
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.CategoryId
import app.expenses.core.domain.ledger.CategorySplit
import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.Expense
import app.expenses.core.storage.EntryDetails
import app.expenses.core.storage.ftsPhrase
import app.expenses.core.storage.searchFiltered
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertTrue

/**
 * Slice 139 follow-up: what "At <merchant> this year" costs on the full 100,000-entry ledger (the debug build's own seed: `LedgerViewModel.seed(100_000, full = true)`, every row is "Merchant N" with
 * "seed note N", so the word "merchant" is in ALL of them: the worst case for the full-text path), whether it uses the index and not a scan (EXPLAIN QUERY PLAN), and whether it holds up a save
 * (the query runs inside the one write lock, so a save that arrives meanwhile waits for it). Prints `PERF` lines; read them with `adb logcat -d -s PERF`. Run on the API 26 emulator, one pinned AVD.
 */
@RunWith(AndroidJUnit4::class)
class YearLinePerfTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private val inr = Currency.INR

    @After fun cleanUp() { scenario?.close(); runBlocking { container.startFresh() } }

    private fun vm(): LedgerViewModel { var v: LedgerViewModel? = null; scenario!!.onActivity { v = ViewModelProvider(it)[LedgerViewModel::class.java] }; return v!! }
    private fun perf(s: String) = Log.w("PERF", s)
    private fun rows() = runBlocking { container.write { ok -> ok.db.schemaQueries.recentEntries(1).executeAsList().size; ok.driver.executeQuery(null, "SELECT COUNT(*) FROM entry", { c -> c.next(); QueryResult.Value(c.getLong(0)!!) }, 0).value } }!!

    private fun median(runs: Int = 9, f: () -> Unit): Pair<Double, Double> {
        f()
        val s = DoubleArray(runs) { val t = System.nanoTime(); f(); (System.nanoTime() - t) / 1e6 }.sorted()
        return s[runs / 2] to s.last()
    }

    private fun plan(sql: String): List<String> = runBlocking {
        container.write { ok -> ok.driver.executeQuery(null, "EXPLAIN QUERY PLAN $sql", { c -> val l = ArrayList<String>(); while (c.next().value) l += c.getString(3)!!; QueryResult.Value(l) }, 0).value }
    }!!

    private fun save(i: Int) = runBlocking {
        container.write { ok -> ok.store.save(Expense(EntryId("perf$i"), System.currentTimeMillis(), AccountId("cash"), Money(12_000, inr), listOf(CategorySplit(CategoryId("Food"), Money(12_000, inr)))), EntryDetails(merchant = "Contention $i")) }
    }

    @Test
    fun theYearLineOnAHundredThousandEntriesIsFastUsesTheIndexAndDoesNotHoldUpASave() {
        runBlocking { container.startFresh() }
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java))
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        vm().seed(100_000, true)
        val t0 = System.currentTimeMillis()
        while (rows() < 100_000L) { Thread.sleep(2_000); check(System.currentTimeMillis() - t0 < 900_000) { "the seed did not finish" } }
        Thread.sleep(8_000) // the refresh that follows the seed
        perf("year line: seeded ${rows()} entries in ${(System.currentTimeMillis() - t0) / 1000} s")
        // the seed names every entry "Merchant N", so the words are in all of them: make the ledger look like a person's too, a merchant in 11% of the entries and another in 1%
        runBlocking { container.write { ok -> ok.driver.execute(null, "UPDATE entry SET merchant = 'Swiggy Food' WHERE seq % 9 = 0", 0); ok.driver.execute(null, "UPDATE entry SET merchant = 'Rapido Ride' WHERE seq % 100 = 1", 0) } }
        Thread.sleep(3_000)
        val vm = vm()

        // time per call through the real path (full-text lookup, the same rows and the same sums as Activity's "See all")
        for (label in listOf("Swiggy Food", "Rapido Ride", "Nowhere Special", "Merchant 7", "Merchant 123", "Merchant", "seed note 5")) {
            var visits = 0
            val (p50, worst) = median { visits = runBlocking { vm.merchantYear(label) }?.visits ?: -1 }
            perf("year line '$label' (this year): $visits visits (-1: the line says nothing), p50 %.1f ms, worst %.1f ms".format(p50, worst))
        }

        // where the time goes: the full-text search itself, the match count, and the rest of the real path (categories, aliases, a row's worth of text for each result)
        val year0 = java.time.LocalDate.now().withDayOfYear(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val year1 = java.time.LocalDate.now().withDayOfYear(1).plusYears(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        for (label in listOf("Merchant 7", "Merchant 123", "Merchant")) {
            val q = app.expenses.core.storage.SearchQuery(text = label, kind = "EXPENSE", fromMillis = year0, untilMillis = year1)
            val (raw, _) = median { runBlocking { container.write { ok -> ok.db.searchFiltered(q, 101) } } }
            val (withAliases, _) = median { runBlocking { container.write { ok -> ok.db.searchFiltered(q, ok.captureRules.aliases(), 101) } } }
            val fts = app.expenses.core.storage.ftsQuery(label)!!
            val (count, _) = median { runBlocking { container.write { ok -> ok.db.schemaQueries.countMatches(fts, 2_001).executeAsOne() } } }
            val (cats, _) = median { runBlocking { container.write { ok -> ok.categories.list().size } } }
            perf("year line parts '$label': searchFiltered %.1f ms, with aliases %.1f ms, countMatches(2001) %.1f ms, categories.list %.1f ms".format(raw, withAliases, count, cats))
        }

        // what the query is made of: the plans the two statements get (the one for a word in more than 2,000 rows walks the date index newest first, the other starts from the full-text match)
        val fts = ftsPhrase("merchant").replace("'", "''")
        val common = "SELECT * FROM entry INDEXED BY entry_time WHERE deleted = 0 AND seq IN (SELECT rowid FROM entry_fts WHERE entry_fts MATCH '$fts') AND kind = 'EXPENSE' AND occurred_at >= 1767225600000 AND occurred_at < 1798761600000 ORDER BY occurred_at DESC, seq DESC LIMIT 101"
        val rare = "SELECT * FROM entry WHERE deleted = 0 AND seq IN (SELECT rowid FROM entry_fts WHERE entry_fts MATCH '$fts') AND kind = 'EXPENSE' AND occurred_at >= 1767225600000 AND occurred_at < 1798761600000 ORDER BY occurred_at DESC, seq DESC LIMIT 101"
        plan(common).forEach { perf("PLAN walk: $it") }
        plan(rare).forEach { perf("PLAN match-first: $it") }

        // does it hold up a save? the saves wait for the write lock: a save alone, and a save asked 2 ms after a year line started
        val alone = DoubleArray(20) { i -> val t = System.nanoTime(); save(i); (System.nanoTime() - t) / 1e6 }.sorted()
        perf("save alone: p50 %.1f ms, p95 %.1f ms, worst %.1f ms".format(alone[10], alone[18], alone.last()))
        val behind = DoubleArray(20) { i ->
            val yl = kotlinx.coroutines.GlobalScope.async(Dispatchers.IO) { vm.merchantYear(if (i % 2 == 0) "Swiggy Food" else "Rapido Ride") }
            runBlocking { delay(2) }
            val t = System.nanoTime(); save(100 + i); val ms = (System.nanoTime() - t) / 1e6
            runBlocking { yl.await() }
            ms
        }.sorted()
        perf("save asked while a year line runs: p50 %.1f ms, p95 %.1f ms, worst %.1f ms".format(behind[10], behind[18], behind.last()))
        assertTrue(behind[10] < 150.0, "a save behind a year line took ${behind[10]} ms at the median")
    }
}
