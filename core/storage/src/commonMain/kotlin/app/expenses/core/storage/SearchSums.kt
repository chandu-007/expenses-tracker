package app.expenses.core.storage

import app.expenses.core.domain.PayeeAliases
import app.expenses.core.domain.dateOf
import app.expenses.core.storage.db.Entry
import app.expenses.core.storage.db.ExpensesDb
import kotlinx.datetime.TimeZone
import kotlinx.datetime.offsetAt
import kotlin.time.Instant

/**
 * The totals of a search, over EVERY entry it finds (the list shows only the newest [100]; these do not stop there): Activity's summary line ("₹X out  ₹Y in", "N entries") and the totals beside its days.
 * - [count]: every entry found, in any currency.
 * - [inMinor]: money in as Activity's rows show it (an income, a refund, money received from a person, and, while one account is searched, a transfer into it); [outMinor]: every other entry but a
 *   transfer between one's own accounts (which is neither, unless one account is searched: then a transfer out of it is money out). Both in the base currency only.
 * - [expenseByDay]: local day (days since 1970-01-01) to the expenses of that day in the base currency, for the days that have any (the rule of core/domain `DayTotals`).
 */
data class SearchSums(val outMinor: Long, val inMinor: Long, val count: Long, val expenseByDay: Map<Long, Long>) {
    companion object {
        val NONE = SearchSums(0, 0, 0, emptyMap())

        /** The same totals worked out from entries already read (the tag search reads them all anyway), with the rules of the searchSums* statements in Schema.sq. */
        fun of(rows: Iterable<Entry>, base: String, accountId: String?, zone: TimeZone): SearchSums {
            var out = 0L; var inn = 0L; var n = 0L
            val days = HashMap<Long, Long>()
            for (e in rows) {
                n++
                if (e.currency != base) continue
                val moneyIn = e.kind == "INCOME" || e.kind == "REFUND" || (e.kind == "SETTLEMENT" && e.direction == "RECEIVED_FROM_PERSON") || (e.kind == "TRANSFER" && accountId != null && e.counter_account_id == accountId)
                val move = e.kind == "TRANSFER" && (accountId == null || e.counter_account_id == accountId)
                if (moneyIn) inn += e.amount_minor else if (!move) out += e.amount_minor
                if (e.kind == "EXPENSE") { val d = dateOf(e.occurred_at, zone).toEpochDays(); days[d] = (days[d] ?: 0L) + e.amount_minor }
            }
            return SearchSums(out, inn, n, days.filterValues { it != 0L })
        }
    }
}

private const val DAY_MS = 86_400_000L
private const val HOUR_MS = 3_600_000L

/**
 * The local day of a bucket of the searchSums* statements (the day in the fixed offset [offsetMs], times 3, plus 0 for its first hour, 1 for the middle and 2 for its last hour). Each part lies
 * wholly in one local day as long as the zone's offset differs from [offsetMs] by an hour or less (summer time): the middle part moves by at most an hour inside its day, and the first and last hours
 * move together onto the day before or after. So the day is read at the middle of the part.
 */
internal fun localDayOf(bucket: Long, offsetMs: Long, zone: TimeZone): Long {
    val day = bucket.floorDiv(3L)
    val at = day * DAY_MS + when (bucket.mod(3L)) { 0L -> HOUR_MS / 2; 1L -> DAY_MS / 2; else -> DAY_MS - HOUR_MS / 2 } - offsetMs
    return dateOf(at, zone).toEpochDays()
}

/** Most full-text matches the totals read one by one (on the 100,000-entry ledger, API 26 emulator, about 28 µs each: some 40 ms). */
const val SUMS_MAX_MATCHES = 1_500L

/** Most rows of a date window the totals walk through the date index (about 6 µs each there: some 30 ms). */
const val SUMS_MAX_WINDOW_ROWS = 5_000L

/**
 * The totals of everything [searchFiltered] (with [aliases]) finds for [query], with no limit, or null when they would cost too much to count (Slice 142: they run inside the one write lock, so a save
 * made meanwhile waits for them). They are counted, exactly, when what has to be read is bounded: the words match at most [SUMS_MAX_MATCHES] entries, or the dates are a window of about a year or
 * less holding at most [SUMS_MAX_WINDOW_ROWS] entries; a tag (its entries are read by the list anyway) up to [SUMS_MAX_WINDOW_ROWS]. Otherwise null: the page then shows the list without totals.
 * Each count above stops at its cap (about 1 ms). Every total that is given is exact: ONE aggregate statement over the same filter as the list, except a tag (the tagged rows, with the list's word
 * rule) and other names of a shop of which one has a word under 3 letters (each name's matches read and joined, as the list does). [zone] gives the days, [nowMillis] the offset they are first
 * worked out in (see [localDayOf]).
 */
