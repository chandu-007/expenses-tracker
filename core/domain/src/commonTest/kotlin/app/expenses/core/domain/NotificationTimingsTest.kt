package app.expenses.core.domain

import kotlin.test.Test
import kotlin.test.assertEquals

/** Slice 152: the line under each Notifications switch says what the stored settings do. */
class NotificationTimingsTest {
    @Test
    fun theBillsLineNamesTheDaysThatAreOnAndTheHour() {
        assertEquals("3 days before, the day before and on the day, from 9 am", NotificationTimings.bills(NotificationPrefs()))
        assertEquals("The day before and on the day, from 9 am", NotificationTimings.bills(NotificationPrefs(billAhead3 = false)))
        assertEquals("3 days before and on the day, from 6 pm", NotificationTimings.bills(NotificationPrefs(billAhead1 = false, billHour = 18)))
        assertEquals("On the day, from 12 am", NotificationTimings.bills(NotificationPrefs(billAhead3 = false, billAhead1 = false, billHour = 0)))
        assertEquals("12 pm", NotificationTimings.hour(12))
        assertEquals("11 pm", NotificationTimings.hour(23))
    }

    @Test
    fun theBudgetRecapAndQuietLinesFollowTheirSettings() {
        assertEquals("At 80% and when you go over", NotificationTimings.budgets(NotificationPrefs()))
        assertEquals("At 50% and when you go over", NotificationTimings.budgets(NotificationPrefs(budgetNearPercent = 50)))
        assertEquals("Early in the week, from 8 am: last week in three lines", NotificationTimings.recap(NotificationPrefs(billHour = 8)))
        assertEquals("22:00 to 07:00 · held until it ends", NotificationTimings.quiet(NotificationPrefs()))
        assertEquals("Off · notices arrive when they are due", NotificationTimings.quiet(NotificationPrefs(quietEnabled = false)))
        assertEquals("Start and end are the same, so nothing is held", NotificationTimings.quiet(NotificationPrefs(quietStartMinute = 60, quietEndMinute = 60)))
    }
}
