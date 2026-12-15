package app.expenses.core.domain

/**
 * "What is inside" a category on the Categories page (0.20, Slice 166, decision 9): a parent names its children ("Electricity, Internet, Phone · 3 inside"), any other category the three payees it paid
 * most often in the last [DAYS] days ("Swiggy, Chai Tapri, Zomato"), else how many entries it has. The payee counts come from ONE grouped read when the page opens; this ranks and words them.
 */
object CategoryInside {
    /** How far back the payees are counted. */
    const val DAYS = 90

    /** How often [payee] was paid from [categoryId] (one row of the grouped read). */
    data class PayeeCount(val categoryId: String, val payee: String, val uses: Long)

    /** The [n] payees each category paid most often, most first (ties by name, so the line does not change between opens); the same name in other letter case is one payee. */
    fun topPayees(rows: List<PayeeCount>, n: Int = 3): Map<String, List<String>> =
        rows.groupBy { it.categoryId }.mapValues { (_, list) ->
            list.groupBy { it.payee.trim().lowercase() }.values
                .map { same -> same.maxBy { it.uses }.payee.trim() to same.sumOf { it.uses } }
                .sortedWith(compareByDescending<Pair<String, Long>> { it.second }.thenBy { it.first.lowercase() })
                .take(n).map { it.first }
        }

    /** The line under a category's name: its children (a parent), else its top payees, else its entry count ("Not used yet" with none). */
    fun line(children: List<String>, payees: List<String>?, entries: Long): String = when {
        children.isNotEmpty() -> children.take(3).joinToString(", ") + (if (children.size > 3) ", …" else "") + " · ${children.size} inside"
        !payees.isNullOrEmpty() -> payees.joinToString(", ")
        entries == 0L -> "Not used yet"
        else -> "$entries ${if (entries == 1L) "entry" else "entries"}"
    }

    /** The words under a category's total (decision 11): "this month" when the budget period is the calendar month, else "this period". */
    fun totalLabel(period: BudgetPeriod): String = if (period is BudgetPeriod.Monthly && period.startDay == 1) "this month" else "this period"
}
