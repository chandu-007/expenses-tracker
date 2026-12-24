package app.expenses.core.domain

/**
 * Slice 152 (0.19 decision 7): the timing line under each switch of Notifications, built from the stored [NotificationPrefs], so the line always says what the app will do ("3 days before, the day before
 * and on the day, from 9 am"). The controls behind each line (the hour, the days ahead, the warning level, quiet hours) open in the page's "When" sheet.
 */
object NotificationTimings {
    /** An hour of the day as people say it: "9 am", "12 pm", "6 pm", "12 am". */
    fun hour(h: Int): String = when {
        h == 0 -> "12 am"
        h < 12 -> "$h am"
        h == 12 -> "12 pm"
        else -> "${h - 12} pm"
    }

    /** A minute of the day as a 24-hour clock: "22:00". */
    fun clock(minute: Int): String = "${(minute / 60).toString().padStart(2, '0')}:${(minute % 60).toString().padStart(2, '0')}"

    /** Bills, repeating expenses and card due dates: the days ahead that are on, then the day itself (always), from the reminder hour. Overdue ones are reminded once a day for a week. */
    fun bills(p: NotificationPrefs): String {
        val days = listOfNotNull("3 days before".takeIf { p.billAhead3 }, "the day before".takeIf { p.billAhead1 }, "on the day")
        val said = if (days.size == 1) days[0] else days.dropLast(1).joinToString(", ") + " and " + days.last()
        return said.replaceFirstChar { it.uppercase() } + ", from ${hour(p.billHour)}"
    }

    /** Money lent or borrowed (release 0.21): "On the due day, from 9 am". */
    fun loans(p: NotificationPrefs): String = "On the due day, from ${hour(p.billHour)}"

    /** Budget near or over: "At 80% and when you go over". */
    fun budgets(p: NotificationPrefs): String = "At ${p.budgetNearPercent}% and when you go over"

    /** The weekly recap goes out early in the week, from the reminder hour. */
    fun recap(p: NotificationPrefs): String = "Early in the week, from ${hour(p.billHour)}: last week in three lines"

    /** Quiet hours: "22:00 to 07:00 · held until it ends"; off (or a window of no length) says that notices arrive when due. */
    fun quiet(p: NotificationPrefs): String = when {
        !p.quietEnabled -> "Off · notices arrive when they are due"
        p.quietStartMinute == p.quietEndMinute -> "Start and end are the same, so nothing is held"
        else -> "${clock(p.quietStartMinute)} to ${clock(p.quietEndMinute)} · held until it ends"
    }
}
