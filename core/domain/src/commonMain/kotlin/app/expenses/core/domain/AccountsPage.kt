package app.expenses.core.domain

import app.expenses.core.domain.ledger.AccountType

/**
 * The words of the Accounts page (0.20, Slice 165; board Accounts, decisions 5 to 8): the groups the accounts are listed in, the header's two lines from the active accounts' balances, and a card's
 * short limit line. Pure: the page passes balances it already has (no query).
 */
object AccountsPage {
    /** The board's groups, in its order. */
    enum class Group(val label: String) { BANK_AND_CASH("Bank and cash"), CARDS("Credit cards"), OTHERS("Loans and others") }

    fun group(type: AccountType): Group = when (type) {
        AccountType.BANK, AccountType.CASH, AccountType.WALLET -> Group.BANK_AND_CASH
        AccountType.CREDIT_CARD -> Group.CARDS
        AccountType.LOAN -> Group.OTHERS
    }

    /** One active account as the header sums it: its type and balance in minor units (a card or loan that is owed is negative). */
    data class Balance(val type: AccountType, val minor: Long)

    /** Net worth (every balance), held (what bank, cash and wallets have, when above zero) and what cards and loans owe. */
    data class Totals(val count: Int, val net: Long, val held: Long, val owedOnCards: Long, val owedOnLoans: Long) {
        val owed: Long get() = owedOnCards + owedOnLoans
    }

    fun totals(active: List<Balance>): Totals = Totals(
        count = active.size,
        net = active.sumOf { it.minor },
        held = active.filter { !it.type.isLiability && it.minor > 0 }.sumOf { it.minor },
        owedOnCards = active.filter { it.type == AccountType.CREDIT_CARD && it.minor < 0 }.sumOf { -it.minor },
        owedOnLoans = active.filter { it.type == AccountType.LOAN && it.minor < 0 }.sumOf { -it.minor },
    )

    /** "Net worth across 3 accounts" (decision 8). */
    fun label(t: Totals): String = "Net worth across ${t.count} ${if (t.count == 1) "account" else "accounts"}"

    /** "₹1,88,228 held · ₹7,297 owed on cards" ("on cards and loans" when a loan owes, "on loans" when only loans do); "₹X held" when nothing is owed. [money] formats minor units. */
    fun heldOwed(t: Totals, money: (Long) -> String): String {
        val held = "${money(t.held)} held"
        if (t.owed == 0L) return held
        val on = when {
            t.owedOnLoans > 0 && t.owedOnCards > 0 -> "on cards and loans"
            t.owedOnLoans > 0 -> "on loans"
            else -> "on cards"
        }
        return "$held · ${money(t.owed)} owed $on"
    }

    /** "15% of ₹50,000 limit", "Over the ₹50,000 limit"; null without a limit. */
    fun limitShort(s: CardSummary, money: (Long) -> String): String? {
        val cap = s.limit ?: return null
        val percent = s.usedPercent ?: return null
        return if (s.owed > cap) "Over the ${money(cap)} limit" else "$percent% of ${money(cap)} limit"
    }
}
