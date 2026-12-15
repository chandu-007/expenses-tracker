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
import app.expenses.core.domain.RecurringItem
import app.expenses.core.domain.RepeatUnit
import app.expenses.core.domain.Schedule
import app.expenses.core.domain.ScheduleEnd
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
 * Slice 172 (board Calendar): the month and its total between ‹ ›; the cells show the day only (the amount is in the cell's words); a legend; the chosen day's panel says "₹X spent", a bill due and
 * "See this day's entries", which opens Activity on that day; under Hide amounts the tints and their legend go; nothing breaks inside a word at 360 dp and 200%. Days are today's, so the test means the
 * same on any date.
 */
@RunWith(AndroidJUnit4::class)
class UiS172CalendarTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private val inr = Currency.INR
    private var scenario: ActivityScenario<MainActivity>? = null
    private val today = LocalDate.now()

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1"); it.templates.putSetting("first_week_dismissed", "1"); it.templates.putSetting("tips_seen", "calendar") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { has(tag) }
    private fun tap(tag: String) { waitFor(tag); compose.onNodeWithTag(tag, useUnmergedTree = true).also { runCatching { it.performScrollTo() } }.performClick() }
    private fun textOf(tag: String): String { waitFor(tag); return compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty() }
    private fun anyText(s: String) = compose.onAllNodes(hasText(s, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun open() { launch(); compose.openMore(); tap("open_calendar"); waitFor("cal_month") }

    /** ₹2,363 spent today on two entries, and the rent (a bill) due today. */
    private fun seed() = runBlocking { container.write { ok ->
        val at = today.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        for ((id, minor, who) in listOf(Triple("a", 200_000L, "Bigbasket"), Triple("b", 36_300L, "Chai Point"))) {
            ok.store.save(Expense(EntryId(id), at, AccountId("cash"), Money(minor, inr), listOf(CategorySplit(CategoryId("Food"), Money(minor, inr)))), EntryDetails(merchant = who))
        }
        val kd = kotlinx.datetime.LocalDate(today.year, today.monthValue, today.dayOfMonth)
        ok.recurring.save(RecurringItem("rent", "Rent", Money(1_800_000, inr), CategoryId("Bills"), AccountId("bank"), null, Schedule(RepeatUnit.MONTH, 1, kd, ScheduleEnd.Never)))
    } }

    @Test
    fun theDayPanelSaysWhatWasSpentAndWhatIsDueAndOpensThatDayOnActivity() {
        seed(); open()
        val d = today.dayOfMonth
        assertEquals("₹2.3K", textOf("cal_amount_$d"), "the amount is the cell's text, not drawn")
        assertTrue(compose.onNodeWithTag("cal_day_$d", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString().contains("spent ₹2.3K, 1 bill due, today"))
        assertTrue(has("cal_bill_dot_$d") && anyText("Heavy day") && anyText("Bill due"), "the dot and the legend")
        tap("cal_day_$d")
        assertTrue(textOf("cal_day_title").endsWith(" · today"), textOf("cal_day_title"))
        assertEquals("₹2,363.00 spent", textOf("cal_day_total"))
        assertEquals("Due: Rent ₹18,000.00", textOf("cal_bill"))
        tap("cal_see_day")
        compose.waitUntil(10_000) { has("search_count") && textOf("search_count").contains("2 entries") }
        assertTrue(has("result_a") && has("result_b"), "Activity lists that day's two entries")
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitFor("cal_day_panel")
    }

    @Test
    fun withHideAmountsTheTintsAndTheirLegendGoAndNoFigureShows() {
        seed()
        runBlocking { container.write { it.templates.putSetting("hide_amounts", "1") } }
        open(); tap("cal_day_${today.dayOfMonth}"); waitFor("cal_day_total")
        assertFalse(anyText("Heavy day") || anyText("Light"), "no tint is drawn, so none is explained")
        assertTrue(anyText("No spending") && anyText("Bill due"), "the ring and the dot stay")
        for (figure in listOf("2,363", "2.3K", "18,000")) assertFalse(anyText(figure), "$figure is masked")
    }

    @Test
    fun at360dpAnd200PercentNoWordIsBroken() {
        seed()
        largeTextAt360 {
            open(); tap("cal_day_${today.dayOfMonth}"); waitFor("cal_day_total")
            compose.assertNoWordBroken("Calendar, the grid")
            tap("cal_see_day"); waitFor("search_count"); scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }; waitFor("cal_month")
            runCatching { compose.onNodeWithTag("cal_see_day", useUnmergedTree = true).performScrollTo() }
            compose.assertNoWordBroken("Calendar, the day panel")
        }
    }
}
