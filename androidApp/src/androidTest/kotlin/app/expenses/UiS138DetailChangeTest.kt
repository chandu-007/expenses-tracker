package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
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
import app.expenses.core.domain.ledger.Income
import app.expenses.core.domain.ledger.Transfer
import app.expenses.core.storage.EntryDetails
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Slice 138: the rows of the entry detail change their one field in place (Category, Paid from / To, Tags, Note, Receipt) and the Split row shares a saved expense with friends. Each change is saved the way the
 * form saves (one history entry, the same rules), the detail stays open and shows the entry as it now is, and Undo puts it back. Dialogs, the keyboard and the file buttons: run on API 26 as well.
 */
@RunWith(AndroidJUnit4::class)
class UiS138DetailChangeTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private val inr = Currency.INR
    private val made = ArrayList<File>()

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1"); it.templates.putSetting("first_week_dismissed", "1") } }; File(context.filesDir, "attachments").deleteRecursively() }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() }; made.forEach { it.delete() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(15_000) { has(tag) }
    private fun waitGone(tag: String) = compose.waitUntil(15_000) { !has(tag) }
    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    private fun tap(tag: String) { waitFor(tag); runCatching { node(tag).performScrollTo() }; node(tag).performClick() }
    private fun textOf(tag: String) = node(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(" ") { it.text }
    private fun mergedText(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(" ") { it.text }
    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun vm(): LedgerViewModel { var v: LedgerViewModel? = null; scenario!!.onActivity { v = ViewModelProvider(it)[LedgerViewModel::class.java] }; return v!! }
    private fun openDetail(id: String) { scenario!!.onActivity { ViewModelProvider(it)[LedgerViewModel::class.java].openEditor(id) }; waitFor("detail_edit"); compose.waitForIdle() }
    private fun q() = runBlocking { container.write { it.db.schemaQueries } }!!

    private fun spend(id: String, rupees: Long, category: String, note: String, account: String = "cash") = runBlocking {
        container.write { ok -> ok.store.save(Expense(EntryId(id), System.currentTimeMillis(), AccountId(account), Money(rupees * 100, inr), listOf(CategorySplit(CategoryId(category), Money(rupees * 100, inr)))), EntryDetails(merchant = note)) }
    }
    private fun categoryOf(id: String) = runBlocking { container.write { it.db.schemaQueries.splitsOf(id).executeAsList().single().category_id } }!!
    private fun entry(id: String) = runBlocking { container.write { it.db.schemaQueries.entryById(id).executeAsOne() } }!!
    private fun revisions(id: String) = runBlocking { container.write { it.store.history(EntryId(id)).size } }!!
    private fun shares(id: String) = runBlocking { container.write { it.db.schemaQueries.sharesOf(id).executeAsList() } }!!
    private fun otherAccount() = runBlocking { container.write { it.db.schemaQueries.allAccounts().executeAsList().first { a -> a.id != "cash" && a.archived == 0L } } }!!
    private fun person(name: String) = runBlocking { container.write { it.people.create(name).id } }!!

    @Test
    fun theCategoryRowChangesTheCategoryInPlaceWithOneHistoryEntryAndUndoPutsItBack() {
        spend("e1", 120, "Food", "Cafe")
        launch(); openDetail("e1")
        val before = revisions("e1")
        tap("detail_category_change"); waitFor("category_list"); tap("category_option_Transport")
        waitGone("category_list")
        compose.waitUntil(15_000) { categoryOf("e1") == "Transport" }
        waitFor("detail_edit"); assertFalse(has("amount"), "the detail stays open, no form")
        compose.waitUntil(15_000) { textOf("detail_category").contains("Transport") }
        assertEquals(before + 1, revisions("e1"), "one change, one entry of history")
        compose.waitUntil(15_000) { compose.onAllNodes(hasText("Category changed")).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(hasText("Undo"))[0].performClick()
        compose.waitUntil(15_000) { categoryOf("e1") == "Food" }
        compose.waitUntil(15_000) { textOf("detail_category").contains("Food") }
    }

    @Test
    fun thePaidFromRowChangesTheAccountInPlace() {
        spend("e1", 120, "Food", "Cafe")
        val other = otherAccount()
        launch(); openDetail("e1")
        tap("detail_account_change"); tap("account_chip_${other.name}")
        compose.waitUntil(15_000) { entry("e1").account_id == other.id }
        waitFor("detail_edit"); compose.waitUntil(15_000) { textOf("detail_account").contains(other.name) }
        assertFalse(has("amount"))
    }

    @Test
    fun theTagsRowAddsATagInPlaceAndTheDetailShowsIt() {
        spend("e1", 120, "Food", "Cafe")
        launch(); openDetail("e1")
        tap("detail_tags_change"); waitFor("tag_input"); node("tag_input").performTextInput("work"); tap("tag_add"); tap("detail_tags_done")
        compose.waitUntil(15_000) { runBlocking { container.write { it.store.tagsOf(EntryId("e1")) } }!!.map { it.lowercase() }.contains("work") }
        compose.waitUntil(15_000) { textOf("detail_tags").contains("work") }
        waitFor("detail_edit"); assertFalse(has("amount"))
    }

    @Test
    fun theNoteRowOfAnIncomeTakesTheKeyboardAndSavesTheNote() {
        runBlocking { container.write { ok -> ok.store.save(Income(EntryId("i1"), System.currentTimeMillis(), AccountId("cash"), Money(500_000, inr), CategoryId("income:salary")), EntryDetails()) } }
        launch(); openDetail("i1")
        node("detail_note").assertTextContains("Add a note")
        tap("detail_note_change"); waitFor("detail_note_input"); node("detail_note_input").performTextInput("March salary"); tap("detail_note_save")
        compose.waitUntil(15_000) { entry("i1").merchant == "March salary" }
        compose.waitUntil(15_000) { textOf("detail_note").contains("March salary") }
        waitFor("detail_edit"); assertFalse(has("amount"))
    }

    @Test
    fun theReceiptRowOffersAPhotoAndAFileAndAnAttachedFileBecomesARow() {
        spend("e1", 120, "Food", "Cafe")
        launch(); openDetail("e1")
        tap("detail_receipt_change"); waitFor("attachment_add"); assertTrue(has("detail_picker_close"))
        tap("detail_picker_close"); waitGone("attachment_add")
        val f = File(context.cacheDir, "bill.txt").also { it.writeBytes(byteArrayOf(1, 2, 3)); made += it }
        vm().addAttachment("e1", android.net.Uri.fromFile(f).toString())
        waitFor("attachment_open_bill.txt"); node("detail_receipt").assertTextContains("Attach another")
        assertFalse(has("amount"))
    }

    @Test
    fun aRefusedChangeSaysWhyAndLeavesTheEntryAsItWas() {
        val other = otherAccount()
        runBlocking { container.write { ok -> ok.store.save(Transfer(EntryId("t1"), System.currentTimeMillis(), AccountId("cash"), AccountId(other.id), Money(300_000, inr))) } }
        launch(); openDetail("t1")
        tap("detail_to_account_change"); tap("account_chip_Cash")
        compose.waitUntil(15_000) { compose.onAllNodes(hasText("Choose two different accounts", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(other.id, entry("t1").counter_account_id, "nothing was saved")
        waitFor("detail_edit")
    }

    @Test
    fun aSavedExpenseSharedWithAFriendIsSharedLikeANewOneAndShowsOnLentAndBorrowed() {
        spend("e1", 900, "Food", "Dinner")
        val asha = person("Asha")
        launch(); openDetail("e1")
        val before = revisions("e1")
        tap("detail_split"); waitFor("detail_split_save"); assertFalse(has("amount"), "a small sheet, not the form")
        tap("detail_split_person_$asha")
        compose.waitUntil(10_000) { textOf("detail_split_line").contains("Each of them owes ₹450.00; you keep ₹450.00.") }
        tap("detail_split_save")
        compose.waitUntil(15_000) { shares("e1").size == 2 }
        assertEquals(listOf(null, asha), shares("e1").map { it.person_id }); assertEquals(listOf(45_000L, 45_000L), shares("e1").map { it.amount_minor })
        assertEquals(90_000L, entry("e1").amount_minor, "the whole bill still left the account")
        assertEquals(before + 1, revisions("e1"))
        waitFor("detail_edit"); compose.waitUntil(15_000) { mergedText("detail_split").contains("Shared with Asha") }
        assertFalse(has("refund_start"), "a shared bill is not refunded here")
        // the Lent and borrowed page shows what Asha owes, as for a bill shared while adding it
        tap("detail_back"); waitFor("add"); compose.openMore(); tap("open_loans"); waitFor("loans_list")
        compose.waitUntil(15_000) { has("loan_state_Asha") }
        assertEquals("owes you", textOf("loan_state_Asha"))
        compose.onNodeWithTag("loans_owed").assertTextContains("450.00", substring = true) // the box keeps its text in children: read merged
        // it opens as a detail again, the form keeps the friends, and the sheet can stop sharing
        launch(); compose.openEntryDetail("row_Dinner")
        tap("detail_edit"); waitFor("save"); tap("cancel"); waitFor("detail_split")
        tap("detail_split"); tap("detail_split_remove")
        compose.waitUntil(15_000) { shares("e1").isEmpty() }
        compose.waitUntil(15_000) { mergedText("detail_split").contains("Split with someone") }
    }

    @Test
    fun anEntrysSplitDialogSharesByPercentAndBySharesAndKeepsOnlyTheAmounts() {
        spend("e1", 900, "Food", "Dinner")
        val asha = person("Asha")
        launch(); openDetail("e1")
        tap("detail_split"); waitFor("detail_split_save")
        tap("detail_split_person_$asha"); tap("detail_split_mode_3")
        waitFor("detail_split_percent_$asha"); node("detail_split_percent_$asha").performTextInput("25")
        compose.waitUntil(10_000) { textOf("detail_split_line") == "You pay ₹675.00 of it; Asha owes ₹225.00. The whole bill leaves your account." }
        tap("detail_split_mode_4"); waitFor("detail_split_shares_$asha")
        tap("detail_split_shares_me_plus") // you 2, Asha 1 of ₹900
        compose.waitUntil(10_000) { textOf("detail_split_line") == "You pay ₹600.00 of it; Asha owes ₹300.00. The whole bill leaves your account." }
        tap("detail_split_save")
        compose.waitUntil(15_000) { shares("e1").size == 2 }
        assertEquals(listOf(60_000L, 30_000L), shares("e1").map { it.amount_minor })
        assertEquals(90_000L, entry("e1").amount_minor)
    }

    @Test
    fun theSplitRowIsHiddenWhereSharingCannotApply() {
        val other = otherAccount()
        runBlocking { container.write { ok ->
            ok.store.save(Expense(EntryId("c1"), System.currentTimeMillis(), AccountId("cash"), Money(10_000, inr), listOf(CategorySplit(CategoryId("Food"), Money(6_000, inr)), CategorySplit(CategoryId("Transport"), Money(4_000, inr)))), EntryDetails(merchant = "Combo"))
            ok.store.save(Income(EntryId("i1"), System.currentTimeMillis(), AccountId("cash"), Money(500_000, inr), CategoryId("income:salary")), EntryDetails(merchant = "Acme"))
            ok.store.save(Transfer(EntryId("t1"), System.currentTimeMillis(), AccountId("cash"), AccountId(other.id), Money(300_000, inr)))
        } }
        launch()
        for (id in listOf("c1", "i1", "t1")) {
            openDetail(id); compose.waitForIdle()
            assertFalse(has("detail_split"), "$id has no Split row")
            tap("detail_back"); waitFor("add")
        }
    }

    @Test
    fun hideAmountsMasksWhatEachFriendOwesInTheSplitSheet() {
        spend("e1", 900, "Food", "Dinner")
        val asha = person("Asha")
        runBlocking { container.write { it.templates.putSetting("hide_amounts", "1") } }
        launch(); openDetail("e1")
        tap("detail_split"); tap("detail_split_person_$asha"); waitFor("detail_split_line")
        assertFalse(textOf("detail_split_line").any { it.isDigit() }, "no digit of a hidden amount is on screen: '${textOf("detail_split_line")}'")
    }

    @Test
    fun aCategoryChangedInPlaceStillOffersTheEarlierEntriesThatLookLikeItOnceTheDetailIsLeft() {
        val day = 86_400_000L
        runBlocking { container.write { ok ->
            listOf("i1" to "iCloud", "i2" to "iCloud+ 50GB", "i3" to "Apple iCloud").forEachIndexed { n, (id, name) ->
                ok.store.save(Expense(EntryId(id), System.currentTimeMillis() - (90 - 30 * n) * day, AccountId("cash"), Money(89_900, inr), listOf(CategorySplit(CategoryId("Other"), Money(89_900, inr)))), EntryDetails(merchant = name))
            }
            ok.store.save(Expense(EntryId("e1"), System.currentTimeMillis(), AccountId("cash"), Money(89_900, inr), listOf(CategorySplit(CategoryId("Other"), Money(89_900, inr)))), EntryDetails(merchant = "iCloud"))
        } }
        launch(); openDetail("e1")
        tap("detail_category_change"); waitFor("category_list"); tap("category_option_Bills")
        compose.waitUntil(15_000) { categoryOf("e1") == "Bills" }
        tap("detail_back"); waitFor("similar_dialog")
        assertTrue(textOf("similar_text").contains("3 earlier entries"), textOf("similar_text"))
    }
}
