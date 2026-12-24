package app.expenses.core.domain

/**
 * Release 0.21 (plan decision 2): the words of "Ask for ₹X", sent by the person through the share sheet. Plain text, not a `upi://pay` link: a link opened from a chat is an app-started
 * payment to a person, which UPI apps refuse (NPCI OC 76A), and most chat apps do not make it tappable. Your UPI ID is in it only when you gave one; "for …" only when asking for one bill's part.
 */
object AskMessage {
    fun text(name: String, amountText: String, myUpiId: String?, forWhat: String? = null): String =
        "Hi $name, please send $amountText" + (forWhat?.takeIf { it.isNotBlank() }?.let { " for $it" } ?: "") + (myUpiId?.takeIf { it.isNotBlank() }?.let { " to $it" } ?: "") + ". Thanks!"
}
