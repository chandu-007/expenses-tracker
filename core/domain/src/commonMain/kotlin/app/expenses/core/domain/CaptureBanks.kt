package app.expenses.core.domain

/**
 * "Your banks" on the Capture page (Slice 159, owner decision 22): one row per bank the person uses, the account each of its texts goes to, and whether its texts are arriving. Built on the page's open
 * from what is already stored, never from a table of its own:
 *  - the banks: those picked in the setup, those whose texts are in the 90-day capture log, those the person's accounts are named after, those a remembered choice or a waiting text names;
 *  - "→ account": the remembered bank-and-digits choices (made in To review) and the accounts whose names say the bank, with their last digits;
 *  - the state: "Choose account" (amber) while a text of that bank waits in To review with no single account, else when its last text arrived ("Seen today"), else "Not seen in 90 days".
 * Pure: every input is a plain value the caller read, so each combination is a host test.
 */
object CaptureBanks {
    /** An account the texts of [issuer] go to: by a remembered choice for [digits], or because its name says the bank. [card]: a credit card ("Card ··9012"), else "Account". */
    data class Link(val issuer: String, val digits: String?, val accountId: String, val accountName: String, val card: Boolean)

    enum class State { CHOOSE_ACCOUNT, SEEN, NOT_SEEN }

    /** One row: the bank, its two-letter mark, what its texts go to, and its state in words. */
    data class Row(val issuer: String, val mark: String, val line: String, val state: State, val stateText: String)

    /**
     * [chosen]: banks picked in the setup, in their order. [lastSeenDay]: by bank, the local day (epoch day) of its newest event in the capture log. [links]: see [Link]. [waiting]: by bank, how many texts
     * wait in To review with no single account. [today]: the local epoch day.
     */
    fun rows(chosen: List<String>, lastSeenDay: Map<String, Long>, links: List<Link>, waiting: Map<String, Int>, today: Long): List<Row> {
        val issuers = LinkedHashSet<String>().apply { addAll(chosen); addAll(lastSeenDay.keys); addAll(links.map { it.issuer }); addAll(waiting.filterValues { it > 0 }.keys) }
        return issuers.map { issuer ->
            val mine = links.filter { it.issuer == issuer }.distinctBy { it.accountId }
            val seen = lastSeenDay[issuer]
            val state = when {
                (waiting[issuer] ?: 0) > 0 -> State.CHOOSE_ACCOUNT
                seen != null -> State.SEEN
                else -> State.NOT_SEEN
            }
            val stateText = when (state) {
                State.CHOOSE_ACCOUNT -> "Choose account"
                State.SEEN -> seenWords(today - seen!!)
                State.NOT_SEEN -> "Not seen in 90 days"
            }
            Row(issuer, mark(issuer), line(mine), state, stateText)
        }.sortedWith(compareBy<Row> { it.state != State.CHOOSE_ACCOUNT }.thenByDescending { lastSeenDay[it.issuer] ?: Long.MIN_VALUE })
    }

    /** "HD" for HDFC Bank, "SB" for SBI: the first two letters of the first word, upper case. */
    fun mark(issuer: String): String = issuer.trim().split(' ').first().filter { it.isLetterOrDigit() }.take(2).uppercase()

    /** "Account ··4417 → Bank"; two links joined with " · "; more than two say how many more; none: "No account linked yet". */
    fun line(links: List<Link>): String {
        if (links.isEmpty()) return "No account linked yet"
        fun one(l: Link) = (if (l.card) "Card" else "Account") + (l.digits?.let { " ··$it" } ?: "") + " → " + l.accountName
        val sorted = links.sortedWith(compareBy<Link> { it.digits == null }.thenBy { it.accountName })
        val shown = sorted.take(2).joinToString(" · ") { one(it) }
        return if (sorted.size > 2) "$shown · ${sorted.size - 2} more" else shown
    }

    /** "Seen today", "Seen yesterday", "Seen 3 days ago". */
    fun seenWords(daysAgo: Long): String = when {
        daysAgo <= 0 -> "Seen today"
        daysAgo == 1L -> "Seen yesterday"
        else -> "Seen $daysAgo days ago"
    }
}
