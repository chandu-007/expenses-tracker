package app.expenses.core.domain

/**
 * Release 0.21 (plan decision 9): a payment handed to a UPI app that the person has not yet said happened. Nothing is recorded until they answer "Did you pay Priya ₹650?";
 * the question waits [HOLD_MS] (24 hours), on that person's page, also when the phone closed the app in the meantime. Kept as one local setting ([SETTING], never in a backup).
 */
data class UpiHandoff(val personId: String, val amountMinor: Long, val startedAt: Long) {
    fun encode(): String = "$personId|$amountMinor|$startedAt"

    /** Still waiting for an answer at [nowMillis]. */
    fun isLive(nowMillis: Long): Boolean = nowMillis - startedAt in 0 until HOLD_MS

    companion object {
        /**
         * The account "Did you pay …?" starts on. A UPI payment cannot come out of a cash wallet: the account of the latest lent or borrowed entry when it is not cash, else the account used
         * last when it is not cash, else the first account that is not cash; null (the person picks) when every account is cash. [accounts] are (id, is cash), in the order they are listed.
         */
        fun paidFrom(lastSettlementAccount: String?, lastUsedAccount: String?, accounts: List<Pair<String, Boolean>>): String? {
            val notCash = accounts.filter { !it.second }.map { it.first }
            return lastSettlementAccount?.takeIf { it in notCash } ?: lastUsedAccount?.takeIf { it in notCash } ?: notCash.firstOrNull()
        }

        const val SETTING = "upi_handoff"
        const val HOLD_MS = 24 * 60 * 60_000L

        /** The stored value back, or null when it is empty or damaged. */
        fun decode(text: String?): UpiHandoff? {
            val parts = text?.split('|')?.takeIf { it.size == 3 } ?: return null
            val amount = parts[1].toLongOrNull()?.takeIf { it > 0 } ?: return null
            val at = parts[2].toLongOrNull() ?: return null
            return parts[0].takeIf { it.isNotEmpty() }?.let { UpiHandoff(it, amount, at) }
        }
    }
}
