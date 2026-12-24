package app.expenses.core.domain

import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.CategoryId
import app.expenses.core.domain.ledger.CategorySplit
import app.expenses.core.domain.ledger.Entry
import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.Expense
import app.expenses.core.domain.ledger.FriendPaid
import app.expenses.core.domain.ledger.Income
import app.expenses.core.domain.ledger.PersonId
import app.expenses.core.domain.ledger.Refund
import app.expenses.core.domain.ledger.Settlement
import app.expenses.core.domain.ledger.Share
import app.expenses.core.domain.ledger.SettlementDirection
import app.expenses.core.domain.ledger.Transfer

enum class DraftKind(val label: String) { EXPENSE("Expense"), INCOME("Income"), TRANSFER("Transfer"), REFUND("Refund"), LOAN("Loan") }

/** One part of a split expense, as typed. */
data class SplitDraft(val category: String, val amountText: String)

/**
 * What the entry form holds, as typed, before it is a ledger entry. Every screen and every kind goes through [EntryDrafts.build], so
 * the rules for what may be saved live in one place and the form can show the exact reason when it cannot.
 *
 * - Expense: one [category] (empty = uncategorised), or, when [splits] has two or more parts, those parts, which must add up to the amount.
 * - Income: optional [category].
 * - Transfer: from [accountId] to [toAccountId]; covers a card bill payment, an ATM withdrawal (bank to cash) and moving savings.
 * - Lent or borrowed: money that went to ([gave]) or came from a person ([personId]), through [accountId]. It is not spending or income: it moves the account and what the person owes.
 * - Refund: of [refundsEntry], at most [refundableMinor] (what is still refundable, counting the entry being edited as not yet refunded).
 */
data class EntryDraft(
    val id: String?,
    val kind: DraftKind,
    val amountText: String = "",
    val category: String = "",
    val splits: List<SplitDraft> = emptyList(),
    val accountId: String = "",
    val toAccountId: String = "",
    val note: String = "",
    val occurredAt: Long = 0L,
    val refundsEntry: String? = null,
    val refundableMinor: Long = 0L,
    val tags: List<String> = emptyList(),
    val personId: String = "",
    /** For [DraftKind.LOAN]: true when the money went to the person (lent, or paid back), false when it came from them (borrowed, or paid to you). */
    val gave: Boolean = true,
    /** For an expense, new or saved: the people the bill is shared with (their ids). The whole amount leaves the account; only your share is spending, and each of them owes theirs. */
    val splitWith: List<String> = emptyList(),
    /** For a new expense paid in another currency: its code, what was paid in it and the rate chosen (units of the ledger's currency for one of it). The amount that left the account is worked out from these. */
    val foreignCode: String = "",
    val foreignAmount: String = "",
    val foreignRate: String = "",
    /** With [splitWith]: what each of them owes, typed (same order). Empty means the bill is shared equally. Your part is what is left. */
    val splitAmounts: List<String> = emptyList(),
    /** A friend who paid the whole bill (their id). The amount is then your share of it; no account moves, and you owe them that. */
    val paidBy: String = "",
    /** For an expense: "I expect this back" (a friend or an employer will pay it back). [expectFrom] is free text, [expectPersonId] a person on the list, [expectAmount] how much (blank is the whole amount). */
    val expectBack: Boolean = false,
    val expectFrom: String = "",
    val expectPersonId: String = "",
    val expectAmount: String = "",
    /** For a new expense: the person took off the Travel mode tag the form offered for its date ("Tagged for Goa trip", x), so saving does not add it. Has no effect on an entry that already exists. */
    val noTripTag: Boolean = false,
    /**
     * With [splitWith] (release 0.21): the bill is shared by percent or by shares instead of equally or by typed amounts. [splitWeights] is each friend's percent or shares as typed (same order as [splitWith]),
     * [splitMyShares] your own shares (by percent, your part is what is left of 100). [EntryDrafts.build] turns them into amounts ([BillSplit.byPercent], [BillSplit.byShares]); only the amounts are stored.
     */
    val splitBy: SplitWeighting? = null,
    val splitWeights: List<String> = emptyList(),
    val splitMyShares: String = "1",
)

/** How a bill shared with friends is weighed when it is not shared equally or by typed amounts. */
enum class SplitWeighting { PERCENT, SHARES }

