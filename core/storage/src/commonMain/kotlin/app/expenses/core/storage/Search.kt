package app.expenses.core.storage

import app.expenses.core.storage.db.Entry
import app.expenses.core.storage.db.ExpensesDb

private const val SORT_FIRST_MAX_MATCHES = 2000L
/** A date window this long or shorter (a year and a month) is walked through the date index when the words match more than [NARROW_WINDOW_MIN_MATCHES] entries. */
internal const val NARROW_WINDOW_MS = 400L * 86_400_000L
internal const val NARROW_WINDOW_MIN_MATCHES = 50L
private const val MIN_INDEXED_LENGTH = 3
private const val TAGGED_SCAN_LIMIT = 20_000L

/** Wraps user text as a single FTS5 phrase so operators such as quotes, `-` or `OR` are searched literally. */
fun ftsPhrase(text: String): String = "\"" + text.replace("\"", "\"\"") + "\""

/**
 * Builds the FTS5 expression for what the user typed: every word of 3 or more characters must appear
 * somewhere in the merchant or note, in any order. Each word is quoted so operators are searched
 * literally. Words shorter than 3 characters cannot use the trigram index and are ignored when other words
 * exist, so those searches can return a superset of what was typed. Returns null when no word is long
 * enough.
 */
fun ftsQuery(text: String): String? {
    val words = text.split(Regex("\\s+")).filter { it.length >= MIN_INDEXED_LENGTH }
    return if (words.isEmpty()) null else words.joinToString(" ") { ftsPhrase(it) }
}

/**
 * Searches merchant and note text, newest first by transaction date, returning at most [limit] entries.
 * A row matches when it contains every word of 3 or more characters in [text], in any order, across both
 * fields. Text with no such word (for example "ol") falls back to a substring scan.
 * Results are exact for the words used: the plan changes with the number of matches, never the answer.
 */
fun ExpensesDb.search(text: String, limit: Long = 50): List<Entry> {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return emptyList()
    val q = schemaQueries
    val fts = ftsQuery(trimmed) ?: return q.searchShort(trimmed, limit).executeAsList()
    val matches = q.countMatches(fts, SORT_FIRST_MAX_MATCHES + 1).executeAsOne()
    return if (matches <= SORT_FIRST_MAX_MATCHES) {
        q.searchEntries(fts, limit).executeAsList()
    } else {
        q.searchEntriesWalk(fts, limit).executeAsList()
    }
}

/**
 * What to look for. Every part is optional and they all have to hold at once. [minMinor] and [maxMinor] are amounts in minor units
 * of [currency] (required when either is given, since amounts in different currencies cannot be compared). [categoryIds] matches an
 * expense with a split in one of them, or an income in one of them; a caller wanting "Food and its subcategories" lists all of them.
 * [kind] is an entry kind such as "EXPENSE" or "INCOME". The period is half-open: [fromMillis] up to but not including [untilMillis].
 */
data class SearchQuery(
    val text: String = "",
    val minMinor: Long? = null,
    val maxMinor: Long? = null,
    val currency: String? = null,
    val categoryIds: List<String>? = null,
    val kind: String? = null,
    val fromMillis: Long = Long.MIN_VALUE,
    val untilMillis: Long = Long.MAX_VALUE,
    /** Only entries carrying this tag (ignoring case). */
    val tag: String? = null,
    /** Only what was paid from this account or transferred into it (the same entries Home shows for it). */
    val accountId: String? = null,
) {
    init {
        require((minMinor == null && maxMinor == null) || currency != null) { "An amount range needs a currency" }
        require(categoryIds == null || categoryIds.isNotEmpty()) { "An empty category list matches nothing; leave it null for any category" }
    }

    val hasAnyCondition: Boolean get() = text.isNotBlank() || minMinor != null || maxMinor != null || categoryIds != null || kind != null || fromMillis != Long.MIN_VALUE || untilMillis != Long.MAX_VALUE || tag != null || accountId != null
}

/**
 * Searches with filters, newest first, at most [limit] entries. The text part behaves exactly as in [search] (words of 3+ characters
 * all have to appear; shorter words fall back to a substring scan), and the filters are applied in the same query, so the answer never
 * depends on the plan chosen. With no text the date index is walked newest first and stops at [limit].
 */
