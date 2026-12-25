package app.expenses.core.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpiHandoffTest {
    @Test
    fun aHandOffIsKeptAndReadBackAndWaitsADay() {
        val h = UpiHandoff("p1", 65_000, 1_000_000)
        assertEquals(h, UpiHandoff.decode(h.encode()))
        assertTrue(h.isLive(1_000_000)); assertTrue(h.isLive(1_000_000 + UpiHandoff.HOLD_MS - 1))
        assertFalse(h.isLive(1_000_000 + UpiHandoff.HOLD_MS), "after 24 hours it is gone")
        assertFalse(h.isLive(999_999), "a clock set back does not keep it for ever")
    }

    @Test
    fun aUpiPaymentStartsOnABankNeverOnCash() {
        val accounts = listOf("cash" to true, "bank" to false, "hdfc" to false)
        assertEquals("hdfc", UpiHandoff.paidFrom("hdfc", "bank", accounts), "the latest lent or borrowed entry's account, when it is not cash")
        assertEquals("bank", UpiHandoff.paidFrom("cash", "bank", accounts), "the latest one was in cash: the account used last")
        assertEquals("bank", UpiHandoff.paidFrom("cash", "cash", accounts), "both cash: the first account that is not cash")
        assertEquals("bank", UpiHandoff.paidFrom(null, null, accounts))
        assertNull(UpiHandoff.paidFrom("cash", "cash", listOf("cash" to true, "wallet" to true)), "only cash: nothing chosen, the person picks")
        assertNull(UpiHandoff.paidFrom("gone", null, emptyList()))
    }

    @Test
    fun aDamagedValueIsNothing() {
        for (bad in listOf(null, "", "p1|x|1", "p1|0|1", "|5|1", "p1|5", "a|b|c|d")) assertNull(UpiHandoff.decode(bad), bad.toString())
    }
}