/** Sharing one bill equally between you and some friends. */
object BillSplit {
    /** What each friend owes and what is left to you (the odd paise stay with you), for a bill of [totalMinor] shared with [friends] people. Null when it cannot be shared. */
    fun shares(totalMinor: Long, friends: Int): Pair<Long, Long>? {
        if (friends < 1 || totalMinor < friends + 1) return null
        val each = totalMinor / (friends + 1)
        return each to totalMinor - each * friends
    }

    /** What is left to you when the friends owe the amounts [owed] out of [totalMinor]. Null when they owe nothing, or leave you nothing. */
    fun mineAfter(totalMinor: Long, owed: List<Long>): Long? {
        if (owed.isEmpty() || owed.any { it <= 0 }) return null
        val left = totalMinor - owed.sum()
        return left.takeIf { it > 0 }
    }

    /** The most shares one person can have. */
    const val MAX_SHARES = 99

    /** A percent as typed ("33.33", "40", "12.5") in hundredths of a percent; null when it is not a number with at most two decimals above 0 and below 100. */
    fun parsePercent(text: String): Long? {
        val t = text.trim()
        if (!Regex("\\d{1,2}(\\.\\d{0,2})?").matches(t)) return null
        val (whole, frac) = t.split('.').let { it[0] to it.getOrElse(1) { "" }.padEnd(2, '0') }
        return (whole.toLong() * 100 + frac.toLong()).takeIf { it in 1..9_999 }
    }

    /** Shares as typed: a whole number from 1 to [MAX_SHARES], else null. */
    fun parseShares(text: String): Long? = text.trim().toLongOrNull()?.takeIf { it in 1..MAX_SHARES.toLong() }

    /**
     * A bill of [totalMinor] shared by percent: each friend's part in hundredths of a percent ([friendHundredths]); yours is what is left of 100%. Each friend gets their part rounded down to the paisa
     * and you keep the rest, so the parts add up to the bill exactly and every odd paisa stays with you (as with "Equally"). Returns what each friend owes (same order) and your part; null when the friends' percents leave you nothing or a part
     * comes to less than one paisa.
     */
    fun byPercent(totalMinor: Long, friendHundredths: List<Long>): Pair<List<Long>, Long>? {
        if (friendHundredths.isEmpty() || friendHundredths.any { it <= 0 }) return null
        val mine = 10_000L - friendHundredths.sum()
        if (mine <= 0) return null
        return weighed(totalMinor, mine, friendHundredths)
    }

    /** A bill of [totalMinor] shared by shares: [myShares] yours and [friendShares] each friend's (1 to [MAX_SHARES]). As [byPercent] otherwise. */
    fun byShares(totalMinor: Long, myShares: Long, friendShares: List<Long>): Pair<List<Long>, Long>? {
        if (friendShares.isEmpty() || myShares !in 1..MAX_SHARES || friendShares.any { it !in 1..MAX_SHARES }) return null
        return weighed(totalMinor, myShares, friendShares)
    }

    private fun weighed(totalMinor: Long, mine: Long, friends: List<Long>): Pair<List<Long>, Long>? {
        if (totalMinor <= 0) return null
        val sum = friends.fold(mine) { a, w -> Math2.addExact(a, w) }
        val owed = friends.map { app.expenses.core.domain.ledger.floorPart(totalMinor, it, sum) }
        val left = totalMinor - owed.sum()
        if (owed.any { it <= 0 } || left <= 0) return null
        return owed to left
    }
}

sealed interface DraftResult {
    data class Ok(val entry: Entry) : DraftResult
    data class Problem(val message: String) : DraftResult
}

object EntryDrafts {
    /** Two or more parts make a split; a single part is just a category. */
    fun isSplit(d: EntryDraft) = d.kind == DraftKind.EXPENSE && d.splits.size >= 2

    /** What is left to assign in a split, in minor units (negative when over-assigned); null when amounts do not parse. */
    fun leftToAssign(d: EntryDraft, currency: Currency): Long? {
        val total = parseAmount(d.amountText, currency)?.minorUnits ?: return null
        var sum = 0L
        for (s in d.splits) { if (s.amountText.isBlank()) continue; sum += parseAmount(s.amountText, currency)?.minorUnits ?: return null }
        return total - sum
    }

