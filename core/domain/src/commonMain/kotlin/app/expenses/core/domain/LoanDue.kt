package app.expenses.core.domain

import kotlinx.datetime.LocalDate

/**
 * Release 0.21 (plan decisions 4 to 6): the day a person's balance is due back, in words. "due today", "due 15 Jan" (with the year when it is not this year's), or, once past,
 * "overdue since 2 Jan", which the list and the person page draw in the watch colour (amber), never red. A zero balance has no due date.
 */
object LoanDue {
    data class Line(val text: String, val overdue: Boolean)

    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    /** "15 Jan", or "15 Jan 2027" when [day] is not in [today]'s year. */
    fun dayText(day: LocalDate, today: LocalDate): String = "${day.dayOfMonth} ${MONTHS[day.monthNumber - 1]}" + if (day.year != today.year) " ${day.year}" else ""

    /** The date on its own, for the person page's "Due back by" row: "Today", "29 Dec", "2 Dec · overdue". Null as for [line]. */
    fun dateLine(dueDay: Long?, balanceMinor: Long, today: LocalDate): Line? {
        if (dueDay == null || balanceMinor == 0L) return null
        val day = LocalDate.fromEpochDays(dueDay.toInt())
        val left = dueDay - today.toEpochDays()
        return when {
            left == 0L -> Line("Today", false)
            left > 0 -> Line(dayText(day, today), false)
            else -> Line("${dayText(day, today)} · overdue", true)
        }
    }

    /** The line for a balance of [balanceMinor] due on [dueDay] (days since 1970-01-01), or null when there is no date or nothing is owed either way. */
    fun line(dueDay: Long?, balanceMinor: Long, today: LocalDate): Line? {
        if (dueDay == null || balanceMinor == 0L) return null
        val day = LocalDate.fromEpochDays(dueDay.toInt())
        val left = dueDay - today.toEpochDays()
        return when {
            left == 0L -> Line("due today", false)
            left > 0 -> Line("due ${dayText(day, today)}", false)
            else -> Line("overdue since ${dayText(day, today)}", true)
        }
    }
}
