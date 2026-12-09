package app.expenses

import android.content.Intent
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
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
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class SavedSearchUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private var t = System.currentTimeMillis() - 100_000

    private fun resetApp() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("first_week_dismissed", "1") } } }
    @Before fun fresh() = resetApp()
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); resetApp() }

    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { has(tag) }
    private fun waitGone(tag: String) = compose.waitUntil(10_000) { !has(tag) }
    private fun waitText(s: String) = compose.waitUntil(10_000) { compose.onAllNodes(hasText(s, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    // Typing with the keyboard up moves the results up under the box a moment after they arrive, so a filter above them can leave the lazy list between finding it and pressing it:
    // scroll back to a chip that is not there, and press again if the page moved in that moment.
    private fun tap(tag: String) {
        repeat(3) {
            // (a menu item is given a moment to appear first: scrolling the list away from its chip would close the menu)
            val there = runCatching { compose.waitUntil(1_500) { has(tag) } }.isSuccess
            if (!there && has("search_results")) runCatching { compose.onNodeWithTag("search_results", useUnmergedTree = true).performScrollToNode(hasTestTag(tag)) }
            waitFor(tag)
            val done = runCatching { compose.onNodeWithTag(tag, useUnmergedTree = true).also { n -> runCatching { n.performScrollTo() } }.performClick() }
            if (done.isSuccess) return
            compose.waitForIdle()
        }
        waitFor(tag); compose.onNodeWithTag(tag, useUnmergedTree = true).also { runCatching { it.performScrollTo() } }.performClick()
    }
    /** The saved search's chip is among the filters, which the page has moved up past while the results were typed for: scroll to it. */
    private fun show(tag: String) { if (!has(tag)) runCatching { compose.onNodeWithTag("search_results", useUnmergedTree = true).performScrollToNode(hasTestTag(tag)) }; waitFor(tag) }
    // the saved searches sit at the foot of the sheet since Slice 143 (under Amount): brought into view before the press
    private fun hold(tag: String) { waitFor(tag); runCatching { compose.onNodeWithTag(tag).performScrollTo() }; compose.onNodeWithTag(tag).performTouchInput { longClick() } }
    private fun type(tag: String, text: String) { waitFor(tag); compose.onNodeWithTag(tag, useUnmergedTree = true).performTextClearance(); compose.onNodeWithTag(tag, useUnmergedTree = true).performTextInput(text) }
    private fun <T> db(block: (AppContainer.Opened.Ok) -> T): T = runBlocking { container.write(block) }!!
    /** Presses [opener] again until what it opens ([expected], a menu item) is there: a press placed while the page is still moving up for the keyboard is lost (seen once in a long batch, with the menu never opening). */
    private fun tapUntil(opener: String, expected: String) {
        repeat(4) {
            tap(opener)
            if (runCatching { compose.waitUntil(2_500) { has(expected) } }.isSuccess) return
        }
    }
    private fun expense(id: String, merchant: String, minor: Long, cat: String, tags: List<String>? = null) = db { ok ->
        ok.store.save(Expense(EntryId(id), t++, AccountId("cash"), Money(minor, Currency.INR), listOf(CategorySplit(CategoryId(cat), Money(minor, Currency.INR)))), EntryDetails(merchant = merchant, tags = tags))
    }
    /** Activity from the tab, on every date: its start page, where the saved searches are (it opens on this month's list since Slice 142). */
    private fun openSearch() { launch(); tap("open_search"); waitFor("search_text"); compose.activityAllTime() }
    /** Saving, the saved searches' list and the category and tag are in the Filters panel. */
    private fun panel() { tap("search_filters_button"); waitFor("filters_apply") }

    @Test
    fun aSearchSavedWithItsFiltersComesBackWithAllOfThemAfterARestart() {
        expense("a", "Uber ride", 50_000, "Transport"); expense("b", "Uber eats", 80_000, "Food", listOf("Work")); expense("c", "Zomato", 90_000, "Food"); expense("d", "Uber lunch", 70_000, "Food")
        openSearch()
        type("search_text", "uber"); tap("search_kind_expense"); panel(); tapUntil("search_category", "search_cat_Food"); tap("search_cat_Food"); tapUntil("search_tag", "search_tag_Work"); tap("search_tag_Work")
        waitFor("result_b"); assertTrue(!has("result_a") && !has("result_c") && !has("result_d"))
        tap("save_search"); type("saved_name", "Uber food"); tap("saved_ok"); waitFor("filters_saved_Uber food")
        launch(); tap("open_search"); waitFor("search_text"); compose.activityAllTime(); tap("search_text"); waitFor("saved_Uber food") // under the box while it has the cursor (Slice 144)
        tap("saved_Uber food")
        waitFor("result_b"); assertTrue(!has("result_a") && !has("result_c") && !has("result_d"), "the same conditions (text, kind, category and tag) apply again")
        compose.onNodeWithTag("search_text").assertTextContains("uber")
    }

    @Test
    fun aSavedSearchRunsAgainstTodaysEntriesNotTheOnesThatExistedWhenItWasSaved() {
        openSearch(); type("search_text", "latte"); panel(); tap("save_search"); type("saved_name", "Coffee"); tap("saved_ok"); waitFor("filters_saved_Coffee")
        expense("n", "Latte new", 30_000, "Food")
        tap("filters_close"); compose.backUntilGone("search_text"); waitFor("add"); tap("open_search"); waitFor("search_text"); compose.activityAllTime(); tap("search_text"); tap("saved_Coffee") // a tab: the phone's Back leaves it (Slice 142); the saved searches are under the box (Slice 144)
        waitFor("result_n")
    }

    @Test
    fun aDuplicateNameIsRefusedWithAReasonAndTheDialogStaysOpenAndLongPressRemovesOne() {
        openSearch(); type("search_text", "x"); panel(); tap("save_search"); type("saved_name", "Cabs"); tap("saved_ok"); waitFor("filters_saved_Cabs")
        tap("save_search"); type("saved_name", "cabs"); tap("saved_ok"); waitFor("saved_problem"); waitText("already have a saved search")
        type("saved_name", ""); tap("saved_ok"); waitText("Give the search a name")
        type("saved_name", "Taxis"); tap("saved_ok"); waitFor("filters_saved_Taxis"); waitGone("saved_name")
        // they are removed where they are used: under the box, which has the cursor with nothing typed (Slice 144; it was the panel's list)
        tap("filters_close"); type("search_text", ""); waitFor("search_suggestions")
        hold("saved_Taxis"); tap("saved_delete_ok"); waitGone("saved_Taxis")
        if (!has("search_suggestions")) tap("search_text")
        hold("saved_Cabs"); tap("saved_delete_ok"); waitGone("saved_Cabs")
        assertEquals(emptyList(), db { it.savedSearches.list().map { s -> s.name } }, "both were removed, and only the searches: no entries")
    }

    @Test
    fun theSaveButtonIsOnlyOfferedOnceThereIsSomethingToSave() {
        openSearch(); panel(); assertTrue(!has("save_search"))
        type("search_text", "ab"); waitFor("save_search")
    }

    @Test
    fun longPressingAQuickEntryOnHomeOffersToRemoveIt() {
        db { ok -> ok.templates.save(app.expenses.core.domain.Template("t", "Chai", Money(2_000, Currency.INR), CategoryId("Food"), AccountId("cash"), null)) }
        launch(); hold("template_Chai"); waitText("Remove \"Chai\"?")
    }
}