fun ExpensesDb.searchSums(query: SearchQuery, aliases: PayeeAliases, base: String, zone: TimeZone, nowMillis: Long): SearchSums? {
    val names = AliasSearch.otherNames(query.text, aliases)
    if (query.tag != null) {
        val tagged = taggedRows(query)
        if (tagged.size > SUMS_MAX_WINDOW_ROWS) return null
        val texts = listOf(query.text) + names
        val wordSets = texts.map { t -> t.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.map { it.lowercase() } }
        val rows = tagged.filter { r -> val hay = ((r.merchant ?: "") + " " + (r.note ?: "")).lowercase(); wordSets.any { words -> words.all { it in hay } } }
        return SearchSums.of(rows, base, query.accountId, zone)
    }
    val text = query.text.trim()
    val offsetMs = zone.offsetAt(Instant.fromEpochMilliseconds(nowMillis)).totalSeconds * 1000L
    val q = schemaQueries
    val ids = query.categoryIds ?: listOf("")
    val filterCats = if (query.categoryIds != null) 1L else 0L
    fun sums(rows: List<SumRow>): SearchSums {
        var out = 0L; var inn = 0L; var n = 0L
        val days = HashMap<Long, Long>()
        for (r in rows) {
            n += r.n; out += r.out; inn += r.inn
            if (r.expense != 0L) { val d = localDayOf(r.bucket, offsetMs, zone); days[d] = (days[d] ?: 0L) + r.expense }
        }
        return SearchSums(out, inn, n, days)
    }
    // a window of about a year or less with few enough entries to walk (counted through the date index, stopping at the cap)
    val smallWindow = query.isNarrow && q.windowRows(query.fromMillis, query.untilMillis, SUMS_MAX_WINDOW_ROWS + 1).executeAsOne() <= SUMS_MAX_WINDOW_ROWS
    if (text.isEmpty()) {
        if (!smallWindow) return null
        return sums(q.searchSumsNoText(offsetMs, base, query.accountId, query.currency, query.minMinor, query.maxMinor, query.kind, query.fromMillis, query.untilMillis, filterCats, ids) { b, n, i, o, e -> SumRow(b, n, i, o, e) }.executeAsList())
    }
    val fts: String
    val shorts: List<String>
    if (names.isEmpty()) {
        val words = ftsQuery(text)
        if (words == null) {
            // a word under 3 letters is a scan of every row of the window
            if (!smallWindow) return null
            return sums(q.searchSumsShort(offsetMs, base, query.accountId, likeEscape(text), query.currency, query.minMinor, query.maxMinor, query.kind, query.fromMillis, query.untilMillis, filterCats, ids) { b, n, i, o, e -> SumRow(b, n, i, o, e) }.executeAsList())
        }
        fts = words
        shorts = shortWords(text).map(::likeEscape)
    } else {
        // the shop's other names: one full-text expression matching any of them ("(swiggy) OR (instamart)") is the same set of entries as the list's union, as long as every name is found by the index alone
        val texts = listOf(text) + names.map { it.trim() }
        val each = texts.map { ftsQuery(it) }
        if (each.any { it == null } || texts.any { shortWords(it).isNotEmpty() }) {
            val found = LinkedHashMap<String, Entry>()
            for (t in texts) {
                val part = searchFiltered(query.copy(text = t), SUMS_MAX_MATCHES + 1)
                if (part.size > SUMS_MAX_MATCHES) return null
                part.forEach { found.getOrPut(it.id) { it } }
            }
            return SearchSums.of(found.values, base, query.accountId, zone)
        }
        fts = each.joinToString(" OR ") { "($it)" }
        shorts = emptyList()
    }
    val short1 = shorts.getOrNull(0)
    val short2 = shorts.getOrNull(1)
    // few matches: each is read once (whatever the dates); many: the window's rows are walked, if the window is small; otherwise no totals
    val matches = q.countMatches(fts, SUMS_MAX_MATCHES + 1).executeAsOne()
    val rows = when {
        matches <= SUMS_MAX_MATCHES -> q.searchSumsText(offsetMs, base, query.accountId, fts, short1, short2, query.currency, query.minMinor, query.maxMinor, query.kind, query.fromMillis, query.untilMillis, filterCats, ids) { b, n, i, o, e -> SumRow(b, n, i, o, e) }
        smallWindow -> q.searchSumsTextWalk(offsetMs, base, query.accountId, fts, short1, short2, query.currency, query.minMinor, query.maxMinor, query.kind, query.fromMillis, query.untilMillis, filterCats, ids) { b, n, i, o, e -> SumRow(b, n, i, o, e) }
        else -> return null
    }
    return sums(rows.executeAsList())
}

private class SumRow(val bucket: Long, val n: Long, val inn: Long, val out: Long, val expense: Long) {
    constructor(bucket: Long?, n: Long, inn: Long?, out: Long?, expense: Long?) : this(bucket ?: 0L, n, inn ?: 0L, out ?: 0L, expense ?: 0L)
}
