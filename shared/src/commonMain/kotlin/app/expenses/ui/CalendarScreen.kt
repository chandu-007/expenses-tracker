package app.expenses.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.expenses.CalendarCellUi
import app.expenses.CalendarUi
import app.expenses.core.domain.wholeAmounts

/** The grid's words stop growing at 150% so seven days still fit across a 360 dp phone; the cell's spoken words and the day panel carry everything at any size. */
private const val GRID_TEXT_SCALE = 1.5f

/**
 * A month of daily spending, Monday first (board Calendar, Slice 172): the month and its total between ‹ ›, the day numbers on three tints of the accent for how heavy each day was against the month's
 * heaviest (decision 20; flat under Hide amounts, rule 6), a ring for a no-spend day, an amber dot for a bill due, a legend, and the chosen day's panel with "See this day's entries", which opens Activity
 * on that day (decision 21). The amounts are not in the cells (decision 19): each cell says its amount in its words, where `cal_amount_<day>` keeps it.
 */
@Composable
fun CalendarScreen(state: CalendarUi?, onBack: () -> Unit, onShift: (Int) -> Unit, onSelect: (Long) -> Unit, onSeeDay: (Long) -> Unit) {
    Scaffold(topBar = { ScreenHeader("Calendar", onBack, "calendar_back") }) { pad ->
        if (state == null) return@Scaffold
        val hide = LocalHideAmounts.current
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.L), verticalArrangement = Arrangement.spacedBy(Space.M)) {
            TipSlot("calendar")
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onShift(-1) }, modifier = Modifier.size(48.dp).testTag("cal_prev")) { Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous month") }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    // one line of words, "December 2026 · ₹48,077", that wraps after the dot at large text (the space before the dot does not break); the total is said (and read by the tests) as the exact "Spent ₹X"
                    val spoken = privately("Spent ${state.total}")
                    Box {
                        Text(
                            "${state.label}\u00A0· ${state.total.wholeAmounts()}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("cal_month").semantics { heading() },
                        )
                        Box(Modifier.matchParentSize().testTag("cal_total").clearAndSetSemantics { text = AnnotatedString(spoken) })
                    }
                    // UI S6 (U-16): how many past days of the month had no spending, in words; the ring on those days is the picture of the same thing
                    state.noSpendSummary?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.testTag("calendar_no_spend_summary")) }
                }
                IconButton(onClick = { onShift(1) }, modifier = Modifier.size(48.dp).testTag("cal_next")) { Icon(Icons.Outlined.ChevronRight, contentDescription = "Next month") }
            }
            Column(Modifier.fillMaxWidth().standardCard().padding(Space.M).testTag("cal_grid"), verticalArrangement = Arrangement.spacedBy(Space.S)) {
                CappedFontScale(GRID_TEXT_SCALE) {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.XS)) {
                        Row(Modifier.fillMaxWidth()) {
                            listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEach {
                                Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        val slots: List<CalendarCellUi?> = List(state.blanks) { null } + state.cells
                        val reduce = LocalReduceMotion.current
                        val grid: @Composable () -> Unit = {
                            Column(verticalArrangement = Arrangement.spacedBy(Space.XS)) {
                                slots.chunked(7).forEach { week ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.XS)) {
                                        (week + List(7 - week.size) { null }).forEach { cell ->
                                            if (cell == null) Box(Modifier.weight(1f).height(48.dp)) else Cell(cell, cell.epochDay == state.selectedEpochDay, hide, Modifier.weight(1f)) { onSelect(cell.epochDay) }
                                        }
                                    }
                                }
                            }
                        }
                        // a change of month fades the new grid in; the old one is dropped at once so its tags are never doubled for long
                        if (reduce) grid() else AnimatedContent(
                            targetState = state.offset,
                            transitionSpec = { fadeIn(tween(Motion.CHIP)) togetherWith ExitTransition.None },
                            label = "calendarMonth",
                        ) { month -> androidx.compose.runtime.key(month) { grid() } }
                    }
                }
                Legend(hide)
            }
            val picked = state.cells.firstOrNull { it.epochDay == state.selectedEpochDay }
            if (picked == null) {
                Text("Tap a day to see what was spent and what is due.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.XS).testTag("cal_hint"))
            }
            val reduce = LocalReduceMotion.current
            AnimatedVisibility(
                visible = picked != null,
                enter = if (reduce) EnterTransition.None else fadeIn(tween(Motion.STANDARD, easing = Motion.EaseOut)) + slideInVertically(tween(Motion.STANDARD, easing = Motion.EaseOut)) { it / 8 },
                exit = ExitTransition.None,
            ) {
                if (picked != null) DayPanel(state, picked, onSeeDay)
            }
            Box(Modifier.height(Space.L))
        }
    }
}

