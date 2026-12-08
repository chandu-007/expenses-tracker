package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.AccountLook
import app.expenses.core.domain.Currency
import app.expenses.core.domain.ledger.Account
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.AccountType
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Slice 141, the To review card: the category and the account are two chips that cannot be mistaken for each other (the category first, with its colour dot; the account with the icon of its kind), each
 * opening its own titled picker; spoken as "Category: Food" and "Paid from: Bank" / "Received in: Bank"; an amber "Choose account" chip while the account is not known; the "Skipped / Undo" message
 * never covers a card's buttons; the Add form's account chip and menu say what they are.
 */
@RunWith(AndroidJUnit4::class)
class UiS141ReviewCardTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("first_week_dismissed", "1"); it.templates.putSetting("capture_acct:HDFC Bank:1234", "bank") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun debit(rs: String, vpa: String, ref: Long, card: String = "1234") = "Rs.$rs debited from A/c XX$card on 05-10-26 to VPA $vpa (UPI Ref $ref). Not you? Call 18002586161"
    private fun credit(rs: String, from: String, ref: Long) = "Credit Alert!\nRs.$rs credited to HDFC Bank A/c XX1234 on 09-10-26 from VPA $from (UPI $ref)"
    private fun ingest(body: String, at: Long, sender: String = "AX-HDFCBK-S") = runBlocking { Capture.ingest(container, Capture.SMS, sender, body, at) }
    private fun idAt(at: Long) = runBlocking { container.write { ok -> ok.inbox.list().first { it.receivedAt == at }.id } }!!
    private fun entries() = runBlocking { container.write { ok -> ok.db.schemaQueries.recentEntries(20).executeAsList() } }!!
    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    private fun reveal(tag: String) { compose.waitUntil(15_000) { has(tag) || run { runCatching { compose.onNodeWithTag("inbox_list").performScrollToNode(hasTestTag(tag)) }; has(tag) } } }
    private fun tap(tag: String) { reveal(tag); runCatching { node(tag).performScrollTo() }; node(tag).performClick() }
    private fun textOf(tag: String): String { reveal(tag); return node(tag).fetchSemanticsNode().config.let { c -> if (c.contains(SemanticsProperties.Text)) c[SemanticsProperties.Text].joinToString(" ") { it.text } else "" } }
    private fun spokenOf(tag: String): String { reveal(tag); return node(tag).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString(" ") }
    private fun launch() { compose.waitForIdle(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); compose.waitUntil(15_000) { has("add") } }
    private fun openInbox() { compose.openMore(); tap("open_inbox"); compose.waitUntil(15_000) { has("inbox_back") } }

    @Test
    fun theCardHasTwoChipsTheCategoryFirstAndEachIsSpokenForWhatItIs() {
        ingest(debit("640.00", "swiggy@icici", 100000000401), 1_000)
        launch(); openInbox(); val id = idAt(1_000)
        assertEquals("Food", textOf("inbox_category_chip_$id")); assertEquals("Bank", textOf("inbox_account_chip_$id"))
        assertEquals("Category: Food", spokenOf("inbox_category_chip_$id")); assertEquals("Paid from: Bank", spokenOf("inbox_account_chip_$id"))
        val category = node("inbox_category_chip_$id").fetchSemanticsNode().boundsInRoot; val account = node("inbox_account_chip_$id").fetchSemanticsNode().boundsInRoot
        assertTrue(category.left < account.left || category.top < account.top, "the category comes first: $category $account")
        assertTrue(category.height >= 40f && account.height >= 40f, "both are a touch target")
        assertFalse(has("inbox_goes_$id"), "the one unlabelled sentence is gone from a plain card")
        assertTrue(has("inbox_progress_$id") && has("inbox_change_$id"), "the count and the options are on the card")
        val progress = node("inbox_progress_$id").fetchSemanticsNode().boundsInRoot; val options = node("inbox_change_$id").fetchSemanticsNode().boundsInRoot; val amount = node("inbox_amount_$id").fetchSemanticsNode().boundsInRoot
        assertTrue(progress.bottom <= amount.top + 1f && options.bottom <= amount.top + 1f && options.bottom <= category.top, "the count and the options sit in the name's row over the amount, above the chips: $progress $options $amount $category")
        val target = 48 * context.resources.displayMetrics.density - 1f
        assertTrue(options.width >= target && options.height >= target, "the options button is 48 dp: $options")
    }

    @Test
    fun moneyInIsReceivedInAndThePickersAreTitledAndTheirChoiceIsWhatIsAdded() {
        ingest(credit("500.00", "friend@okaxis", 100000000402), 1_000)
        launch(); openInbox(); val id = idAt(1_000)
        assertEquals("Received in: Bank", spokenOf("inbox_account_chip_$id"))
        tap("inbox_account_chip_$id"); compose.waitUntil(10_000) { has("account_picker_title") }
        assertTrue(textOf("account_picker_title") == "Choose the account", textOf("account_picker_title"))
        assertTrue(has("inbox_account_${id}_bank") && has("inbox_account_${id}_cash"), "an account per row")
        node("inbox_account_${id}_cash").performClick(); compose.waitUntil(10_000) { !has("account_picker_title") }
        assertEquals("Cash", textOf("inbox_account_chip_$id"))
        tap("inbox_category_chip_$id"); compose.waitUntil(10_000) { has("category_picker_title") }
        assertTrue(has("category_search"), "search is there")
        compose.onNodeWithTag("category_list", useUnmergedTree = true).performScrollToNode(hasTestTag("inbox_category_${id}_income:salary"))
        node("inbox_category_${id}_income:salary").performClick(); compose.waitUntil(10_000) { !has("category_picker_title") }
        assertEquals("Salary", textOf("inbox_category_chip_$id"))
        tap("inbox_add_$id"); compose.waitUntil(15_000) { has("inbox_empty") }
        val e = entries().single(); assertEquals("cash", e.account_id); assertEquals("INCOME", e.kind)
    }

    @Test
    fun anUnknownAccountIsAnAmberChooseAccountChipAddWaitsForItAndThePickerShowsTheDigits() {
        // two accounts end in digits that fit the text: nothing is guessed, so the account is still to be chosen
        runBlocking { container.write { ok ->
            ok.store.saveAccount(Account(AccountId("icici1"), "ICICI Savings", AccountType.BANK, Currency.INR)); ok.looks.save(AccountLook("icici1", last4 = "123"))
            ok.store.saveAccount(Account(AccountId("icici2"), "ICICI Joint", AccountType.BANK, Currency.INR)); ok.looks.save(AccountLook("icici2", last4 = "7123"))
        } }
        val today = LocalDate.now().format(DateTimeFormatter.ofPattern("dd-MMM-yy", Locale.ENGLISH)).uppercase()
        ingest("ICICI Bank Acct XX123 debited for Rs 500.00 on $today; XQZ KLM credited. UPI:628374659284. Call 18002662 for dispute. SMS BLOCK 123 to 9215676766.", System.currentTimeMillis() - 3_600_000, "AX-ICICIB-S")
        launch(); openInbox(); val id = runBlocking { container.write { ok -> ok.inbox.list().first().id } }!!
        assertEquals("Choose account", textOf("inbox_account_chip_$id")); assertEquals("Choose the account", spokenOf("inbox_account_chip_$id"))
        reveal("inbox_add_$id"); node("inbox_add_$id").assertIsNotEnabled()
        tap("inbox_account_chip_$id"); compose.waitUntil(10_000) { has("inbox_account_${id}_icici1") }
        assertTrue(spokenOf("inbox_account_${id}_icici1").contains("ICICI Savings") && spokenOf("inbox_account_${id}_icici1").contains("··123"), spokenOf("inbox_account_${id}_icici1"))
        assertTrue(spokenOf("inbox_account_${id}_icici1").contains("Bank account"), "the kind of account is on its row")
        node("inbox_account_${id}_icici2").performClick(); compose.waitUntil(10_000) { !has("account_picker_title") }
        assertEquals("ICICI Joint", textOf("inbox_account_chip_$id"))
        compose.waitUntil(10_000) { runCatching { node("inbox_add_$id").assertIsEnabled() }.isSuccess }
    }

    @Test
    fun theSkippedMessageIsInTheBarAndNeverCoversTheButtonsOfACard() {
        repeat(4) { i -> ingest(debit("${200 + i}.00", "shop$i@okhdfc", 100000000410L + i), 1_000L + i) }
        launch(); openInbox(); reveal("inbox_add_all")
        val first = idAt(1_003) // the newest text is the first card
        tap("inbox_skip_$first")
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Skipped", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        val message = compose.onAllNodes(hasText("Skipped", substring = true), useUnmergedTree = true).onFirst().fetchSemanticsNode().boundsInRoot
        val list = node("inbox_list").fetchSemanticsNode().boundsInRoot
        assertTrue(list.bottom <= message.top + 1f, "the list ends where the message begins: $list $message")
    }

    @Test
    fun hideAmountsMasksTheAmountOnTheCardToo() {
        ingest(debit("640.00", "swiggy@icici", 100000000420), 1_000)
        runBlocking { container.write { it.templates.putSetting("hide_amounts", "1") } }
        launch(); openInbox(); val id = idAt(1_000)
        assertFalse(textOf("inbox_amount_$id").any { it.isDigit() }, "no digits: '${textOf("inbox_amount_$id")}'")
    }

    @Test
    fun theAddFormsAccountChipIsReadAsPaidFromAndItsMenuHasATitleAndIcons() {
        launch(); compose.waitUntil(15_000) { has("add") }; node("add").performClick(); compose.waitUntil(15_000) { has("account_menu") }
        assertTrue(spokenOf("account_menu").startsWith("Paid from "), spokenOf("account_menu"))
        node("account_menu").performClick(); compose.waitUntil(10_000) { has("account_menu_title") }
        assertEquals("Choose the account", textOf("account_menu_title")); assertTrue(has("account_chip_Bank") && has("account_chip_Cash"))
        node("account_chip_Cash").performClick(); compose.waitUntil(10_000) { !has("account_menu_title") }
        assertTrue(spokenOf("account_menu").startsWith("Paid from Cash"), spokenOf("account_menu"))
    }
}
