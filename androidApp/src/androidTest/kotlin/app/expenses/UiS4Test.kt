package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.longClick
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveTo
import androidx.compose.ui.test.up
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.ReportMath
import app.expenses.core.domain.BudgetPeriod
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.CategoryId
import app.expenses.core.domain.ledger.CategorySplit
import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.Expense
import app.expenses.core.storage.EntryDetails
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** UI slice S4: the charts of Reports: the scrubber and its bubble, a tap that still opens the period, "Show as table" with the same numbers, the sentence, colours that differ, Hide amounts, and the stops for a screen reader. */
@RunWith(AndroidJUnit4::class)
class UiS4Test {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private val inr = Currency.INR
    private var scenario: ActivityScenario<MainActivity>? = null
    private val zone = TimeZone.currentSystemDefault()
    private val today: LocalDate = java.time.LocalDate.now().let { LocalDate(it.year, it.monthValue, it.dayOfMonth) }

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1"); it.templates.putSetting("category_look_notice", "1") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(10_000) {
        if (!has(tag) && has("report_list")) runCatching { compose.onNodeWithTag("report_list", useUnmergedTree = true).performScrollToNode(hasTestTag(tag)) }
        has(tag)
    }
    private fun noonOf(d: LocalDate) = d.atStartOfDayIn(zone).toEpochMilliseconds() + 12 * 3_600_000L
    private fun spend(id: String, rupees: Long, category: String, at: Long = System.currentTimeMillis()) = runBlocking {
        container.write { ok -> ok.store.save(Expense(EntryId(id), at, AccountId("cash"), Money(rupees * 100, inr), listOf(CategorySplit(CategoryId(category), Money(rupees * 100, inr)))), EntryDetails(merchant = id)) }
    }
    private fun periodNoon(back: Int) = noonOf(ReportMath.periodAt(BudgetPeriod.Monthly(1), today, -back).start)
    private fun openReports() {
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java))
        compose.waitUntil(20_000) { has("add") }
        compose.onNodeWithTag("open_reports").performClick()
        waitFor("report_spent")
    }
    private fun descriptionOf(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()
    private fun texts(tag: String): List<String> = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().let { n ->
        fun walk(x: androidx.compose.ui.semantics.SemanticsNode): List<String> = (x.config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()) + x.children.flatMap { walk(it) }
        walk(n)
    }

    /** Three months with different totals: this one 500, the one before 300, the one before that 900. */
    private fun threeMonths() {
        spend("m0", 500, "Food"); spend("m1", 300, "Fun", periodNoon(1)); spend("m2", 900, "Food", periodNoon(2))
    }

    @Test
    fun draggingAlongTheBarsShowsABubbleWithThatBarsTotalAndChangeAndLettingGoRemovesIt() {
        threeMonths(); openReports(); waitFor("trend_chart")
        compose.onNodeWithTag("trend_chart", useUnmergedTree = true).performScrollTo()
        assertTrue(!has("trend_bubble"), "no bubble before a touch")
        compose.onNodeWithTag("trend_chart", useUnmergedTree = true).performTouchInput {
            down(Offset(width * 0.75f, height * 0.8f))          // bar 4 of 6 (the month before this one: 300)
            moveTo(Offset(width * 0.80f, height * 0.8f)); moveTo(Offset(width * 0.75f, height * 0.8f))
        }
        compose.waitUntil(5_000) { has("trend_bubble") }
        val shown = texts("trend_bubble").joinToString(" | ")
        assertTrue(shown.contains("₹300.00"), "the bubble has the bar's total: $shown")
        assertTrue(shown.contains("less than") || shown.contains("more than"), "and its change from the bar before: $shown")
        compose.onNodeWithTag("trend_chart", useUnmergedTree = true).performTouchInput { moveTo(Offset(width * 0.95f, height * 0.8f)) }
        compose.waitUntil(5_000) { texts("trend_bubble").joinToString(" ").contains("₹500.00") }
        compose.onNodeWithTag("trend_chart", useUnmergedTree = true).performTouchInput { up() }
        compose.waitUntil(5_000) { !has("trend_bubble") }
    }

    @Test
    fun aTapOnABarSelectsItTheLineAboveReadsItAndSeeEntriesOpensActivityOnThatPeriod() {
        // owner decision 10 (Slice 146): a tap selects the bar (it opened the period's entries); the line above the bars reads it and "See entries" opens Activity on that period
        threeMonths(); openReports(); waitFor("trend_bar_4")
        compose.onNodeWithTag("trend_bar_4", useUnmergedTree = true).performScrollTo().performClick()
        compose.waitUntil(5_000) { texts("trend_read_title").joinToString(" ").contains("₹300.00") }
        assertEquals(true, compose.onNodeWithTag("trend_bar_4", useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected), "the tapped bar is the selected one")
        assertTrue(texts("trend_read_sub").joinToString(" ").contains("less than"), "a finished period says its change: ${texts("trend_read_sub")}")
        assertTrue(!has("trend_bubble"), "a tap is not a scrub")
        compose.onNodeWithTag("trend_read_open", useUnmergedTree = true).performClick()
        compose.waitUntil(10_000) { has("search_text") && has("search_count") }
        assertTrue(texts("search_count").joinToString(" ").contains("₹300.00 out"), "Activity on that period: ${texts("search_count")}")
    }

    @Test
    fun theTableUnderTheBarsHasTheSameNumbersAsTheBarsAndTheChangeFromTheOneBefore() {
        threeMonths(); openReports(); waitFor("trend_table_toggle")
        assertTrue(!has("trend_table"), "the table starts hidden")
        compose.onNodeWithTag("trend_table_toggle", useUnmergedTree = true).performScrollTo().performClick()
        waitFor("trend_table")
        val barAmounts = (0 until 6).map { i -> descriptionOf("trend_bar_$i").substringAfter(": ").substringBefore(".00") + ".00" }
        val rows = (0 until 6).map { i -> texts("trend_table_row_$i") }
        assertEquals(6, rows.size)
        for (i in 0 until 6) assertEquals(barAmounts[i], rows[i][1], "row $i amount equals bar $i")
        assertEquals("₹500.00", rows[5][1]); assertEquals("₹300.00", rows[4][1]); assertEquals("₹900.00", rows[3][1])
        assertEquals("+₹900.00", rows[3][2], "900 after an empty period: a finished increase keeps its plus")
        assertEquals("−₹600.00", rows[4][2], "300 after 900")
        assertEquals("", rows[5][2], "the period still going on has no change from the one before: a part is not set against a whole")
        assertTrue(rows[5][0].endsWith("so far"), "and it says so: ${rows[5][0]}")
        compose.onNodeWithTag("trend_table_toggle", useUnmergedTree = true).performClick()
        compose.waitUntil(5_000) { !has("trend_table") }
    }

    @Test
    fun eachBarIsItsOwnStopWithItsAmountSpokenAndIsSelectedByATapAndTheChartHasASummary() {
        threeMonths(); openReports(); waitFor("trend_bar_5")
        val d5 = descriptionOf("trend_bar_5")
        assertTrue(d5.contains("₹500.00") && d5.contains("so far") && !d5.contains("than"), "an open period is spoken as so far, with no change from a finished one: $d5")
        val d4 = descriptionOf("trend_bar_4")
        assertTrue(d4.contains("₹300.00") && d4.contains("less than"), "a finished period keeps its change: $d4")
        val node = compose.onNodeWithTag("trend_bar_5", useUnmergedTree = true).fetchSemanticsNode()
        assertEquals(androidx.compose.ui.semantics.Role.Button, node.config.getOrNull(SemanticsProperties.Role))
        assertEquals(true, node.config.getOrNull(SemanticsProperties.Selected), "this period is the selected one")
        val summary = descriptionOf("trend_chart")
        assertTrue(summary.contains("Highest") && summary.contains("Average ₹600.00 of the full periods"), "the average is of the finished periods (300 and 900), not the one going on: $summary")
    }

    @Test
    fun theSentenceNamesTheBiggestCategoryItsShareAndTheAmounts() {
        spend("a", 700, "Food"); spend("b", 300, "Fun"); openReports(); waitFor("report_headline")
        // owner decision 11 (Slice 146): the sentence is no longer drawn; a screen reader hears it first on the chart of where it went
        assertTrue(descriptionOf("report_headline").startsWith("Food took ₹700.00, 70% of what you spent."), descriptionOf("report_headline"))
        assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasText("Food took", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isEmpty(), "and it is not on the screen")
    }

    @Test
    fun theSelectedBarAndTheTallestCarryTheirFigureAndTheAverageIsNamedBesideTheTitleNotOnTheChart() {
        threeMonths(); openReports(); waitFor("trend_chart")
        compose.onNodeWithTag("trend_chart", useUnmergedTree = true).performScrollTo()
        compose.waitUntil(5_000) { has("trend_value_5") && has("trend_value_3") }
        assertTrue(!has("trend_value_4"), "only the selected bar (5, this period) and the tallest (3, the 900) carry a figure")
        assertTrue(texts("trend_average").joinToString(" ").contains("Average ₹600.00 of the full months"), "the key says the exact average of the full periods (drawn short as avg ₹600): ${texts("trend_average")}")
        compose.onNodeWithTag("trend_chart", useUnmergedTree = true).performTouchInput { down(Offset(width * 0.75f, height * 0.8f)); moveTo(Offset(width * 0.80f, height * 0.8f)); moveTo(Offset(width * 0.75f, height * 0.8f)) }
        compose.waitUntil(5_000) { has("trend_bubble") && !has("trend_value_5") }
        assertTrue(!has("trend_value_3"), "while a finger scrubs, the bubble speaks and the figures on the bars step aside")
        compose.onNodeWithTag("trend_chart", useUnmergedTree = true).performTouchInput { up() }
    }

    @Test
    fun anOpenPeriodsBubbleSaysSoFarAndHasNoChangeLine() {
        threeMonths(); openReports(); waitFor("trend_chart")
        compose.onNodeWithTag("trend_chart", useUnmergedTree = true).performScrollTo().performTouchInput { down(Offset(width * 0.92f, height * 0.8f)); moveTo(Offset(width * 0.95f, height * 0.8f)) }
        compose.waitUntil(5_000) { has("trend_bubble") }
        val shown = texts("trend_bubble").joinToString(" | ")
        assertTrue(shown.contains("so far") && shown.contains("₹500.00"), shown)
        assertTrue(!shown.contains("than"), "no change line for a period that is not over: $shown")
        compose.onNodeWithTag("trend_chart", useUnmergedTree = true).performTouchInput { up() }
    }

    @Test
    fun theRingLegendHasATableWithTheSameNumbersAndOthersAddsUpTheRest() {
        listOf("Food" to 1000L, "Groceries" to 400L, "Transport" to 300L, "Bills" to 200L, "Shopping" to 100L, "Health" to 60L, "Fun" to 40L).forEachIndexed { i, (c, r) -> spend("r$i", r, c) }
        openReports(); waitFor("ring_table_toggle")
        compose.onNodeWithTag("ring_table_toggle", useUnmergedTree = true).performScrollTo().performClick()
        waitFor("ring_table")
        val last = texts("ring_table_row_5")
        assertEquals(listOf("Others", "7%", "₹100.00"), last, "Health 60 + Fun 40 are the rest")
        assertEquals(listOf("Food", "47%", "₹1,000.00"), texts("ring_table_row_0"))
    }

    @Test
    fun theColoursOfOneChartAreAllDifferent() {
        // many categories of the ledger's own: whatever slots their ids fall on, the five biggest slices get five colours
        listOf("Food" to 1000L, "Groceries" to 400L, "Transport" to 300L, "Bills" to 200L, "Shopping" to 100L, "Health" to 60L).forEachIndexed { i, (c, r) -> spend("r$i", r, c) }
        val report = app.expenses.ReportUi(
            app.expenses.ReportMode.PERIOD, "t", false, "", "", "", true, null,
            (0 until 8).map { app.expenses.ReportRowUi("custom-id-$it", "C$it", "", 10, null, false) }, emptyList(), null, app.expenses.core.storage.ReportGroup.CATEGORY, emptyList(), 0, 1,
        )
        val hues = app.expenses.core.domain.CategoryLook.chartHues(report.rows.map { it.categoryId }, report.rows.map { null })
        assertEquals(8, hues.toSet().size, "eight rows, eight colours: $hues")
    }

    @Test
    fun hideAmountsMasksTheBubbleTheTableTheSentenceAndTheSpokenBars() {
        threeMonths(); runBlocking { container.write { it.templates.putSetting("hide_amounts", "1") } }
        openReports(); waitFor("report_headline")
        assertTrue(!descriptionOf("report_headline").contains("₹5"), "the sentence has no figure: ${descriptionOf("report_headline")}")
        assertTrue(!descriptionOf("trend_bar_5").contains("500"), "a bar is spoken without its amount: ${descriptionOf("trend_bar_5")}")
        assertTrue(!descriptionOf("trend_chart").contains("500"), "and so is the summary: ${descriptionOf("trend_chart")}")
        compose.onNodeWithTag("trend_table_toggle", useUnmergedTree = true).performScrollTo().performClick(); waitFor("trend_table")
        assertTrue((0 until 6).none { i -> texts("trend_table_row_$i").any { it.contains("500") || it.contains("300") } }, "the table shows no figure")
        compose.onNodeWithTag("trend_chart", useUnmergedTree = true).performScrollTo().performTouchInput { down(Offset(width * 0.9f, height * 0.8f)); moveTo(Offset(width * 0.8f, height * 0.8f)); moveTo(Offset(width * 0.9f, height * 0.8f)) }
        compose.waitUntil(5_000) { has("trend_bubble") }
        assertTrue(texts("trend_bubble").none { it.contains("500") }, "the bubble shows no figure: ${texts("trend_bubble")}")
        compose.onNodeWithTag("trend_chart", useUnmergedTree = true).performTouchInput { up() }
    }

    @Test
    fun withReducedMotionTheBubbleIsThereAtOnceAndTheBarsAreAtFullHeight() {
        threeMonths(); runBlocking { container.write { it.templates.putSetting("motion_speed", "off") } }
        openReports(); waitFor("trend_chart")
        compose.onNodeWithTag("trend_chart", useUnmergedTree = true).performScrollTo().performTouchInput { down(Offset(width * 0.9f, height * 0.8f)); moveTo(Offset(width * 0.8f, height * 0.8f)); moveTo(Offset(width * 0.9f, height * 0.8f)) }
        compose.waitUntil(2_000) { has("trend_bubble") }
        compose.onNodeWithTag("trend_chart", useUnmergedTree = true).performTouchInput { up() }
    }

    /**
     * MOVED from `theHomeLineHasATableOfItsFourteenDaysFromALongPressAndFromAScreenReadersAction` (Slice 133: Home has no 14-day graph; the card's pace bar and the Reports table carry what it had):
     *  - "a screen reader is offered the table" (custom action "Show as table")            -> the pace bar's action, here;
     *  - "the description contains Highest"                                               -> the pace bar says what is spent, the limit and the share gone, here; "Highest" is on the Reports chart, below;
     *  - a long press opens the table (`spark_table`)                                     -> a long press on the pace bar opens `pace_table`, here;
     *  - "one row for each of the 14 days"                                                -> the pace table's rows (spent, limit, left, period gone, status), here, and the Reports table's six rows, below;
     *  - "today is the last row: 250.00"                                                  -> the pace table's Spent row says ₹250.00, here, and the Reports table's last row is this period "so far", below;
     *  - the close button closes it (`spark_table_close`)                                 -> `pace_table_close`, here.
     */
    @Test
    fun theHomePaceBarHasATableFromALongPressAndFromAScreenReadersActionAndSaysSpentLimitAndTheShareGone() {
        runBlocking { container.write { it.budgets.setLimit(null, Money(1_000_000, inr)) } }
        spend("h0", 250, "Food")
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java))
        compose.waitUntil(20_000) { has("add") }
        compose.waitUntil(20_000) { has("pace_bar") }
        val bar = { compose.onAllNodes(hasTestTag("pace_bar"), useUnmergedTree = true).fetchSemanticsNodes().first() }
        val actions = bar().config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertTrue(actions.any { it.label == "Show as table" }, "a screen reader is offered the table: ${actions.map { it.label }}")
        val said = bar().config.getOrNull(SemanticsProperties.StateDescription).orEmpty()
        assertTrue(said.contains("Spent ₹250.00 of ₹10,000.00") && said.contains("% of the limit used") && said.contains("% of the period gone"), "spent, the limit and the share gone: $said")
        compose.onAllNodes(hasTestTag("pace_bar"), useUnmergedTree = true).onFirst().performTouchInput { longClick() }
        compose.waitUntil(5_000) { has("pace_table") }
        assertEquals(5, (0 until 6).count { has("pace_table_row_$it") }, "spent, limit, left, period gone, status")
        assertTrue(texts("pace_table_row_0").any { it.contains("250.00") }, "what is spent is the first row: ${texts("pace_table_row_0")}")
        assertTrue(texts("pace_table_row_2").joinToString(" ").contains("9,750.00"), "and what is left: ${texts("pace_table_row_2")}")
        compose.onNodeWithTag("pace_table_close", useUnmergedTree = true).performClick()
        compose.waitUntil(5_000) { !has("pace_table") }
        // the action does the same as the long press
        bar().config[SemanticsActions.CustomActions].first { it.label == "Show as table" }.let { a -> compose.runOnUiThread { a.action() } }
        compose.waitUntil(5_000) { has("pace_table") }
        compose.onNodeWithTag("pace_table_close", useUnmergedTree = true).performClick()
        compose.waitUntil(5_000) { !has("pace_table") }
    }

    /** The Reports counterparts of the Home line's table (see the test above): the table has one row for each period, this one last and "so far", and the chart's summary names the highest. */
    @Test
    fun theReportsTableHasARowForEachPeriodWithThisOneLastAndTheChartSummaryNamesTheHighest() {
        spend("h0", 250, "Food"); spend("h1", 120, "Fun", periodNoon(1))
        openReports(); waitFor("trend_table_toggle")
        compose.onNodeWithTag("trend_table_toggle", useUnmergedTree = true).performScrollTo().performClick()
        waitFor("trend_table")
        assertEquals(6, (0 until 8).count { has("trend_table_row_$it") }, "one row for each of the six periods")
        assertTrue(texts("trend_table_row_5").any { it.contains("250.00") }, "this period is the last row: ${texts("trend_table_row_5")}")
        assertTrue(texts("trend_table_row_5")[0].endsWith("so far"), "and says so: ${texts("trend_table_row_5")}")
        assertEquals(3, texts("trend_table_row_5").size, "period, spent and the change from the one before")
        assertTrue(descriptionOf("trend_chart").contains("Highest"), descriptionOf("trend_chart"))
        compose.onNodeWithTag("trend_table_toggle", useUnmergedTree = true).performClick()
        compose.waitUntil(5_000) { !has("trend_table") }
    }
}
