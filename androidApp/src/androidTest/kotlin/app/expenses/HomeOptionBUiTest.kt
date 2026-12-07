package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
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
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Home Option B (Slice 112, step 2): the short month card with the change chip, Budget left and Safe to spend side by side (each saying where its a-day figure comes from), the trip card's progress bar,
 * smaller account tiles with a card's due words, whole-unit headline figures with the exact amount for a screen reader, Hide amounts hiding the bars, the graph and the chip, and where the first entry starts.
 * Base fixes are in HomeBaseUiTest.  (Old doc follows.) Home's base fixes (Slice 112, step 1), shared by every layout: every nudge has one look and ONE close button, the Add button sits in the middle of the bottom bar instead of floating
 * over the page, the day headings carry what was spent that day, and the cut-down layout at large text (200% on 360 and 393 dp wide): nothing wider than the window, the accounts
 * keep their balances, the entry rows keep their titles and the "No category" card is not a one-word column. The display is changed through `settings` and `wm` and put back after each test. Invented data.
 */
@RunWith(AndroidJUnit4::class)
class HomeOptionBUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private val inr = Currency.INR
    private val ua = instrumentation.uiAutomation

    private fun shell(cmd: String) {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(ua.executeShellCommand(cmd)).use { it.readBytes() }
        if (cmd.startsWith("wm ")) Thread.sleep(1_500) else Thread.sleep(2_000)
    }

    @Before fun fresh() {
        shell("settings put system font_scale 1.0")
        androidx.work.WorkManager.getInstance(context).cancelAllWork().result.get()
        runBlocking { container.startFresh(); container.write { it.templates.putSetting("first_week_dismissed", "1"); it.templates.putSetting("welcome_dismissed", "1") } }
    }
    @After fun cleanUp() {
        compose.waitForIdle(); scenario?.close()
        shell("settings put system font_scale 1.0"); shell("wm size reset"); shell("wm density reset"); SystemDialogs.dismissAppErrorDialog()
        runBlocking { container.startFresh() }
    }

    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(20_000) { has(tag) }
    private fun waitGone(tag: String) = compose.waitUntil(20_000) { !has(tag) }
    private fun tap(tag: String) { waitFor(tag); compose.onNodeWithTag(tag, useUnmergedTree = true).also { runCatching { it.performScrollTo() } }.performClick() }
    private fun <T> db(block: (AppContainer.Opened.Ok) -> T): T = runBlocking { container.write(block) }!!
    private fun density() = context.resources.displayMetrics.density
    private fun at(offset: Long) = LocalDate.now().plusDays(offset).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun epochDay(offset: Long) = LocalDate.now().plusDays(offset).toEpochDay()
    private fun textOf(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.let { c -> c.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty() }
    private fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).also { runCatching { it.performScrollTo() } }.fetchSemanticsNode().boundsInRoot
    /** Where a touch counts: a 40 dp close button is given 48 dp of touch area. */
    private fun touch(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).also { runCatching { it.performScrollTo() } }.fetchSemanticsNode().touchBoundsInRoot
    private fun mergedText(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = false).fetchSemanticsNode().config.let { c -> c.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty() }
    private fun entry(id: String, offset: Long, merchant: String, minor: Long, category: String? = "Food", account: String = "cash") = db { ok ->
        val splits = category?.let { listOf(CategorySplit(CategoryId(it), Money(minor, inr))) } ?: emptyList()
        ok.store.save(Expense(EntryId(id), at(offset), AccountId(account), Money(minor, inr), splits), EntryDetails(merchant = merchant))
    }

    /** The node is inside the window sideways, and (for a control) at least 48 dp high and wide. */
    private fun fits(tag: String, control: Boolean = false) {
        waitFor(tag)
        val b = bounds(tag)
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue(b.left >= root.left - 1f && b.right <= root.right + 1f, "$tag is wider than the window: $b in $root")
        if (control) { val t = touch(tag); assertTrue(t.height >= 47f * density() && t.width >= 47f * density(), "$tag has a touch area of ${t.width / density()} x ${t.height / density()} dp") }
    }


    private fun seedTypical() {
        db { ok ->
            ok.store.saveAccount(app.expenses.core.domain.ledger.Account(AccountId("hdfc"), "HDFC Regalia", app.expenses.core.domain.ledger.AccountType.CREDIT_CARD, inr))
            ok.cards.save(app.expenses.core.domain.CardTerms("hdfc", statementDay = 1, dueDay = 5)); ok.cards.setCreditLimit("hdfc", 30_000_000)
            ok.budgets.setLimit(null, Money(6_000_000, inr))
            ok.templates.putSetting("safe_to_spend_on_home", "1")
            ok.templates.save(app.expenses.core.domain.Template("t1", "Chai", Money(2_000, inr), CategoryId("Food"), AccountId("cash"), null))
        }
        // The days are kept inside the months they are meant for whatever today is (the test once failed on the 7th: "40 days ago" was then two months back, so there was no last month to compare with, and
        // "yesterday" and "two days ago" fell into last month on the 1st and the 2nd): this month's entries are no earlier than the 1st, the one of "last month" is on the 1st of last month, which is always
        // before today's day of the month, so "by today" has it.
        val dayOfMonth = LocalDate.now().dayOfMonth
        fun thisMonth(offset: Long) = maxOf(offset, -(dayOfMonth - 1L))
        val lastMonthFirst = -java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now().withDayOfMonth(1).minusMonths(1), LocalDate.now())
        entry("a", 0, "BookMyShow", 41_110, "Fun", "bank"); entry("b", 0, "Netflix", 70_150, "Bills", "bank"); entry("c", thisMonth(-1), "Starbucks", 43_650, "Food", "hdfc")
        entry("old", lastMonthFirst, "Last month shop", 100_000, "Food", "bank")
        db { ok -> ok.store.save(Income(EntryId("sal"), at(thisMonth(-2)), AccountId("bank"), Money(18_500_000, inr), CategoryId("Other")), EntryDetails(merchant = "Employer")) }
    }

    /** A statement of the card that closed 9 days ago with a purchase in it, due in 6 days: the small tile then says "owed · due in 6 d" (day numbers are kept to 28, as the card form keeps them). */
    private fun cardDueSoon() {
        db { ok -> ok.cards.save(app.expenses.core.domain.CardTerms("hdfc", statementDay = LocalDate.now().plusDays(-9).dayOfMonth.coerceAtMost(28), dueDay = LocalDate.now().plusDays(6).dayOfMonth.coerceAtMost(28))) }
        entry("billed", -12, "Billed card spend", 50_000, "Food", "hdfc")
    }

    private fun waitTiles() { waitFor("budget_summary"); waitFor("home_safe_to_spend_line"); Thread.sleep(2_000) }

    @Test
    fun theBudgetsADayFigureAndTheBalancesSafeToSpendSitSideBySideInTheOneCardAndSayWhereTheyComeFrom() {
        seedTypical(); launch(); waitTiles()
        val b = bounds("hero_pace_line"); val s = bounds("home_safe_to_spend_line"); val card = bounds("home_hero")
        assertTrue(b.right <= s.left + 1f && kotlin.math.abs(b.top - s.top) < 2f, "two figures in one row: $b $s")
        assertTrue(b.left >= card.left && s.right <= card.right && s.bottom <= card.bottom, "both inside the one card: $b $s $card")
        // UI S5 (owner decision D7): one "a day" figure, on the month card; the balances' sum is one tap away
        assertTrue(textOf("hero_pace_line").contains("a day · ") && textOf("hero_pace_line").contains("to month end"), textOf("hero_pace_line"))
        assertEquals("How is this worked out?", textOf("home_safe_to_spend_line_how"))
        assertFalse(has("budget_per_day") || has("home_safe_to_spend_line_per_day"), "no second a-day figure on the tiles")
        // the exact amounts are what is read (a screen reader, these tests); the figures are drawn in whole units
        assertTrue(Regex("""₹[\d,]+\.\d\d left of ₹60,000\.00""").matches(textOf("budget_overall_note")), textOf("budget_overall_note"))
        assertTrue(Regex("""₹[\d,]+\.\d\d safe to spend.*""").matches(textOf("home_safe_to_spend_line_text")), textOf("home_safe_to_spend_line_text"))
        tap("home_safe_to_spend_line_text"); waitFor("safe_to_spend_dialog"); tap("safe_to_spend_close")
        tap("budget_summary"); waitFor("budget_row_overall")
    }

    @Test
    fun theHeroHasTheChipTheFigureTheSentenceAndTheExactFiguresForAScreenReaderAndNoGraph() {
        seedTypical(); launch(); waitFor("month_spend"); Thread.sleep(2_000)
        assertEquals("₹1,549.10", textOf("month_spend"), "the exact amount spent is what is read")
        assertTrue(has("budget_pace_word"), "the status chip")
        waitFor("month_compare"); assertTrue(textOf("month_compare").contains("by today") && !textOf("month_compare").contains("▲") && !textOf("month_compare").contains("▼"), textOf("month_compare"))
        assertFalse(has("home_spark"), "no graph")
        assertFalse(has("month_compare_pill"), "no percent chip: the status chip is the one chip")
        assertTrue(bounds("month_spend").top > bounds("budget_pace_word").top, "the chip is on the card's first row, above the figures")
    }

    @Test
    fun hideAmountsAlsoHidesTheBarsTheFiguresAndTheComparison() {
        seedTypical(); db { ok -> ok.trips.save(app.expenses.core.domain.Trip("goa", "Goa trip", "Trip: Goa", epochDay(-1), epochDay(4), true, 300_000)) }
        db { it.templates.putSetting("hide_amounts", "1") }
        launch(); waitTiles(); waitFor("home_trip_card")
        assertFalse(has("home_spark"), "no graph")
        assertFalse(Regex("""\d{3}""").containsMatchIn(textOf("month_compare")), "the comparison's amount is masked: ${textOf("month_compare")}")
        assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasText("Compared with", substring = true) and androidx.compose.ui.test.hasText(": hidden", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(), "the line says the comparison is hidden (board HomeHidden)")
        // moved: the trip's bar was gone under Hide amounts; it is drawn now (board HomeHidden) with its track and tick but no length, and its percent line is still not drawn
        assertTrue(has("home_trip_progress"), "the trip's bar keeps its track")
        assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasTestTag("home_trip_progress"), useUnmergedTree = true).fetchSemanticsNodes().all { it.config[SemanticsProperties.ProgressBarRangeInfo].current == 0f }, "and has no length")
        assertFalse(has("home_trip_budget"))
        // the budget's bar keeps its track and the tick for today (the date, not money) but loses its length: a bar that is full of nothing shows no figure
        assertTrue(compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo), useUnmergedTree = true).fetchSemanticsNodes().all { it.config[SemanticsProperties.ProgressBarRangeInfo].current == 0f }, "every bar of the budget has lost its length")
        assertFalse(textOf("budget_overall_note").contains("60,000"), "the budget's figures are masked: ${textOf("budget_overall_note")}")
        assertFalse(textOf("home_safe_to_spend_line_text").contains(Regex("""\d{3}""")), textOf("home_safe_to_spend_line_text"))
    }

    @Test
    fun theTripCardHasAProgressBarAndSaysHowMuchOfTheBudgetIsSpent() {
        seedTypical()
        db { ok -> ok.trips.save(app.expenses.core.domain.Trip("goa", "Goa trip", "Trip: Goa", epochDay(-2), epochDay(3), true, 300_000)) }
        db { ok -> ok.store.save(Expense(EntryId("t1"), at(0), AccountId("bank"), Money(900_000, inr)), EntryDetails(merchant = "Hotel", tripTag = true)) }
        launch(); waitFor("home_trip_card"); waitFor("home_trip_progress"); waitFor("home_trip_budget")
        // 6 days of 3,000 = 18,000; 9,000 spent: 50%
        assertEquals("50% of ₹18,000.00 trip budget", textOf("home_trip_budget"))
        assertTrue(textOf("home_trip_line").contains("day 3 of 6"), textOf("home_trip_line"))
        assertFalse(has("inbox_banner")); fits("home_trip_card")
    }

    @Test
    fun accountTilesAreSmallAndTheCardTileSaysOwedAndWhenItIsDue() {
        seedTypical(); cardDueSoon(); launch(); waitFor("balance_chip_HDFC Regalia"); Thread.sleep(2_000)
        val t = bounds("balance_chip_HDFC Regalia")
        assertTrue(t.width <= 120f * density() && t.height <= 80f * density(), "a small tile: ${t.width / density()} x ${t.height / density()} dp")
        assertTrue(bounds("balance_chip_Bank").height <= 80f * density())
        assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasText("owed", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(), "the card says owed")
        assertTrue(textOf("balance_chip_HDFC Regalia").contains("due in"), "the tile reads out when the card is due too: ${textOf("balance_chip_HDFC Regalia")}")
        tap("balance_chip_Bank"); waitFor("account_filter_note")
    }

    /** The tile's three lines (name, balance, "owed · due in 6 d") must be drawn whole at the text sizes below the cut-down layout (150%): the owed line's text layout must not overflow the height it was given (a clamped node has in-bounds bounds even when its text is cut, as seen at 130% on a screenshot). */
    private fun tileKeepsItsLinesInsideAtFontScale(scale: String) {
        seedTypical(); cardDueSoon(); shell("settings put system font_scale $scale")
        launch(); waitFor("balance_chip_HDFC Regalia"); Thread.sleep(2_000)
        // the page's own list is scrolled to the strip first: the tile's scroll is horizontal only, and where the strip stands on the page depends on how tall the cards above are (a tile half under the bottom bar reads as a short one)
        runCatching { compose.onNodeWithTag("list", useUnmergedTree = true).performScrollToNode(androidx.compose.ui.test.hasTestTag("balances")) }; Thread.sleep(500)
        val tile = bounds("balance_chip_HDFC Regalia")
        val node = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("the owed line") { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.startsWith("owed") } }, useUnmergedTree = true).fetchSemanticsNodes()
            .firstOrNull { it.boundsInRoot.left >= tile.left - 1f && it.boundsInRoot.right <= tile.right + 1f && it.boundsInRoot.top >= tile.top - 1f && it.boundsInRoot.top <= tile.bottom }
        assertNotNull(node, "the card tile draws its owed line")
        val layouts = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
        node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        assertTrue(layouts.isNotEmpty() && node.size.height >= layouts[0].multiParagraph.height.toInt() - 1, "at font $scale the owed line is cut: node ${node.size.height} px high, text ${layouts.firstOrNull()?.multiParagraph?.height} px, tile ${tile.height / density()} dp")
        val bar = 3f * density()
        assertTrue(node.boundsInRoot.bottom <= tile.bottom - bar + 1f, "at font $scale the owed line ends at ${(node.boundsInRoot.bottom - tile.top) / density()} dp of a ${tile.height / density()} dp tile (the limit bar takes the last 3 dp)")
        assertTrue(bounds("balance_chip_Bank").height <= tile.height + 1f)
    }

    @Test fun theCardTileKeepsItsLinesInsideAt130Percent() = tileKeepsItsLinesInsideAtFontScale("1.3")
    @Test fun theCardTileKeepsItsLinesInsideAt149Percent() = tileKeepsItsLinesInsideAtFontScale("1.49")

    @Test
    fun theFirstEntryStartsHighOnAPhoneWithATypicalMonth() {
        seedTypical(); launch(); waitTiles(); waitFor("day_header_${epochDay(0)}")
        val list = bounds("list"); val h = bounds("day_header_${epochDay(0)}")
        val topDp = (h.top - list.top) / density()
        android.util.Log.i("HomeOptionB", "first day heading at $topDp dp of ${(list.bottom - list.top) / density()}")
        assertTrue(topDp <= 600f, "the first day heading starts at $topDp dp (it was about 680 dp before Option B)")
    }

    @Test
    fun atLargeTextTheTwoFiguresStackInsideTheCardAndThereIsNoGraph() {
        seedTypical(); shell("settings put system font_scale 2.0")
        launch(); waitTiles()
        bounds("home_safe_to_spend_line") // brings the two into view together; read after one scroll, not one each
        val b = compose.onNodeWithTag("hero_pace_line", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot; val s = compose.onNodeWithTag("home_safe_to_spend_line", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(b.bottom <= s.top + 1f && b.left == s.left, "stacked, full width: $b $s")
        assertFalse(has("home_spark")); fits("budget_summary"); fits("home_safe_to_spend_line")
    }

    @Test
    fun inATwoPaneListPaneTheGraphGoesSoEntriesStartSooner() {
        seedTypical()
        app.expenses.ui.WideLayoutTestHook.widthDp = 1000; app.expenses.ui.WideLayoutTestHook.heightDp = 700
        try { launch(); waitFor("wide_list_pane"); waitFor("month_spend"); assertFalse(has("home_spark")) } finally { app.expenses.ui.WideLayoutTestHook.widthDp = null; app.expenses.ui.WideLayoutTestHook.heightDp = null }
    }

    @Test
    fun theHeaderHasTheDayTheMonthAndAnEyeThatHidesAndShowsEveryAmount() {
        seedTypical(); launch(); waitFor("home_header"); waitFor("month_spend")
        val today = java.time.LocalDate.now()
        assertEquals(today.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH) + ", " + today.dayOfMonth + " " + today.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH), textOf("home_date"))
        assertEquals(today.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH), textOf("home_title"))
        val eye = touch("home_hide_toggle"); assertTrue(eye.height >= 47f * density() && eye.width >= 47f * density(), "the eye is 48 dp: ${eye.width / density()} x ${eye.height / density()}")
        fun said() = compose.onNodeWithTag("home_hide_toggle", useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
        assertEquals("Amounts shown", said()); assertEquals("₹1,549.10", textOf("month_spend"))
        tap("home_hide_toggle")
        compose.waitUntil(10_000) { said() == "Amounts hidden" }
        assertFalse(Regex("""\d{3}""").containsMatchIn(textOf("month_spend")), "every amount is masked: ${textOf("month_spend")}")
        assertEquals("1", runBlocking { container.write { it.templates.setting("hide_amounts") } }, "it is the Hide amounts setting of Privacy")
        tap("home_hide_toggle")
        compose.waitUntil(10_000) { said() == "Amounts shown" }
        assertEquals("₹1,549.10", textOf("month_spend"))
    }

    @Test
    fun theQuickEntriesAndTheDayHeadingsFollowTheBoard() {
        seedTypical()
        launch(); waitTiles(); waitFor("template_Chai")
        assertEquals("Chai · ₹20", compose.onNodeWithTag("template_Chai").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(" ") { it.text }, "the quick entry reads \"+ Chai · ₹20\" (the plus is an icon; whole units)")
        val h = compose.onNodeWithTag("day_header_${epochDay(0)}").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(" ") { it.text }
        assertTrue(h.startsWith("TODAY · "), "the day heading is in small capitals with the day: $h")
    }
}
