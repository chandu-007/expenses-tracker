package app.expenses.core.domain

/**
 * One line of the Example card a fresh install shows in the welcome. Display-only: it has no id, no account and no entry kind, and nothing in the app accepts it where an entry, a store or a total is
 * expected. [minor] is in minor units of whatever currency the screen draws it in.
 */
data class ExampleRow(val merchant: String, val minor: Long)

/**
 * The made-up month drawn (dimmed, labelled "Example") in the welcome so the first screen shows what the app will look like once it has data (board Welcome: "Left to spend ₹18,400", the bar, "Chai ₹20",
 * "Groceries ₹1,120"). These are constants for drawing and nothing else: they are never written to the ledger, never counted in a total, a widget, a backup, a report or a notification, and are not
 * built from `Expense`, `EntryId` or any store type.
 */
object ExampleMonth {
    /** The latest expenses, newest first, like Home's list. */
    val rows: List<ExampleRow> = listOf(
        ExampleRow("Chai", minor = 2_000),
        ExampleRow("Groceries", minor = 112_000),
    )

    /** The month's budget limit the card counts down from. */
    const val limitMinor: Long = 4_400_000

    /** What was spent this month: the rows and the ones before them. */
    const val spentMinor: Long = 2_560_000

    /** "Left to spend": the limit less what was spent. */
    const val leftMinor: Long = limitMinor - spentMinor

    /** The bar: the share of the limit spent. */
    val spentShare: Float = spentMinor.toFloat() / limitMinor

    /** The names an example row can have, for proving none of them ever reaches a real ledger. */
    val merchants: List<String> = rows.map { it.merchant }
}
