package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
import app.expenses.core.domain.Currency
import app.expenses.core.domain.DraftKind
import app.expenses.core.domain.EntryDraft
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
import kotlin.test.assertTrue

/**
 * Slice 173 (board Loans): the head says the people's net ("You get back ₹1,150") with "₹2,000.00 owed to you · ₹850.00 you owe" under it; the people in one card with "owes you" / "you owe";
 * "I gave money | I got money"; each expense waiting for money back in its own card with "Not expecting it | Got it back", after which the card goes and the Undo bar says what happened; nothing
 * breaks inside a word at 360 dp and 200%; Hide amounts leaves no figure.
 */
@RunWith(AndroidJUnit4::class)
class UiS173LoansTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private val inr = Currency.INR
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1"); it.templates.putSetting("first_week_dismissed", "1") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun reveal(tag: String) { if (has("loans_list") && !has(tag)) runCatching { compose.onNodeWithTag("loans_list", useUnmergedTree = true).performScrollToNode(hasTestTag(tag)) } }
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { reveal(tag); has(tag) }
    private fun tap(tag: String) {
        waitFor(tag)
        if (has("loans_list")) runCatching { compose.onNodeWithTag("loans_list", useUnmergedTree = true).performScrollToNode(hasTestTag(tag)) } else runCatching { compose.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo() }
        compose.onNodeWithTag(tag, useUnmergedTree = true).performClick()
    }
    private fun textOf(tag: String): String { waitFor(tag); return compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty() }
    private fun anyText(s: String) = compose.onAllNodes(hasText(s, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun open() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add"); compose.openMore(); tap("open_loans"); waitFor("loans_list") }

    /** Lent ₹2,000 to Ravi, borrowed ₹850 from Priya, and a ₹1,240 dinner of which ₹620 is expected back from Ravi. */
    private fun seed() = runBlocking { container.write { ok ->
        val now = System.currentTimeMillis()
        val ravi = ok.people.create("Ravi").id; val priya = ok.people.create("Priya").id
        ok.store.save(Settlement(EntryId("l1"), now - 3 * 86_400_000L, PersonId(ravi), AccountId("bank"), Money(200_000, inr), SettlementDirection.PAID_TO_PERSON))
        ok.store.save(Settlement(EntryId("l2"), now - 2 * 86_400_000L, PersonId(priya), AccountId("bank"), Money(85_000, inr), SettlementDirection.RECEIVED_FROM_PERSON))
        EntryActions(ok).save(EntryDraft(null, DraftKind.EXPENSE, "1240", "Food", emptyList(), "bank", "", "Barbeque Nation", now - 86_400_000L, expectBack = true, expectFrom = "Ravi", expectAmount = "620"))
    } }

    @Test
    fun theHeadIsThePeoplesNetAndAWaitingCardGoesWithTheBoardsSentence() {
        seed(); open()
        assertEquals("You get back", compose.onAllNodes(hasText("You get back"), useUnmergedTree = true).fetchSemanticsNodes().single().config[SemanticsProperties.Text].joinToString(""))
        assertEquals("₹1,150.00", textOf("loans_net"), "2,000 − 850; the ₹620 expected back for the dinner is not a loan")
        assertEquals("₹2,000.00 owed to you", textOf("loans_owed")); assertEquals("₹850.00 you owe", textOf("loans_owe"))
        assertEquals("PEOPLE", textOf("loans_people"))
        assertEquals("owes you", textOf("loan_state_Ravi")); assertEquals("you owe", textOf("loan_state_Priya"))
        assertEquals("WAITING TO GET BACK", textOf("waiting_title"))
        tap("waiting_close_Barbeque Nation")
        compose.waitUntil(10_000) { !has("waiting_row_Barbeque Nation") && anyText("The full ₹1,240.00 stays as your spending") }
    }

    @Test
    fun withHideAmountsNoFigureShows() {
        seed()
        runBlocking { container.write { it.templates.putSetting("hide_amounts", "1") } }
        open(); waitFor("loan_row_Ravi"); waitFor("waiting_row_Barbeque Nation")
        for (figure in listOf("1,150", "2,000", "850", "620")) assertTrue(!anyText(figure), "$figure is masked")
    }

    @Test
    fun at360dpAnd200PercentNoWordIsBroken() {
        seed()
        largeTextAt360 {
            open(); waitFor("loans_net")
            compose.assertNoWordBroken("Lent and borrowed, the head and the people")
            reveal("waiting_close_Barbeque Nation"); compose.assertNoWordBroken("Lent and borrowed, waiting to get back")
            tap("loan_row_Ravi"); waitFor("loan_balance")
            compose.assertNoWordBroken("Lent and borrowed, Ravi's page")
        }
    }
}
