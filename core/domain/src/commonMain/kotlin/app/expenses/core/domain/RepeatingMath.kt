package app.expenses.core.domain

import kotlinx.datetime.LocalDate

/**
 * The figures of the Repeating page's head (0.20, Slice 170, decisions 13 and 14; board Recurring): what the repeating expenses come to in a month, the share of a monthly budget that is spoken for
 * before anything else is spent, and the "Put yearly bills aside" sentence. Pure: the page passes what it already has loaded (no query).
 */
object RepeatingMath {
    /** One repeating expense as the head needs it: its fixed amount (null when it differs each time), how it repeats, and whether it still has a date to come. */
    data class Item(val amountMinor: Long?, val schedule: Schedule, val active: Boolean)

    /**
     * What one occurrence of [amountMinor] every [schedule] comes to in a month, rounded half up: daily × 365 / 12, weekly × 52 / 12, monthly as it is, yearly / 12, each divided by how many units
     * apart the occurrences are.
     */
    fun monthlyMinor(amountMinor: Long, schedule: Schedule): Long {
        val every = schedule.every.coerceAtLeast(1).toLong()
        val (num, den) = when (schedule.unit) {
            RepeatUnit.DAY -> amountMinor * 365 to 12 * every
            RepeatUnit.WEEK -> amountMinor * 52 to 12 * every
            RepeatUnit.MONTH -> amountMinor to every
            RepeatUnit.YEAR -> amountMinor to 12 * every
        }
        return (num + den / 2) / den
    }

    /** The head's figures: [totalMinor] a month from the expenses that still repeat and have a fixed amount, and [varying] of those that still repeat but differ each time (not counted). */
    data class Monthly(val totalMinor: Long, val varying: Int)

    /** [items] are the repeating EXPENSES (incomes and transfers are not spoken-for money); one that has ended counts nothing. */
    fun monthly(items: List<Item>): Monthly {
        var total = 0L; var varying = 0
        for (i in items) {
            if (!i.active) continue
            val a = i.amountMinor
            if (a == null || a <= 0) varying++ else total += monthlyMinor(a, i.schedule)
        }
        return Monthly(total, varying)
    }

    /** The share of a monthly limit of [limitMinor] that [totalMinor] takes, in whole per cent rounded half up; null without a limit. It may be above 100. */
    fun share(totalMinor: Long, limitMinor: Long?): Int? {
        if (limitMinor == null || limitMinor <= 0) return null
        return ((totalMinor * 100 + limitMinor / 2) / limitMinor).toInt()
    }

    /**
     * The line under the figure: "50% of your ₹75,000 budget is spoken for before you spend a rupee" with a monthly limit ([limitText] in whole rupees), else "Spoken for before you spend a rupee".
     */
    fun spokenForLine(share: Int?, limitText: String?): String =
        if (share != null && limitText != null) "$share% of your $limitText budget is spoken for before you spend a rupee"
        else "Spoken for before you spend a rupee"

    /** "Not counting 1 that changes each time" / "… 2 that change each time"; empty when none. */
    fun varyingLine(varying: Int): String = when (varying) {
        0 -> ""
        1 -> "Not counting 1 that changes each time"
        else -> "Not counting $varying that change each time"
    }

    /** A bill to put aside for: its name, its amount as words ("₹14,400"), and the day it is next due. */
    data class Aside(val name: String, val amountText: String, val due: LocalDate)

    /** At most this many bills are named in the sentence; the rest are counted ("and 2 more"). */
    const val NAMED = 3

    /**
     * The board's sentence: "Car insurance (₹14,400 in March) and Amazon Prime (₹1,499 in July) cost ₹1,325 a month if you set money aside now." ([perMonthText] is the sum to put aside a month).
     * With the switch on, the end says what the app does: "… cost ₹1,325 a month, taken off safe to spend." Bills in the order given (the page passes them by due date). Empty for none.
     */
    fun asideSentence(bills: List<Aside>, perMonthText: String, on: Boolean): String {
        if (bills.isEmpty()) return ""
        val named = bills.take(NAMED).map { "${it.name} (${it.amountText} in ${monthName(it.due)})" }
        val rest = bills.size - named.size
        val list = when {
            rest > 0 -> named.joinToString(", ") + " and $rest more"
            named.size == 1 -> named[0]
            else -> named.dropLast(1).joinToString(", ") + " and " + named.last()
        }
        val verb = if (bills.size == 1) "costs" else "cost"
        return if (on) "$list $verb $perMonthText a month, taken off safe to spend." else "$list $verb $perMonthText a month if you set money aside now."
    }

    private fun monthName(d: LocalDate): String = d.month.name.lowercase().replaceFirstChar { it.uppercase() }
}
