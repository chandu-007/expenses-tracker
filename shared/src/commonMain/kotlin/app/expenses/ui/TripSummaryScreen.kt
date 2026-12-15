package app.expenses.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.expenses.ScreenUndo
import app.expenses.TripBarUi
import app.expenses.TripCategoryUi
import app.expenses.TripHeroUi
import app.expenses.TripSummaryUi
import app.expenses.core.domain.TripSummaryMath
import app.expenses.core.domain.wholeAmounts

/**
 * One trip at a glance (board Trip, Slice 174): the head with the dates and day, the total "of" the trip's budget with its status and the tick at today, and what is left a day (decision 25); the day
 * bars against a dashed daily-budget line (decision 29); where it went; the "Tag new expenses" switch (the trip's own on/off, decision 27), all the trip's entries, "Tag N earlier entries" when there are
 * any (decision 28), "End the trip today"; the long notes behind "How?" (decision 26). The accent is the trip's colour (decision 24): amber only for "A little ahead", red only over.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TripSummaryScreen(
    state: TripSummaryUi?,
    undo: ScreenUndo?,
    onBack: () -> Unit,
    onSeeAll: (tag: String) -> Unit,
    onTagEarlier: (id: String) -> Unit,
    onEndToday: (id: String) -> Unit,
    onUndo: (String) -> Unit,
    onUndoGone: (String) -> Unit,
    /** "Edit" in the header: the trip's form. */
    onEdit: () -> Unit = {},
    /** The "Tag new expenses" switch; the callback gets the refusal in words (an overlap), or null. */
    onSetEnabled: (on: Boolean, done: (String?) -> Unit) -> Unit = { _, _ -> },
) {
    var confirmTag by rememberSaveable { mutableStateOf(false) }
    var confirmEnd by rememberSaveable { mutableStateOf(false) }
    var switchProblem by remember { mutableStateOf<String?>(null) }
    val snackbar = rememberUndoSnackbar(undo, onUndo, onUndoGone)
    if (state != null && confirmTag) AlertDialog(
        onDismissRequest = { confirmTag = false },
        title = { Text("Tag ${state.untaggedCount} earlier ${if (state.untaggedCount == 1) "entry" else "entries"} from these dates?", modifier = Modifier.testTag("trip_tag_title")) },
        text = {
            Text(
                "${if (state.untaggedCount == 1) "1 expense" else "${state.untaggedCount} expenses"} dated ${state.datesText} ${if (state.untaggedCount == 1) "does" else "do"} not have the tag \"${state.tag}\". Only expenses are tagged, never income, transfers or refunds. An expense you took the tag off yourself is tagged again. You can undo it right after.",
                modifier = Modifier.testTag("trip_tag_note"),
            )
        },
        confirmButton = { TextButton(onClick = { confirmTag = false; onTagEarlier(state.id) }, modifier = Modifier.heightIn(min = 48.dp).testTag("trip_tag_ok")) { Text("Tag them") } },
        dismissButton = { TextButton(onClick = { confirmTag = false }, modifier = Modifier.heightIn(min = 48.dp).testTag("trip_tag_cancel")) { Text("Not now") } },
    )
    if (state != null && confirmEnd) AlertDialog(
        onDismissRequest = { confirmEnd = false }, title = { Text("End the trip today?") },
        text = { Text("The last day of \"${state.name}\" becomes today. Entries from tomorrow on are not tagged for it. Nothing already tagged changes.", modifier = Modifier.testTag("trip_end_note")) },
        confirmButton = { TextButton(onClick = { confirmEnd = false; onEndToday(state.id) }, modifier = Modifier.heightIn(min = 48.dp).testTag("trip_end_ok")) { Text("End trip") } },
        dismissButton = { TextButton(onClick = { confirmEnd = false }, modifier = Modifier.heightIn(min = 48.dp).testTag("trip_end_cancel")) { Text("Keep going") } },
    )
    // the first frame after the page opens has no summary yet (it is read from the store): the words about a missing trip wait until the read has had time to answer, so they are never drawn (or read out) for a trip that is there
    var waited by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(1_000); waited = true }
    Scaffold(
        topBar = { ScreenHeader(state?.name ?: "Trip", onBack, "trip_summary_back", actions = { if (state?.row != null) HeaderTextButton("Edit", "trip_edit", onEdit) }) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (state == null) {
            if (waited) Text("This trip is no longer there.", modifier = Modifier.padding(padding).padding(16.dp).testTag("trip_summary_gone"))
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = Space.L, end = Space.L, top = Space.S, bottom = if (undo != null) 96.dp else Space.XXL).testTag("trip_summary"),
            verticalArrangement = Arrangement.spacedBy(Space.M),
        ) {
            TripHead(state)
            if (state.bars.isNotEmpty()) Column(Modifier.fillMaxWidth().standardCard().padding(Space.L), verticalArrangement = Arrangement.spacedBy(Space.S)) {
                Text(if (state.endDay - state.startDay + 1 > TripSummaryMath.DAILY_BARS_UP_TO) "Week by week" else "Day by day", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
                TripBars(state.bars, state.budgetFraction)
                // the daily budget and how the days so far stand against it, under the bars it is drawn on
                state.budgetLine?.let { line ->
                    Text(listOfNotNull(line, state.budgetStatus).joinToString(" · ") + (if (state.budgetFraction != null && !LocalHideAmounts.current) ". The dashed line is the daily budget." else ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("trip_budget_line"))
                }
            }
            if (state.categories.isNotEmpty()) Column(Modifier.fillMaxWidth().standardCard().padding(Space.L).testTag("trip_categories"), verticalArrangement = Arrangement.spacedBy(Space.M)) {
                Text("Where it went", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
                val hues = remember(state.categories) { app.expenses.core.domain.CategoryLook.chartHues(state.categories.map { null }, state.categories.map { c -> c.colorArgb?.let { (it and 0xFFFFFF).toInt() } }) }
                StackedShares(state.categories.map { it.share }, hues.map { rgbColor(it) })
                state.categories.forEachIndexed { i, c -> TripCategoryRow(c, rgbColor(hues[i])) }
            } else if (state.entryCount == 0) {
                Text("Nothing is tagged for this trip on its days yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.XS).testTag("trip_summary_empty"))
            }
            ListCard {
                state.row?.let { row ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = Space.L, end = Space.M, top = Space.M, bottom = Space.M), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Tag new expenses \"${row.tag}\"", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text("Every expense on these days gets the tag", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            switchProblem?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Signal.watch, modifier = Modifier.testTag("trip_enabled_problem")) }
                        }
                        Switch(
                            checked = state.enabled, onCheckedChange = { on -> switchProblem = null; onSetEnabled(on) { switchProblem = it } },
                            modifier = Modifier.testTag("trip_enabled_switch").semantics { contentDescription = "Tag new expenses ${row.tag}" },
                        )
                    }
                    ListDivider()
                }
                ListRow("All ${state.entryCount} trip ${if (state.entryCount == 1) "entry" else "entries"}", null, "trip_see_all", onClick = { onSeeAll(state.tag) }, onClickLabel = "See them in Activity")
                if (state.untaggedCount > 0) {
                    ListDivider()
                    ListRow("Tag ${state.untaggedCount} earlier ${if (state.untaggedCount == 1) "entry" else "entries"}", null, "trip_tag_earlier", onClick = { confirmTag = true })
                }
                state.outsideText?.let {
                    ListDivider()
                    Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth().padding(horizontal = Space.L, vertical = Space.M).testTag("trip_outside"))
                }
            }
            if (state.canEndToday) OutlinedButton(onClick = { confirmEnd = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("trip_end_today")) { Text("End the trip today", fontWeight = FontWeight.SemiBold) }
            // decision 26: the long notes behind "How?"
            HowLink(
                "How the trip is added up",
                listOfNotNull(
                    "Everything tagged \"${state.tag}\", with refunds subtracted (the same entries as All trip entries; Activity's \"spent\" line does not subtract refunds, so it can show more). A refund counts with the purchase it reverses.",
                    state.outsideText?.let { "Outside the trip days: tagged \"${state.tag}\" but dated before or after the trip's days, such as a booking paid earlier, a refund that came later, or entries that already had this tag. They are in the total, not in the bars, the average or the budget." },
                    "Showing the newest part of a very long trip.".takeIf { state.capped },
                ).joinToString("\n\n"),
                "trip_summary_how", textTag = "trip_summary_note",
            )
        }
    }
}

