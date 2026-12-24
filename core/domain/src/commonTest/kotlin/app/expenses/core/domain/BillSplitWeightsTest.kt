package app.expenses.core.domain

import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.Expense
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Release 0.21 (Slice 182): sharing a bill by percent or by shares. Every split adds up to the bill to the paisa; an odd paisa stays with you. */
class BillSplitWeightsTest {
    @Test
    fun percentsAreReadWithUpToTwoDecimals() {
        assertEquals(3_333L, BillSplit.parsePercent("33.33")); assertEquals(4_000L, BillSplit.parsePercent(" 40 ")); assertEquals(1_250L, BillSplit.parsePercent("12.5")); assertEquals(1L, BillSplit.parsePercent("0.01"))
        for (bad in listOf("", "0", "0.00", "100", "33.333", "-5", "4o", "1,5")) assertNull(BillSplit.parsePercent(bad), bad)
        assertEquals(3L, BillSplit.parseShares("3")); assertNull(BillSplit.parseShares("0")); assertNull(BillSplit.parseShares("100")); assertNull(BillSplit.parseShares("1.5"))
    }

    @Test
    fun aThirdEachLeavesTheOddPaisaWithYou() {
        val (friends, mine) = BillSplit.byPercent(100_00, listOf(3_333, 3_333))!!
        assertEquals(listOf(33_33L, 33_33L), friends); assertEquals(33_34L, mine)
        val (f2, m2) = BillSplit.byShares(100_00, 1, listOf(1, 1))!!
        assertEquals(listOf(33_33L, 33_33L), f2); assertEquals(33_34L, m2)
    }

    @Test
    fun friendsGetTheirPartRoundedDownAndYouKeepTheRest() {
        // ₹1,000 by 2 : 1 : 3: Asha 1/6 = ₹166.666… → ₹166.66, Ravi ₹500.00, you the rest ₹333.34
        val (friends, mine) = BillSplit.byShares(1_000_00, 2, listOf(1, 3))!!
        assertEquals(listOf(166_66L, 500_00L), friends); assertEquals(333_34L, mine)
        // ₹10 by 33.33% each: ₹3.33 each, you ₹3.34
        assertEquals(listOf(3_33L, 3_33L) to 3_34L, BillSplit.byPercent(10_00, listOf(3_333, 3_333)))
        // ₹1 by shares 1 : 1 : 1 : 1 (four friends): 20 paise each, you 20
        assertEquals(listOf(20L, 20L, 20L, 20L) to 20L, BillSplit.byShares(1_00, 1, listOf(1, 1, 1, 1)))
        // ₹100.01 by 1 : 1 : 1: friends ₹33.33 each, you ₹33.35
        assertEquals(listOf(33_33L, 33_33L) to 33_35L, BillSplit.byShares(100_01, 1, listOf(1, 1)))
    }

    @Test
    fun sharesWeighAsTyped() {
        val (friends, mine) = BillSplit.byShares(1_200_00, 2, listOf(1, 3))!!
        assertEquals(listOf(200_00L, 600_00L), friends); assertEquals(400_00L, mine)
    }

    @Test
    fun whatLeavesYouNothingOrIsTooSmallIsRefused() {
        assertNull(BillSplit.byPercent(100_00, listOf(5_000, 5_000)), "100% to friends leaves you nothing")
        assertNull(BillSplit.byPercent(100_00, listOf(6_000, 5_000)))
        assertNull(BillSplit.byPercent(2, listOf(1, 1)), "a 2-paisa bill cannot give three people a paisa each")
        assertNull(BillSplit.byShares(2, 1, listOf(1, 1)))
        assertEquals(listOf(1L, 1L) to 1L, BillSplit.byShares(3, 1, listOf(1, 1)))
        assertNull(BillSplit.byShares(100, 0, listOf(1))); assertNull(BillSplit.byPercent(100, emptyList()))
    }

    @Test
    fun bigBillsAndRandomWeightsAlwaysAddUp() {
        // over ₹3 crore in paise by weights of the same size: allocate's 128-bit path
        val big = 3_50_00_000_00L
        val (bf, bm) = BillSplit.byPercent(big, listOf(3_333, 1))!!
        assertEquals(big, bf.sum() + bm)
        val r = Random(21)
        repeat(2_000) {
            val total = r.nextLong(1, 10_000_000_00L)
            val n = r.nextInt(1, 8)
            val shares = List(n) { r.nextLong(1, 100) }
            BillSplit.byShares(total, r.nextLong(1, 100), shares)?.let { (f, m) -> assertEquals(total, f.sum() + m); assertTrue(f.all { it > 0 } && m > 0) }
            val pct = List(n) { r.nextLong(1, 10_000L / (n + 1)) }
            BillSplit.byPercent(total, pct)?.let { (f, m) -> assertEquals(total, f.sum() + m) }
        }
    }

    @Test
    fun aDraftByPercentOrSharesBuildsAnExpenseWithThoseShares() {
        val inr = Currency.INR
        val base = EntryDraft(null, DraftKind.EXPENSE, "900", "food", accountId = "bank", occurredAt = 1, splitWith = listOf("p1", "p2"))
        val byPct = (EntryDrafts.build(base.copy(splitBy = SplitWeighting.PERCENT, splitWeights = listOf("50", "25")), EntryId("x"), inr) as DraftResult.Ok).entry as Expense
        assertEquals(listOf(225_00L, 450_00L, 225_00L), byPct.shares.map { it.amount.minorUnits }, "you first, then each friend")
        val byShares = (EntryDrafts.build(base.copy(splitBy = SplitWeighting.SHARES, splitMyShares = "2", splitWeights = listOf("1", "3")), EntryId("x"), inr) as DraftResult.Ok).entry as Expense
        assertEquals(listOf(300_00L, 150_00L, 450_00L), byShares.shares.map { it.amount.minorUnits })
        assertTrue(EntryDrafts.build(base.copy(splitBy = SplitWeighting.PERCENT, splitWeights = listOf("60", "40")), EntryId("x"), inr) is DraftResult.Problem)
        assertTrue(EntryDrafts.build(base.copy(splitBy = SplitWeighting.SHARES, splitMyShares = "0", splitWeights = listOf("1", "1")), EntryId("x"), inr) is DraftResult.Problem)
    }
}
