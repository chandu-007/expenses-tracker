package app.expenses

import android.app.Instrumentation
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.UpiHandoff
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.CategoryId
import app.expenses.core.domain.ledger.CategorySplit
import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.Expense
import app.expenses.core.domain.ledger.FriendPaid
import app.expenses.core.domain.ledger.PersonId
import app.expenses.core.domain.ledger.Settlement
import app.expenses.core.domain.ledger.SettlementDirection
import app.expenses.core.domain.ledger.Share
import app.expenses.core.storage.EntryDetails
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Slice 185 (release 0.21, plan decisions 1, 9, 11): Pay via UPI lists the UPI apps on the phone (a stand-in, `StubUpiActivity`, in the test APK), a tap copies the UPI ID and opens the app at its
 * start screen with no payment link; back in the app "Did you pay Priya ₹650?": Yes records one settlement with Undo, Not yet records nothing, Later keeps the question on her page for 24 hours,
 * also after the app was closed. A shared bill's detail asks for one friend's part; a bill a friend paid offers Pay for yours.
 */
@RunWith(AndroidJUnit4::class)
class UiS185UpiPayTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context = inst.targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private val inr = Currency.INR
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1"); it.templates.putSetting("first_week_dismissed", "1") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun reveal(tag: String) { if (!has(tag)) for (l in listOf("loans_list", "loan_detail")) if (has(l)) runCatching { compose.onNodeWithTag(l, useUnmergedTree = true).performScrollToNode(hasTestTag(tag)) } }
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { reveal(tag); has(tag) }
    private fun tap(tag: String) { waitFor(tag); runCatching { compose.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo() }; compose.onNodeWithTag(tag, useUnmergedTree = true).performClick() }
    private fun textOf(tag: String): String { waitFor(tag); return compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty() }
    private fun launch() { scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun openPerson(name: String) { launch(); compose.openMore(); tap("open_loans"); tap("loan_row_$name"); waitFor("loan_detail") }
    private fun youOwePriya(): String = runBlocking { container.write { ok ->
        val p = ok.people.create("Priya"); ok.people.setUpiId(p.id, "priya@okaxis")
        ok.store.save(Settlement(EntryId("borrowed"), System.currentTimeMillis() - 3_600_000, PersonId(p.id), AccountId("cash"), Money(65_000, inr), SettlementDirection.RECEIVED_FROM_PERSON))
        p.id
    } }!!
    private fun balance(id: String) = runBlocking { container.write { it.people.balanceOf(id, "INR") } }!!
    private val stubPackage get() = inst.context.packageName
    private fun handoff() = runBlocking { container.write { it.templates.setting(UpiHandoff.SETTING) } }

    /** Catches the app opening the stand-in UPI app (blocked: the test plays the person coming back). */
    private inner class Catch : Instrumentation.ActivityMonitor() {
        @Volatile var intent: Intent? = null
        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? =
            if (intent.component?.className == StubUpiActivity::class.java.name || intent.`package` == stubPackage) { this.intent = intent; Instrumentation.ActivityResult(0, null) } else null
    }

    private fun payThroughTheStub(): Intent {
        tap("loan_pay_upi"); waitFor("upi_sheet")
        assertEquals("priya@okaxis", textOf("upi_id_line"))
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Stub UPI"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        val catch = Catch(); inst.addMonitor(catch)
        try {
            compose.onNodeWithText("Stub UPI", useUnmergedTree = true).performClick()
            compose.waitUntil(10_000) { catch.intent != null }
        } finally { inst.removeMonitor(catch) }
        // the person comes back from the UPI app
        scenario!!.moveToState(Lifecycle.State.STARTED); scenario!!.moveToState(Lifecycle.State.RESUMED)
        return catch.intent!!
    }

    @Test
    fun payCopiesTheIdOpensTheAppWithNoPaymentAndYesRecordsOneSettlement() {
        val priya = youOwePriya()
        openPerson("Priya")
        val opened = payThroughTheStub()
        assertEquals(Intent.ACTION_MAIN, opened.action, "the app's own launch intent: its start screen")
        assertNull(opened.data, "no upi://pay link is handed over")
        // the clipboard is read on the main thread (Android 8 makes its manager there only)
        var clip: String? = null
        inst.runOnMainSync { clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.text?.toString() }
        assertEquals("priya@okaxis", clip)
        assertTrue(handoff().orEmpty().startsWith("$priya|65000|"), "nothing recorded yet, the hand-off kept")
        assertEquals(-65_000L, balance(priya))
        waitFor("paid_sheet")
        // her loan was in cash, and a UPI payment cannot come out of cash: the bank account is chosen (owner, 25 Dec)
        compose.onNodeWithTag("paid_account_Bank", useUnmergedTree = true).assertIsSelected()
        compose.onNodeWithTag("paid_account_Cash", useUnmergedTree = true).assertIsNotSelected()
        tap("paid_yes")
        compose.waitUntil(10_000) { balance(priya) == 0L }
        assertEquals("", handoff().orEmpty())
        runBlocking { container.write { ok ->
            val paid = ok.db.schemaQueries.loanEntriesOfPerson(priya).executeAsList().filter { it.direction == "PAID_TO_PERSON" }
            assertEquals(1, paid.size); assertEquals(65_000L, paid.single().amount_minor); assertEquals("Paid through UPI", paid.single().note); assertEquals("bank", paid.single().account_id)
        } }
        // Undo on her page takes it back
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Undo"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Undo", useUnmergedTree = true).performClick()
        compose.waitUntil(10_000) { balance(priya) == -65_000L }
    }

    @Test
    fun notYetRecordsNothingAndLaterKeepsTheQuestionOnTheirPageAfterTheAppIsClosed() {
        val priya = youOwePriya()
        openPerson("Priya")
        payThroughTheStub(); tap("paid_not_yet")
        compose.waitUntil(10_000) { !has("paid_sheet") }
        assertEquals(-65_000L, balance(priya)); assertEquals("", handoff().orEmpty())
        payThroughTheStub(); tap("paid_later")
        compose.waitUntil(10_000) { !has("paid_sheet") }
        waitFor("loan_paid_pending")
        // the phone closed the app meanwhile: the question waits on her page
        openPerson("Priya"); waitFor("loan_paid_pending_row")
        tap("loan_paid_pending_row"); waitFor("paid_sheet")
        tap("paid_yes"); compose.waitUntil(10_000) { balance(priya) == 0L }
    }

    @Test
    fun aSharedBillAsksForOneFriendsPartAndABillAFriendPaidOffersPay() {
        val (asha, arjun) = runBlocking { container.write { ok ->
            val a = ok.people.create("Asha"); val r = ok.people.create("Arjun")
            ok.store.save(Expense(EntryId("dinner"), System.currentTimeMillis() - 3_600_000, AccountId("cash"), Money(90_000, inr), listOf(CategorySplit(CategoryId("Food"), Money(90_000, inr))),
                listOf(Share(null, Money(55_000, inr)), Share(PersonId(a.id), Money(35_000, inr)))), EntryDetails(merchant = "Dinner"))
            ok.store.save(FriendPaid(EntryId("movie"), System.currentTimeMillis() - 7_200_000, PersonId(r.id), Money(40_000, inr), listOf(CategorySplit(CategoryId("Food"), Money(40_000, inr)))), EntryDetails(merchant = "Movie"))
            a.id to r.id
        } }!!
        launch(); compose.openEntryDetail("row_Dinner")
        waitFor("detail_settle_$asha")
        assertTrue(compose.onAllNodes(hasText("Asha owes ₹350.00 of this · Ask"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        tap("detail_settle_$asha"); waitFor("ask_sheet")
        val day = java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH).format(java.util.Date(System.currentTimeMillis() - 3_600_000))
        assertEquals("Hi Asha, please send ₹350.00 for Dinner ($day). Thanks!", textOf("ask_preview"))
        tap("ask_cancel")
        // a bill a friend paid opens as a page that cannot be edited here; it has the Pay row on top
        launch(); waitFor("row_Movie"); runCatching { compose.onNodeWithTag("row_Movie", useUnmergedTree = true).performScrollTo() }; compose.onNodeWithTag("row_Movie", useUnmergedTree = true).performClick()
        tap("detail_settle_$arjun"); waitFor("upi_sheet")
        assertTrue(compose.onAllNodes(hasText("Pay Arjun ₹400"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        waitFor("upi_add_id")
    }

    @Test
    fun aDifferentAmountOpensTheFormOnTheChosenAccountAndACashOnlyLedgerChoosesNothing() {
        youOwePriya()
        openPerson("Priya")
        payThroughTheStub(); waitFor("paid_sheet")
        tap("paid_change"); waitFor("account_menu")
        compose.onNodeWithTag("account_menu", useUnmergedTree = true).assert(androidx.compose.ui.test.hasContentDescription("Paid from Bank.", substring = true))
        // only cash left (the bank account archived): nothing is chosen and Yes waits for a pick
        runBlocking { container.write { it.db.schemaQueries.insertAccount("bank", "Bank", "BANK", "INR", 0, 1) } }
        openPerson("Priya")
        payThroughTheStub(); waitFor("paid_sheet")
        compose.onNodeWithTag("paid_account_Cash", useUnmergedTree = true).assertIsNotSelected()
        compose.onNodeWithTag("paid_yes", useUnmergedTree = true).assertIsNotEnabled()
        tap("paid_account_Cash")
        compose.onNodeWithTag("paid_yes", useUnmergedTree = true).assertIsEnabled()
    }

    /** TRIAL (try-upi-filled): the person's own app gets exactly the payment link: their UPI ID, name, the amount typed in, INR, a short note, all percent-encoded; nothing of a merchant. */
    @Test
    fun theFilledInLinkGoesToThePickedAppWithTheAmountTypedInAndDidYouPayAsksAboutThatAmount() {
        val ravi = runBlocking { container.write { ok ->
            val p = ok.people.create("Ravi & सन्स"); ok.people.setUpiId(p.id, "ravi.k@okaxis")
            ok.store.save(Settlement(EntryId("borrowed"), System.currentTimeMillis() - 3_600_000, PersonId(p.id), AccountId("cash"), Money(85_000, inr), SettlementDirection.RECEIVED_FROM_PERSON))
            p.id
        } }!!
        openPerson("Ravi & सन्स")
        tap("loan_pay_upi"); waitFor("upi_sheet")
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Stub UPI"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Open with ₹850 filled in"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        // nothing above zero: no link can be made
        compose.onNodeWithTag("upi_app_filled_0", useUnmergedTree = true).assert(androidx.compose.ui.test.hasContentDescription("Open Stub UPI with ₹850 filled in"))
        compose.onNodeWithTag("upi_amount", useUnmergedTree = true).performTextReplacement("0")
        compose.onNodeWithTag("upi_app_filled_0", useUnmergedTree = true).assertIsNotEnabled()
        // the owner's ₹1 test against a real balance
        compose.onNodeWithTag("upi_amount", useUnmergedTree = true).performTextReplacement("1")
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Open with ₹1 filled in"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        val catch = Catch(); inst.addMonitor(catch)
        try { tap("upi_app_filled_0"); compose.waitUntil(10_000) { catch.intent != null } } finally { inst.removeMonitor(catch) }
        val sent = catch.intent!!
        assertEquals(Intent.ACTION_VIEW, sent.action)
        assertEquals(stubPackage, sent.`package`, "only the app the person picked, no chooser")
        assertEquals("upi://pay?pa=ravi.k%40okaxis&pn=Ravi%20%26%20%E0%A4%B8%E0%A4%A8%E0%A5%8D%E0%A4%B8&am=1.00&cu=INR&tn=Paying%20back", sent.dataString)
        var clip: String? = null
        inst.runOnMainSync { clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.text?.toString() }
        assertEquals("ravi.k@okaxis", clip, "copied as well, to paste if the app does not fill it in")
        assertTrue(handoff().orEmpty().startsWith("$ravi|100|"), "nothing recorded; the question is about ₹1")
        assertEquals(-85_000L, balance(ravi))
        scenario!!.moveToState(Lifecycle.State.STARTED); scenario!!.moveToState(Lifecycle.State.RESUMED)
        waitFor("paid_sheet")
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Did you pay Ravi & सन्स ₹1?"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        tap("paid_yes")
        compose.waitUntil(10_000) { balance(ravi) == -84_900L }
    }
}