/** The chosen day (board): "Mon 23 November · today", "₹2,363.00 spent" / "No spending" / "Not yet", a bill due in amber or "A no-spend day" in the accent, and "See this day's entries". */
@Composable
private fun DayPanel(state: CalendarUi, c: CalendarCellUi, onSeeDay: (Long) -> Unit) {
    Column(Modifier.fillMaxWidth().standardCard().padding(start = Space.L, end = Space.L, top = Space.L, bottom = Space.XS).testTag("cal_day_panel"), verticalArrangement = Arrangement.spacedBy(Space.XS)) {
        Text(state.dayTitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("cal_day_title"))
        Text(
            when { c.spentMinor > 0 -> "${state.dayTotal} spent"; c.future -> "Not yet"; else -> "No spending" },
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("cal_day_total"),
        )
        state.dayBills.forEach { Text("Due: $it", style = MaterialTheme.typography.bodyMedium, color = Signal.watch, modifier = Modifier.testTag("cal_bill")) }
        if (c.noSpend) Text("A no-spend day", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("cal_no_spend_note"))
        TextButton(onClick = { onSeeDay(c.epochDay) }, modifier = Modifier.heightIn(min = 48.dp).testTag("cal_see_day")) { Text("See this day's entries", fontWeight = FontWeight.SemiBold) }
    }
}

/** The tint of a day: none for nothing spent, then light, middle and the accent itself for the heaviest days (levels 1, 2, 3–4 of the month's own scale). Flat under Hide amounts (rule 6). */
@Composable
private fun shadeOf(level: Int, hide: Boolean): Color = when {
    hide || level <= 0 -> Color.Transparent
    level == 1 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    level == 2 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
    else -> MaterialTheme.colorScheme.primary
}

@Composable
private fun Cell(c: CalendarCellUi, selected: Boolean, hide: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shade = shadeOf(c.level, hide)
    val heavy = !hide && c.level >= 3
    val border = when {
        selected -> 2.dp to MaterialTheme.colorScheme.onSurface
        c.noSpend -> 1.5.dp to MaterialTheme.colorScheme.primary
        shade == Color.Transparent -> 1.dp to MaterialTheme.colorScheme.outlineVariant
        else -> null
    }
    val description = "${c.day}, " + (if (c.noSpend) "no spending" else if (c.spentMinor == 0L) "nothing spent" else "spent ${c.spent}") + (if (c.bills > 0) ", ${c.bills} ${if (c.bills == 1) "bill" else "bills"} due" else "") + (if (c.isToday) ", today" else "")
    Box(
        modifier.height(48.dp).clip(Radius.S).background(shade)
            .then(if (border != null) Modifier.border(border.first, border.second, Radius.S) else Modifier)
            .clickable(onClick = onClick).testTag("cal_day_${c.day}").semantics { contentDescription = privatelyPlain(description, hide) },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            c.day.toString(), style = MaterialTheme.typography.labelLarge, fontWeight = if (c.isToday) FontWeight.Bold else FontWeight.Medium, maxLines = 1,
            color = if (heavy) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        )
        // decision 19: the amount is not drawn; it stays the cell's text for a test (masked under Hide amounts), the words above say it
        val amount = privately(c.spent)
        Box(Modifier.matchParentSize().testTag("cal_amount_${c.day}").semantics { text = AnnotatedString(amount) })
        if (c.noSpend) Box(Modifier.matchParentSize().testTag("calendar_no_spend_${c.day}"))
        if (c.bills > 0) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp).size(5.dp).clip(CircleShape).background(Signal.watch).testTag("cal_bill_dot_${c.day}"))
    }
}

/** "Light · Heavy day · No spending · Bill due" (the tints only while they are drawn). Words, not pictures: a screen reader reads them as text. */
@Composable
private fun Legend(hide: Boolean) {
    FlowRow(Modifier.fillMaxWidth().testTag("cal_legend"), horizontalArrangement = Arrangement.spacedBy(Space.M), verticalArrangement = Arrangement.spacedBy(Space.XS)) {
        @Composable fun item(label: String, swatch: @Composable () -> Unit) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.XS)) { swatch(); Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (!hide) {
            item("Light") { Box(Modifier.size(12.dp).clip(Radius.XS).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.30f))) }
            item("Heavy day") { Box(Modifier.size(12.dp).clip(Radius.XS).background(MaterialTheme.colorScheme.primary)) }
        }
        item("No spending") { Box(Modifier.size(12.dp).border(1.5.dp, MaterialTheme.colorScheme.primary, Radius.XS)) }
        item("Bill due") { Box(Modifier.size(6.dp).clip(CircleShape).background(Signal.watch)) }
    }
}