    fun build(d: EntryDraft, id: EntryId, currency: Currency): DraftResult {
        fun problem(m: String) = DraftResult.Problem(m)
        // paid in another currency: what left the account is what was paid times the rate; what was paid is kept beside it
        val foreign = if (d.kind == DraftKind.EXPENSE && d.foreignCode.isNotEmpty() && d.id == null)
            ForeignAmount.convert(d.foreignAmount, d.foreignRate, CurrencyChoices.byCode(d.foreignCode), currency)
                ?: return problem("Enter what you paid in ${d.foreignCode} and the rate you worked out: how many ${currency.code} one ${d.foreignCode} is.") else null
        val amount = foreign?.first ?: parseAmount(d.amountText, currency)
        if (amount == null || amount.minorUnits <= 0) return problem(if (d.amountText.isBlank()) "Enter an amount." else "Enter an amount like 250 or 99.50.")
        if (d.accountId.isEmpty()) return problem("Choose an account.")
        if (d.kind == DraftKind.EXPENSE && d.expectBack) expectProblem(d, amount, currency)?.let { return problem(it) }
        return when (d.kind) {
            DraftKind.EXPENSE -> expense(d, id, amount, currency, foreign?.second)
            DraftKind.INCOME -> DraftResult.Ok(Income(id, d.occurredAt, AccountId(d.accountId), amount, d.category.ifEmpty { null }?.let(::CategoryId)))
            DraftKind.TRANSFER -> when {
                d.toAccountId.isEmpty() -> problem("Choose the account the money goes to.")
                d.toAccountId == d.accountId -> problem("Choose two different accounts.")
                else -> DraftResult.Ok(Transfer(id, d.occurredAt, AccountId(d.accountId), AccountId(d.toAccountId), amount))
            }
            DraftKind.LOAN -> if (d.personId.isEmpty()) problem(if (d.gave) "Choose who you gave the money to." else "Choose who the money came from.")
                else DraftResult.Ok(Settlement(id, d.occurredAt, PersonId(d.personId), AccountId(d.accountId), amount, if (d.gave) SettlementDirection.PAID_TO_PERSON else SettlementDirection.RECEIVED_FROM_PERSON))
            DraftKind.REFUND -> when {
                d.refundsEntry == null -> problem("A refund needs the expense it is for.")
                amount.minorUnits > d.refundableMinor -> problem(
                    if (d.refundableMinor <= 0) "This expense has been refunded in full." else "At most ${Money(d.refundableMinor, currency).formatted()} can still be refunded.",
                )
                else -> DraftResult.Ok(Refund(id, d.occurredAt, AccountId(d.accountId), amount, EntryId(d.refundsEntry)))
            }
        }
    }

    /** Why "I expect this back" cannot be kept on this expense, or null. A shared expense is already tracked as what the friends owe; the amount expected is at most the expense. */
    private fun expectProblem(d: EntryDraft, amount: Money, currency: Currency): String? = when {
        d.paidBy.isNotEmpty() || d.splitWith.isNotEmpty() -> "An expense shared with friends is already tracked as what they owe you, so it cannot also be expected back."
        ExpectMath.expected(d.expectAmount, amount.minorUnits) { parseAmount(it, currency)?.minorUnits } == null ->
            "The amount you expect back must be more than zero and no more than the expense (${amount.formatted()})."
        else -> null
    }

    /** How much is expected back for [d] (an expense with the box ticked), in minor units; null when nothing is expected or it is not valid. */
    fun expectedMinor(d: EntryDraft, currency: Currency): Long? {
        if (d.kind != DraftKind.EXPENSE || !d.expectBack) return null
        val amount = parseAmount(d.amountText, currency)?.minorUnits ?: return null
        return ExpectMath.expected(d.expectAmount, amount) { parseAmount(it, currency)?.minorUnits }
    }

