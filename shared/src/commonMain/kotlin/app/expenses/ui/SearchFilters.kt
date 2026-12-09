package app.expenses.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.expenses.AccountUi
import app.expenses.CategoryUi
import app.expenses.SavedSearchUi
import app.expenses.SearchInput
import app.expenses.SearchKind
import app.expenses.SearchRange
import app.expenses.SearchUi
import app.expenses.core.domain.SearchDates
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/*
 * The parts of the Search page that are about filters (Slice 106): the Filters button with its count, the one row of quick and active filters, and the Filters panel.
 *
 * The panel changes the search LIVE (every choice is one ordinary search, the same query and debounce as before, so there is no scan of its own): the number on its button is the
 * number of entries behind it (Activity's totals). Its button only closes it; Clear all removes every filter (the typed words stay). Reset went in Slice 143 (owner decision 7).
 */

/** How many separate filters are on: the dates (a chosen period or chosen days count as one), the account, the category, the tag, the amounts (one), and the kind. The words typed are not a filter. */
internal fun SearchInput.filterCount(): Int =
    (if (range != SearchRange.ANY || fromDay != null || toDay != null) 1 else 0) + (if (accountId != null) 1 else 0) + (if (categoryId != null) 1 else 0) +
        (if (tag != null) 1 else 0) + (if (minRupees.isNotBlank() || maxRupees.isNotBlank()) 1 else 0) + (if (kind != SearchKind.ANY) 1 else 0)

/** The same words, with every filter taken off. */
internal fun SearchInput.withoutFilters(): SearchInput = SearchInput(text = text)

/** The sheet's name for a kind (its Kind row); null for every kind. */
internal fun kindName(kind: SearchKind): String? = when (kind) {
    SearchKind.ANY -> null
    SearchKind.EXPENSE -> "Expenses"
    SearchKind.INCOME -> "Income"
    SearchKind.TRANSFER -> "Transfers"
    SearchKind.REFUND -> "Refunds"
}

/** The sheet's button: "Show 1 entry", "Show 42 entries". */
private fun showEntries(n: Long) = if (n == 1L) "Show 1 entry" else "Show $n entries"

/** "₹100 – ₹250", "From ₹100" or "Up to ₹250", for the chip of an amount filter. */
internal fun amountFilterLabel(min: String, max: String): String {
    val a = min.trim(); val b = max.trim()
    return when {
        a.isNotEmpty() && b.isNotEmpty() -> "₹$a – ₹$b"
        a.isNotEmpty() -> "From ₹$a"
        else -> "Up to ₹$b"
    }
}

/**
 * The Filters button beside the search box (board Activity): a 48 dp square with the sliders and, while filters are on, their number in an accent badge. A screen reader hears "Filters, 2 active"
 * (the badge is not read a second time).
 */
@Composable
internal fun FiltersButton(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val description = if (count == 0) "Filters" else "Filters, $count active"
    val colors = MaterialTheme.colorScheme
    Box(modifier) {
        Box(
            Modifier.size(48.dp).clip(Radius.S).background(colors.surfaceContainerLow).border(BorderStroke(1.dp, colors.outlineVariant), Radius.S)
                .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = description }.testTag("search_filters_button"),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.Tune, contentDescription = null, tint = colors.onSurface, modifier = Modifier.size(20.dp)) }
        if (count > 0) Badge(Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-5).dp).clearAndSetSemantics { testTag = "search_filters_badge" }, containerColor = colors.primary, contentColor = colors.onPrimary) { Text(count.toString()) }
    }
}

/** One choice of a group in the sheet (board Filters): the row's pill, on (the accent) when it is the one chosen, read as selected. */
@Composable
private fun ChoiceChip(label: String, selected: Boolean, tag: String, onClick: () -> Unit) = StripChip(label, selected, tag, onClick = onClick)

/** How many categories and tags the sheet shows as chips before "More…". */
private const val QUICK_CHOICES = 5

/** One group's chips, wrapping onto as many lines as they need (board Filters: 8 dp apart). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipLines(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) { content() }
}

/** "More…" at the end of a group: the full list, as before the sheet had chips ([tag] is the list's button, `search_category` or `search_tag`). */
@Composable
private fun MoreChip(tag: String, spoken: String, content: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        StripChip("More…", false, tag, spoken, menu = true) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) { content { open = false } }
    }
}