fun ExpensesDb.searchFiltered(query: SearchQuery, limit: Long = 50): List<Entry> {
    val q = schemaQueries
    val text = query.text.trim()
    val ids = query.categoryIds ?: listOf("")
    val filterCats = if (query.categoryIds != null) 1L else 0L
    if (query.tag != null) {
        // Entries with a tag are usually few, so take them all through the tag index and apply the text here, with the same rule as the index:
        // every word has to appear (ignoring case) somewhere in the merchant or note.
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }.map { it.lowercase() }
        return taggedRows(query).asSequence().filter { r -> val hay = ((r.merchant ?: "") + " " + (r.note ?: "")).lowercase(); words.all { it in hay } }.take(limit.toInt()).toList()
    }
    if (text.isEmpty()) {
        return q.searchFilteredNoText(query.currency, query.minMinor, query.maxMinor, query.kind, query.accountId, query.fromMillis, query.untilMillis, filterCats, ids, limit).executeAsList()
    }
    val fts = ftsQuery(text) ?: return q.searchFilteredShort(likeEscape(text), query.currency, query.minMinor, query.maxMinor, query.kind, query.accountId, query.fromMillis, query.untilMillis, filterCats, ids, limit).executeAsList()
    // Words under 3 characters cannot use the index, so they are checked as substrings on the rows the index finds (the first two; more are rare).
    val shorts = shortWords(text).map(::likeEscape)
    val short1 = shorts.getOrNull(0)
    val short2 = shorts.getOrNull(1)
    val matches = q.countMatches(fts, SORT_FIRST_MAX_MATCHES + 1).executeAsOne()
    // Within a window of about a year or less the date index is walked (the rows of the window are all that is read, and it stops at the limit) unless the words match hardly anything: match-first reads and sorts
    // every match, however many fall outside the window (measured on 100,000 entries, a year's window, 101 rows: a merchant in 11,000 entries 87 ms against 2 ms, one in 1,000 entries 32 ms against 1 ms).
    val narrow = query.isNarrow
    return if (matches <= SORT_FIRST_MAX_MATCHES && !(narrow && matches > NARROW_WINDOW_MIN_MATCHES)) {
        q.searchFilteredText(fts, short1, short2, query.currency, query.minMinor, query.maxMinor, query.kind, query.accountId, query.fromMillis, query.untilMillis, filterCats, ids, limit).executeAsList()
    } else {
        q.searchFilteredTextWalk(fts, short1, short2, query.currency, query.minMinor, query.maxMinor, query.kind, query.accountId, query.fromMillis, query.untilMillis, filterCats, ids, limit).executeAsList()
    }
}

/** A window of [NARROW_WINDOW_MS] or less (both ends set): the plans walk the date index for it when the words match more than [NARROW_WINDOW_MIN_MATCHES] entries. */
internal val SearchQuery.isNarrow: Boolean get() = fromMillis != Long.MIN_VALUE && untilMillis != Long.MAX_VALUE && untilMillis - fromMillis <= NARROW_WINDOW_MS

/** Every entry with [SearchQuery.tag] that the other filters keep (newest first, at most [TAGGED_SCAN_LIMIT]); the words are the caller's to apply. */
internal fun ExpensesDb.taggedRows(query: SearchQuery): List<Entry> =
    schemaQueries.searchTagged(query.tag!!, query.currency, query.minMinor, query.maxMinor, query.kind, query.accountId, query.fromMillis, query.untilMillis, if (query.categoryIds != null) 1L else 0L, query.categoryIds ?: listOf(""), TAGGED_SCAN_LIMIT).executeAsList()

/** The words of [text] too short for the trigram index (1 or 2 characters). */
internal fun shortWords(text: String): List<String> = text.split(Regex("\\s+")).filter { it.isNotEmpty() && it.length < MIN_INDEXED_LENGTH }

/** Makes user text safe inside a LIKE pattern: `%` and `_` are searched literally (the queries declare `\` as the escape character). */
internal fun likeEscape(text: String): String = text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
