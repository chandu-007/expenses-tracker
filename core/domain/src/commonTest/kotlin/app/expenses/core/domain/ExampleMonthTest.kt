package app.expenses.core.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExampleMonthTest {
    @Test
    fun theCardSaysWhatIsLeftOfTheLimitAndTheBarIsTheShareSpent() {
        assertEquals(ExampleMonth.limitMinor - ExampleMonth.spentMinor, ExampleMonth.leftMinor)
        assertTrue(ExampleMonth.leftMinor > 0, "the example is under its budget")
        assertEquals(ExampleMonth.spentMinor.toFloat() / ExampleMonth.limitMinor, ExampleMonth.spentShare)
        assertTrue(ExampleMonth.rows.sumOf { it.minor } <= ExampleMonth.spentMinor, "the rows drawn are part of what was spent")
    }

    @Test
    fun theRowsAreAFewBelievableExpenses() {
        val rows = ExampleMonth.rows
        assertTrue(rows.size in 2..3, "the board draws two rows")
        assertTrue(rows.all { it.merchant.isNotBlank() && it.minor > 0 })
        assertEquals(rows.size, ExampleMonth.merchants.toSet().size, "no merchant twice")
        assertTrue(ExampleMonth.spentMinor in 500_000L..5_000_000L, "a plausible figure in rupees, not paise or lakhs")
        assertTrue(rows.first { it.merchant == "Chai" }.minor < rows.first { it.merchant == "Groceries" }.minor)
    }

    @Test
    fun anExampleRowIsPlainDisplayDataBuiltFromTextAndNumbersOnly() {
        // no id, account, kind or currency: nothing here can be handed to a store as an entry, and the file imports nothing from the ledger package
        val row = ExampleMonth.rows.first()
        assertEquals(ExampleRow(row.merchant, row.minor), row)
        assertEquals(row, row.copy())
    }
}
