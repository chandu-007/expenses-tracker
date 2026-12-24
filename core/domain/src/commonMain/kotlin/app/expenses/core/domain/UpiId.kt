package app.expenses.core.domain

/**
 * A UPI ID (a "VPA") as the app keeps it: `name@handle`, trimmed and lower-cased. Before the `@` letters, digits, `.`, `-` and `_` (2 to 64 of them); after it a handle of letters and digits
 * (2 to 32) that starts with a letter; at most [MAX] characters in all. Release 0.21 (plan decision 3): a person's UPI ID and your own, used only to copy into a UPI app or put in a message.
 */
object UpiId {
    const val MAX = 100
    private val PATTERN = Regex("[a-z0-9._-]{2,64}@[a-z][a-z0-9]{1,31}")

    /** [text] as it is stored, or null when it is not a UPI ID. */
    fun normalize(text: String): String? = text.trim().lowercase().takeIf { it.length <= MAX && PATTERN.matches(it) }

    fun valid(text: String): Boolean = normalize(text) != null
}