/** The head card: dates and day with the status chip, the total and "of ₹24,000", the bar with today's tick, what is left a day; without a budget the average a day. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TripHead(state: TripSummaryUi) {
    val h = state.hero
    Column(Modifier.fillMaxWidth().standardCard().padding(Space.L).testTag("trip_head"), verticalArrangement = Arrangement.spacedBy(Space.S)) {
        TrailingOrBelow(
            gap = Space.M, minMain = 140.dp,
            main = { Text("${state.datesText} · ${state.daysText}${if (!state.enabled) " · Off" else ""}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("trip_days")) },
            trailing = {
                if (h != null && h.elapsed >= 0f) Text(
                    h.word, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = statusColor(h.level),
                    modifier = Modifier.clip(Radius.Full).background(statusSoft(h.level)).padding(horizontal = 10.dp, vertical = 4.dp).testTag("trip_budget_status"),
                ) else Box(Modifier)
            },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.S), itemVerticalAlignment = Alignment.Bottom) {
            val spoken = privately(state.totalText)
            MoneyText(state.totalText.wholeAmounts(), Modifier.testTag("trip_total").clearAndSetSemantics { text = AnnotatedString(spoken) })
            if (h != null) Text(h.ofText, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = Space.S).testTag("trip_budget_total"))
        }
        if (h != null) {
            TickBar(h)
            if (h.aDayLine.isNotEmpty()) Text(h.aDayLine, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("trip_a_day"))
        }
        Text(
            (state.averageText?.let { "Average $it a day · " } ?: "") + "${state.entryCount} ${if (state.entryCount == 1) "entry" else "entries"}",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("trip_average"),
        )
    }
}

/** The budget bar: spent in the accent (amber a little ahead, red over), no length under Hide amounts (rule 6); the tick is today (rule 7), only while the trip is on. */
@Composable
private fun TickBar(h: TripHeroUi) {
    val hide = LocalHideAmounts.current
    val fill = if (hide) 0f else h.spentFraction
    val tick = MaterialTheme.colorScheme.onSurface
    BoxWithConstraints(Modifier.fillMaxWidth().height(14.dp).testTag("trip_budget_bar"), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.fillMaxWidth().height(8.dp).clip(Radius.Full).background(MaterialTheme.colorScheme.surfaceVariant)) {
            if (fill > 0f) Box(Modifier.fillMaxWidth(fill).fillMaxHeight().clip(Radius.Full).background(statusColor(h.level)))
        }
        if (h.elapsed in 0f..1f) Box(Modifier.offset(x = (maxWidth - 2.dp) * h.elapsed).width(2.dp).fillMaxHeight().background(tick))
    }
}

