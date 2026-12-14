package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.CardTerms
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.formatted
import app.expenses.core.domain.ledger.Account
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.AccountType
import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.Expense
import app.expenses.core.domain.ledger.Income
import app.expenses.core.storage.EntryDetails
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Slice 165 (board Accounts, decisions 5 to 8): the accounts in the board's groups with the net worth's two lines, a card's row with its limit bar, "A balance looks wrong?" choosing the account before
 * Fix balance, the archived ones folded, the header's "+"; Hide amounts masks the figures (the bar's emptiness is `ListBar`'s, Slice 164); no word is broken at 360 dp and 200% text. It takes the place of the wallet stack's test in
 * `AccountTilesUiTest` (the stack is gone). Invented data.
 */
@RunWith(AndroidJUnit4::class)
class UiS165AccountsTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private val inr = Currency.INR
    private val day = 86_400_000L

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1"); it.templates.putSetting("first_week_dismissed", "1") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(15_000) { reveal(tag); has(tag) }
    /** A row not composed yet is scrolled to: in the page's lazy list, or in More's. */
    private fun reveal(tag: String) { if (has(tag)) return; for (list in listOf("accounts_list", "more_page")) if (has(list)) runCatching { compose.onNodeWithTag(list, useUnmergedTree = true).performScrollToNode(hasTestTag(tag)) } }
    private fun tap(tag: String) { waitFor(tag); compose.waitForIdle(); compose.onNodeWithTag(tag, useUnmergedTree = true).also { runCatching { it.performScrollTo() } }.performClick() }
    private fun textOf(tag: String): String { waitFor(tag); return compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.let { c -> if (c.contains(SemanticsProperties.Text)) c[SemanticsProperties.Text].joinToString("") { it.text } else "" } }
    private fun openAccounts() { compose.openMore(); tap("manage_accounts"); waitFor("accounts_list") }

    /** A bank with ₹1,80,000, cash ₹8,228, a card owing ₹7,297 with a ₹50,000 limit and billing dates, and an archived wallet. */
    private fun seed() = runBlocking {
        var s = java.time.LocalDate.now().minusDays(2)
        while (s.dayOfMonth > 28) s = s.minusDays(1)
        container.write { ok ->
            ok.store.saveAccount(Account(AccountId("hdfc"), "HDFC Savings", AccountType.BANK, inr))
            ok.store.saveAccount(Account(AccountId("cash"), "Cash in hand", AccountType.CASH, inr))
            ok.store.saveAccount(Account(AccountId("icici"), "ICICI Amazon Pay", AccountType.CREDIT_CARD, inr))
            ok.store.saveAccount(Account(AccountId("old"), "Old wallet", AccountType.WALLET, inr, 0, true))
            ok.store.save(Income(EntryId("pay"), System.currentTimeMillis() - 3 * day, AccountId("hdfc"), Money(18_000_000, inr)), EntryDetails(merchant = "Salary"))
            ok.store.save(Income(EntryId("atm"), System.currentTimeMillis() - 3 * day, AccountId("cash"), Money(822_800, inr)), EntryDetails(merchant = "Opening cash"))
            ok.store.save(Expense(EntryId("buy"), System.currentTimeMillis() - 40 * day, AccountId("icici"), Money(729_700, inr)), EntryDetails(merchant = "Bangalore Electronics"))
            ok.cards.save(CardTerms("icici", statementDay = s.dayOfMonth, dueDay = (s.dayOfMonth + 9) % 28 + 1)); ok.cards.setCreditLimit("icici", 5_000_000)
            // the fresh ledger's own accounts are archived, so the page has exactly these
            ok.db.schemaQueries.selectAccounts().executeAsList().filter { it.id !in setOf("hdfc", "cash", "icici", "old") }
                .forEach { a -> ok.store.saveAccount(Account(AccountId(a.id), a.name, AccountType.valueOf(a.type), inr, a.opening_minor, true)) }
        }
    }

    @Test
    fun theAccountsAreInTheBoardsGroupsUnderTheNetWorthWithWhatIsHeldAndOwed() {
        seed(); launch(); openAccounts()
        assertEquals("Net worth across 3 accounts", textOf("net_worth_label"))
        assertEquals(Money(18_093_100, inr).formatted(), textOf("net_worth"), "the figure reads the exact amount")
        assertEquals("₹1,88,228 held · ₹7,297 owed on cards", textOf("accounts_held_owed"))
        assertEquals("BANK AND CASH", textOf("accounts_group_bank_and_cash")); assertEquals("CREDIT CARDS", textOf("accounts_group_cards"))
        assertTrue(!has("accounts_group_others"), "no loan, no third group")
        fun top(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
        waitFor("account_HDFC Savings"); waitFor("account_ICICI Amazon Pay")
        assertTrue(top("account_HDFC Savings") < top("accounts_group_cards") && top("accounts_group_cards") < top("account_ICICI Amazon Pay"), "bank and cash first, then the cards")
        assertEquals("₹7,297.00", textOf("balance_ICICI Amazon Pay"), "what a card owes, without a minus")
        assertEquals("14% of ₹50,000 limit", textOf("tile_limit_use_ICICI Amazon Pay")); assertTrue(has("tile_limit_bar_ICICI Amazon Pay"))
        // the archived wallet is folded under "Archived · 1"
        assertTrue(!has("account_Old wallet"), "folded")
        val archived = textOf("accounts_archived_title")
        assertTrue(archived.startsWith("Archived · "), archived)
        tap("accounts_archived"); waitFor("account_Old wallet")
        tap("accounts_archived"); compose.waitUntil(5_000) { !has("account_Old wallet") }
        // the header's "+" is the old button (decision 3)
        tap("add_account"); waitFor("account_name")
    }

    @Test
    fun aBalanceLooksWrongChoosesTheAccountThenOpensFixBalanceForIt() {
        seed(); launch(); openAccounts()
        tap("fix_balance_row"); waitFor("fix_balance_chooser")
        assertTrue(!has("fix_balance_pick_Old wallet"), "an archived account is not offered")
        tap("fix_balance_pick_Cash in hand"); waitFor("fix_balance_title")
        assertTrue(textOf("fix_balance_current").contains("₹8,228.00"), textOf("fix_balance_current"))
    }

    @Test
    fun withHideAmountsTheFiguresAreMaskedAndTheLimitShareStays() {
        seed(); runBlocking { container.write { it.templates.putSetting("hide_amounts", "1") } }
        launch(); openAccounts()
        assertTrue("₹" !in textOf("accounts_held_owed").replace("₹••••", ""), textOf("accounts_held_owed"))
        assertTrue("7,297" !in textOf("balance_ICICI Amazon Pay"), textOf("balance_ICICI Amazon Pay"))
        assertEquals("14% of ₹•••• limit", textOf("tile_limit_use_ICICI Amazon Pay"), "the share stays, the limit is masked")
    }

    @Test
    fun noWordIsBrokenAt360dpAnd200Percent() {
        seed()
        largeTextAt360 {
            launch(); openAccounts(); waitFor("tile_limit_use_ICICI Amazon Pay")
            compose.assertNoWordBroken("Accounts at 360 dp, 200%")
            compose.onNodeWithTag("accounts_list", useUnmergedTree = true).performScrollToNode(hasTestTag("fix_balance_row"))
            compose.assertNoWordBroken("Accounts at 360 dp, 200% (the end of the list)")
            tap("fix_balance_row"); waitFor("fix_balance_chooser")
            compose.assertNoWordBroken("the account chooser at 360 dp, 200%")
            tap("fix_balance_chooser_cancel"); tap("account_ICICI Amazon Pay"); waitFor("fix_balance_open")
            compose.assertNoWordBroken("the account dialog at 360 dp, 200%")
        }
    }
}
