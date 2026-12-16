package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Guide
import app.expenses.core.domain.Money
import app.expenses.core.domain.ledger.Account
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.AccountType
import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.Expense
import app.expenses.core.storage.EntryDetails
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Slice 180 (the states sweep): what the sweep found on screens of 0.17 to 0.20 and fixed. At 360 dp and 200% text the To review card's main button and Skip stack when the button's words do not
 * fit on one line beside Skip, and no word breaks; Privacy's "Never asks for" chips break no word; the entry detail keeps a sender's code ("AX-HDFCBK-S") whole, with Show text under it.
 * Balances: what a card owes shows without a minus (the words say "owed"), and while amounts are hidden no balance shows a sign.
 */
@RunWith(AndroidJUnit4::class)
class UiS180SweepTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private val inr = Currency.INR
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun fresh() {
        runBlocking {
            container.startFresh()
            container.write { ok ->
                ok.templates.putSetting("welcome_dismissed", "1"); ok.templates.putSetting("first_week_dismissed", "1")
                ok.templates.putSetting(GuideSettings.SEEN, Guide.VERSION.toString()); ok.templates.putSetting("tips_seen", "reports,budget,search,categories,calendar,goals,home_layout,trips")
            }
        }
    }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String, ms: Long = 20_000) = compose.waitUntil(ms) { has(tag) }
    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    private fun tap(tag: String) { waitFor(tag); runCatching { node(tag).performScrollTo() }; node(tag).performClick() }
    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun textOf(tag: String) = node(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
    private fun anyText(words: String) = compose.onAllNodes(hasText(words, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun bounds(tag: String) = node(tag).fetchSemanticsNode().boundsInRoot
    private fun waitingId(at: Long) = runBlocking { container.write { ok -> ok.inbox.list().first { it.receivedAt == at }.id } }!!

    @Test
    fun onTheReviewCardAtLargeTextTheButtonsStackWhenTheWordsDoNotFitBesideSkip() {
        runBlocking { Capture.ingest(container, Capture.SMS, "AX-HDFCBK-S", "Rs.5,000.00 withdrawn at ATM 12345 on 05-12-26 from A/c XX4821", 4_000L) }
        val id = waitingId(4_000L)
        launch()
        largeTextAt360 {
            launch(); compose.openMore(); tap("open_inbox"); waitFor("inbox_list")
            runCatching { node("inbox_list").performScrollToNode(hasTestTag("inbox_skip_$id")) }; waitFor("inbox_add_$id"); compose.waitForIdle()
            compose.assertNoWordBroken("the To review card")
            // the date under the bank's name is one piece: its day and month on the same line
            val meta = node("inbox_meta_$id").fetchSemanticsNode()
            val metaLayouts = mutableListOf<TextLayoutResult>(); meta.config[SemanticsActions.GetTextLayoutResult].action?.invoke(metaLayouts)
            val line = metaLayouts.first(); val text = line.layoutInput.text.text
            val day = Regex("\\d{1,2}[\\s\\u00A0][A-Z][a-z]{2}").find(text)
            assertTrue(day != null, "the card's line has its date: $text")
            assertEquals(line.getLineForOffset(day!!.range.first), line.getLineForOffset(day.range.last), "\"${day.value}\" is not split across lines: $text")
            val add = bounds("inbox_add_$id"); val skip = bounds("inbox_skip_$id")
            assertTrue(add.height >= 48f && skip.height >= 48f, "48 dp buttons")
            val beside = kotlin.math.abs(add.top - skip.top) < 1f
            val words = compose.onAllNodes(hasAnyAncestor(hasTestTag("inbox_add_$id")) and hasText("Add", substring = true), useUnmergedTree = true).fetchSemanticsNodes().first()
            val layouts = mutableListOf<TextLayoutResult>(); words.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            if (beside) assertEquals(1, layouts.first().lineCount, "beside Skip the main button's words are on one line")
            else assertTrue(add.bottom <= skip.top, "stacked: the main button first, Skip under it")
        }
    }

    @Test
    fun privacysNeverAsksForChipsBreakNoWordAtLargeText() {
        largeTextAt360 {
            launch(); compose.openMore(); tap("open_privacy"); waitFor("privacy_internet")
            runCatching { node("verify_not_have").performScrollTo() }; compose.waitForIdle()
            compose.assertNoWordBroken("Privacy, Never asks for")
        }
    }

    @Test
    fun atLargeTextNoMoreRowCutsItsWordsShort() {
        val aRow = androidx.compose.ui.test.SemanticsMatcher("a More row") { n -> n.config.getOrNull(SemanticsProperties.TestTag)?.let { it.startsWith("open_") || it.startsWith("manage_") || it == "more_capture_checkup" } == true }
        largeTextAt360 {
            launch(); compose.openMore(); waitFor("more_page")
            val cut = linkedSetOf<String>(); var seen = 0
            for (tag in listOf("open_budget", "open_capture", "more_capture_checkup", "open_appearance", "open_privacy", "open_feedback")) {
                waitFor(tag); runCatching { node(tag).performScrollTo() }; compose.waitForIdle()
                for (n in compose.onAllNodes(hasAnyAncestor(aRow), useUnmergedTree = true).fetchSemanticsNodes()) {
                    val layouts = mutableListOf<TextLayoutResult>()
                    n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts) ?: continue
                    val r = layouts.firstOrNull() ?: continue
                    seen++
                    if (r.lineCount > 0 && r.isLineEllipsized(r.lineCount - 1)) cut += r.layoutInput.text.text
                }
            }
            assertTrue(seen > 10, "the rows' words were read ($seen)")
            assertTrue(cut.isEmpty(), "every word of the More rows shows at 360 dp and 200%: cut $cut")
        }
    }

    @Test
    fun theEntryDetailKeepsASendersCodeWholeAndSaysItAsItIs() {
        runBlocking { Capture.ingest(container, Capture.SMS, "AX-HDFCBK-S", "Rs.1,250.00 debited from A/c XX1234 on 05-10-26 to VPA shop@okhdfc (UPI Ref 628374659283). Not you? Call 18002586161", 5_000L) }
        val id = waitingId(5_000L)
        launch(); compose.openMore(); tap("open_inbox"); waitFor("inbox_list")
        runCatching { node("inbox_list").performScrollToNode(hasTestTag("inbox_$id")) }; tap("inbox_add_$id")
        compose.waitUntil(10_000) { runBlocking { container.write { it.inbox.get(id)!!.entryId } } != null }
        largeTextAt360 {
            launch(); compose.openEntryDetail("row_shop@okhdfc"); waitFor("detail_origin_card")
            runCatching { node("detail_origin_card").performScrollTo() }; compose.waitForIdle()
            assertEquals("Text message from AX-HDFCBK-S", textOf("detail_origin_kind"), "a screen reader hears the words as they are")
            assertTrue(bounds("entry_origin_show").top >= bounds("detail_origin_kind").bottom, "Show text goes under the words, which keep the code on one line")
            compose.assertNoWordBroken("the entry detail")
        }
    }

    private fun seedBalances() = runBlocking {
        val day = 86_400_000L; val now = System.currentTimeMillis()
        container.write { ok ->
            ok.store.saveAccount(Account(AccountId("cash180"), "Pocket cash", AccountType.CASH, inr))
            ok.store.saveAccount(Account(AccountId("card180"), "ICICI Amazon Pay", AccountType.CREDIT_CARD, inr))
            ok.store.save(Expense(EntryId("c180"), now - day, AccountId("cash180"), Money(25_000, inr)), EntryDetails(merchant = "Cafe"))
            ok.store.save(Expense(EntryId("i180"), now - day, AccountId("card180"), Money(404_000, inr)), EntryDetails(merchant = "Shop"))
        }
    }

    @Test
    fun aCardsBalanceIsOwedWithoutAMinusAndHiddenBalancesHaveNoSign() {
        seedBalances()
        launch(); compose.openMore(); tap("manage_accounts"); waitFor("accounts_list")
        assertEquals("-₹250.00", textOf("balance_Pocket cash"), "a cash account below zero keeps its minus while amounts show")
        assertEquals("₹4,040.00", textOf("balance_ICICI Amazon Pay"), "what a card owes has no minus: \"owed\" says it")
        runBlocking { container.write { it.templates.putSetting("hide_amounts", "1") } }
        launch(); compose.openMore(); tap("manage_accounts"); waitFor("accounts_list")
        assertEquals("₹••••", textOf("balance_Pocket cash"), "hidden, no sign")
        // Home at large text: the opened accounts say what the card owes without a minus, and the folded line never says "owed -₹"
        runBlocking { container.write { it.templates.putSetting("hide_amounts", "0") } }
        largeTextAt360 {
            launch(); waitFor("balances")
            assertFalse(anyText("owed -"), "no \"owed -₹\" in the line")
            tap("balances_toggle"); waitFor("balance_chip_ICICI Amazon Pay")
            assertEquals("ICICI Amazon Pay · owed ₹4,040.00", textOf("balance_chip_ICICI Amazon Pay"))
            assertFalse(anyText("owed -"), "no \"owed -₹\" on the rows")
        }
    }

    @Test
    fun atLargeTextTheAccountDialogShowsTheBalanceWhole() {
        seedBalances()
        largeTextAt360 {
            launch(); compose.openMore(); tap("manage_accounts"); waitFor("accounts_list")
            runCatching { node("accounts_list").performScrollToNode(hasTestTag("account_ICICI Amazon Pay")) }
            tap("account_ICICI Amazon Pay"); waitFor("fix_balance_now"); compose.waitForIdle()
            val now = node("fix_balance_now").fetchSemanticsNode()
            assertTrue(now.boundsInRoot.height >= now.size.height - 1f, "\"₹4,040.00 owed\" is whole in view at 360 dp and 200%, not cut by the scroll edge (${now.boundsInRoot.height} of ${now.size.height})")
            assertTrue(now.boundsInRoot.bottom < bounds("account_save").top, "it is above Save")
        }
    }
}
