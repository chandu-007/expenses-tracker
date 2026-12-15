package app.expenses.core.domain

/**
 * The head of a trip's page with a daily budget (0.20, Slice 174, decision 25; board Trip): "₹12,400 of ₹24,000" (the daily budget times the trip's days), the status in rule 7's words with the tick at
 * today, and "₹3,867 a day for the 3 days left keeps you on budget". Pure: from the trip and the summary the page already reads.
 */
object TripHero {
    /** [budgetMinor] for the whole trip; [level] and [word] of rule 7; [elapsed] the share of the days gone (today counted) for the tick; [aDayMinor] what is left a day for [daysLeft], null when nothing is. */
    data class Hero(val budgetMinor: Long, val level: PaceLevel, val word: String, val elapsed: Float, val aDayMinor: Long?, val daysLeft: Int, val started: Boolean)

    /** Null without a daily budget. [money] words an amount in whole units ("₹2,140") for "Over by ₹2,140". */
    fun of(trip: Trip, s: TripSummary, money: (Long) -> String): Hero? {
        val budget = TripRules.totalBudgetMinor(trip) ?: return null
        val spent = s.totalMinor
        val elapsed = if (s.daysTotal <= 0) 0f else s.daysElapsed.toFloat() / s.daysTotal
        val level = PaceMath.level(spent, budget, elapsed, s.daysElapsed.coerceAtLeast(1), s.daysTotal)
        val word = PaceMath.statusWord(level, PaceMath.isWellUnder(spent.toFloat() / budget, elapsed), money(spent - budget))
        val daysLeft = when (s.phase) { TripPhase.UPCOMING -> s.daysTotal; TripPhase.ACTIVE -> s.daysTotal - s.daysElapsed; TripPhase.PAST -> 0 }
        val left = budget - spent
        return Hero(budget, level, word, elapsed, if (daysLeft > 0 && left > 0) left / daysLeft else null, daysLeft, s.phase != TripPhase.UPCOMING)
    }

    /** "₹3,867 a day for the 3 days left keeps you on budget"; before the trip "… for the 6 days …"; on its last day "… for the last day …"; empty when nothing is left or no day is. */
    fun aDayLine(h: Hero, aDayText: String): String = when {
        h.aDayMinor == null -> ""
        !h.started -> "$aDayText a day for the ${h.daysLeft} ${if (h.daysLeft == 1) "day" else "days"} keeps you on budget"
        h.daysLeft == 1 -> "$aDayText a day for the last day keeps you on budget"
        else -> "$aDayText a day for the ${h.daysLeft} days left keeps you on budget"
    }
}
