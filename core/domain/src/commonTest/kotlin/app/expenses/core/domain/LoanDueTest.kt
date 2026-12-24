package app.expenses.core.domain

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LoanDueTest {
    private val today = LocalDate(2026, 12, 24)
    private fun d(y: Int, m: Int, day: Int) = LocalDate(y, m, day).toEpochDays().toLong()

    @Test
    fun theLineSaysWhenInWordsAndOverdueOnlyOncePast() {
        assertEquals(LoanDue.Line("due today", false), LoanDue.line(d(2026, 12, 24), 500, today))
        assertEquals(LoanDue.Line("due 31 Dec", false), LoanDue.line(d(2026, 12, 31), -500, today))
        assertEquals(LoanDue.Line("due 15 Jan 2027", false), LoanDue.line(d(2027, 1, 15), 500, today))
        assertEquals(LoanDue.Line("overdue since 2 Dec", true), LoanDue.line(d(2026, 12, 2), 500, today))
        assertEquals(LoanDue.Line("overdue since 20 Nov 2025", true), LoanDue.line(d(2025, 11, 20), 500, today))
    }

    @Test
    fun thePersonPageSaysTheDateOnly() {
        assertEquals(LoanDue.Line("Today", false), LoanDue.dateLine(d(2026, 12, 24), 500, today))
        assertEquals(LoanDue.Line("29 Dec", false), LoanDue.dateLine(d(2026, 12, 29), 500, today))
        assertEquals(LoanDue.Line("2 Dec · overdue", true), LoanDue.dateLine(d(2026, 12, 2), -500, today))
        assertNull(LoanDue.dateLine(d(2026, 12, 2), 0, today))
    }

    @Test
    fun noDateOrNothingOwedMeansNoLine() {
        assertNull(LoanDue.line(null, 500, today))
        assertNull(LoanDue.line(d(2026, 12, 31), 0, today))
    }
}
