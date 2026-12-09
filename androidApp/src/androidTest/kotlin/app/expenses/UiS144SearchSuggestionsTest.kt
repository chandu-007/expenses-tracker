package app.expenses

import android.content.Intent
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.CategoryId
import app.expenses.core.domain.ledger.CategorySplit
import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.Expense
import app.expenses.core.storage.EntryDetails
import app.expenses.core.storage.SavedSearch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertTrue

/**
 * Slice 144: the saved and recent searches are a card under Activity's box while it has the cursor and nothing is typed (they were on the start page and in the Filters sheet). Typing shows the
 * results again; Back puts the card away and stays on the page; a re-created activity (a fold, a rotation) puts the cursor and the card back. Nothing saved and nothing recent: no card.
 */
@RunWith(AndroidJUnit4::class)
class UiS144SearchSuggestionsTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private val inr = Currency.INR
    private var t = System.currentTimeMillis() - 100_000

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("tips_seen", "reports,budget,search,categories,calendar,goals,home_layout,trips") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { has(tag) }
    private fun waitGone(tag: String) = compose.waitUntil(10_000) { !has(tag) }
    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    private fun spend(id: String, merchant: String) = runBlocking {
        container.write { ok -> ok.store.save(Expense(EntryId(id), t++, AccountId("cash"), Money(10_000, inr), listOf(CategorySplit(CategoryId("Food"), Money(10_000, inr)))), EntryDetails(merchant = merchant)) }
    }
    private fun kept() = runBlocking {
        container.write { ok -> ok.savedSearches.save(SavedSearch("s", "Cabs", text = "uber")); ok.templates.putSetting("recent_searches", "Swiggy\nNetflix") }
    }
    private fun openActivity() { scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add"); node("open_search").performClick(); waitFor("search_text") }

    @Test
    fun theBoxWithTheCursorShowsSavedAndRecentSearchesAndTypingShowsTheResults() {
        spend("u", "Uber ride"); spend("s", "Swiggy"); kept()
        openActivity(); waitFor("result_u") // this month's list, no cursor: no card
        assertTrue(!has("search_suggestions"))
        node("search_text").performClick(); waitFor("search_suggestions"); waitFor("saved_Cabs"); waitFor("recent_Swiggy"); waitFor("recent_Netflix")
        node("search_text").performTextInput("Sw"); waitGone("search_suggestions"); waitFor("result_s") // typing: the results
        node("search_text").performTextClearance(); waitFor("search_suggestions") // nothing typed again: the card
        node("saved_Cabs").performClick(); waitGone("search_suggestions"); waitFor("result_u"); assertTrue(!has("result_s"), "the saved search ran")
    }

    @Test
    fun backPutsTheCardAwayAndStaysOnThePage() {
        spend("u", "Uber ride"); kept()
        openActivity(); node("search_text").performClick(); waitFor("search_suggestions")
        // Back as the activity's dispatcher gets it (the keyboard, when up, takes the first Back itself)
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitGone("search_suggestions"); assertTrue(has("search_text") && has("result_u"), "still on Activity, its list in sight")
    }

    @Test
    fun aRecreatedPageKeepsTheCursorAndTheCard() {
        kept()
        openActivity(); node("search_text").performClick(); waitFor("search_suggestions")
        scenario!!.recreate(); waitFor("search_text")
        waitFor("search_suggestions"); waitFor("saved_Cabs")
    }

    @Test
    fun withNothingSavedOrRecentThereIsNoCard() {
        spend("u", "Uber ride")
        openActivity(); node("search_text").performClick(); compose.waitForIdle()
        assertTrue(!has("search_suggestions"))
    }
}