    private fun expense(d: EntryDraft, id: EntryId, amount: Money, currency: Currency, original: Money? = null): DraftResult {
        if (!isSplit(d)) {
            val parts = if (d.category.isEmpty()) emptyList() else listOf(CategorySplit(CategoryId(d.category), amount))
            if (d.paidBy.isNotEmpty() && d.id == null) return DraftResult.Ok(FriendPaid(id, d.occurredAt, PersonId(d.paidBy), amount, if (d.category.isEmpty()) emptyList() else listOf(CategorySplit(CategoryId(d.category), amount))))
            val friends = d.splitWith.distinct()
            if (friends.isEmpty()) return DraftResult.Ok(Expense(id, d.occurredAt, AccountId(d.accountId), amount, parts, original = original))
            if (d.splitBy != null) {
                // by percent or by shares: the amounts are worked out here, and only they are stored
                val weights = friends.indices.map { i -> d.splitWeights.getOrElse(i) { "" } }
                val split = when (d.splitBy) {
                    SplitWeighting.PERCENT -> {
                        val p = weights.mapIndexed { i, w -> BillSplit.parsePercent(w) ?: return DraftResult.Problem("Enter friend ${i + 1}'s percent, more than 0 and less than 100.") }
                        BillSplit.byPercent(amount.minorUnits, p) ?: return DraftResult.Problem(if (p.sum() >= 10_000L) "Your friends' percents have to leave a part for you." else "That amount is too small to share this way.")
                    }
                    SplitWeighting.SHARES -> {
                        val mineShares = BillSplit.parseShares(d.splitMyShares) ?: return DraftResult.Problem("Your shares have to be 1 to ${BillSplit.MAX_SHARES}.")
                        val s = weights.mapIndexed { i, w -> BillSplit.parseShares(w) ?: return DraftResult.Problem("Friend ${i + 1}'s shares have to be 1 to ${BillSplit.MAX_SHARES}.") }
                        BillSplit.byShares(amount.minorUnits, mineShares, s) ?: return DraftResult.Problem("That amount is too small to share this way.")
                    }
                }
                return DraftResult.Ok(Expense(id, d.occurredAt, AccountId(d.accountId), amount, parts, listOf(Share(null, Money(split.second, currency))) + friends.indices.map { Share(PersonId(friends[it]), Money(split.first[it], currency)) }, original))
            }
            if (d.splitAmounts.isNotEmpty()) {
                // each friend's part was typed: yours is what is left
                val owed = friends.indices.map { i -> parseAmount(d.splitAmounts.getOrElse(i) { "" }, currency)?.minorUnits ?: return DraftResult.Problem("Enter what friend ${i + 1} owes.") }
                val mine = BillSplit.mineAfter(amount.minorUnits, owed) ?: return DraftResult.Problem("What your friends owe has to be less than the whole bill, so a part is left for you.")
                return DraftResult.Ok(Expense(id, d.occurredAt, AccountId(d.accountId), amount, parts, listOf(Share(null, Money(mine, currency))) + friends.indices.map { Share(PersonId(friends[it]), Money(owed[it], currency)) }, original))
            }
            val (each, mine) = BillSplit.shares(amount.minorUnits, friends.size) ?: return DraftResult.Problem("That amount is too small to share between ${friends.size + 1} people.")
            return DraftResult.Ok(Expense(id, d.occurredAt, AccountId(d.accountId), amount, parts, listOf(Share(null, Money(mine, currency))) + friends.map { Share(PersonId(it), Money(each, currency)) }, original))
        }
        if (d.splitWith.isNotEmpty()) return DraftResult.Problem("A bill shared with friends cannot also be split across categories.")
        val parts = ArrayList<CategorySplit>()
        for ((i, s) in d.splits.withIndex()) {
            if (s.category.isEmpty()) return DraftResult.Problem("Choose a category for part ${i + 1}.")
            val m = parseAmount(s.amountText, currency)
            if (m == null || m.minorUnits <= 0) return DraftResult.Problem("Enter an amount for part ${i + 1}.")
            parts += CategorySplit(CategoryId(s.category), m)
        }
        if (parts.map { it.category }.toSet().size != parts.size) return DraftResult.Problem("Use each category once; add the amounts together instead.")
        val sum = parts.sumOf { it.amount.minorUnits }
        if (sum != amount.minorUnits) {
            val diff = amount.minorUnits - sum
            return DraftResult.Problem(
                if (diff > 0) "${Money(diff, currency).formatted()} is not assigned to any category yet." else "The parts add up to ${Money(-diff, currency).formatted()} more than the amount.",
            )
        }
        return DraftResult.Ok(Expense(id, d.occurredAt, AccountId(d.accountId), amount, parts, original = original))
    }
}
