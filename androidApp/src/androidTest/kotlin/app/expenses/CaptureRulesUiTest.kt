package app.expenses

import android.content.Intent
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

@RunWith(AndroidJUnit4::class)
class CaptureRulesUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    private fun resetApp() { runBlocking { container.startFresh() } }
    @Before fun fresh() = resetApp()
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); resetApp() }

    private fun text(vpa: String, ref: String) = "Rs.1,250.00 debited from A/c XX1234 on 05-10-26 to VPA $vpa (UPI Ref $ref). Not you? Call 18002586161"
    private fun ingest(body: String, at: Long) = runBlocking { Capture.ingest(container, Capture.SMS, "AX-HDFCBK-S", body, at) }
    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { has(tag) }
    private fun tap(tag: String) { waitFor(tag); val n = compose.onNodeWithTag(tag, useUnmergedTree = true); runCatching { n.performScrollTo() }; n.performClick() }
    private fun textOf(tag: String): String { waitFor(tag); return compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.let { c -> if (c.contains(androidx.compose.ui.semantics.SemanticsProperties.Text)) c[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text } else "" } }
    private fun openRules() { compose.openMore(); tap("open_capture"); tap("open_rules"); waitFor("rule_pattern") }
    private fun openInbox() { compose.openMore(); tap("open_inbox"); waitFor("inbox_back") }
    private fun pendingId() = runBlocking { container.write { it.inbox.list().first().id } }!!
    private fun addRule(pattern: String, category: String) {
        // The rules are a lazy list: a rule below the screen is not in the tree until the list is scrolled to it (on a taller or shorter phone it is not on the first screen), so look by scrolling to it.
        fun listed(): Boolean { runCatching { compose.onNodeWithTag("rules_list", useUnmergedTree = true).performScrollToNode(hasTestTag("rule_$pattern")) }; return has("rule_$pattern") }
        // A tap or typed text can be lost while the keyboard moves the page. Each round types the pattern afresh (clearing first), picks the category and presses Add, until the rule is listed;
        // a round after success is skipped, and a press with the box cleared adds nothing.
        repeat(4) {
            if (!listed()) {
                compose.onNodeWithTag("rule_pattern", useUnmergedTree = true).apply { performTextClearance(); performTextInput(pattern) }
                tap("rule_category_$category"); tap("rule_add"); compose.waitForIdle(); Thread.sleep(700)
            }
        }
        FailureShot.around("CaptureRules_addRule_$pattern") { compose.waitUntil(10_000) { listed() } }
    }

    @Test
    fun aRuleIsTestedAgainstHistoryAddedAndThenSuggestedOnTheMatchingInboxItem() {
        runBlocking { container.write { ok -> repeat(3) { ok.store.save(Expense(EntryId("h$it"), 1_000L + it, AccountId("bank"), Money(100, Currency.INR)), EntryDetails(merchant = "Shop number $it")) } } }
        ingest(text("shop@okhdfc", "111111111111"), 5_000)
        launch(); openRules()
        compose.onNodeWithTag("rule_pattern", useUnmergedTree = true).performTextInput("shop")
        // "Test" is tapped again until its answer is there: the keyboard rises as the word is typed and moves the button, and a tap placed before that settles is lost (reproduced 6 times in 40 runs on an
        // API 34 emulator kept busy, with a screenshot: the Category rules page with the word typed, the keyboard up, no answer)
        FailureShot.around("CaptureRules_rule_tested") {
            compose.waitUntil(30_000) {
                if (!has("rule_tested")) runCatching { compose.onNodeWithTag("rule_test", useUnmergedTree = true).performScrollTo().performClick() }
                // the page is a lazy list: an answer above the form is not composed while the list is scrolled down to the form, so it is scrolled to before it is looked for
                if (!has("rule_tested")) runCatching { compose.onNodeWithTag("rules_list", useUnmergedTree = true).performScrollToNode(hasTestTag("rule_tested")) }
                has("rule_tested")
            }
        }
        assertTrue(textOf("rule_tested").contains("matched 3 of your past entries"), textOf("rule_tested"))
        tap("rule_category_Food")
        FailureShot.around("CaptureRules_rule_shop") {
            compose.waitUntil(30_000) {
                if (!has("rule_shop")) runCatching { compose.onNodeWithTag("rules_list", useUnmergedTree = true).performScrollToNode(hasTestTag("rule_shop")) } // the new rule is in the list above the form: not composed while the list is scrolled down to the form
                if (!has("rule_shop")) runCatching { compose.onNodeWithTag("rule_add", useUnmergedTree = true).performScrollTo().performClick() } // an identical second rule is refused, so a repeated tap adds nothing
                has("rule_shop")
            }
        }
        tap("rules_back"); tap("capture_back"); openInbox()
        val id = pendingId(); waitFor("inbox_category_chip_$id")
        assertEquals("Food", textOf("inbox_category_chip_$id")); assertTrue(textOf("inbox_why_$id").contains("your rule"), textOf("inbox_why_$id")) // was: "Goes to ... Food (your rule)"
    }

    @Test
    fun theFirstRuleWinsAndMovingARuleUpChangesTheSuggestion() {
        ingest(text("uber.eats@icici", "222222222222"), 5_000)
        launch(); openRules()
        addRule("uber", "Transport"); addRule("eats", "Food")
        tap("rules_back"); tap("capture_back"); openInbox()
        val id = pendingId(); waitFor("inbox_category_chip_$id")
        assertEquals("Transport", textOf("inbox_category_chip_$id"), "uber is first"); assertTrue(textOf("inbox_why_$id").contains("your rule")) // was "Transport (your rule)"
        tap("inbox_back"); compose.openMore(); tap("open_capture"); tap("open_rules")
        tap("rule_up_eats")
        compose.waitUntil(10_000) { runBlocking { container.write { it.captureRules.rules().first().pattern } } == "eats" }
        tap("rules_back"); tap("capture_back"); openInbox(); waitFor("inbox_category_chip_$id")
        assertEquals("Food", textOf("inbox_category_chip_$id")); assertTrue(textOf("inbox_why_$id").contains("your rule"), textOf("inbox_why_$id")) // was: "Goes to ... Food (your rule)"
        tap("inbox_back"); compose.openMore(); tap("open_capture"); tap("open_rules"); tap("rule_remove_eats")
        compose.waitUntil(10_000) { !has("rule_eats") }
        assertEquals(listOf("uber"), runBlocking { container.write { it.captureRules.rules().map { r -> r.pattern } } })
    }

    @Test
    fun whatYouChooseForAPayeeIsSuggestedNextTimeAndACorrectionSticks() {
        ingest(text("zorbo@okaxis", "333333333331"), 5_000)
        launch(); openInbox()
        var id = pendingId(); waitFor("inbox_category_chip_$id")
        assertEquals("No category", textOf("inbox_category_chip_$id")) // was "... no category"
        compose.pickInboxCategory(id, "Food"); tap("inbox_add_$id"); compose.waitUntil(10_000) { has("inbox_empty") }
        ingest(text("zorbo@okaxis", "333333333332"), 6_000); tap("inbox_back"); openInbox()
        id = pendingId(); waitFor("inbox_category_chip_$id")
        assertEquals("Food", textOf("inbox_category_chip_$id")); assertTrue(textOf("inbox_why_$id").contains("what you chose last time"), textOf("inbox_why_$id")) // was "Food (what you chose last time)"
        compose.pickInboxCategory(id, "Fun"); tap("inbox_add_$id"); compose.waitUntil(10_000) { has("inbox_empty") }
        ingest(text("zorbo@okaxis", "333333333333"), 7_000); tap("inbox_back"); openInbox()
        id = pendingId(); waitFor("inbox_category_chip_$id")
        assertEquals("Fun", textOf("inbox_category_chip_$id"), "the correction replaced the earlier choice"); assertTrue(textOf("inbox_why_$id").contains("what you chose last time")) // was "Fun (what you chose last time)"
    }

    @Test
    fun correctingACapturedEntryLaterInTheEditorIsLearnedToo() {
        ingest(text("zorbo@okaxis", "444444444441"), 5_000)
        launch(); openInbox()
        var id = pendingId(); waitFor("inbox_category_chip_$id")
        compose.pickInboxCategory(id, "Food"); tap("inbox_add_$id"); compose.waitUntil(10_000) { has("inbox_empty") }
        runBlocking {
            container.write { ok ->
                val e = ok.db.schemaQueries.recentEntries(1).executeAsList().single()
                EntryActions(ok).save(app.expenses.core.domain.EntryDraft(e.id, app.expenses.core.domain.DraftKind.EXPENSE, "1250", "Fun", emptyList(), e.account_id.orEmpty(), "", e.merchant.orEmpty(), e.occurred_at))
            }
        }
        ingest(text("zorbo@okaxis", "444444444442"), 6_000); tap("inbox_back"); openInbox()
        id = pendingId(); waitFor("inbox_category_chip_$id")
        assertEquals("Fun", textOf("inbox_category_chip_$id")); assertTrue(textOf("inbox_why_$id").contains("what you chose last time"), textOf("inbox_why_$id")) // was "Fun (what you chose last time)"
    }
}
