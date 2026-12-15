package app.expenses

import android.content.Intent
import android.util.Log
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.sqldelight.db.QueryResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertTrue

/**
 * Slice 166 (decision 9, rules 5 and 6): the one read the Categories page adds on its open, the last 90 days' payees per category ([LedgerViewModel.categoryInsideOf]), on the debug seed
 * (`LedgerViewModel.seed(100_000, full = true)`) with 120 bank texts waiting in To review.
 * - Idle: the page's load ([LedgerViewModel.loadCategoryInside]) timed 9 times from the call to its publication, after the write lock went quiet; the WORST under [BUDGET_MS].
 * - With To review's rebuild running: 9 times, a bank text is captured (the list of 121 is rebuilt under the write lock) and the read is asked for at once. The read's own time inside the lock
 *   (worst under [BUDGET_MS]) and the time from the call to its result, which includes the wait behind the rebuild (worst under [WITH_REBUILD_MS], the rebuild's own budget), are both timed.
 * Prints `PERF` lines (`adb logcat -d -s PERF`).
 */
@RunWith(AndroidJUnit4::class)
class CategoryInsidePerfTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    @After fun cleanUp() { scenario?.close(); runBlocking { container.startFresh() } }

    private fun vm(): LedgerViewModel { var v: LedgerViewModel? = null; scenario!!.onActivity { v = ViewModelProvider(it)[LedgerViewModel::class.java] }; return v!! }
    private fun perf(s: String) = Log.w("PERF", s)
    private fun rows() = runBlocking { container.write { ok -> ok.driver.executeQuery(null, "SELECT COUNT(*) FROM entry", { c -> c.next(); QueryResult.Value(c.getLong(0)!!) }, 0).value } }!!
    private fun lockWait(): Double { val t = System.nanoTime(); runBlocking { container.write { } }; return (System.nanoTime() - t) / 1e6 }
    private fun waitIdle() {
        val t0 = System.currentTimeMillis(); var calm = 0
        while (calm < 5) { if (lockWait() < 5.0) calm++ else calm = 0; Thread.sleep(1_000); check(System.currentTimeMillis() - t0 < 300_000) { "the database never went idle" } }
    }

    @Test
    fun theCategoriesPagesPayeeReadStaysWithinBudgetOnTheHundredThousandEntrySeedAlsoWithTheToReviewRebuildRunning() {
        runBlocking { container.startFresh() }
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java))
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        vm().seed(100_000, true)
        val t0 = System.currentTimeMillis()
        while (rows() < 100_000L) { Thread.sleep(2_000); check(System.currentTimeMillis() - t0 < 900_000) { "the seed did not finish" } }
        scenario!!.close(); scenario = null
        Thread.sleep(3_000)
        val now = System.currentTimeMillis()
        val senders = listOf("AX-HDFCBK-S", "AX-ICICIB-S", "AX-AXISBK-S", "AX-SBIINB-S")
        runBlocking {
            for (i in 0 until 120) Capture.ingest(container, Capture.SMS, senders[i % 4], "Rs.${100 + i}.00 debited from A/c XX${listOf("1234", "5678", "7710", "4417")[i % 4]} on 05-10-26 to VPA shop$i@okhdfc (UPI Ref ${628374650000L + i}). Not you? Call 18002586161", now - i * 3_600_000L)
        }
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java))
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        val vm = vm()
        waitIdle()
        val runs = 9

        // idle: call to publication
        val idle = DoubleArray(runs) {
            val done = java.util.concurrent.CountDownLatch(1)
            val t = System.nanoTime(); vm.loadCategoryInside { done.countDown() }
            check(done.await(120, java.util.concurrent.TimeUnit.SECONDS)) { "the load did not finish" }
            (System.nanoTime() - t) / 1e6
        }
        val found = vm.categoryInside.value.payees

        // with the rebuild running: a text arrives (its rebuild takes the lock), the read is asked for at once
        val own = DoubleArray(runs); val total = DoubleArray(runs)
        for (i in 0 until runs) {
            waitIdle()
            runBlocking { Capture.ingest(container, Capture.SMS, "AX-HDFCBK-S", "Rs.${900 + i}.00 debited from A/c XX1234 on 05-10-26 to VPA late$i@okhdfc (UPI Ref ${628374659900L + i}). Not you? Call 18002586161", now) }
            Thread.sleep(50) // the rebuild that follows the text takes the lock first
            val t = System.nanoTime()
            own[i] = runBlocking { container.write { ok -> val s = System.nanoTime(); vm.categoryInsideOf(ok, now); (System.nanoTime() - s) / 1e6 } }!!
            total[i] = (System.nanoTime() - t) / 1e6
        }
        perf(
            "categories page payees, ${rows()} entries, ${found.size} categories with payees: idle worst %.1f ms (all %s); with the To review rebuild: the read worst %.1f ms (all %s), call to result worst %.0f ms (all %s)"
                .format(idle.max(), idle.joinToString { "%.1f".format(it) }, own.max(), own.joinToString { "%.1f".format(it) }, total.max(), total.joinToString { "%.0f".format(it) }),
        )
        assertTrue(found.isNotEmpty(), "the seed's categories have payees")
        assertTrue(idle.max() < BUDGET_MS, "the page's payee read took ${idle.max()} ms at worst")
        assertTrue(own.max() < BUDGET_MS, "with the rebuild running the read itself took ${own.max()} ms at worst")
        assertTrue(total.max() < WITH_REBUILD_MS, "behind the rebuild the read came back after ${total.max()} ms at worst")
    }

    private companion object {
        const val BUDGET_MS = 200.0
        const val WITH_REBUILD_MS = 5_000.0
    }
}
