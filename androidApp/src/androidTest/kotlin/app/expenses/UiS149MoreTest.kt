package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.Expense
import app.expenses.core.storage.Bill
import app.expenses.core.storage.BillStatus
import app.expenses.core.storage.EntryDetails
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Slice 149, the More page (board More): the backup reminder is one slim row that says when the last backup was (decision 14, its × puts it off); Bills is a row of Plan and track that says what is due
 * this week (decision 13); "Set up reading bank texts" is inside Capture from texts; the footer names the version.
 */
@RunWith(AndroidJUnit4::class)
class UiS149MoreTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private val day = 86_400_000L

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1"); it.templates.putSetting("first_week_dismissed", "1") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(15_000) { has(tag) }
    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    private fun tap(tag: String) { waitFor(tag); runCatching { node(tag).performScrollTo() }; node(tag).performClick() }
    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun texts(tag: String): List<String> {
        fun walk(x: SemanticsNode): List<String> = (x.config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()) + x.children.flatMap { walk(it) }
        return walk(node(tag).fetchSemanticsNode())
    }
    private fun entries(n: Int) = runBlocking { container.write { ok -> repeat(n) { i -> ok.store.save(Expense(EntryId("e$i"), System.currentTimeMillis() - i * 1000L, AccountId("cash"), Money(10_000L + i, Currency.INR)), EntryDetails(merchant = "Shop $i")) } } }

    @Test
    fun theBackupRowSaysWhenTheLastBackupWasAndItsCrossPutsItOff() {
        // a backup 34 days ago with 25 entries since: the reminder is due, and its row says how long ago
        entries(25)
        runBlocking { container.write { it.templates.putSetting("backup_last_at", (System.currentTimeMillis() - 34 * day - 60_000).toString()); it.templates.putSetting("backup_last_count", "0") } }
        launch(); waitFor("more_badge"); compose.openMore(); waitFor("backup_nudge")
        assertEquals("Last backup: 34 days ago", texts("backup_nudge_title").joinToString(""))
        assertEquals(listOf("Back up"), texts("nudge_backup"))
        tap("nudge_later")
        compose.waitUntil(10_000) { !has("backup_nudge") && !has("more_badge") }
    }

    @Test
    fun billsIsARowThatSaysWhatIsDueThisWeek() {
        runBlocking { container.write { it.bills.add(Bill("pwr", "SMS", "AX-pwr", "Power", "UTILITY", "Power", 120_000, null, "INR", java.time.LocalDate.now().plusDays(2).toString(), null, null, false, System.currentTimeMillis(), null, BillStatus.TRACKED, null, null, "key-pwr")) } }
        launch(); compose.openMore(); waitFor("open_bills")
        compose.waitUntil(15_000) { texts("open_bills").any { it == "1 due this week" } }
    }

    @Test
    fun setupIsInsideCaptureAndTheFooterNamesTheVersion() {
        launch(); compose.openMore(); waitFor("open_capture")
        assertFalse(has("more_capture_setup") || has("more_verify"), "the two rows that moved are not on More")
        tap("more_footer")
        assertTrue(texts("more_footer").joinToString("").let { it.startsWith("Your data stays on this phone") && it.contains("Version") }, texts("more_footer").toString())
        tap("open_capture"); tap("open_capture_setup"); waitFor("setup_screen")
    }

    @Test
    fun hideAmountsMasksTheFiguresInTheRowsLines() {
        // the budget's and the accounts' lines carry figures: drawn whole, and masked under Hide amounts (they were not before Slice 149)
        runBlocking { container.write { it.budgets.setLimit(null, Money(5_000_000, Currency.INR)); it.templates.putSetting("hide_amounts", "1") } }
        launch(); compose.openMore(); waitFor("open_budget"); waitFor("manage_accounts")
        for (tag in listOf("open_budget", "manage_accounts")) assertFalse(Regex("₹\\s*[0-9]").containsMatchIn(texts(tag).joinToString(" ")), "$tag: ${texts(tag)}")
    }

    @Test
    fun theNoCategoryCardIsPlainAtZeroAndAmberOnlyWhileSomethingWaits() {
        // owner, Slice 149 follow-up: "All caught up" is not a warning, so it is not drawn in amber; a fill is sampled at the right of the card, away from its words
        fun fill(): IntArray = node("open_categorise").captureToImage().toPixelMap().let { m -> val c = m[(m.width * 0.85f).toInt(), m.height / 2]; intArrayOf((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()) }
        launch(); compose.openMore(); waitFor("open_categorise"); compose.waitForIdle()
        assertTrue(texts("open_categorise").contains("All caught up"), texts("open_categorise").toString())
        val plain = fill()
        assertTrue(kotlin.math.abs(plain[0] - plain[2]) <= 16 && kotlin.math.abs(plain[0] - plain[1]) <= 16, "a neutral fill at 0: ${plain.toList()}")
        entries(3) // expenses with no category: the card counts them from three (UncategorisedNudge.MIN_COUNT), as Home's card does
        launch(); compose.openMore(); waitFor("open_categorise")
        compose.waitUntil(15_000) { texts("open_categorise").any { it.contains("to file") } }
        compose.waitForIdle()
        val amber = fill()
        assertTrue(amber[0] - amber[2] > 30, "amber once one waits: ${amber.toList()}")
    }
}