/**
 * One chip of the row under the box (board Activity): a 36 dp pill drawn inside a 48 dp touch target. On, it has the accent's line, its soft fill and its colour; off, the plain line on the card colour.
 * [menu] adds the drop-down arrow (a tap opens a list), [removable] a cross (a tap takes the filter off); a chip with neither is a switch, read as selected or not. [spoken] is what a screen reader
 * says; the node carries [label] as its text and [tag], so a test finds it by what it shows.
 */
@Composable
private fun StripChip(label: String, on: Boolean, tag: String, spoken: String = label, menu: Boolean = false, removable: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val ink = if (on) colors.primary else colors.onSurface
    val switch = !menu && !removable
    Box(
        Modifier.heightIn(min = 48.dp).clip(Radius.Full).clickable(role = if (menu) Role.DropdownList else Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                role = if (menu) Role.DropdownList else Role.Button; contentDescription = spoken; text = AnnotatedString(label); testTag = tag
                if (switch) selected = on
                onClick { onClick(); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.heightIn(min = 36.dp).background(if (on) colors.primaryContainer else colors.surfaceContainerLow, Radius.Full).border(BorderStroke(1.dp, if (on) colors.primary else colors.outlineVariant), Radius.Full)
                .padding(start = 12.dp, end = if (switch) 12.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1)
            if (menu) DropArrow(ink, Modifier.size(20.dp))
            if (removable) Icon(Icons.Outlined.Close, contentDescription = null, tint = ink, modifier = Modifier.padding(start = 4.dp).size(16.dp))
        }
    }
}

private val MONTHS = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")

/** The first and last day (days since 1970-01-01) of the calendar month [monthsBack] months before [today]'s. */
internal fun monthDays(today: LocalDate, monthsBack: Int = 0): Pair<Long, Long> {
    val first = LocalDate(today.year, today.month, 1).minus(monthsBack, DateTimeUnit.MONTH)
    return first.toEpochDays() to first.plus(1, DateTimeUnit.MONTH).toEpochDays() - 1
}

/** "December" for a month of this year, "December 2025" for another year's. */
private fun monthName(firstDay: Long, today: LocalDate): String {
    val d = LocalDate.fromEpochDays(firstDay)
    return MONTHS[d.month.ordinal] + if (d.year != today.year) " ${d.year}" else ""
}

/** What the dates chip says for [input]: a calendar month by its name, a period by its name, chosen days by [SearchDates.summary], and "All time" when the dates are open. */
internal fun datesLabel(input: SearchInput, today: LocalDate): String {
    val from = input.fromDay; val to = input.toDay
    if (from != null || to != null) {
        if (from != null && to != null) { val d = LocalDate.fromEpochDays(from); if (d.day == 1 && monthDays(d).second == to) return monthName(from, today) }
        return SearchDates.summary(from, to).orEmpty()
    }
    return when (input.range) {
        SearchRange.ANY -> "All time"
        SearchRange.LAST_30_DAYS -> "Last 30 days"
        SearchRange.THIS_PERIOD -> "This period"
        SearchRange.THIS_YEAR -> "This year"
    }
}

/**
 * THE row under the box (board Activity): the dates (a calendar month by its name, "December ▾": this month, the five before it, this period, this year, all time, or other dates in Filters), the account
 * ("All accounts ▾"), the other filters that are on (category, tag, amounts: a cross takes each off), Expenses, Income, and the trip under way ([trip]: its name and tag), which shows only its tag's entries.
 * The row scrolls sideways and fades at an edge with more behind it; from 140% text it wraps instead.
 */
@Composable
internal fun FilterStrip(
    input: SearchInput, categories: List<CategoryUi>, accounts: List<AccountUi>, onEdit: (SearchInput) -> Unit, modifier: Modifier = Modifier,
    trip: Pair<String, String>? = null, onMoreDates: () -> Unit = {},
    /** Dates chosen from the dates chip's list: the person's own choice (even the month already shown), so they stay when words are typed. */
    onDates: (SearchInput) -> Unit = onEdit,
) {
    val today = remember { app.expenses.todayLocal() }
    val onExpense = input.kind == SearchKind.EXPENSE
    val onIncome = input.kind == SearchKind.INCOME
    val amount = if (input.minRupees.isNotBlank() || input.maxRupees.isNotBlank()) amountFilterLabel(input.minRupees, input.maxRupees) else null
    val onTrip = trip != null && input.tag != null && input.tag.equals(trip.second, ignoreCase = true)
    val chips: @Composable () -> Unit = {
        DatesChip(input, today, onDates, onMoreDates)
        if (accounts.size > 1 || input.accountId != null) AccountChip(input, accounts, onEdit)
        input.categoryId?.let { id ->
            val name = categories.firstOrNull { it.id == id }?.let { displayName(categories, it) } ?: "Category"
            StripChip(name, true, "search_active_chip_category", "Remove filter: category $name", removable = true) { onEdit(input.copy(categoryId = null)) }
        }
        if (!onTrip) input.tag?.let { t -> StripChip("Tag: $t", true, "search_active_chip_tag", "Remove filter: tag $t", removable = true) { onEdit(input.copy(tag = null)) } }
        amount?.let { l -> StripChip(l, true, "search_active_chip_amount", "Remove filter: amount $l", removable = true) { onEdit(input.copy(minRupees = "", maxRupees = "")) } }
        // Transfers and Refunds are chosen in the sheet (Slice 143): shown here as a chip that takes them off, as a category is
        if (input.kind == SearchKind.TRANSFER || input.kind == SearchKind.REFUND) kindName(input.kind)?.let { k -> StripChip(k, true, "search_active_chip_kind", "Remove filter: $k", removable = true) { onEdit(input.copy(kind = SearchKind.ANY)) } }
        StripChip("Expenses", onExpense, "search_kind_expense") { onEdit(input.copy(kind = if (onExpense) SearchKind.ANY else SearchKind.EXPENSE)) }
        StripChip("Income", onIncome, "search_kind_income") { onEdit(input.copy(kind = if (onIncome) SearchKind.ANY else SearchKind.INCOME)) }
        if (trip != null) StripChip(trip.first, onTrip, "search_chip_trip", "Trip: ${trip.first}") { onEdit(input.copy(tag = if (onTrip) null else trip.second)) }
    }
    // from 140% text the chips wrap onto a second line instead of scrolling sideways with the third one cut off ("Inc"); at normal sizes the row scrolls and fades as before
    if (LocalDensity.current.fontScale >= 1.4f) androidx.compose.foundation.layout.FlowRow(modifier.padding(horizontal = 16.dp).testTag("search_active_chips"), horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
    else ChipRow(modifier.testTag("search_active_chips"), resetKey = input.filterCount()) { chips() }
}

/** The dates chip and its list. A month is its first and last day, so a saved search keeps that month; "This period" (the budget's) and "This year" are the panel's periods. */
@Composable
private fun DatesChip(input: SearchInput, today: LocalDate, onEdit: (SearchInput) -> Unit, onMoreDates: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = datesLabel(input, today)
    val on = input.range != SearchRange.ANY || input.fromDay != null || input.toDay != null
    Box {
        StripChip(label, on, "search_chip_month", "Dates: $label", menu = true) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            @Composable
            fun Item(text: String, chosen: Boolean, tag: String, go: () -> Unit) = DropdownMenuItem(
                text = { Text(text) }, onClick = { open = false; go() }, modifier = Modifier.testTag(tag),
                trailingIcon = if (chosen) ({ Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }) else null,
            )
            val noDays = input.fromDay == null && input.toDay == null
            for (back in 0..5) {
                val (from, to) = monthDays(today, back)
                Item(if (back == 0) "This month" else monthName(from, today), input.fromDay == from && input.toDay == to, "search_month_$back") { onEdit(input.copy(range = SearchRange.ANY, fromDay = from, toDay = to)) }
            }
            Item("This period", noDays && input.range == SearchRange.THIS_PERIOD, "search_range_THIS_PERIOD") { onEdit(input.copy(range = SearchRange.THIS_PERIOD, fromDay = null, toDay = null)) }
            Item("This year", noDays && input.range == SearchRange.THIS_YEAR, "search_month_year") { onEdit(input.copy(range = SearchRange.THIS_YEAR, fromDay = null, toDay = null)) }
            Item("All time", !on, "search_month_all") { onEdit(input.copy(range = SearchRange.ANY, fromDay = null, toDay = null)) }
            Item("Other dates…", false, "search_month_more", onMoreDates)
        }
    }
}

/** The account chip ("All accounts ▾", or the one searched in) and its list. */
@Composable
private fun AccountChip(input: SearchInput, accounts: List<AccountUi>, onEdit: (SearchInput) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val name = input.accountId?.let { id -> accounts.firstOrNull { it.id == id }?.name ?: "Account" }
    Box {
        StripChip(name ?: "All accounts", name != null, "search_chip_account", "Account: ${name ?: "all accounts"}", menu = true) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("All accounts") }, onClick = { open = false; onEdit(input.copy(accountId = null)) }, modifier = Modifier.testTag("search_chip_account_any"),
                trailingIcon = if (input.accountId == null) ({ Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }) else null,
            )
            accounts.forEach { a ->
                DropdownMenuItem(
                    text = { Text(a.name) }, onClick = { open = false; onEdit(input.copy(accountId = a.id)) }, modifier = Modifier.testTag("search_chip_account_${a.name}"),
                    leadingIcon = { AccountGlyph(a.type) },
                    trailingIcon = if (input.accountId == a.id) ({ Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }) else null,
                )
            }
        }
    }
}

