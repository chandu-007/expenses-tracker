package app.expenses.core.domain

/**
 * TRIAL (branch try-upi-filled, owner's ₹1 test of plan decision 1): a person-to-person UPI payment link with the amount filled in. Only the fields a person pays a person with:
 * `pa` (their UPI ID), `pn` (their name), `am` (rupees with 2 decimals), `cu=INR`, `tn` (a short note). Never `mc`, `tr`, `sign` or any merchant field: RupeeLog is not a merchant.
 * Every value is percent-encoded as UTF-8 (RFC 3986: only letters, digits and `-._~` stay as they are; a space is `%20`, never `+`).
 */
object UpiPayLink {
    const val ANDROID_PREFIX = "upi://pay?"

    /** The query, without a prefix, for [amountMinor] paise to [upiId] ([name], [note]). */
    fun query(upiId: String, name: String, amountMinor: Long, note: String): String {
        require(amountMinor > 0) { "a payment of nothing" }
        val rupees = "${amountMinor / 100}.${(amountMinor % 100).toString().padStart(2, '0')}"
        return listOf("pa" to upiId.trim(), "pn" to name.trim(), "am" to rupees, "cu" to "INR", "tn" to note.trim())
            .filter { it.second.isNotEmpty() }.joinToString("&") { (k, v) -> "$k=${encode(v)}" }
    }

    /** [prefix] (`upi://pay?` on Android, an app's own on iPhone) followed by [query]. */
    fun link(prefix: String, upiId: String, name: String, amountMinor: Long, note: String): String = prefix + query(upiId, name, amountMinor, note)

    fun encode(value: String): String = buildString {
        value.encodeToByteArray().forEach { b ->
            val c = b.toInt() and 0xFF
            if (c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code || c == '-'.code || c == '.'.code || c == '_'.code || c == '~'.code) append(c.toChar())
            else append('%').append(HEX[c shr 4]).append(HEX[c and 0xF])
        }
    }

    private const val HEX = "0123456789ABCDEF"
}
