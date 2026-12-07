package app.expenses

import android.content.Intent
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.storage.InboxStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class InboxUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    private fun resetApp() { runBlocking { container.startFresh() } }
    @Before fun fresh() = resetApp()
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); resetApp() }

    private val debit = "Rs.1,250.00 debited from A/c XX1234 on 05-10-26 to VPA shop@okhdfc (UPI Ref 628374659283). Not you? Call 18002586161"
    private val credit = "Rs.5,000.00 credited to A/c XX1234 on 06-10-26 by VPA ravi@ybl (UPI Ref 628374659999)."
    private fun ingest(body: String, at: Long) = runBlocking { Capture.ingest(container, Capture.SMS, "AX-HDFCBK-S", body, at) }
    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { has(tag) }
    private fun tap(tag: String) { waitFor(tag); val n = compose.onNodeWithTag(tag, useUnmergedTree = true); runCatching { n.performScrollTo() }; n.performClick() } // scrolls only where the node sits in a scrolling list
    private fun openInbox() { compose.openMore(); tap("open_inbox"); waitFor("inbox_back") }
    private fun entries() = runBlocking { container.write { ok -> ok.db.schemaQueries.recentEntries(50).executeAsList() } }!!

    @Test
    fun aCapturedDebitShowsABannerAndAddingItCreatesTheExpenseAndClearsItFromTheInbox() {
        ingest(debit, 5_000); launch()
        waitFor("inbox_banner"); tap("inbox_banner"); waitFor("inbox_back")
        val id = runBlocking { container.write { it.inbox.list().single().id } }!!
        waitFor("inbox_$id")
        tap("inbox_add_$id")
        compose.waitUntil(10_000) { has("inbox_empty") }
        val e = entries().single()
        assertEquals(java.time.LocalDate.of(2026, 10, 5).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), e.occurred_at, "dated by the bank's date, not by when the text arrived")
        assertEquals(125_000, e.amount_minor); assertEquals("EXPENSE", e.kind); assertEquals("shop@okhdfc", e.merchant); assertEquals("sms", e.source); assertEquals("628374659283", e.source_ref)
        val item = runBlocking { container.write { it.inbox.get(id) } }!!
        assertEquals(InboxStatus.CONFIRMED, item.status); assertEquals(e.id, item.entryId); assertEquals(null, item.body)
    }

    private fun to(vpa: String, ref: String) = "Rs.200.00 debited from A/c XX1234 on 05-10-26 to VPA $vpa (UPI Ref $ref). Not you? Call 18002586161"
    private fun idAt(at: Long) = runBlocking { container.write { ok -> ok.inbox.list().first { it.receivedAt == at }.id } }!!
    // the list is lazy: a card below the screen is not there until it is scrolled to
    // (the category chip and the reason line were the one "Goes to <account> · <category> (reason)" sentence, `inbox_goes_<id>`, before Slice 141)
    private fun chip(id: String): androidx.compose.ui.test.SemanticsNodeInteraction {
        compose.onNodeWithTag("inbox_list", useUnmergedTree = true).performScrollToNode(hasTestTag("inbox_category_chip_$id"))
        return compose.onNodeWithTag("inbox_category_chip_$id", useUnmergedTree = true)
    }
    private fun why(id: String): androidx.compose.ui.test.SemanticsNodeInteraction {
        compose.onNodeWithTag("inbox_list", useUnmergedTree = true).performScrollToNode(hasTestTag("inbox_why_$id"))
        return compose.onNodeWithTag("inbox_why_$id", useUnmergedTree = true)
    }

    @Test
    fun aCommonMerchantAndAPaymentToAPersonGetSuggestedCategoriesWithTheirReason() {
        ingest(to("swiggy@icici", "100000000001"), 1_000); ingest(to("9704849321@yescred", "100000000002"), 2_000); ingest(to("randomshop@okaxis", "100000000003"), 3_000)
        launch(); openInbox()
        val shop = idAt(1_000); val person = idAt(2_000); val other = idAt(3_000)
        waitFor("inbox_list")
        chip(shop).assertTextContains("Food", substring = true); why(shop).assertTextContains("a common merchant", substring = true)
        chip(person).assertTextContains("Other", substring = true); why(person).assertTextContains("a payment to a person", substring = true)
        chip(other).assertTextContains("No category", substring = true)
    }

    @Test
    fun aPayeeNamedOnceIsShownByThatNameOnLaterTextsAndOnTheEntry() {
        ingest(to("9704849321@yescred", "100000000004"), 1_000)
        launch(); openInbox()
        val first = idAt(1_000)
        waitFor("inbox_$first"); tap("inbox_change_$first"); tap("inbox_name_btn_$first")
        compose.onNodeWithTag("inbox_name_$first", useUnmergedTree = true).performTextInput("Chandu"); tap("inbox_name_ok_$first")
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Chandu"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        tap("inbox_add_$first"); compose.waitUntil(10_000) { has("inbox_empty") }
        assertEquals("Chandu", entries().single().merchant)
        ingest(to("9704849321@yescred", "100000000005"), 9_000_000)
        tap("inbox_back"); openInbox()
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Chandu"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun theTopSaysHowMuchIsWaitingAndAddAllTakesOnlyTheClearOnesAfterConfirming() {
        // the account for this bank card is known (used before): those are clear. A text for another card is not, and is left for the person to place.
        runBlocking { container.write { it.templates.putSetting("capture_acct:HDFC Bank:1234", "bank") } }
        ingest(to("swiggy@icici", "100000000011"), 1_000); ingest(to("randomshop@okaxis", "100000000012"), 2_000); ingest(credit, 3_000)
        // a repeat of an entry already in the ledger needs a look, so it is not among the clear ones
        runBlocking { container.write { ok -> ok.store.save(app.expenses.core.domain.ledger.Expense(app.expenses.core.domain.ledger.EntryId("old"), java.time.LocalDate.of(2026, 10, 5).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), app.expenses.core.domain.ledger.AccountId("bank"), app.expenses.core.domain.Money(125_000, app.expenses.core.domain.Currency.INR))) } }
        ingest(debit, 4_000)
        ingest("Rs.300.00 debited from A/c XX9999 on 05-10-26 to VPA other@okhdfc (UPI Ref 628374650000).", 5_000)
        launch(); openInbox()
        waitFor("inbox_count")
        compose.onNodeWithTag("inbox_count", useUnmergedTree = true).assertTextContains("5 entries to check") // was "5 to review" (Slice 140: the board's headline)
        tap("inbox_add_all"); waitFor("inbox_add_all_ok"); tap("inbox_add_all_ok")
        compose.waitUntil(10_000) { entries().size == 4 }  // three new entries and the old one
        // 3 added (two payments and the credit) plus the old one: the repeat and the text for the unknown card are still waiting
        val repeatId = idAt(4_000); val strangerId = idAt(5_000)
        waitFor("inbox_list"); assertEquals(2, runBlocking { container.write { it.inbox.list().size } })
        assertEquals(setOf(repeatId, strangerId), runBlocking { container.write { it.inbox.list().map { i -> i.id }.toSet() } })
        assertTrue(!has("inbox_add_all"), "two left, both need a look: nothing to add together")
    }

    @Test
    fun theHomeBannerIsOneSlimCardWithTheCountAndTheTotalsAndOpensTheList() {
        // Home Option B: every nudge is one slim card (a title, one line, one button, one close); the first items are one tap away in the list, no longer peeked at on Home
        ingest(to("swiggy@icici", "100000000031"), 1_000); ingest(to("9704849321@yescred", "100000000032"), 2_000); ingest(credit, 3_000); ingest(debit, 4_000)
        launch(); waitFor("inbox_banner")
        fun banner() = compose.onNodeWithTag("inbox_banner", useUnmergedTree = false).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString(" ") { it.text }
        compose.waitUntil(10_000) { banner().contains("4 to review") }
        val text = banner()
        assertTrue(text.contains("₹1,650.00 out") && text.contains("₹5,000.00 in"), text)   // 200 + 200 + 1,250 out; the 5,000 credit in
        assertFalse(text.contains("and 1 more"), "the items are in the list, not on the card: $text")
        tap("inbox_banner"); waitFor("inbox_back")
    }

    @Test
    fun addAllIsOfferedOnlyWhenThereAreAtLeastTwoClearOnes() {
        runBlocking { container.write { it.templates.putSetting("capture_acct:HDFC Bank:1234", "bank") } }
        ingest(to("swiggy@icici", "100000000021"), 1_000)
        launch(); openInbox(); waitFor("inbox_count")
        assertTrue(!has("inbox_add_all"), "a single clear item is just added with its own button")
        ingest(to("randomshop@okaxis", "100000000022"), 2_000)
        tap("inbox_back"); openInbox(); waitFor("inbox_add_all")
    }

    @Test
    fun theMessageIsOneStepAwayAndShowsOnlyWhenAsked() {
        ingest(debit, 5_000); launch(); openInbox()
        val id = runBlocking { container.write { it.inbox.list().single().id } }!!
        waitFor("inbox_$id")
        assertTrue(!has("inbox_text_$id"), "the original text is hidden at first")
        tap("inbox_change_$id"); tap("inbox_text_toggle_$id"); waitFor("inbox_text_$id")
        compose.onNodeWithTag("inbox_text_$id", useUnmergedTree = true).assertTextContains("debited from A/c XX1234", substring = true)
    }

    @Test
    fun aTextReadTheWrongWayRoundCanBeTurnedBeforeItIsAddedAndThenBecomesIncome() {
        ingest(debit, 5_000); launch(); openInbox()
        val id = runBlocking { container.write { it.inbox.list().single().id } }!!
        waitFor("inbox_$id"); assertTrue(!has("inbox_flip_$id"), "the other direction is under Change"); tap("inbox_change_$id"); waitFor("inbox_flip_$id")
        assertTrue(compose.onAllNodes(hasTestTag("inbox_amount_$id") and androidx.compose.ui.test.hasText("₹1,250"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(), "money out shows without a sign before it is turned")
        tap("inbox_flip_$id")
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag("inbox_amount_$id") and androidx.compose.ui.test.hasText("+", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        tap("inbox_add_$id"); compose.waitUntil(10_000) { has("inbox_empty") }
        val e = entries().single()
        assertEquals("INCOME", e.kind); assertEquals(125_000, e.amount_minor)
    }

    @Test
    fun everyCategoryCanBeChosenForACapturedPaymentThroughMoreAndSearch() {
        // more categories than the chips show: the last one is only reachable through "More"
        val lastName = "Zebra upkeep"
        runBlocking { container.write { ok -> repeat(14) { ok.categories.create(if (it == 13) lastName else "Extra $it") } } }
        ingest(debit, 5_000); launch(); openInbox()
        val id = runBlocking { container.write { it.inbox.list().single().id } }!!
        waitFor("inbox_$id")
        tap("inbox_category_chip_$id") // was Change, then "More (N)": the chip opens every category at once, with search
        waitFor("category_search")
        compose.onNodeWithTag("category_search", useUnmergedTree = true).performTextInput("Zebra")
        val target = runBlocking { container.write { ok -> ok.categories.list().first { it.name == lastName }.id } }!!
        tap("inbox_category_${id}_$target")
        tap("inbox_add_$id"); compose.waitUntil(10_000) { has("inbox_empty") }
        val e = entries().single()
        val cat = e.category_id ?: runBlocking { container.write { ok -> ok.db.schemaQueries.splitsOf(e.id).executeAsList().first().category_id } }
        assertEquals(target, cat, "the category found through More is the one the entry got")
    }

    @Test
    fun aCreditFromAPersonWithNoPurposeInItsWordsGetsNoCategoryGuessButOffersIncomeChipsAndTheAccountChoiceIsRememberedForTheNextOne() {
        // Until 0.10.4 every credit was income with no category by design ("credits get no category"; this test was named for that). Credits now get an income category by the same trust
        // model as payments (see IncomeCaptureUiTest), so what this test still pins down is the safe default: money from a person whose words name no purpose gets NO guess, is not marked
        // "check", offers the income chips, and Add without choosing one adds income with no category. The account half is unchanged.
        ingest(credit, 6_000); launch(); openInbox()
        val id = runBlocking { container.write { it.inbox.list().single().id } }!!
        waitFor("inbox_$id")
        waitFor("inbox_income_${id}_income:salary")
        assertTrue(!has("inbox_check_$id"), "no guess, nothing to check")
        compose.pickInboxAccount(id, "cash")
        tap("inbox_add_$id"); compose.waitUntil(10_000) { has("inbox_empty") }
        val e = entries().single()
        assertEquals("INCOME", e.kind); assertEquals(500_000, e.amount_minor); assertEquals("cash", e.account_id); assertEquals(null, e.category_id, "no category chosen, none made up")
        ingest(debit, 7_000)
        runBlocking { container.write { ok -> ok.inbox.list().single().let { assertTrue(it.accountLast4 == "1234") } } }
        val row = runBlocking { container.write { ok -> ok.templates.setting("capture_acct:HDFC Bank:1234") } }
        assertEquals("cash", row, "the same card goes to the same account next time")
    }

    @Test
    fun skippingDismissesAndAddsNothingAndARepeatedReferenceIsRefusedWithAReason() {
        ingest(debit, 5_000); ingest(credit, 6_000); launch(); openInbox()
        val items = runBlocking { container.write { it.inbox.list() } }!!
        val debitId = items.first { it.direction == "DEBIT" }.id; val creditId = items.first { it.direction == "CREDIT" }.id
        compose.onNodeWithTag("inbox_list", useUnmergedTree = true).performScrollToNode(hasTestTag("inbox_$debitId")); waitFor("inbox_$debitId"); compose.onNodeWithTag("inbox_list", useUnmergedTree = true).performScrollToNode(hasTestTag("inbox_$creditId")); tap("inbox_skip_$creditId")
        compose.waitUntil(10_000) { !has("inbox_$creditId") }
        assertEquals(emptyList(), entries())
        // the same bank reference arriving again as a different text is refused, not added twice
        tap("inbox_add_$debitId"); compose.waitUntil(10_000) { has("inbox_empty") }
        ingest("$debit Thank you.", 8_000); launch(); openInbox()
        val again = runBlocking { container.write { it.inbox.list().single().id } }!!
        waitFor("inbox_$again"); tap("inbox_add_$again"); waitFor("inbox_problem_$again")
        assertEquals(1, entries().size)
    }

    @Test
    fun anAmountInAnotherCurrencyThanTheLedgersIsRefusedWithAReasonAndNothingIsAdded() {
        runBlocking { container.write { ok -> assertEquals(null, ok.currency.change(app.expenses.core.domain.Currency.USD)); app.expenses.core.domain.BaseCurrency.current = ok.currency.current() } }
        ingest(debit, 5_000); launch(); openInbox()
        val id = runBlocking { container.write { it.inbox.list().single().id } }!!
        waitFor("inbox_$id"); tap("inbox_add_$id"); waitFor("inbox_problem_$id")
        assertEquals(emptyList(), entries())
        app.expenses.core.domain.BaseCurrency.current = app.expenses.core.domain.Currency.INR
    }

    @Test
    fun theRowSaysWhenTheUpiAddressIsAPersonOrABusinessAndNothingWhenItCannotTell() {
        fun text(vpa: String, ref: String) = "Rs.100.00 debited from A/c XX1234 on 05-10-26 to VPA $vpa (UPI Ref $ref). Not you? Call 18002586161"
        ingest(text("9876543210@ybl", "100000000001"), 1_000); ingest(text("q123456789@ybl", "100000000002"), 2_000_000); ingest(text("shop@okhdfc", "100000000003"), 4_000_000)
        launch(); openInbox()
        val byTime = runBlocking { container.write { it.inbox.list().associate { i -> i.receivedAt to i.id } } }!!
        val meta = { t: Long -> compose.onNodeWithTag("inbox_list", useUnmergedTree = true).performScrollToNode(hasTestTag("inbox_meta_" + byTime.getValue(t))); compose.onNodeWithTag("inbox_meta_" + byTime.getValue(t), useUnmergedTree = true).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text } }
        waitFor("inbox_list")
        assertTrue(meta(1_000).endsWith("to a person"), meta(1_000)); assertTrue(meta(2_000_000).endsWith("to a business"), meta(2_000_000)); assertTrue(meta(4_000_000).contains("··1234"), meta(4_000_000)) // was endsWith("ending 1234")
    }

    @Test
    fun aTextArrivingOnTheBanksDateKeepsItsTimeOfDayOnTheEntry() {
        val arrived = java.time.LocalDate.of(2026, 10, 5).atTime(9, 41).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        ingest(debit, arrived); launch(); openInbox()
        val id = runBlocking { container.write { it.inbox.list().single().id } }!!
        waitFor("inbox_$id"); tap("inbox_add_$id"); compose.waitUntil(10_000) { has("inbox_empty") }
        assertEquals(arrived, entries().single().occurred_at)
    }
}
