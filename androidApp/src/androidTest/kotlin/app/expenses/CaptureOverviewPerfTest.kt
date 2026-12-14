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
 * Slice 156 amendment, Slice 163: what the Capture page's open costs on the debug seed (`LedgerViewModel.seed(100_000, full = true)`) with 120 bank texts from four banks waiting in To review,
 * and what the To review list's rebuild costs (the app runs it under the one write lock after every captured text, so everything else waits for it).
 * - The texts arrive with the screen closed (with it open, the list is rebuilt after each of them, which is not what is measured here).
 * - The screen is opened and the test waits until the write lock is free (5 takes under 5 ms, a second apart): nothing it times waits behind other work.
 * - [LedgerViewModel.loadCaptureOverview] (the capture log twice, the accounts, one settings prefix, the waiting items with their account question, the learned rows) is timed 9 times from
 *   the call to its publication: the WORST must stay under [READ_BUDGET_MS].
 * - One more text is captured and the rebuild that follows is timed until the list holds it and the lock is free again: under [REBUILD_BUDGET_MS]. Before Slice 163 the bank-reference
 *   lookup read the whole ledger twice per waiting text and this took 70 to 90 s.
 * Prints `PERF` lines (`adb logcat -d -s PERF`).
 */
@RunWith(AndroidJUnit4::class)
class CaptureOverviewPerfTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    @After fun cleanUp() { scenario?.close(); runBlocking { container.startFresh() } }

    private fun vm(): LedgerViewModel { var v: LedgerViewModel? = null; scenario!!.onActivity { v = ViewModelProvider(it)[LedgerViewModel::class.java] }; return v!! }
    private fun perf(s: String) = Log.w("PERF", s)
    private fun rows() = runBlocking { container.write { ok -> ok.driver.executeQuery(null, "SELECT COUNT(*) FROM entry", { c -> c.next(); QueryResult.Value(c.getLong(0)!!) }, 0).value } }!!

    /** Milliseconds from [call] until it says it is done. */
    private fun timed(call: (() -> Unit) -> Unit): Double {
        val done = java.util.concurrent.CountDownLatch(1)
        val t = System.nanoTime(); call { done.countDown() }
        check(done.await(120, java.util.concurrent.TimeUnit.SECONDS)) { "the load did not finish" }
        return (System.nanoTime() - t) / 1e6
    }

    /** How long taking the write lock for nothing takes now: the time anything else would wait. */
    private fun lockWait(): Double { val t = System.nanoTime(); runBlocking { container.write { } }; return (System.nanoTime() - t) / 1e6 }

    /** Waits until the lock is free: five takes under 5 ms, a second apart. Returns how long that took. */
    private fun waitIdle(): Long {
        val t0 = System.currentTimeMillis(); var calm = 0
        while (calm < 5) {
            if (lockWait() < 5.0) calm++ else calm = 0
            Thread.sleep(1_000)
            check(System.currentTimeMillis() - t0 < 300_000) { "the database never went idle" }
        }
        return System.currentTimeMillis() - t0
    }

    @Test
    fun theCapturePagesReadsAndTheToReviewRebuildStayWithinBudgetOnTheHundredThousandEntrySeed() {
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
            for (i in 0 until 120) {
                val digits = listOf("1234", "5678", "7710", "4417")[i % 4]
                Capture.ingest(container, Capture.SMS, senders[i % 4], "Rs.${100 + i}.00 debited from A/c XX$digits on 05-10-26 to VPA shop$i@okhdfc (UPI Ref ${628374650000L + i}). Not you? Call 18002586161", now - i * 3_600_000L)
            }
        }
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java))
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        val vm = vm()
        val opened = waitIdle()
        val runs = 9
        val reads = DoubleArray(runs) { timed { done -> vm.loadCaptureOverview(done) } }
        val sorted = reads.sorted()
        val overview = vm.captureOverview.value

        // one more captured text: the list is rebuilt under the write lock; timed from the text until the list holds it and the lock is free again
        assertTrue(vm.inbox.value.size == 120, "the 120 texts are waiting: ${vm.inbox.value.size}")
        val r0 = System.nanoTime()
        runBlocking { Capture.ingest(container, Capture.SMS, "AX-HDFCBK-S", "Rs.999.00 debited from A/c XX1234 on 05-10-26 to VPA last@okhdfc (UPI Ref 628374659999). Not you? Call 18002586161", now) }
        while (vm.inbox.value.size != 121) { Thread.sleep(20); check((System.nanoTime() - r0) / 1e6 < 300_000) { "the list was never rebuilt" } }
        lockWait()
        val rebuild = (System.nanoTime() - r0) / 1e6

        perf(
            "capture page open, ${rows()} entries, ${overview?.toReview} waiting, ${overview?.found} found this month, ${overview?.banks?.size} banks: idle %d ms after opening; the overview's reads p50 %.1f ms, worst %.1f ms (all %s); To review rebuild after a text, 121 waiting: %.0f ms"
                .format(opened, sorted[runs / 2], sorted.last(), reads.joinToString { "%.1f".format(it) }, rebuild),
        )
        assertTrue(sorted.last() < READ_BUDGET_MS, "the page's reads took ${sorted.last()} ms at worst")
        assertTrue(rebuild < REBUILD_BUDGET_MS, "the To review rebuild with 120 waiting took $rebuild ms")
    }

    private companion object {
        const val READ_BUDGET_MS = 200.0
        const val REBUILD_BUDGET_MS = 5_000.0
    }
}
