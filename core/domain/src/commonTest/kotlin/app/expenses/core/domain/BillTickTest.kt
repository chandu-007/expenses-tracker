package app.expenses.core.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BillTickTest {
    private fun route(card: Boolean = false, repeating: Boolean = false, amount: Boolean = true, account: Boolean = true, currency: Boolean = true) =
        BillTick.route(card, repeating, amount, account, currency)

    @Test
    fun oneTapOnlyWhenTheAmountTheAccountAndTheCurrencyAreKnownElseWhatAsks() {
        assertEquals(BillTick.Route.ONE_TAP, route())
        assertEquals(BillTick.Route.DIALOG, route(amount = false), "no amount: the dialog asks it")
        assertEquals(BillTick.Route.DIALOG, route(account = false), "no account of its own: the dialog asks where it was paid from")
        assertEquals(BillTick.Route.DIALOG, route(currency = false), "another currency cannot be recorded: the dialog offers to mark it only")
        assertEquals(BillTick.Route.DIALOG, route(card = true), "a card's statement: total or minimum, and which card")
        assertEquals(BillTick.Route.DIALOG, route(card = true, amount = true, account = true), "even with everything known")
        assertEquals(BillTick.Route.ONE_TAP, route(repeating = true), "a repeating item with its amount posts at once")
        assertEquals(BillTick.Route.ASK_AMOUNT, route(repeating = true, amount = false), "one whose amount differs each time asks for it")
        assertEquals(BillTick.Route.ONE_TAP, route(repeating = true, account = false), "a repeating item posts to its own account, as Home's Post does")
    }

    @Test
    fun aSecondTapTakesBackExactlyWhatThisVisitPaidAndNothingElse() {
        var v = BillTickVisit<String>()
        assertFalse(v.isPaid("a")); assertNull(v.takeBack("a"), "not paid on this visit: nothing to take back here")
        v = v.paid("a", "entry-a").paid("b", "entry-b")
        assertTrue(v.isPaid("a") && v.isPaid("b"))
        val (what, after) = v.takeBack("a")!!
        assertEquals("entry-a", what)
        assertFalse(after.isPaid("a")); assertTrue(after.isPaid("b"), "the other payment is untouched")
        assertNull(after.takeBack("a"), "taken back once")
        assertEquals(setOf("b"), after.ids)
        assertEquals(setOf("a"), v.forget("b").ids, "set back to unpaid some other way: no longer this visit's to take back")
        assertEquals("entry-a2", v.paid("a", "entry-a2").takeBack("a")!!.first, "paid again after a take-back: the new payment is the one held")
    }
}
