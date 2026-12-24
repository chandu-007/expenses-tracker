package app.expenses.core.domain.ledger

import app.expenses.core.domain.Math2

/**
 * floor(a * b / c) and (a * b) mod c, exactly, for 0 <= a, 0 <= b <= c and c > 0, also when a * b does not fit in a Long (an amount over about 3 crore rupees in paise split by
 * weights of the same size: the product of two such numbers overflows; until 0.20 that threw, which on iPhone ended the app on its save). a * b is taken as 128 bits and divided one
 * bit at a time; the quotient fits because b <= c.
 */
private fun mulDivRem(a: Long, b: Long, c: Long): Pair<Long, Long> {
    val x = a.toULong(); val y = b.toULong()
    val xH = x shr 32; val xL = x and 0xFFFFFFFFuL; val yH = y shr 32; val yL = y and 0xFFFFFFFFuL
    val ll = xL * yL; val lh = xL * yH; val hl = xH * yL; val hh = xH * yH
    val mid = (ll shr 32) + (lh and 0xFFFFFFFFuL) + (hl and 0xFFFFFFFFuL)
    val lo = (ll and 0xFFFFFFFFuL) or (mid shl 32)
    val hi = hh + (lh shr 32) + (hl shr 32) + (mid shr 32)
    val d = c.toULong()
    var rem = 0uL; var q = 0uL
    for (i in 127 downTo 0) {
        val bit = if (i >= 64) (hi shr (i - 64)) and 1uL else (lo shr i) and 1uL
        rem = (rem shl 1) or bit // rem < d <= 2^63: no bit is lost
        if (rem >= d) { rem -= d; if (i < 64) q = q or (1uL shl i) }
    }
    return q.toLong() to rem.toLong()
}

/** floor([total] × [weight] / [sum]), exactly, for 0 <= total and 0 < weight <= sum (no overflow: see [mulDivRem]). */
internal fun floorPart(total: Long, weight: Long, sum: Long): Long = mulDivRem(total, weight, sum).first

/**
 * Splits [total] minor units across [weights] proportionally with no rounding loss
 * (largest-remainder method; ties go to the earlier index). The result always sums to [total].
 */
internal fun allocate(total: Long, weights: List<Long>): List<Long> {
    require(total >= 0) { "total must not be negative" }
    require(weights.isNotEmpty() && weights.all { it > 0 }) { "weights must be positive" }
    val sum = weights.fold(0L) { acc, w -> Math2.addExact(acc, w) }
    val floors = LongArray(weights.size)
    val remainders = LongArray(weights.size)
    var assigned = 0L
    for (i in weights.indices) {
        val (floor, remainder) = mulDivRem(total, weights[i], sum)
        floors[i] = floor
        remainders[i] = remainder
        assigned += floors[i]
    }
    var leftover = (total - assigned).toInt()
    val order = weights.indices.sortedWith(compareByDescending<Int> { remainders[it] }.thenBy { it })
    for (i in order) {
        if (leftover == 0) break
        floors[i] += 1
        leftover--
    }
    return floors.toList()
}
