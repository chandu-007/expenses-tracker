package app.expenses

import android.app.Instrumentation
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.PersonId
import app.expenses.core.domain.ledger.Settlement
import app.expenses.core.domain.ledger.SettlementDirection
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull

/**
 * Slice 186 (release 0.21, plan decision 2): on someone who owes you, "Ask for ₹650" shows the message, takes your own UPI ID (checked, kept for next time) and hands the plain words to the
 * system share sheet; nothing is sent by the app. Not offered when you owe them.
 */
@RunWith(AndroidJUnit4::class)
class UiS186AskTest {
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
    private fun person(name: String, rupees: Long, gave: Boolean) = runBlocking { container.write { ok ->
        val p = ok.people.create(name)
        ok.store.save(Settlement(EntryId("l_$name"), System.currentTimeMillis() - 3_600_000, PersonId(p.id), AccountId("cash"), Money(rupees * 100, inr), if (gave) SettlementDirection.PAID_TO_PERSON else SettlementDirection.RECEIVED_FROM_PERSON))
    } }
    private fun openPerson(name: String) { scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add"); compose.openMore(); tap("open_loans"); tap("loan_row_$name"); waitFor("loan_detail") }

    @Test
    fun askingShowsTheWordsKeepsYourUpiIdAndHandsThemToTheShareSheet() {
        person("Priya", 650, gave = true)
        openPerson("Priya")
        tap("loan_ask"); waitFor("ask_sheet")
        assertEquals("Hi Priya, please send ₹650.00. Thanks!", textOf("ask_preview"))
        compose.onNodeWithTag("ask_my_upi", useUnmergedTree = true).performTextInput("chandu")
        tap("ask_share")
        compose.waitUntil(10_000) { textOf("ask_note") == "Enter a UPI ID like name@bank." }
        compose.onNodeWithTag("ask_my_upi", useUnmergedTree = true).performTextClearance()
        compose.onNodeWithTag("ask_my_upi", useUnmergedTree = true).performTextInput("Chandu@OKAXIS")
        compose.waitUntil(10_000) { textOf("ask_preview") == "Hi Priya, please send ₹650.00 to chandu@okaxis. Thanks!" }
        // the share sheet: caught before it opens, so the test sees exactly what is handed over
        var chooser: Intent? = null
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? =
                if (intent.action == Intent.ACTION_CHOOSER) { chooser = intent; Instrumentation.ActivityResult(0, null) } else null
        }
        inst.addMonitor(monitor)
        try {
            tap("ask_share")
            compose.waitUntil(10_000) { chooser != null }
            val send = chooser!!.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            assertNotNull(send); assertEquals(Intent.ACTION_SEND, send.action); assertEquals("text/plain", send.type)
            assertEquals("Hi Priya, please send ₹650.00 to chandu@okaxis. Thanks!", send.getStringExtra(Intent.EXTRA_TEXT))
        } finally { inst.removeMonitor(monitor) }
        compose.waitUntil(10_000) { !has("ask_sheet") }
        assertEquals("chandu@okaxis", runBlocking { container.write { it.templates.setting("my_upi_id") } })
        // next time it is filled in
        tap("loan_ask"); waitFor("ask_sheet")
        assertEquals("Hi Priya, please send ₹650.00 to chandu@okaxis. Thanks!", textOf("ask_preview"))
    }

    @Test
    fun youDoNotAskSomeoneYouOwe() {
        person("Ravi", 300, gave = false)
        openPerson("Ravi"); compose.waitForIdle()
        assertFalse(has("loan_ask"))
    }
}
