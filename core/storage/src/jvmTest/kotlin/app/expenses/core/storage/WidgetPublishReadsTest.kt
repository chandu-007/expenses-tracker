package app.expenses.core.storage

import app.expenses.core.domain.Appearances
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.Template
import app.expenses.core.domain.WidgetFeeds
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.CategoryId
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Slice 178 (decision 51): the iPhone app publishes its widgets' figures (`IosWidgetData.publish`, iosMain) after EVERY Home rebuild, inside the write lock. Its reads are timed here on the JVM over
 * 100,000 entries with a monthly limit and six quick entries, by the worst of 9 (plan rule 5): today's spending, the budget's status, the month's spending, the quick entries and the four settings,
 * then the feed. Over 50 ms the app would publish only when the figures' stamp changed; under it, publish stays as it is. (The JVM has no SQLCipher and no lock: this is the reads' own cost.)
 */
class WidgetPublishReadsTest {
    @Test
    fun theReadsTheIPhonePublishesAfterEveryHomeRebuildTakeUnder50msOnAHundredThousandEntries() {
        val d = Device("perf")
        val q = d.db.schemaQueries
        val inr = Currency.INR
        val now = System.currentTimeMillis()
        val step = 3_650L * 86_400_000L / ROWS
        val start = now - 3_650L * 86_400_000L
        // the debug seed's shape (LedgerViewModel.seed): ten years of expenses, one spend line each
        d.db.transaction {
            for (i in 0 until ROWS) {
                val at = start + i * step
                val amount = 100L + (i * 37L) % 90_000L
                q.insertEntry("seed$i", "EXPENSE", at, "cash", null, amount, "INR", null, "Merchant ${i % 400}", "seed note $i", "seed", null)
                q.insertSpendLine("seed$i", 0, at, "INR", listOf("Food", "Bills", "Transport", "Shopping", "Fun")[i % 5], amount, amount)
            }
        }
        d.budgets.setLimit(null, Money(7_500_000, inr))
        repeat(6) { i -> d.templates.save(Template("t$i", "Entry $i", Money(2_000L + i, inr), CategoryId("Food"), AccountId("cash"))) }

        fun publishReads(): Double {
            val t = System.nanoTime()
            val zone = TimeZone.currentSystemDefault()
            val today = Clock.System.now().toLocalDateTime(zone).date
            val spent = d.ledger.spendByCategory(inr, from = today.atStartOfDayIn(zone).toEpochMilliseconds()).values.fold(Money.zero(inr)) { a, m -> a + m }
            val status = d.budgets.status(today, zone, inr)
            val overall = status.progress.firstOrNull { it.categoryId == null }
            val month = d.ledger.spendByCategory(inr, from = LocalDate(today.year, today.month, 1).atStartOfDayIn(zone).toEpochMilliseconds()).values.fold(Money.zero(inr)) { a, m -> a + m }
            val monthly = status.period.start.plus(1, DateTimeUnit.MONTH) == status.period.endExclusive
            val f = WidgetFeeds.of(
                allowed = true, hide = d.templates.setting("hide_amounts") == "1", locked = false, spentToday = spent, month = month, perDay = status.safeToSpend?.perDay, limit = overall?.limit,
                budgetSpent = overall?.spent ?: Money.zero(inr), pace = overall?.let { WidgetFeeds.pace(it.spent, it.limit, status.period, today, status.safeToSpend?.upcoming) },
                templates = d.templates.list(), monthStartDay = if (overall != null && monthly) status.period.start.dayOfMonth else null,
                accent = Appearances.decode(d.templates.setting("appearance")).accent,
            )
            d.templates.setting("widgets_allowed")
            check(f.figureLimited && f.buttons.size == 6)
            return (System.nanoTime() - t) / 1e6
        }

        publishReads() // the first run prepares the statements, as the app's first publish does
        val runs = DoubleArray(9) { publishReads() }
        val worst = runs.max()
        println("PERF widget publish reads, $ROWS entries: p50 %.1f ms, worst %.1f ms (all %s)".format(runs.sorted()[4], worst, runs.joinToString { "%.1f".format(it) }))
        assertTrue(worst < 50.0, "the publish's reads took $worst ms at worst: over decision 51's 50 ms the app must publish only when the figures changed")
    }

    private companion object { const val ROWS = 100_000 }
}
