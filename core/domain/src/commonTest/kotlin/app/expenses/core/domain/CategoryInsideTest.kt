package app.expenses.core.domain

import kotlinx.datetime.DayOfWeek
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Categories page's "what is inside" and its total's words (Slice 166). Invented names. */
class CategoryInsideTest {
    private fun c(cat: String, payee: String, uses: Long) = CategoryInside.PayeeCount(cat, payee, uses)

    @Test
    fun theThreePayeesPaidMostOftenComeFirstWithTiesByNameAndOneNameInAnyCase() {
        val top = CategoryInside.topPayees(listOf(
            c("food", "Zomato", 4), c("food", "Swiggy", 9), c("food", "Chai Tapri", 4), c("food", "swiggy ", 2), c("food", "Dosa Point", 1),
            c("bills", "Airtel", 1),
        ))
        assertEquals(listOf("Swiggy", "Chai Tapri", "Zomato"), top["food"])
        assertEquals(listOf("Airtel"), top["bills"])
    }

    @Test
    fun aParentNamesItsChildrenElseThePayeesElseTheEntries() {
        assertEquals("Electricity, Internet, Phone · 3 inside", CategoryInside.line(listOf("Electricity", "Internet", "Phone"), listOf("BESCOM"), 40))
        assertEquals("Rent, Maintenance, Repairs, … · 5 inside", CategoryInside.line(listOf("Rent", "Maintenance", "Repairs", "Furniture", "Cleaning"), null, 0))
        assertEquals("Swiggy, Chai Tapri", CategoryInside.line(emptyList(), listOf("Swiggy", "Chai Tapri"), 12))
        assertEquals("12 entries", CategoryInside.line(emptyList(), emptyList(), 12))
        assertEquals("1 entry", CategoryInside.line(emptyList(), null, 1))
        assertEquals("Not used yet", CategoryInside.line(emptyList(), null, 0))
    }

    @Test
    fun theTotalSaysThisMonthOnlyForTheCalendarMonth() {
        assertEquals("this month", CategoryInside.totalLabel(BudgetPeriod.Monthly(1)))
        assertEquals("this period", CategoryInside.totalLabel(BudgetPeriod.Monthly(25)))
        assertEquals("this period", CategoryInside.totalLabel(BudgetPeriod.Weekly(DayOfWeek.MONDAY)))
    }
}
