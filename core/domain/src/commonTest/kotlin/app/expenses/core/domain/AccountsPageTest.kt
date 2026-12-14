package app.expenses.core.domain

import app.expenses.core.domain.ledger.AccountType
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The Accounts page's header and card lines (Slice 165). Figures are invented. */
class AccountsPageTest {
    private fun money(m: Long) = "R${m / 100}"
    private fun b(t: AccountType, rupees: Long) = AccountsPage.Balance(t, rupees * 100)

    @Test
    fun heldIsWhatBankCashAndWalletsHaveAndOwedIsWhatCardsAndLoansOweWithNetWorthTheSumOfAll() {
        val t = AccountsPage.totals(listOf(b(AccountType.BANK, 180_000), b(AccountType.CASH, 8_228), b(AccountType.CREDIT_CARD, -7_297), b(AccountType.WALLET, 0)))
        assertEquals(4, t.count); assertEquals(18_093_100, t.net); assertEquals(18_822_800, t.held); assertEquals(729_700, t.owed)
        assertEquals("Net worth across 4 accounts", AccountsPage.label(t))
        assertEquals("R188228 held · R7297 owed on cards", AccountsPage.heldOwed(t, ::money))
        assertEquals("Net worth across 1 account", AccountsPage.label(AccountsPage.totals(listOf(b(AccountType.BANK, 5)))))
    }

    @Test
    fun aLoanThatOwesNamesLoansAndAnOverdrawnBankOrACardInCreditIsNeitherHeldNorOwed() {
        val both = AccountsPage.totals(listOf(b(AccountType.BANK, 1_000), b(AccountType.CREDIT_CARD, -200), b(AccountType.LOAN, -5_000)))
        assertEquals("R1000 held · R5200 owed on cards and loans", AccountsPage.heldOwed(both, ::money))
        val loan = AccountsPage.totals(listOf(b(AccountType.BANK, 1_000), b(AccountType.LOAN, -5_000), b(AccountType.CREDIT_CARD, 300)))
        assertEquals("R1000 held · R5000 owed on loans", AccountsPage.heldOwed(loan, ::money))
        val odd = AccountsPage.totals(listOf(b(AccountType.BANK, -400), b(AccountType.CREDIT_CARD, 300)))
        assertEquals(0, odd.held); assertEquals(0, odd.owed); assertEquals(-10_000, odd.net)
        assertEquals("R0 held", AccountsPage.heldOwed(odd, ::money), "nothing owed: no owed part")
    }

    @Test
    fun theGroupsAreBankAndCashThenCardsThenLoans() {
        assertEquals(AccountsPage.Group.BANK_AND_CASH, AccountsPage.group(AccountType.WALLET))
        assertEquals(AccountsPage.Group.CARDS, AccountsPage.group(AccountType.CREDIT_CARD))
        assertEquals(AccountsPage.Group.OTHERS, AccountsPage.group(AccountType.LOAN))
        assertEquals(listOf("Bank and cash", "Credit cards", "Loans and others"), AccountsPage.Group.entries.map { it.label })
    }

    private val terms = CardTerms("c", statementDay = 15, dueDay = 5, minDuePercent = 5)
    private val cycle = CardBilling.cycleOn(LocalDate(2026, 3, 20), terms) // statement 15 Mar, due 5 Apr
    private fun summary(owedAt: Long, owedNow: Long, paid: Long, limit: Long?, today: LocalDate = LocalDate(2026, 3, 20)) =
        CardSummaries.of(CardBilling.standing(cycle, owedAt, paid, terms), owedAt, owedNow, limit, today)

    @Test
    fun aCardSaysItsShareOfTheLimitOrThatItIsOverIt() {
        assertEquals("15% of R50000 limit", AccountsPage.limitShort(summary(100_000, 750_000, 0, 5_000_000), ::money))
        assertEquals("Over the R4000 limit", AccountsPage.limitShort(summary(100_000, 450_000, 0, 400_000), ::money))
        assertNull(AccountsPage.limitShort(summary(100_000, 130_000, 0, null), ::money))
    }
}