/** The one stacked bar of "Where it went": each category's share in its colour. Empty under Hide amounts (rule 6); the rows say the shares. */
@Composable
private fun StackedShares(shares: List<Int>, colors: List<Color>) {
    val hide = LocalHideAmounts.current
    Row(Modifier.fillMaxWidth().height(10.dp).clip(Radius.Full).background(MaterialTheme.colorScheme.surfaceVariant), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        if (!hide) shares.forEachIndexed { i, sh -> if (sh > 0) Box(Modifier.weight(sh.toFloat()).fillMaxHeight().background(colors[i])) }
    }
}

/** A bar for each day (or week): tap one to read its amount. The row scrolls sideways when there are more than fit; each bar is a button of at least 48 dp. */
@Composable
private fun TripBars(bars: List<TripBarUi>, budgetFraction: Float?) {
    var selected by rememberSaveable { mutableStateOf(-1) }
    val hide = LocalHideAmounts.current
    val past = MaterialTheme.colorScheme.primary
    val recent = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    val outline = MaterialTheme.colorScheme.outline
    val line = MaterialTheme.colorScheme.onSurfaceVariant
    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("trip_bars"), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
            bars.forEachIndexed { i, b ->
                Column(
                    Modifier.width(48.dp).clip(Radius.XS).clickable(role = Role.Button) { selected = if (selected == i) -1 else i }
                        .semantics { contentDescription = privatelyPlain(b.description + if (b.isToday) " (today)" else "", hide) }.testTag("trip_bar_$i"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.height(112.dp).fillMaxWidth().drawBehind {
                            // the daily budget, dashed, across every bar (decision 29); not drawn under Hide amounts, where it would place the amount
                            if (budgetFraction != null && !hide) {
                                val y = size.height * (1f - budgetFraction.coerceIn(0f, 1f))
                                drawLine(line, Offset(0f, y), Offset(size.width, y), strokeWidth = 2f, pathEffect = dash)
                            }
                        },
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        when {
                            // a day still to come: an outline as high as the budget (or a stub), no amount
                            b.isFuture -> Box(
                                Modifier.width(30.dp).fillMaxHeight(if (hide) 0.06f else (budgetFraction ?: 0.3f).coerceIn(0.06f, 1f)).drawBehind {
                                    drawRoundRect(outline, style = Stroke(width = 2f, pathEffect = dash), cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f))
                                },
                            )
                            else -> Box(Modifier.width(30.dp).fillMaxHeight(if (hide) 0.03f else b.fraction.coerceIn(0.03f, 1f)).clip(Radius.XS).background(if (b.isToday) recent else past))
                        }
                    }
                    Text(b.label, style = NumberStyle.Chart, textAlign = TextAlign.Center, maxLines = 2, fontWeight = if (b.isToday) FontWeight.Bold else null, modifier = Modifier.heightIn(min = 32.dp).padding(top = 4.dp))
                }
            }
        }
        val b = bars.getOrNull(selected)
        Text(
            b?.description?.let { it + if (b.isToday) " (today)" else "" } ?: "Tap a bar to read its amount.",
            style = MaterialTheme.typography.bodyMedium, color = if (b == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.heightIn(min = 24.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("trip_bar_readout"),
        )
        var table by rememberSaveable { mutableStateOf(false) }
        TableToggle(table, { table = !table }, "trip_table_toggle", Modifier.align(Alignment.Start))
        if (table) ChartTable(listOf("Day", "Spent"), bars.map { b -> TableLine(listOf(b.label.replace('\n', ' '), b.amountText), b.description + if (b.isToday) " (today)" else "") }, "trip_table")
    }
}

@Composable
private fun TripCategoryRow(c: TripCategoryUi, color: Color) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.testTag("trip_cat_${c.name}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.S)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        TrailingOrBelow(
            Modifier.weight(1f), gap = Space.M, belowAtEnd = true,
            main = { Text("${c.name} · ${c.share}%", style = MaterialTheme.typography.bodyLarge) },
            trailing = { Text(c.amountText, style = NumberStyle.Row, textAlign = TextAlign.End) },
        )
    }
}
