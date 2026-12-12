package app.expenses.core.domain

/**
 * The round tick of a bill on the Bills page (owner decision 32, Slice 161). One tap records the payment when everything the payment dialog would start with is known: the amount, the account it is
 * paid from (the bill's own: its digits, the one remembered for its issuer, the repeating item's, or the person's only account) and the ledger's currency. Anything else opens what asks: a card's
 * statement (total or minimum, and which card) and a bill with no amount or no account of its own open the payment dialog; a repeating item whose amount differs each time asks for the amount.
 */
object BillTick {
    enum class Route {
        /** Recorded at once, with Undo on the bar. */
        ONE_TAP,
        /** The payment dialog: amount, account, card, "enter it in my expenses". */
        DIALOG,
        /** A repeating item with no fixed amount: the amount is asked, then it is recorded. */
        ASK_AMOUNT,
    }

    /** What the bar says after a tick recorded the payment (the board's words). */
    const val PAID_WORDS = "Paid · added to your expenses"

    /**
     * Where a tap on the tick of an unpaid bill goes. [cardStatement]: a credit card's bill or statement; [repeating]: a repeating item that waits for the person; [amountKnown]: the bill (or the
     * item) has an amount above zero; [accountKnown]: the account it is paid from is the bill's own; [ledgerCurrency]: the bill is in the ledger's currency (a bill in another one cannot be recorded).
     */
    fun route(cardStatement: Boolean, repeating: Boolean, amountKnown: Boolean, accountKnown: Boolean, ledgerCurrency: Boolean): Route = when {
        cardStatement -> Route.DIALOG
        // a repeating item is posted to its own account, as Home's Post does
        repeating -> if (amountKnown) Route.ONE_TAP else Route.ASK_AMOUNT
        amountKnown && accountKnown && ledgerCurrency -> Route.ONE_TAP
        else -> Route.DIALOG
    }
}

/**
 * What the payments made on one visit to the Bills page did, so that a second tap on a bill's tick (or Undo on the bar) takes back exactly that: the entry it recorded goes and the bill is as it was
 * before. Immutable; [T] is what the caller needs to take one back (the bill as it was and the entry, or the repeating occurrence). The visit ends when the page is left: nothing is held after it.
 */
data class BillTickVisit<T>(val held: Map<String, T> = emptyMap()) {
    /** The bill [id] was paid on this visit, and [what] takes it back. A second payment of the same bill replaces the first (the first was taken back to make it possible). */
    fun paid(id: String, what: T): BillTickVisit<T> = BillTickVisit(held + (id to what))

    /** Whether [id] was paid on this visit (it is drawn struck through, its tick filled). */
    fun isPaid(id: String): Boolean = id in held

    /** What takes back [id]'s payment, and the visit without it; null when [id] was not paid on this visit (nothing to take back here: the plain "Not paid after all"). */
    fun takeBack(id: String): Pair<T, BillTickVisit<T>>? = held[id]?.let { it to BillTickVisit(held - id) }

    /** The bill [id] stays paid but is no longer this visit's to take back (it was set back to unpaid some other way, or the person moved on). */
    fun forget(id: String): BillTickVisit<T> = BillTickVisit(held - id)

    val ids: Set<String> get() = held.keys
}
