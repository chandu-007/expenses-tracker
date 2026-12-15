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
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.Trip
import app.expenses.core.domain.symbolOrCode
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
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Slice 174 (board Trip): the head says the dates and the day, "₹12,400 of ₹24,000" with the status in rule 7's words and what is left a day; the day bars carry the daily budget line; "Tag new
 * expenses" is the trip's own switch; Edit opens the trip's form; the long note is behind How?; Travel mode has the header "+"; Hide amounts leaves no figure; nothing breaks inside a word at 360 dp
 * and 200%. The trip is placed around today (day 3 of 6), so the test means the same on any date.
 */
@RunWith(AndroidJUnit4::class)
class UiS174TripTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private val inr = Currency.INR
    private var scenario: ActivityScenario<MainActivity>? = null
    private val today = LocalDate.now()

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1"); it.templates.putSetting("first_week_dismissed", "1"); it.templates.putSetting("tips_seen", "trips") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { has(tag) }
    private fun tap(tag: String) { waitFor(tag); compose.onNodeWithTag(tag, useUnmergedTree = true).also { runCatching { it.performScrollTo() } }.performClick() }
    private fun textOf(tag: String): String { waitFor(tag); return compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty() }
    private fun anyText(s: String) = compose.onAllNodes(hasText(s, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun openTrip() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add"); compose.openMore(); tap("open_trips"); tap("trip_open_Goa"); waitFor("trip_total") }

    /** Goa, from two days ago to three days ahead (day 3 of 6), ₹4,000 a day; ₹9,000 and ₹3,400 spent on its first two days. */
    private fun seed() = runBlocking {
        container.write { ok -> ok.trips.save(Trip("goa", "Goa", "Trip: Goa", today.minusDays(2).toEpochDay(), today.plusDays(3).toEpochDay(), true, 400_000)) }
        for ((id, minor, back) in listOf(Triple("a", 900_000L, 2L), Triple("b", 340_000L, 1L))) container.write { ok ->
            val at = today.minusDays(back).atTime(13, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            ok.store.save(Expense(EntryId(id), at, AccountId("cash"), Money(minor, inr), listOf(CategorySplit(CategoryId("Food"), Money(minor, inr)))), EntryDetails(merchant = "Shack $id", tripTag = true))
        }
    }

    @Test
    fun theHeadSaysWhereTheTripStandsAndTheSwitchAndEditAreTheTripsOwn() {
        seed(); openTrip()
        assertEquals("₹12,400.00", textOf("trip_total"), "the exact total is what is said")
        assertEquals("of ₹24,000", textOf("trip_budget_total"))
        assertEquals("A little ahead", textOf("trip_budget_status"))
        assertEquals("₹3,867 a day for the 3 days left keeps you on budget", textOf("trip_a_day"))
        assertTrue(textOf("trip_days").endsWith("Day 3 of 6"), textOf("trip_days"))
        assertTrue(textOf("trip_budget_line").contains("The dashed line is the daily budget"))
        // the switch is the trip's on/off
        tap("trip_enabled_switch")
        compose.waitUntil(10_000) { runBlocking { container.write { it.trips.get("goa")!!.enabled } } == false }
        compose.waitUntil(10_000) { textOf("trip_days").endsWith("· Off") }
        // How? holds the long note
        tap("trip_summary_how"); assertTrue(textOf("trip_summary_note").startsWith("Everything tagged \"Trip: Goa\"")); tap("trip_summary_how_ok")
        // Edit: the trip's form, filled in; Cancel returns to the page
        tap("trip_edit"); waitFor("trip_name")
        assertTrue(compose.onAllNodes(hasTestTag("trip_name") and hasText("Goa", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        tap("trip_form_back"); waitFor("trip_total")
    }

    @Test
    fun withHideAmountsNoFigureShowsAndTheBudgetLineIsNotDrawn() {
        seed()
        runBlocking { container.write { it.templates.putSetting("hide_amounts", "1") } }
        openTrip()
        for (figure in listOf("12,400", "24,000", "3,867", "9,000", "4,000")) assertFalse(anyText(figure), "$figure is masked")
        assertFalse(textOf("trip_budget_line").contains("dashed"), "no dashed line where it would show the amount")
        assertEquals("A little ahead", textOf("trip_budget_status"), "the status is words: it stays")
    }

    @Test
    fun at360dpAnd200PercentNoWordIsBroken() {
        seed()
        largeTextAt360 {
            compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add"); compose.openMore(); tap("open_trips"); waitFor("trip_open_Goa")
            compose.assertNoWordBroken("Travel mode")
            tap("trip_open_Goa"); waitFor("trip_total"); compose.assertNoWordBroken("the trip, the head")
            runCatching { compose.onNodeWithTag("trip_categories", useUnmergedTree = true).performScrollTo() }; compose.assertNoWordBroken("the trip, the bars and where it went")
            runCatching { compose.onNodeWithTag("trip_summary_how", useUnmergedTree = true).performScrollTo() }; compose.assertNoWordBroken("the trip, its actions")
            tap("trip_edit"); waitFor("trip_name"); compose.assertNoWordBroken("the trip's form")
            // a field's floating label stays on one line: a wrapped one runs out over the field's border
            runCatching { compose.onNodeWithTag("trip_budget", useUnmergedTree = true).performScrollTo() }
            for (label in listOf("Tag", "Daily budget (${inr.symbolOrCode()})")) assertEquals(1, labelLines(label), "the label \"$label\" is on one line")
        }
    }

    /** Lines of the label's own text (the field itself, which also carries the words, is left out). */
    private fun labelLines(text: String): Int {
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onAllNodes(hasText(text) and !androidx.compose.ui.test.hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes().first()
            .config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        return layouts.first().lineCount
    }
}
