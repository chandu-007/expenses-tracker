package app.expenses.core.domain

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Slice 170: the Repeating page's monthly total, its share of a monthly budget and the "Put yearly bills aside" sentence. */
class RepeatingMathTest {
    private val day = LocalDate(2026, 12, 15)
    private fun s(unit: RepeatUnit, every: Int = 1) = Schedule(unit, every, day)

    @Test
    fun eachScheduleIsTurnedIntoAMonthRoundedHalfUp() {
        assertEquals(1_800_000, RepeatingMath.monthlyMinor(1_800_000, s(RepeatUnit.MONTH)))
        assertEquals(120_000, RepeatingMath.monthlyMinor(1_440_000, s(RepeatUnit.YEAR)), "₹14,400 a year is ₹1,200 a month")
        assertEquals(43_600, RepeatingMath.monthlyMinor(130_800, s(RepeatUnit.MONTH, 3)), "every 3 months")
        assertEquals(43_333, RepeatingMath.monthlyMinor(10_000, s(RepeatUnit.WEEK)), "₹100 a week: 5,200 / 12 = 433.33")
        assertEquals(304_167, RepeatingMath.monthlyMinor(10_000, s(RepeatUnit.DAY)), "₹100 a day: 36,500 / 12 = 3,041.666…")
        assertEquals(152_083, RepeatingMath.monthlyMinor(10_000, s(RepeatUnit.DAY, 2)))
        assertEquals(1, RepeatingMath.monthlyMinor(6, s(RepeatUnit.YEAR)), "0.5 rounds up")
        assertEquals(0, RepeatingMath.monthlyMinor(5, s(RepeatUnit.YEAR)))
    }

    @Test
    fun theTotalCountsOnlyWhatStillRepeatsWithAFixedAmountAndCountsTheOnesThatVary() {
        val m = RepeatingMath.monthly(listOf(
            RepeatingMath.Item(1_800_000, s(RepeatUnit.MONTH), active = true),
            RepeatingMath.Item(1_440_000, s(RepeatUnit.YEAR), active = true),
            RepeatingMath.Item(null, s(RepeatUnit.MONTH), active = true),
            RepeatingMath.Item(500_000, s(RepeatUnit.MONTH), active = false), // ended
            RepeatingMath.Item(null, s(RepeatUnit.MONTH), active = false),
        ))
        assertEquals(RepeatingMath.Monthly(1_920_000, 1), m)
        assertEquals(RepeatingMath.Monthly(0, 0), RepeatingMath.monthly(emptyList()))
    }

    @Test
    fun theShareIsOfAMonthlyLimitOnlyAndMayPassAHundred() {
        assertEquals(50, RepeatingMath.share(3_784_300, 7_500_000))
        assertEquals(51, RepeatingMath.share(3_787_500, 7_500_000), "50.5 rounds up")
        assertEquals(160, RepeatingMath.share(1_600_000, 1_000_000))
        assertNull(RepeatingMath.share(1_000, null))
        assertNull(RepeatingMath.share(1_000, 0))
        assertEquals("50% of your ₹75,000 budget is spoken for before you spend a rupee", RepeatingMath.spokenForLine(50, "₹75,000"))
        assertEquals("Spoken for before you spend a rupee", RepeatingMath.spokenForLine(null, null))
        assertEquals("", RepeatingMath.varyingLine(0))
        assertEquals("Not counting 1 that changes each time", RepeatingMath.varyingLine(1))
        assertEquals("Not counting 2 that change each time", RepeatingMath.varyingLine(2))
    }

    @Test
    fun theYearlySentenceNamesUpToThreeBillsWithTheirMonth() {
        val car = RepeatingMath.Aside("Car insurance", "₹14,400", LocalDate(2027, 3, 4))
        val prime = RepeatingMath.Aside("Amazon Prime", "₹1,499", LocalDate(2027, 7, 1))
        assertEquals("Car insurance (₹14,400 in March) and Amazon Prime (₹1,499 in July) cost ₹1,325 a month if you set money aside now.", RepeatingMath.asideSentence(listOf(car, prime), "₹1,325", on = false))
        assertEquals("Car insurance (₹14,400 in March) costs ₹1,200 a month, taken off safe to spend.", RepeatingMath.asideSentence(listOf(car), "₹1,200", on = true))
        val lic = RepeatingMath.Aside("LIC", "₹5,000", LocalDate(2027, 2, 1))
        assertEquals("Car insurance (₹14,400 in March), Amazon Prime (₹1,499 in July) and LIC (₹5,000 in February) cost ₹2,000 a month if you set money aside now.", RepeatingMath.asideSentence(listOf(car, prime, lic), "₹2,000", on = false))
        assertEquals("Car insurance (₹14,400 in March), Amazon Prime (₹1,499 in July), LIC (₹5,000 in February) and 1 more cost ₹2,100 a month if you set money aside now.", RepeatingMath.asideSentence(listOf(car, prime, lic, car), "₹2,100", on = false))
        assertEquals("", RepeatingMath.asideSentence(emptyList(), "₹0", on = false))
    }
}
