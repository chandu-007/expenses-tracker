package app.expenses.core.domain

import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Slice 174: the trip page's head, "₹12,400 of ₹24,000", the status in rule 7's words and what is left a day. Days are numbers, so nothing depends on the date the test runs. */
class TripHeroTest {
    private val utc = TimeZone.UTC
    private val start = 20_000L
    private fun trip(daily: Long? = 400_000) = Trip("t", "Goa", "Trip: Goa", start, start + 5, true, daily) // 6 days
    private fun spent(minor: Long, onDay: Long = start) = listOf(TripLine("a", onDay * 86_400_000L + 3_600_000L, "Food", minor))
    private fun hero(minor: Long, today: Long, daily: Long? = 400_000) = TripHero.of(trip(daily), TripSummaryMath.of(trip(daily), spent(minor), utc, today)) { "₹" + it / 100 }

    @Test
    fun onDayThreeOfSixTheBudgetIsTheDailyTimesTheDaysAndWhatIsLeftIsSharedOverTheDaysLeft() {
        val h = hero(1_240_000, today = start + 2)!!
        assertEquals(2_400_000, h.budgetMinor)
        assertEquals(0.5f, h.elapsed)
        assertEquals(3, h.daysLeft)
        assertEquals(386_666, h.aDayMinor, "(24,000 − 12,400) / 3")
        assertEquals("A little ahead", h.word, "51.7% spent with half the days gone")
        assertEquals("₹3,866 a day for the 3 days left keeps you on budget", TripHero.aDayLine(h, "₹3,866"))
    }

    @Test
    fun overTheBudgetSaysByHowMuchAndOffersNothingADay() {
        val h = hero(2_614_000, today = start + 3)!!
        assertEquals(PaceLevel.OVER, h.level); assertEquals("Over by ₹2140", h.word)
        assertNull(h.aDayMinor); assertEquals("", TripHero.aDayLine(h, "x"))
    }

    @Test
    fun beforeTheTripEveryDayIsLeftAndOnTheLastDayItIsTheLastDay() {
        val before = hero(0, today = start - 3)!!
        assertEquals(6, before.daysLeft); assertEquals(400_000, before.aDayMinor)
        assertEquals("₹4,000 a day for the 6 days keeps you on budget", TripHero.aDayLine(before, "₹4,000"))
        val last = hero(1_000_000, today = start + 4)!!
        assertEquals(1, last.daysLeft); assertEquals("₹14,000 a day for the last day keeps you on budget", TripHero.aDayLine(last, "₹14,000"))
        assertEquals(0, hero(100, today = start + 10)!!.daysLeft, "after the trip nothing is left to plan")
    }

    @Test
    fun withoutADailyBudgetThereIsNoHead() = assertNull(hero(1_000, today = start, daily = null))
}
