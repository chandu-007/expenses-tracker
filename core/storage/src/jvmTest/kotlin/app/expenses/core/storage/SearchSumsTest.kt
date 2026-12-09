package app.expenses.core.storage

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.expenses.core.domain.PayeeAlias
import app.expenses.core.domain.PayeeAliases
import app.expenses.core.domain.PayeeKey
import app.expenses.core.storage.db.ExpensesDb
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Slice 142: Activity's totals (out, in, the count and the day totals) come from one aggregate statement per kind of search, never from the list, which stops at 100. For every kind of search the
 * statements can take (a tag, no text, a word under 3 letters, words through the full-text index read match-first or through the date index, a shop's other names) the totals must equal those
 * of the list without its limit, worked out row by row ([SearchSums.of]).
 */
class SearchSumsTest {
    private var db = fresh()
    private val q get() = db.schemaQueries
    private fun fresh() = ExpensesDb(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { ExpensesDb.Schema.create(it) })
    private val everything = Int.MAX_VALUE.toLong()

    private val merchants = listOf("Swiggy", "Instamart", "Swiggy Instamart", "Zomato", "Uber", "Uber X", "Ola Cabs", "Chai Point", "Big Basket", null)
    private val notes = listOf("lunch with team", "chai", "rent", "ol trip", "2 for 1", null, "weekend 7")
    private val aliases = PayeeAliases(listOf(
        PayeeAlias(PayeeKey.of("Instamart")!!, PayeeKey.of("Swiggy")!!, "Instamart", "Swiggy"),
        PayeeAlias(PayeeKey.of("Uber X")!!, PayeeKey.of("Uber")!!, "Uber X", "Uber"),
    ))

    /** About 1,200 entries of every kind over 400 days in [zone], many of them in the first and last hour of their day, some in dollars, some deleted, a third tagged. */
    private fun populate(zone: TimeZone, rnd: Random = Random(142)) {
        val start = LocalDate(2025, 1, 1).atStartOfDayIn(zone).toEpochMilliseconds()
        repeat(1_200) { i ->
            val day = rnd.nextLong(0, 400)
            val minute = when (rnd.nextInt(4)) { 0 -> rnd.nextLong(0, 60); 1 -> rnd.nextLong(23 * 60, 24 * 60); else -> rnd.nextLong(0, 24 * 60) }
            // a whole day of 24 hours from the local midnight: across a change of clocks the hour is then wrong by one, which is what is wanted (entries next to midnight on both sides)
            val at = start + day * 86_400_000L + minute * 60_000L
            val kind = when (rnd.nextInt(10)) { in 0..4 -> "EXPENSE"; 5 -> "INCOME"; 6 -> "REFUND"; 7 -> "TRANSFER"; else -> "SETTLEMENT" }
            val account = if (rnd.nextBoolean()) "bank" else "cash"
            val counter = if (kind == "TRANSFER") (if (account == "bank") "cash" else "bank") else null
            val currency = if (rnd.nextInt(15) == 0) "USD" else "INR"
            val direction = if (kind == "SETTLEMENT") (if (rnd.nextBoolean()) "PAID_TO_PERSON" else "RECEIVED_FROM_PERSON") else null
            val cat = if (kind == "EXPENSE" || kind == "INCOME") listOf("Food", "Bills", "Fun")[rnd.nextInt(3)] else null
            val amount = rnd.nextLong(1, 5_000) * 100 + rnd.nextLong(0, 100)
            q.upsertEntryFull("e$i", kind, at, account, counter, amount, currency, cat, if (kind == "SETTLEMENT") "p1" else null, null, null, direction, null, null, null,
                merchants[rnd.nextInt(merchants.size)], notes[rnd.nextInt(notes.size)], "manual", null)
            if (cat != null && kind == "EXPENSE") q.insertSplit("e$i", 0, cat, amount)
            if (rnd.nextInt(3) == 0) q.insertTag("e$i", "trip")
            if (rnd.nextInt(25) == 0) q.softDeleteEntry("e$i")
        }
    }

    private fun assertSame(query: SearchQuery, zone: TimeZone, now: Long, label: String, withAliases: PayeeAliases = aliases) {
        val list = db.searchFiltered(query, withAliases, everything)
        val expected = SearchSums.of(list, "INR", query.accountId, zone)
        val got = db.searchSums(query, withAliases, "INR", zone, now)
        assertEquals(expected, got, "$label: $query")
        assertTrue(expected.count > 0, "$label finds something, so the test says something: $query")
    }

    private fun window(zone: TimeZone, from: LocalDate, until: LocalDate) =
        from.atStartOfDayIn(zone).toEpochMilliseconds() to until.atStartOfDayIn(zone).toEpochMilliseconds()

    private fun everyKindOfSearch(zone: TimeZone, now: Long) {
        val (m0, m1) = window(zone, LocalDate(2025, 6, 1), LocalDate(2025, 7, 1))
        val (y0, y1) = window(zone, LocalDate(2025, 3, 1), LocalDate(2026, 1, 1))
        // the whole of the populated ledger as a window of 400 days, so the cases with no words are counted (with no dates they are not: theTotalsAreBounded)
        val (a0, a1) = window(zone, LocalDate(2025, 1, 1), LocalDate(2026, 2, 5))
        val cases = listOf(
            "no text, a month" to SearchQuery(fromMillis = m0, untilMillis = m1),
            "no text, expenses, the whole ledger" to SearchQuery(kind = "EXPENSE", fromMillis = a0, untilMillis = a1),
            "no text, one account (transfers in and out)" to SearchQuery(accountId = "cash", fromMillis = a0, untilMillis = a1),
            // Slice 143: the Filters sheet's Transfers and Refunds, with and without one account
            "no text, transfers" to SearchQuery(kind = "TRANSFER", fromMillis = a0, untilMillis = a1),
            "no text, transfers of one account" to SearchQuery(kind = "TRANSFER", accountId = "bank", fromMillis = a0, untilMillis = a1),
            "no text, refunds" to SearchQuery(kind = "REFUND", fromMillis = a0, untilMillis = a1),
            "no text, a category and an amount in rupees" to SearchQuery(categoryIds = listOf("Food"), minMinor = 10_000, maxMinor = 300_000, currency = "INR", fromMillis = a0, untilMillis = a1),
            "a tag" to SearchQuery(tag = "trip"),
            "a tag and words" to SearchQuery(text = "chai", tag = "trip"),
            "a tag and a shop with another name" to SearchQuery(text = "swiggy", tag = "trip"),
            "a word under 3 letters" to SearchQuery(text = "ol", fromMillis = a0, untilMillis = a1),
            "a word under 3 letters, one account, a month" to SearchQuery(text = "ol", accountId = "bank", fromMillis = y0, untilMillis = y1),
            "a word, the whole ledger (match-first)" to SearchQuery(text = "chai"),
            "a word in many entries, a year's window (the date index)" to SearchQuery(text = "team", fromMillis = y0, untilMillis = y1),
            "a word and a short word" to SearchQuery(text = "weekend 7"),
            "a word and two short words" to SearchQuery(text = "2 for 1"),
            "a word, one account" to SearchQuery(text = "point", accountId = "bank"),
            "a shop with another name (one full-text expression)" to SearchQuery(text = "Swiggy"),
            "the other name of the shop" to SearchQuery(text = "instamart", fromMillis = y0, untilMillis = y1),
            "a shop whose other name has a short word (rows joined)" to SearchQuery(text = "Uber"),
            "a shop whose other name has a short word, typed as that name" to SearchQuery(text = "uber x", kind = "EXPENSE"),
        )
        for ((label, query) in cases) assertSame(query, zone, now, label)
    }

    @Test fun theTotalsAreThoseOfTheWholeListForEveryKindOfSearchInIndia() {
        val zone = TimeZone.of("Asia/Kolkata"); populate(zone)
        everyKindOfSearch(zone, LocalDate(2026, 12, 8).atStartOfDayIn(zone).toEpochMilliseconds())
    }

    @Test fun theDaysAreLocalDaysAcrossAChangeOfClocksWhicheverOffsetTheyAreWorkedOutIn() {
        for (name in listOf("Europe/London", "America/New_York")) {
            val zone = TimeZone.of(name)
            db = fresh()
            populate(zone, Random(name.hashCode()))
            for (now in listOf(LocalDate(2026, 1, 15), LocalDate(2026, 7, 15))) everyKindOfSearch(zone, now.atStartOfDayIn(zone).toEpochMilliseconds())
        }
    }

    @Test fun theListStopsAt100AndTheTotalsDoNot() {
        val zone = TimeZone.of("Asia/Kolkata"); populate(zone)
        val (a0, a1) = window(zone, LocalDate(2025, 1, 1), LocalDate(2026, 2, 5))
        val query = SearchQuery(kind = "EXPENSE", fromMillis = a0, untilMillis = a1)
        val sums = db.searchSums(query, aliases, "INR", zone, 0L)!!
        assertEquals(101, db.searchFiltered(query, aliases, 101).size)
        val all = db.searchFiltered(query, aliases, everything)
        assertTrue(sums.count > 400, "${sums.count}")
        assertEquals(all.size.toLong(), sums.count)
        assertEquals(all.filter { it.currency == "INR" }.sumOf { it.amount_minor }, sums.outMinor, "every expense in rupees is money out")
        assertEquals(sums.outMinor, sums.expenseByDay.values.sum(), "the day totals add up to the expenses")
        assertEquals(0L, sums.inMinor)
    }

    @Test fun anEntryFoundUnderTwoNamesOfAShopIsCountedOnce() {
        val zone = TimeZone.of("Asia/Kolkata")
        q.upsertEntryFull("both", "EXPENSE", 1_700_000_000_000, "bank", null, 50_000, "INR", null, null, null, null, null, null, null, null, "Swiggy Instamart", null, "manual", null)
        q.upsertEntryFull("one", "EXPENSE", 1_700_000_100_000, "bank", null, 20_000, "INR", null, null, null, null, null, null, null, null, "Instamart", null, "manual", null)
        val sums = db.searchSums(SearchQuery(text = "swiggy"), aliases, "INR", zone, 0L)!!
        assertEquals(2, sums.count); assertEquals(70_000, sums.outMinor)
    }

    @Test fun aTransferIsMoneyInOrOutOnlyWhenOneAccountIsSearched() {
        val zone = TimeZone.of("Asia/Kolkata")
        q.upsertEntryFull("t", "TRANSFER", 1_700_000_000_000, "bank", "cash", 30_000, "INR", null, null, null, null, null, null, null, null, "Move", null, "manual", null)
        q.upsertEntryFull("x", "EXPENSE", 1_700_000_000_001, "cash", null, 1_000, "INR", null, null, null, null, null, null, null, null, "Move", null, "manual", null)
        assertEquals(SearchSums(1_000, 0, 2, mapOf(LocalDate(2023, 11, 15).toEpochDays() to 1_000L)), db.searchSums(SearchQuery(text = "move"), PayeeAliases(), "INR", zone, 0L))
        assertEquals(SearchSums(1_000, 30_000, 2, mapOf(LocalDate(2023, 11, 15).toEpochDays() to 1_000L)), db.searchSums(SearchQuery(text = "move", accountId = "cash"), PayeeAliases(), "INR", zone, 0L))
        val (b0, b1) = window(zone, LocalDate(2023, 11, 1), LocalDate(2023, 12, 1))
        assertEquals(SearchSums(30_000, 0, 1, emptyMap()), db.searchSums(SearchQuery(accountId = "bank", fromMillis = b0, untilMillis = b1), PayeeAliases(), "INR", zone, 0L))
    }

    /**
     * Slice 142 bound: the totals run inside the one write lock, so they are counted only when what they read is small: words matching at most [SUMS_MAX_MATCHES] entries, or a window of about a
     * year or less holding at most [SUMS_MAX_WINDOW_ROWS]. Otherwise null (the page shows the list alone); whenever totals are given they are exact.
     */
    @Test fun theTotalsAreBoundedAndExactWheneverTheyAreGiven() {
        val zone = TimeZone.of("Asia/Kolkata")
        val start = LocalDate(2020, 1, 1).atStartOfDayIn(zone).toEpochMilliseconds()
        // 8,000 expenses, four a day for about 2,000 days, half of them "Chai", one in 400 "Rare"
        repeat(8_000) { i -> q.upsertEntryFull("c$i", "EXPENSE", start + i * 21_600_000L, "cash", null, 100L + i % 50, "INR", null, null, null, null, null, null, null, null, if (i % 400 == 0) "Rare" else if (i % 2 == 0) "Chai" else "Other", null, "manual", null) }
        val none = PayeeAliases()
        fun exact(q: SearchQuery) { val got = db.searchSums(q, none, "INR", zone, 0L) ?: error("not counted: $q"); assertEquals(SearchSums.of(db.searchFiltered(q, none, everything), "INR", null, zone), got, "$q") }
        assertEquals(null, db.searchSums(SearchQuery(), none, "INR", zone, 0L), "no words and no dates: the whole ledger, not counted")
        assertEquals(null, db.searchSums(SearchQuery(text = "chai"), none, "INR", zone, 0L), "about 3,980 matches and no dates: not counted")
        assertEquals(null, db.searchSums(SearchQuery(text = "ch"), none, "INR", zone, 0L), "a short word with no dates is a scan of everything")
        val (l0, l1) = window(zone, LocalDate(2020, 1, 1), LocalDate(2022, 1, 1))
        assertEquals(null, db.searchSums(SearchQuery(text = "chai", fromMillis = l0, untilMillis = l1), none, "INR", zone, 0L), "two years is not a small window")
        val (m0, m1) = window(zone, LocalDate(2021, 3, 1), LocalDate(2021, 4, 1))
        exact(SearchQuery(text = "chai", fromMillis = m0, untilMillis = m1)) // many matches, a small window: walked
        exact(SearchQuery(fromMillis = m0, untilMillis = m1))
        exact(SearchQuery(text = "ch", fromMillis = m0, untilMillis = m1))
        exact(SearchQuery(text = "rare")) // 20 matches: counted whatever the dates
        val (w0, w1) = window(zone, LocalDate(2020, 1, 1), LocalDate(2021, 1, 1))
        exact(SearchQuery(text = "chai", fromMillis = w0, untilMillis = w1)) // a year of 1,464 entries
    }
}
