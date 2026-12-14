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
import app.expenses.widget.QuickAddWidget
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertTrue

/**
 * Slice 177 (plan rules 5 and 6): what the home-screen widget's read (`QuickAddWidget.load`, which every redraw runs under the one write lock) costs on the debug seed of 100,000 entries with a
 * monthly limit, by the worst of 9: with the figures hidden (the default: the month's total and, since 0.20, the limit and the budget's period), with them shown (the comparison, the budget's status,
 * the categories, the latest entries), and shown while To review's rebuild with 120 waiting texts holds the lock (a widget redraw then waits for it). Run alone; `adb logcat -d -s PERF`.
 */
@RunWith(AndroidJUnit4::class)
class WidgetLoadPerfTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    @After fun cleanUp() { scenario?.close(); runBlocking { container.startFresh() } }

    private fun vm(): LedgerViewModel { var v: LedgerViewModel? = null; scenario!!.onActivity { v = ViewModelProvider(it)[LedgerViewModel::class.java] }; return v!! }
    private fun rows() = runBlocking { container.write { ok -> ok.driver.executeQuery(null, "SELECT COUNT(*) FROM entry", { c -> c.next(); QueryResult.Value(c.getLong(0)!!) }, 0).value } }!!
    private fun lockWait(): Double { val t = System.nanoTime(); runBlocking { container.write { } }; return (System.nanoTime() - t) / 1e6 }
    private fun waitIdle() { var calm = 0; val t0 = System.currentTimeMillis(); while (calm < 5) { if (lockWait() < 5.0) calm++ else calm = 0; Thread.sleep(1_000); check(System.currentTimeMillis() - t0 < 300_000) } }
    private fun load(): Double { val t = System.nanoTime(); checkNotNull(runBlocking { QuickAddWidget().load(context) }); return (System.nanoTime() - t) / 1e6 }
    private fun line(name: String, xs: DoubleArray): Double {
        val s = xs.sorted()
        Log.w("PERF", "widget load, $name, ${rows()} entries: p50 %.1f ms, worst %.1f ms (all %s)".format(s[s.size / 2], s.last(), xs.joinToString { "%.1f".format(it) }))
        return s.last()
    }

    @Test
    fun theWidgetsReadStaysQuickOnTheHundredThousandEntrySeedAndWaitsOnlyForARebuildThatHoldsTheLock() {
        runBlocking { container.startFresh() }
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java))
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        vm().seed(100_000, true)
        val t0 = System.currentTimeMillis()
        while (rows() < 100_000L) { Thread.sleep(2_000); check(System.currentTimeMillis() - t0 < 900_000) { "the seed did not finish" } }
        scenario!!.close(); scenario = null
        runBlocking { container.write { it.budgets.setLimit(null, Money(7_500_000, Currency.INR)) } }
        Thread.sleep(3_000); waitIdle()
        load() // the first read after the seed warms the statements up, as a placed widget's first redraw does
        val hidden = line("figures hidden (the default)", DoubleArray(9) { load() })
        runBlocking { container.write { it.templates.putSetting("widget_show_total", "1") } }
        val shown = line("figures shown", DoubleArray(9) { load() })

        // To review's rebuild holding the lock: 120 texts waiting, the app open; each repetition captures one more text (the rebuild starts) and the widget reads 5 ms after it
        val now = System.currentTimeMillis()
        val senders = listOf("AX-HDFCBK-S", "AX-ICICIB-S", "AX-AXISBK-S", "AX-SBIINB-S")
        runBlocking {
            for (i in 0 until 120) Capture.ingest(container, Capture.SMS, senders[i % 4], "Rs.${100 + i}.00 debited from A/c XX${listOf("1234", "5678", "7710", "4417")[i % 4]} on 05-10-26 to VPA shop$i@okhdfc (UPI Ref ${628374650000L + i}). Not you? Call 18002586161", now - i * 3_600_000L)
        }
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java))
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        vm(); waitIdle()
        val busy = line("figures shown, To review's rebuild holding the lock", DoubleArray(9) { i ->
            val r0 = System.nanoTime()
            Thread { runBlocking { Capture.ingest(container, Capture.SMS, "AX-HDFCBK-S", "Rs.${900 + i}.00 debited from A/c XX1234 on 05-10-26 to VPA more$i@okhdfc (UPI Ref ${628374669000L + i}). Not you? Call 18002586161", now) } }.start()
            Thread.sleep(5)
            val t = load()
            Log.w("PERF", "widget load behind the rebuild $i: started %.1f ms after the text".format((System.nanoTime() - r0) / 1e6 - t))
            waitIdle()
            t
        })
        assertTrue(hidden < IDLE_BUDGET_MS && shown < IDLE_BUDGET_MS, "the widget's read took $hidden / $shown ms at worst on 100,000 entries")
        assertTrue(busy < BUSY_BUDGET_MS, "behind To review's rebuild the widget's read took $busy ms at worst")
    }

    private companion object {
        /** A redraw the person sees: half a second at worst on the emulator, idle. */
        const val IDLE_BUDGET_MS = 500.0
        /** Behind a rebuild of 120 waiting texts (1.2 to 1.5 s on this seed since Slice 163, budget 5 s in CaptureOverviewPerfTest). */
        const val BUSY_BUDGET_MS = 5_000.0
    }
}
