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
import app.expenses.core.domain.Money
import app.expenses.core.domain.ledger.AccountId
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
import kotlin.test.assertTrue

/**
 * Slice 171 (board Subscriptions): the head leads with the year ("2 found in your entries cost", ₹X a year, about ₹Y a month), each row has its yearly cost, a bell (off: adds it to Repeating; on:
 * opens that repeating item, never deletes it) and a ⋯ menu with "Not a subscription"; a price that went up is an amber line, not red; the footer says what the bell does; nothing breaks inside a word
 * at 360 dp and 200%; Hide amounts leaves no figure.
 */
@RunWith(AndroidJUnit4::class)
class UiS171SubscriptionsTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private val inr = Currency.INR
    private val day = 86_400_000L

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1"); it.templates.putSetting("first_week_dismissed", "1") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun reveal(tag: String) { if (has("subscriptions_list") && !has(tag)) runCatching { compose.onNodeWithTag("subscriptions_list", useUnmergedTree = true).performScrollToNode(hasTestTag(tag)) } }
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { reveal(tag); has(tag) }
    private fun tap(tag: String) {
        waitFor(tag)
        // into view first: a row half under the bottom edge, or a More row at 200%
        if (has("subscriptions_list")) runCatching { compose.onNodeWithTag("subscriptions_list", useUnmergedTree = true).performScrollToNode(hasTestTag(tag)) } else runCatching { compose.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo() }
        compose.onNodeWithTag(tag, useUnmergedTree = true).performClick()
    }
    private fun textOf(tag: String): String { waitFor(tag); return compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty() }
    private fun spend(id: String, merchant: String, minor: Long, daysAgo: Int) = runBlocking { container.write<Unit> { ok -> ok.store.save(Expense(EntryId(id), System.currentTimeMillis() - daysAgo * day, AccountId("cash"), Money(minor, inr)), EntryDetails(merchant = merchant)) } }
    private fun open() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add"); compose.openMore(); tap("open_subscriptions"); waitFor("subscriptions_list") }

    /** Netflix ₹649 a month (its price went up from ₹499) and YouTube Premium ₹149 a month. */
    private fun seed() {
        for ((i, ago) in listOf(125, 95, 65, 35, 5).withIndex()) spend("n$i", "Netflix", if (i < 3) 49_900L else 64_900L, ago) // the new price repeats before it is called a change
        for ((i, ago) in listOf(96, 66, 36, 6).withIndex()) spend("y$i", "YouTube Premium", 14_900, ago)
    }

    @Test
    fun theHeadLeadsWithTheYearAndTheBellAddsTheReminderThenOpensIt() {
        seed()
        open(); waitFor("subscription_Netflix")
        assertEquals("2 found in your entries cost", textOf("subscriptions_count"))
        assertTrue(textOf("subscriptions_yearly").endsWith("a year, from 2 charges that keep coming"), textOf("subscriptions_yearly"))
        assertTrue(textOf("subscription_yearly_YouTube Premium").startsWith("₹1,788"), "the row's yearly cost: 149 × 12")
        assertEquals("Price went up from ₹499.00", textOf("subscription_price_Netflix"))
        assertTrue(textOf("subscriptions_footer").contains("The bell adds it to Repeating"))
        // the bell: off adds it to Repeating and turns on; on opens that repeating item
        tap("subscription_repeat_YouTube Premium"); waitFor("subscription_repeats_YouTube Premium")
        assertEquals("Reminder set", compose.onNodeWithTag("subscription_repeats_YouTube Premium", useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        assertTrue(textOf("subscription_when_YouTube Premium").endsWith("· reminder set"), textOf("subscription_when_YouTube Premium"))
        tap("subscription_repeats_YouTube Premium"); waitFor("rec_name")
        assertTrue(compose.onAllNodes(hasTestTag("rec_name") and hasText("YouTube Premium", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(), "the editor of that item")
        tap("rec_cancel"); waitFor("recurring_list"); tap("recurring_back"); waitFor("subscriptions_list")
        assertEquals(1, runBlocking { container.write { it.recurring.list().size } }, "nothing was made or deleted by opening it")
        // ⋯ → Not a subscription
        tap("subscription_menu_Netflix"); tap("subscription_not_Netflix")
        compose.waitUntil(10_000) { !has("subscription_Netflix") }
    }

    @Test
    fun withHideAmountsTheHeadAndTheRowsShowNoFigure() {
        seed()
        runBlocking { container.write { it.templates.putSetting("hide_amounts", "1") } }
        open(); waitFor("subscription_Netflix")
        for (figure in listOf("9,576", "7,788", "1,788", "649", "149", "499")) {
            assertTrue(compose.onAllNodes(hasText(figure, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isEmpty(), "$figure is masked")
        }
    }

    @Test
    fun at360dpAnd200PercentNoWordIsBroken() {
        seed()
        largeTextAt360 {
            open(); waitFor("subscription_Netflix")
            compose.assertNoWordBroken("Subscriptions, the head and the rows")
            reveal("subscriptions_footer"); compose.assertNoWordBroken("Subscriptions, the footer")
        }
    }
}
