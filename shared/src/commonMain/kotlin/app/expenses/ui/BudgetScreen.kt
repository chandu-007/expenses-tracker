package app.expenses.ui

import app.expenses.core.domain.PaceMath
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.lazy.itemsIndexed
import app.expenses.core.domain.BaseCurrency
import app.expenses.core.domain.symbolOrCode
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import app.expenses.core.domain.wholeAmounts
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.expenses.BudgetLineUi
import app.expenses.BudgetUi
import app.expenses.core.domain.BudgetPeriod
import app.expenses.core.domain.BudgetState
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.parseAmount
import kotlinx.datetime.DayOfWeek
import androidx.compose.foundation.layout.heightIn
import app.expenses.core.domain.PaceLevel
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.outlined.Edit

@Composable
private fun stateColor(state: BudgetState): Color = when (state) {
    BudgetState.OK -> MaterialTheme.colorScheme.primary
    BudgetState.NEAR -> Signal.watch
    BudgetState.OVER -> MaterialTheme.colorScheme.error
}

/** A bar for how much of a limit is used. The text beside it carries the meaning too, so colour is never the only signal. */
@Composable
fun BudgetBar(line: BudgetLineUi, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { (line.percent / 100f).coerceIn(0f, 1f) },
        color = stateColor(line.state),
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * N-18, "already spoken for": "₹2,100 of what's left is already spoken for by 3 bills due", drawn in whole units (the node says the exact amounts), a tap lists the bills.
 * Hide amounts masks every figure ([Text] and [privately]); the line has no bar or size that would show one.
 */
@Composable
fun SpokenForLine(ui: app.expenses.SpokenForUi, tag: String, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    val exact = privately(ui.line)
    Text(
        ui.line.wholeAmounts(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
        modifier = modifier.clip(Radius.XS).clickable(onClickLabel = "Show the bills") { open = true }.heightIn(min = 48.dp)
            .wrapContentHeight(Alignment.CenterVertically).testTag(tag).semantics(mergeDescendants = true) { } // its own stop for a screen reader inside the tappable budget tile
            .clearAndSetSemantics {
                text = androidx.compose.ui.text.AnnotatedString(exact)
                role = androidx.compose.ui.semantics.Role.Button
                onClick("Show the bills") { open = true; true }
            },
    )
    if (open) SpokenForDialog(ui) { open = false }
}

/** The bills behind the line: name, due day and amount, each one stop for a screen reader; name over figures at large text. */
@Composable
private fun SpokenForDialog(ui: app.expenses.SpokenForUi, onClose: () -> Unit) {
    val large = isLargeText()
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Already spoken for") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).testTag("spoken_for_list"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(ui.line, style = MaterialTheme.typography.bodyMedium)
                ui.items.forEachIndexed { i, item ->
                    val name: @Composable (Modifier) -> Unit = { m ->
                        Column(m) {
                            Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                            Text("Due ${item.due}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    val amount: @Composable () -> Unit = { Text(item.amount, style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) }
                    val row = Modifier.fillMaxWidth().testTag("spoken_for_row_$i").semantics(mergeDescendants = true) { }
                    if (large) Column(row) { name(Modifier); amount() }
                    else Row(row, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { name(Modifier.weight(1f)); amount() }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onClose, modifier = Modifier.testTag("spoken_for_close")) { Text("Close") } },
    )
}

/** How much a limit needs looking at, for the order of the rows: over 4, ahead 3, a little ahead 2, on pace 1, well under 0. */
private fun attention(line: BudgetLineUi, elapsed: Float): Int = when (line.pace) {
    PaceLevel.OVER -> 4
    PaceLevel.AHEAD -> 3
    PaceLevel.A_LITTLE_AHEAD -> 2
    PaceLevel.EARLY, PaceLevel.ON_PACE -> if (PaceMath.isWellUnder(line.percent / 100f, elapsed)) 0 else 1
}

private val WEEKDAYS = listOf(
    DayOfWeek.MONDAY to "Mon", DayOfWeek.TUESDAY to "Tue", DayOfWeek.WEDNESDAY to "Wed", DayOfWeek.THURSDAY to "Thu",
    DayOfWeek.FRIDAY to "Fri", DayOfWeek.SATURDAY to "Sat", DayOfWeek.SUNDAY to "Sun",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetScreen(
    budget: BudgetUi,
    onBack: () -> Unit,
    onSetLimit: (categoryId: String?, amount: Money) -> Unit,
    onClearLimit: (categoryId: String?) -> Unit,
    onSetPeriod: (BudgetPeriod) -> Unit,
    onShiftStartDay: (Int) -> Unit,
    onShiftCustomDays: (Int) -> Unit = {},
    onRollover: (Boolean) -> Unit = {},
    /** N-18: the bills still due this period against what is left (null: none due, or not worked out yet). */
    spokenFor: app.expenses.SpokenForUi? = null,
) {
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var editingOverall by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var showNoLimit by rememberSaveable { mutableStateOf(false) }
    val target = if (editingOverall) budget.overall else budget.categories.firstOrNull { it.categoryId == editing }
    if (target != null) {
        LimitDialog(
            line = target,
            periodName = budget.periodName,
            onSave = { amount -> onSetLimit(target.categoryId, amount); editing = null; editingOverall = false },
            onRemove = { onClearLimit(target.categoryId); editing = null; editingOverall = false },
            onDismiss = { editing = null; editingOverall = false },
        )
    }
    if (settings) BudgetSettingsDialog(budget, onSetPeriod, onShiftStartDay, onShiftCustomDays, onRollover) { settings = false }
    // the limits that need attention first (board): over, then ahead of pace, then on pace, then well under; within each the most used first. A sort of what is held, no query
    val withLimit = budget.categories.filter { it.limit != null }.sortedWith(compareByDescending<BudgetLineUi> { attention(it, budget.elapsed) }.thenByDescending { it.percent })
    val withoutLimit = budget.categories.filter { it.limit == null }
    Scaffold(topBar = {
        ScreenHeader("Budget", onBack, "budget_back", actions = {
            androidx.compose.material3.IconButton(onClick = { settings = true }, modifier = Modifier.testTag("budget_settings")) {
                androidx.compose.material3.Icon(Icons.Outlined.Edit, contentDescription = "Budget settings: period, carry over, start day")
            }
        })
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).testTag("budget_list"), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "tip") { TipSlot("budget") }
            item(key = "ring") { BudgetHero(budget, spokenFor, onClick = { editingOverall = true }) }
            item(key = "limits_title") {
                // board: "Category limits", and at the right what the line on each bar means
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Category limits", style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, modifier = Modifier.weight(1f).semantics { heading() }.testTag("budget_limits_title"))
                    if (withLimit.isNotEmpty()) Text("| marks today", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { contentDescription = "The line on each bar marks today" })
                }
                if (withLimit.isEmpty()) Text(
                    if (budget.overall.limit == null) "Set a limit for everything above, or for one category below." else "No category has a limit yet. Pick one below to give it a limit of its own.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).testTag("budget_no_limits_hint"),
                )
            }
            // one card of rows (board), the ones that need attention first
            itemsIndexed(withLimit, key = { _, it -> "l" + (it.categoryId ?: "") }) { i, line ->
                LimitRow(line, budget.elapsed, CardPos.of(i == 0, i == withLimit.lastIndex), onClick = { editing = line.categoryId })
            }
            if (withoutLimit.isNotEmpty()) item(key = "no_limit_toggle") {
                val n = withoutLimit.size
                // board: a dashed button, "19 categories have no limit · Set a limit"; it opens the list of them, where each one is the way to set its limit
                val dash = MaterialTheme.colorScheme.outline
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).clip(Radius.M)
                        .drawBehind {
                            val stroke = 1.dp.toPx(); val r = 20.dp.toPx()
                            drawRoundRect(dash, topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2), size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
                        }
                        .clickable(onClickLabel = if (showNoLimit) "Hide them" else "Show them") { showNoLimit = !showNoLimit }
                        .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 12.dp).testTag("budget_no_limit_toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(if (showNoLimit) "Categories without a limit" else if (n == 1) "1 category has no limit" else "$n categories have no limit", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!showNoLimit) Text("· Set a limit", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    if (showNoLimit) Text("Hide", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
            if (showNoLimit) items(withoutLimit, key = { "n" + (it.categoryId ?: "") }) { line ->
                Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Set a limit") { editing = line.categoryId }.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp).testTag("budget_row_${line.categoryId ?: "overall"}"), verticalAlignment = Alignment.CenterVertically) {
                    CategoryAvatar(line.name, line.name, Modifier.padding(end = 12.dp), size = 32.dp)
                    Text(line.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text("Set a limit", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                HorizontalDivider(Modifier.padding(start = 60.dp))
            }
        }
    }
}

/**
 * The top of the Budget screen (board Budget, Slice 148; Home's hero style): "November · 8 days to go" with the status chip, the figure left (46 sp, whole units; the node says the exact
 * "₹49,500.00 left of ₹50,000.00"), "of ₹75,000 · ₹49,305 spent", the pace bar with "today" over its tick, and two tiles: what can be spent a day ("₹3,031 / a day keeps you on pace"; the node keeps the
 * whole sentence) and what the bills still due take (owner decision 12: "₹1,448 / held for 2 bills due"; the node keeps N-18's sentence and a tap lists the bills). Hide amounts masks every figure and
 * the bar loses its length ([AnimatedBudgetBar]). Without an overall limit it is a short invitation to set one. Tapping the card opens the limit of everything (`budget_row_overall`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BudgetHero(budget: BudgetUi, spokenFor: app.expenses.SpokenForUi?, onClick: () -> Unit) {
    val overall = budget.overall
    val large = isLargeText()
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth().standardCard()
            .clickable(onClickLabel = "Change the limit", onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp).testTag("budget_row_overall"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (overall.limit == null) {
            Text("No limit for everything yet", style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("budget_ring_empty"))
            Text("Pick one amount for ${budget.periodName} and see what is left, and what you can spend a day.", style = MaterialTheme.typography.bodyMedium, color = quiet)
            Text("Set a limit", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            return@Column
        }
        val over = overall.pace == PaceLevel.OVER
        // the period by name for a calendar month ("November"), else its days; then how long is left
        val name = (budget.period as? BudgetPeriod.Monthly)?.takeIf { it.startDay == 1 }?.let { app.expenses.formatDate(app.expenses.todayLocal(), "MMMM") } ?: budget.range
        val left = if (budget.periodDays <= 0) "" else if (budget.daysLeft <= 1) " · last day" else " · ${budget.daysLeft} days to go"
        val top: @Composable () -> Unit = { Text(name + left, style = MaterialTheme.typography.labelLarge, color = quiet, modifier = Modifier.testTag("budget_range_line")) }
        if (large) { top(); StatusChip(overall, "budget_pace_word", elapsed = budget.elapsed) }
        else Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { top() }; StatusChip(overall, "budget_pace_word", elapsed = budget.elapsed) }
        val exact = privately(overall.note + " of " + overall.limit)
        Row(Modifier.testTag("budget_overall_note").clearAndSetSemantics { text = androidx.compose.ui.text.AnnotatedString(exact) }, verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RollingAmount(overall.note.removeSuffix(" left").removeSuffix(" over"), color = if (over) Signal.over else MaterialTheme.colorScheme.onSurface, whole = true)
            Text(if (over) "over" else "left", style = MaterialTheme.typography.titleMedium, color = if (over) Signal.over else quiet, modifier = Modifier.padding(bottom = 6.dp))
        }
        val ofSaid = privately("of ${overall.limit} · ${overall.spent} spent")
        Text("of " + overall.limit.wholeAmounts() + " · " + overall.spent.wholeAmounts() + " spent", style = MaterialTheme.typography.bodyMedium, color = quiet,
            modifier = Modifier.clearAndSetSemantics { text = androidx.compose.ui.text.AnnotatedString(ofSaid) })
        var table by rememberSaveable { mutableStateOf(false) }
        Box(Modifier.testTag("budget_ring")) { AnimatedBudgetBar(overall, Modifier.height(8.dp).clip(Radius.Full), elapsed = budget.elapsed, todayLabel = true, onTable = { table = true }, onTap = onClick, tapLabel = "Change the limit") }
        if (table) PaceTableDialog(overall, budget) { table = false }
        val perDay = budget.perDay
        val tiles: @Composable (Modifier) -> Unit = { m ->
            if (perDay != null) {
                val days = "${budget.daysLeft} ${if (budget.daysLeft == 1) "day" else "days"}"
                val sentence = when {
                    budget.billsUseItAll -> "Bills still to come (${budget.upcoming}) use up what is left of your limit."
                    budget.upcoming != null -> "After ${budget.upcoming} of repeating bills still to come, you can spend about $perDay a day for the $days left."
                    else -> "You can spend about $perDay a day for the $days left. Repeating expenses without a fixed amount are not counted."
                }
                val said = privately(sentence)
                Column(m.clip(Radius.S).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp).testTag("safe_to_spend").clearAndSetSemantics { text = androidx.compose.ui.text.AnnotatedString(said) }) {
                    if (budget.billsUseItAll) Text("Bills still to come use what is left", style = MaterialTheme.typography.bodySmall, color = quiet)
                    else {
                        MoneyText(perDay.wholeAmounts(), style = MaterialTheme.typography.titleLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = if (over) Signal.over else MaterialTheme.colorScheme.onSurface)
                        Text(if (over) "a day, the limit is passed" else "a day keeps you on pace", style = MaterialTheme.typography.bodySmall, color = quiet)
                    }
                }
            }
            spokenFor?.let { SpokenForTile(it, "spoken_for_budget", m) }
        }
        if (large) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { tiles(Modifier.fillMaxWidth()) }
        else Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) { tiles(Modifier.weight(1f).fillMaxHeight()) }
    }
}

/** Owner decision 12: the bills still due as a tile, "₹1,448" over "held for 2 bills due"; the node says N-18's whole sentence (exact) and a tap lists the bills. */
@Composable
private fun SpokenForTile(ui: app.expenses.SpokenForUi, tag: String, modifier: Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    val exact = privately(ui.line)
    Column(
        modifier.clip(Radius.S).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClickLabel = "Show the bills") { open = true }.padding(12.dp).testTag(tag)
            .clearAndSetSemantics {
                text = androidx.compose.ui.text.AnnotatedString(exact)
                role = androidx.compose.ui.semantics.Role.Button
                onClick("Show the bills") { open = true; true }
            },
    ) {
        if (ui.figure.isNotEmpty()) MoneyText(ui.figure.wholeAmounts(), style = MaterialTheme.typography.titleLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
        Text(ui.words, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open) SpokenForDialog(ui) { open = false }
}

/**
 * One limit as a row of the card (board Budget, Slice 148): the category's tile, the name with its status chip at the right ("Over by ₹649", "On pace"), the 8 dp bar with its tick for today, and under
 * it "₹9,649 of ₹9,000" with what is left ("₹3,285 left", "Nothing left") at the right.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LimitRow(line: BudgetLineUi, elapsed: Float, pos: CardPos, onClick: () -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.entryCardClip(pos)) {
        Row(Modifier.fillMaxWidth().entryCardFill(pos).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp).testTag("budget_row_${line.categoryId ?: "overall"}"), verticalAlignment = Alignment.Top) {
            CategoryAvatar(line.name, line.name, Modifier.padding(end = 12.dp, top = 2.dp), size = 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(line.name, style = MaterialTheme.typography.bodyLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, maxLines = 2, modifier = Modifier.padding(end = 8.dp))
                    StatusChip(line, "budget_row_word_${line.categoryId}", elapsed = elapsed, style = MaterialTheme.typography.labelMedium)
                }
                AnimatedBudgetBar(line, Modifier.height(8.dp).clip(Radius.Full), elapsed = elapsed)
                val spentSaid = privately("${line.spent} of ${line.limit}")
                val leftSaid = if (line.pace == PaceLevel.OVER) "Nothing left" else privately(line.note)
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${line.spent.wholeAmounts()} of ${line.limit.orEmpty().wholeAmounts()}", style = MaterialTheme.typography.bodySmall, color = quiet, modifier = Modifier.padding(end = 8.dp)
                        .clearAndSetSemantics { text = androidx.compose.ui.text.AnnotatedString(spentSaid) })
                    Text(if (line.pace == PaceLevel.OVER) "Nothing left" else line.note.wholeAmounts(), style = MaterialTheme.typography.bodySmall, color = quiet,
                        modifier = Modifier.clearAndSetSemantics { text = androidx.compose.ui.text.AnnotatedString(leftSaid) })
                }
            }
        }
    }
}

/** Period, carry over and the start day, behind the pencil (UI S5): they are set once, the limits are read every day. */
@Composable
private fun BudgetSettingsDialog(
    budget: BudgetUi, onSetPeriod: (BudgetPeriod) -> Unit, onShiftStartDay: (Int) -> Unit, onShiftCustomDays: (Int) -> Unit, onRollover: (Boolean) -> Unit, onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("budget_settings_dialog"),
        title = { Text("Budget settings") },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Carry over what is left")
                        Text(if (budget.rollover && budget.carriedText.isNotEmpty()) "${budget.carriedText} came over from last time, and is in the limit below." else "Whatever was not spent last time is added to this time's limit. It does not pile up beyond one period.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("budget_carried"))
                    }
                    androidx.compose.material3.Switch(checked = budget.rollover, onCheckedChange = onRollover, modifier = Modifier.testTag("budget_rollover"))
                }
                HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Period", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = budget.period is BudgetPeriod.Monthly, onClick = { if (budget.period !is BudgetPeriod.Monthly) onSetPeriod(BudgetPeriod.Monthly(1)) },
                            label = { Text("Monthly") }, modifier = Modifier.testTag("period_monthly"),
                        )
                        FilterChip(
                            selected = budget.period is BudgetPeriod.Weekly, onClick = { if (budget.period !is BudgetPeriod.Weekly) onSetPeriod(BudgetPeriod.Weekly(DayOfWeek.MONDAY)) },
                            label = { Text("Weekly") }, modifier = Modifier.testTag("period_weekly"),
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = budget.period is BudgetPeriod.BiWeekly,
                            onClick = { if (budget.period !is BudgetPeriod.BiWeekly) onSetPeriod(BudgetPeriod.BiWeekly(FORTNIGHT_FROM_THIS_MONDAY())) },
                            label = { Text("Every 2 weeks") }, modifier = Modifier.testTag("period_biweekly"),
                        )
                        FilterChip(
                            selected = budget.period is BudgetPeriod.SemiMonthly, onClick = { if (budget.period !is BudgetPeriod.SemiMonthly) onSetPeriod(BudgetPeriod.SemiMonthly) },
                            label = { Text("Twice a month") }, modifier = Modifier.testTag("period_semimonthly"),
                        )
                        FilterChip(
                            selected = budget.period is BudgetPeriod.EveryDays, onClick = { if (budget.period !is BudgetPeriod.EveryDays) onSetPeriod(BudgetPeriod.EveryDays(10, TODAY())) },
                            label = { Text("Custom length") }, modifier = Modifier.testTag("period_custom"),
                        )
                        FilterChip(
                            selected = budget.period is BudgetPeriod.Yearly, onClick = { if (budget.period !is BudgetPeriod.Yearly) onSetPeriod(BudgetPeriod.Yearly()) },
                            label = { Text("Financial year") }, modifier = Modifier.testTag("period_yearly"),
                        )
                    }
                    when (val p = budget.period) {
                        is BudgetPeriod.Monthly -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Starts on day ", style = MaterialTheme.typography.bodyMedium)
                            TextButton(
                                onClick = { onShiftStartDay(-1) }, enabled = p.startDay > 1,
                                modifier = Modifier.testTag("start_day_down").semantics { contentDescription = "Start one day earlier" },
                            ) { Text("−") }
                            Text(p.startDay.toString(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("start_day"))
                            TextButton(
                                onClick = { onShiftStartDay(1) }, enabled = p.startDay < BudgetPeriod.Monthly.MAX_START_DAY,
                                modifier = Modifier.testTag("start_day_up").semantics { contentDescription = "Start one day later" },
                            ) { Text("+") }
                        }
                        is BudgetPeriod.EveryDays -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Every ", style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { onShiftCustomDays(-1) }, enabled = p.days > 1, modifier = Modifier.testTag("custom_days_down").semantics { contentDescription = "One day shorter" }) { Text("−") }
                            Text(p.days.toString(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("custom_days"))
                            TextButton(onClick = { onShiftCustomDays(1) }, enabled = p.days < BudgetPeriod.EveryDays.MAX_DAYS, modifier = Modifier.testTag("custom_days_up").semantics { contentDescription = "One day longer" }) { Text("+") }
                            Text(" days, counted from the day you chose this", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        is BudgetPeriod.BiWeekly -> Text("Two-week periods, counted from the week you chose this.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        BudgetPeriod.SemiMonthly -> Text("The 1st to the 15th, and the 16th to the end of the month.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        is BudgetPeriod.Yearly -> Text(if (p.startMonth == 4) "April to March, the Indian financial year." else "A year from month ${p.startMonth}.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        is BudgetPeriod.Weekly -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            WEEKDAYS.forEach { (day, label) ->
                                FilterChip(selected = p.startsOn == day, onClick = { onSetPeriod(BudgetPeriod.Weekly(day)) }, label = { Text(label) }, modifier = Modifier.testTag("weekday_$label"))
                            }
                        }
                    }
                    Text("Current period: ${budget.range}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("period_range"))
                }
                HorizontalDivider()
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("budget_settings_done")) { Text("Done") } },
    )
}

/** A short dialog, so it stays above the keyboard: one amount field and the buttons. */
@Composable
private fun LimitDialog(line: BudgetLineUi, periodName: String, onSave: (Money) -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    // The current limit starts fully selected, so typing a new amount replaces it instead of being inserted into it.
    var field by rememberSaveable(line.categoryId, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(line.limitPlain, TextRange(0, line.limitPlain.length)))
    }
    val text = field.text
    val amount = parseAmount(text, BaseCurrency.current)?.takeIf { it.minorUnits > 0 }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Limit for ${line.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = field, onValueChange = { v -> if (v.text.all { it.isDigit() || it == '.' }) field = v },
                    label = { Text("Amount (${BaseCurrency.current.symbolOrCode()}) $periodName") }, singleLine = true,
                    isError = text.isNotEmpty() && amount == null,
                    supportingText = { if (text.isNotEmpty() && amount == null) Text("Enter an amount above zero, with at most 2 decimals") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { amount?.let(onSave) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("limit_amount"),
                )
                if (line.limit != null) TextButton(onClick = onRemove, modifier = Modifier.testTag("limit_remove")) { Text("Remove limit") }
            }
        },
        confirmButton = { TextButton(onClick = { amount?.let(onSave) }, enabled = amount != null, modifier = Modifier.testTag("limit_save")) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The Monday of this week: the fortnights are counted from it. */
private fun FORTNIGHT_FROM_THIS_MONDAY(): kotlinx.datetime.LocalDate = thisMonday()

private fun TODAY(): kotlinx.datetime.LocalDate = app.expenses.todayLocal()