/** One end of the chosen days: a button showing the day (or "From"/"To" while open) that opens the picker, and a way to clear it. */
@Composable
private fun DayField(label: String, day: Long?, onPick: () -> Unit, onClear: () -> Unit, tag: String) {
    // the day and its cross are one unit of the wrapping row: at 200% text the cross stayed behind on a line of its own (Slice 143 pictures)
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = onPick, modifier = Modifier.weight(1f, fill = false).heightIn(min = 48.dp).testTag(tag)) {
            Text(if (day == null) "$label date" else "$label ${SearchDates.summary(day, day)}")
        }
        if (day != null) IconButton(onClick = onClear, modifier = Modifier.testTag(tag + "_clear")) { Icon(Icons.Outlined.Close, contentDescription = "Clear the $label date") }
    }
}

@Composable
private fun PanelSection(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { heading() })
        content()
    }
}

/**
 * The Filters sheet (board Filters, Slice 143): over the page (not a window, so the keyboard and taps behave as on the page), from the bottom. On a two-pane window the page is the list pane (340 to
 * 480 dp wide), so the sheet covers only that pane and the entry open beside it stays in sight.
 * One chip row each for Dates, Kind, Account, Category and Tag (the long lists of categories and tags end in "More…", the full list), the amounts, "Save this search", and one button that says how many
 * entries the search shows ("Show 42 entries", from Activity's totals). [input] is the search as it is now; every change goes to [onEdit] (`typing`: an amount is being typed, keep the keyboard) and the
 * search runs at once. Back, the cross, the dimmed page and the button all close it, keeping what is chosen; Clear all takes every filter off (the words stay). There is no Reset (owner decision 7).
 *
 * It arrives and leaves with motion: the dimming fades and the sheet slides up 24 dp while fading in, 220 ms easing out; on the way out both take 150 ms easing in. Under Reduce motion they are the
 * short cross-fade. It is shown inside an [androidx.compose.animation.AnimatedVisibility], which keeps it composed until the exit has finished.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AnimatedVisibilityScope.FiltersPanel(
    input: SearchInput, state: SearchUi, dateProblem: String?, canSave: Boolean,
    categories: List<CategoryUi>, tags: List<String>, accounts: List<AccountUi>, saved: List<SavedSearchUi>,
    onEdit: (SearchInput, Boolean) -> Unit, onSave: () -> Unit,
    onPickDay: (String) -> Unit, onDone: () -> Unit, onClose: () -> Unit,
) {
    val count = input.filterCount()
    val today = remember { app.expenses.todayLocal() }
    val label = when {
        state.searching -> "Searching…"
        dateProblem != null || state.problem != null || !state.hasConditions -> "Show entries"
        // the totals' count (everything found, not the 100 listed); too many to count: "100+"; still counting: the list's own number when it holds everything
        state.sums != null -> showEntries(state.sums.count)
        state.sumsSkipped -> "Show 100+ entries"
        !state.truncated -> showEntries(state.results.size.toLong())
        else -> "Show entries"
    }
    fun edit(i: SearchInput) = onEdit(i, false)
    val reduce = LocalReduceMotion.current
    val rise = with(LocalDensity.current) { 24.dp.roundToPx() }
    BoxWithConstraints(Modifier.fillMaxSize().semantics { paneTitle = "Filters"; isTraversalGroup = true }) {
        Box(
            Modifier.fillMaxSize().animateEnterExit(enter = fadeIn(tween(if (reduce) Motion.REDUCED_MS else Motion.SHEET_IN, easing = Motion.EaseOut)), exit = fadeOut(tween(if (reduce) Motion.REDUCED_MS else Motion.CHIP, easing = Motion.EaseIn)))
                .background(Sheet.Scrim).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close filters", onClick = onClose).testTag("filters_scrim"),
        )
        val place = Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = maxHeight * 0.9f).animateEnterExit(
            enter = if (reduce) fadeIn(tween(Motion.REDUCED_MS)) else slideInVertically(tween(Motion.SHEET_IN, easing = Motion.EaseOut)) { rise } + fadeIn(tween(Motion.SHEET_IN, easing = Motion.EaseOut)),
            exit = if (reduce) fadeOut(tween(Motion.REDUCED_MS)) else slideOutVertically(tween(Motion.CHIP, easing = Motion.EaseIn)) { rise } + fadeOut(tween(Motion.CHIP, easing = Motion.EaseIn)),
        )
        Surface(
            place.pointerInput(Unit) { detectTapGestures { } }.testTag("filters_panel"),
            shape = Radius.SheetTop,
            color = MaterialTheme.colorScheme.surface, tonalElevation = Elevation.Chrome, shadowElevation = 12.dp,
        ) {
            Column(Modifier.fillMaxWidth()) {
                SheetHandle()
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Filters", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
                    TextButton(onClick = { edit(input.withoutFilters()) }, enabled = count > 0, modifier = Modifier.heightIn(min = 48.dp).testTag("filters_clear")) { Text("Clear all") }
                    IconButton(onClick = onClose, modifier = Modifier.testTag("filters_close")) { Icon(Icons.Outlined.Close, contentDescription = "Close filters") }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    PanelSection("Dates") {
                        val noDays = input.fromDay == null && input.toDay == null
                        ChipLines {
                            val (m0, m1) = monthDays(today, 0); val (l0, l1) = monthDays(today, 1)
                            ChoiceChip("This month", input.fromDay == m0 && input.toDay == m1, "filters_dates_month") { edit(if (input.fromDay == m0 && input.toDay == m1) input.copy(fromDay = null, toDay = null) else input.copy(range = SearchRange.ANY, fromDay = m0, toDay = m1)) }
                            ChoiceChip("Last month", input.fromDay == l0 && input.toDay == l1, "filters_dates_last_month") { edit(if (input.fromDay == l0 && input.toDay == l1) input.copy(fromDay = null, toDay = null) else input.copy(range = SearchRange.ANY, fromDay = l0, toDay = l1)) }
                            listOf(Triple(SearchRange.THIS_PERIOD, "This period", "filters_range_THIS_PERIOD"), Triple(SearchRange.LAST_30_DAYS, "Last 30 days", "search_range_LAST_30_DAYS"), Triple(SearchRange.THIS_YEAR, "This year", "search_range_THIS_YEAR")).forEach { (r, l, tag) ->
                                ChoiceChip(l, noDays && input.range == r, tag) { edit(input.copy(range = if (noDays && input.range == r) SearchRange.ANY else r, fromDay = null, toDay = null)) }
                            }
                        }
                        // specific days: either end may be left open; the first and the last day are both included
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                            DayField("From", input.fromDay, onPick = { onPickDay("from") }, onClear = { edit(input.copy(fromDay = null)) }, tag = "search_date_from")
                            DayField("To", input.toDay, onPick = { onPickDay("to") }, onClear = { edit(input.copy(toDay = null)) }, tag = "search_date_to")
                        }
                        if (dateProblem != null) Text(dateProblem, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("search_date_problem"))
                        else SearchDates.summary(input.fromDay, input.toDay)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("search_date_summary")) }
                    }
                    PanelSection("Kind") {
                        ChipLines {
                            listOf(
                                Triple(SearchKind.ANY, "Everything", "filters_kind_any"), Triple(SearchKind.EXPENSE, "Expenses", "filters_kind_expense"), Triple(SearchKind.INCOME, "Income", "filters_kind_income"),
                                Triple(SearchKind.TRANSFER, "Transfers", "filters_kind_transfer"), Triple(SearchKind.REFUND, "Refunds", "filters_kind_refund"),
                            ).forEach { (k, l, tag) -> ChoiceChip(l, input.kind == k, tag) { edit(input.copy(kind = k)) } }
                        }
                    }
                    // one account (what was paid from it and what was moved into it), or any
                    if (accounts.size > 1 || input.accountId != null) PanelSection("Account") {
                        ChipLines {
                            ChoiceChip("Any account", input.accountId == null, "search_account_any") { edit(input.copy(accountId = null)) }
                            accounts.forEach { a -> ChoiceChip(a.name, input.accountId == a.id, "search_account_${a.name}") { edit(input.copy(accountId = if (input.accountId == a.id) null else a.id)) } }
                        }
                    }
                    PanelSection("Category") {
                        // the most used top-level categories (and the chosen one) as chips; "More…" is the full list, with the subcategories (the tags `search_category`/`search_cat_*` as before)
                        val shown = remember(categories, input.categoryId) {
                            val top = categories.filter { it.parentId == null && !it.hidden }.sortedByDescending { it.uses }.take(QUICK_CHOICES)
                            top + categories.filter { it.id == input.categoryId && it !in top }
                        }
                        ChipLines {
                            ChoiceChip("Any category", input.categoryId == null, "filters_cat_any") { edit(input.copy(categoryId = null)) }
                            shown.forEach { c -> ChoiceChip(displayName(categories, c), input.categoryId == c.id, "filters_cat_${c.id}") { edit(input.copy(categoryId = if (input.categoryId == c.id) null else c.id)) } }
                            MoreChip("search_category", "More categories") { close ->
                                DropdownMenuItem(text = { Text("Any category") }, onClick = { close(); edit(input.copy(categoryId = null)) }, modifier = Modifier.testTag("search_cat_any"))
                                categories.forEach { c -> DropdownMenuItem(text = { Text(displayName(categories, c)) }, onClick = { close(); edit(input.copy(categoryId = c.id)) }, modifier = Modifier.testTag("search_cat_${c.id}")) }
                            }
                        }
                    }
                    if (tags.isNotEmpty() || input.tag != null) PanelSection("Tag") {
                        val shown = remember(tags, input.tag) { tags.take(QUICK_CHOICES) + listOfNotNull(input.tag?.takeIf { t -> tags.take(QUICK_CHOICES).none { it.equals(t, ignoreCase = true) } }) }
                        ChipLines {
                            ChoiceChip("Any tag", input.tag == null, "filters_tag_any") { edit(input.copy(tag = null)) }
                            shown.forEach { t -> ChoiceChip(t, input.tag.equals(t, ignoreCase = true), "filters_tag_$t") { edit(input.copy(tag = if (input.tag.equals(t, ignoreCase = true)) null else t)) } }
                            MoreChip("search_tag", "More tags") { close ->
                                DropdownMenuItem(text = { Text("Any tag") }, onClick = { close(); edit(input.copy(tag = null)) }, modifier = Modifier.testTag("search_tag_any"))
                                tags.forEach { t -> DropdownMenuItem(text = { Text(t) }, onClick = { close(); edit(input.copy(tag = t)) }, modifier = Modifier.testTag("search_tag_$t")) }
                            }
                        }
                    }
                    PanelSection("Amount") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = input.minRupees, onValueChange = { v -> if (v.all { it.isDigit() || it == '.' }) onEdit(input.copy(minRupees = v), true) }, label = { Text("From ₹") }, singleLine = true, shape = Radius.S, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { onDone() }), modifier = Modifier.weight(1f).testTag("search_min"))
                            OutlinedTextField(value = input.maxRupees, onValueChange = { v -> if (v.all { it.isDigit() || it == '.' }) onEdit(input.copy(maxRupees = v), true) }, label = { Text("To ₹") }, singleLine = true, shape = Radius.S, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { onDone() }), modifier = Modifier.weight(1f).testTag("search_max"))
                        }
                        state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("filters_problem")) }
                    }
                    // owner decision 6: "Save this search" stays a button with its name dialog. The saved searches themselves are under the search box while it has the cursor (Slice 144); here a
                    // line says when the search shown is one of them, so a save is seen to have worked
                    val keptAs = saved.filter { it.input == input.copy(text = input.text.trim()) }
                    if (keptAs.isNotEmpty() || canSave) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (canSave) OutlinedButton(onClick = onSave, modifier = Modifier.heightIn(min = 48.dp).testTag("save_search")) {
                            Icon(Icons.Outlined.StarBorder, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Save this search", modifier = Modifier.padding(start = 8.dp))
                        }
                        keptAs.forEach { s ->
                            Row(Modifier.testTag("filters_saved_${s.name}"), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Star, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Text("Saved as \u201C${s.name}\u201D. Saved searches are under the search box.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
                // the one button: closes the sheet and says how many entries the search now shows (all of them, from the totals; the list itself stops at 100)
                Button(onClick = onClose, shape = Radius.M, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).heightIn(min = 54.dp).testTag("filters_apply")) { Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("filters_count")) }
            }
        }
    }
}
