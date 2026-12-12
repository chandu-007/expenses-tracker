package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.AccountLook
import app.expenses.core.domain.Currency
import app.expenses.core.domain.ledger.Account
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.AccountType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Capture from texts (Slice 156, board CaptureSettings, owner decision 22): the counters and "Your banks" are built when the page opens from what is stored: the capture log, the accounts and their
 * digits, the texts waiting in To review. A bank whose waiting text has no account says "Choose account" (amber) and opens To review; a bank whose text found its account says where it goes and when
 * it was last seen. "Add a bank" opens the setup's bank step. Every name, digit and text is invented; the texts are dated now, so the month's count never depends on the day.
 */
@RunWith(AndroidJUnit4::class)
class CapturePageUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    private fun resetApp() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("first_week_dismissed", "1") } } }
    @Before fun fresh() = resetApp()
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); resetApp() }

    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { has(tag) }
    private fun tap(tag: String) { waitFor(tag); val n = compose.onNodeWithTag(tag, useUnmergedTree = true); runCatching { n.performScrollTo() }; n.performClick() }
    private fun textOf(tag: String): String {
        waitFor(tag)
        fun read(unmerged: Boolean) = runCatching { compose.onNodeWithTag(tag, useUnmergedTree = unmerged).fetchSemanticsNode().config.let { c -> if (c.contains(SemanticsProperties.Text)) c[SemanticsProperties.Text].joinToString("") { it.text } else "" } }.getOrDefault("")
        return read(true).ifEmpty { read(false) }
    }
    private fun spoken(tag: String): String { waitFor(tag); return compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString("") }
    // dated now, not a minute ago: a minute ago can be yesterday or last month just after midnight
    private fun ingest(sender: String, body: String) = runBlocking { Capture.ingest(container, Capture.SMS, sender, body, System.currentTimeMillis()) }
    private fun openCapture() { compose.openMore(); tap("open_capture"); waitFor("capture_back") }

    @Test
    fun yourBanksSaysWhereEachBanksTextsGoAndAWaitingTextWithNoAccountAsksToChooseOne() {
        runBlocking { container.write { ok ->
            ok.store.saveAccount(Account(AccountId("hdfc"), "HDFC Savings", AccountType.BANK, Currency.INR))
            ok.looks.save(AccountLook("hdfc", last4 = "1234"))
        } }
        ingest("AX-HDFCBK-S", "Rs.1,250.00 debited from A/c XX1234 on 05-10-26 to VPA shop@okhdfc (UPI Ref 628374659283). Not you? Call 18002586161")
        ingest("AX-AXISBK-S", "Rs.640.00 debited from A/c XX7710 on 05-10-26 to VPA zomato@axisbank (UPI Ref 628374659284). Not you? Call 18004195577")
        launch(); openCapture()
        // the counters: both texts found this month, both waiting
        compose.waitUntil(10_000) { has("capture_found") && spoken("capture_found").startsWith("2 found in ") }
        assertEquals("2 to review", spoken("capture_to_review"))
        // Axis: its text has no account, so it comes first and asks; HDFC: its digits found the account
        compose.waitUntil(10_000) { has("capture_bank_Axis Bank") && has("capture_bank_HDFC Bank") }
        assertEquals("Choose account", textOf("capture_bank_state_Axis Bank"))
        assertEquals("Seen today", textOf("capture_bank_state_HDFC Bank"))
        val hdfc = textOf("capture_bank_HDFC Bank")
        assertTrue(hdfc.contains("Account ··1234 → HDFC Savings"), hdfc)
        val axisTop = compose.onNodeWithTag("capture_bank_Axis Bank", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
        val hdfcTop = compose.onNodeWithTag("capture_bank_HDFC Bank", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
        assertTrue(axisTop < hdfcTop, "the bank that needs an answer is first")
        // a tap on "Choose account" opens To review, where the card asks
        tap("capture_bank_Axis Bank"); waitFor("inbox_back")
    }

    @Test
    fun withNothingCapturedTheCountersAreZeroAPickedBankIsNotSeenAndAddABankOpensTheSetupsBankStep() {
        runBlocking { container.write { it.templates.putSetting(CaptureSetupKeys.BANKS, "ICICI Bank") } }
        launch(); openCapture()
        compose.waitUntil(10_000) { has("capture_found") && spoken("capture_found").startsWith("0 found in ") }
        assertEquals("0 to review", spoken("capture_to_review")); assertEquals("0 senders skipped", spoken("capture_skipped_count"))
        assertEquals("Not seen in 90 days", textOf("capture_bank_state_ICICI Bank"))
        assertTrue(textOf("capture_bank_ICICI Bank").contains("No account linked yet"))
        tap("capture_add_bank"); waitFor("setup_step_banks")
    }
}
