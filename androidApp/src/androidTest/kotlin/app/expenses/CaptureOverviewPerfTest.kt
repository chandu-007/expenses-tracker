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
 * Slice 156 amendment: what the Capture page's open costs on the debug seed (`LedgerViewModel.seed(100_000, full = true)`) beyond what it read before 0.19: before, the page's open read
 * [LedgerViewModel.loadCaptureSettings] alone (unchanged); now it also reads [LedgerViewModel.loadCaptureOverview] (the capture log twice, the accounts, one settings prefix, the waiting items with their
 * account question, the learned rows), timed here from the call to its publication. On top of the seed: 120 bank texts from four banks (waiting in To review), so the log and the inbox are not empty.
 * Prints `PERF` lines (`adb logcat -d -s PERF`). Nothing here runs on Home.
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
        check(done.await(30, java.util.concurrent.TimeUnit.SECONDS)) { "the load did not finish" }
        return (System.nanoTime() - t) / 1e6
    }

    @Test
    fun theCapturePagesOpenReadsOnTheHundredThousandEntrySeed() {
        runBlocking { container.startFresh() }
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java))
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        vm().seed(100_000, true)
        val t0 = System.currentTimeMillis()
        while (rows() < 100_000L) { Thread.sleep(2_000); check(System.currentTimeMillis() - t0 < 900_000) { "the seed did not finish" } }
        Thread.sleep(8_000)
        val now = System.currentTimeMillis()
        val senders = listOf("AX-HDFCBK-S", "AX-ICICIB-S", "AX-AXISBK-S", "AX-SBIINB-S")
        runBlocking {
            for (i in 0 until 120) {
                val digits = listOf("1234", "5678", "7710", "4417")[i % 4]
                Capture.ingest(container, Capture.SMS, senders[i % 4], "Rs.${100 + i}.00 debited from A/c XX$digits on 05-10-26 to VPA shop$i@okhdfc (UPI Ref ${628374650000L + i}). Not you? Call 18002586161", now - i * 3_600_000L)
            }
        }
        Thread.sleep(3_000)
        val vm = vm()
        val runs = 9
        val added = DoubleArray(runs) { timed { done -> vm.loadCaptureOverview(done) } }.sorted()
        val overview = vm.captureOverview.value
        perf("capture page open, ${rows()} entries, ${overview?.toReview} waiting, ${overview?.found} found this month, ${overview?.banks?.size} banks: the overview's reads (new in 0.19) p50 %.1f ms, worst %.1f ms".format(added[runs / 2], added.last()))
        assertTrue(added[runs / 2] < 500.0, "the page's new reads took ${added[runs / 2]} ms at the median")
    }
}
