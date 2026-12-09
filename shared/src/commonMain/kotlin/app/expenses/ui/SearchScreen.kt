package app.expenses.ui

import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.TrendingDown
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.rememberDatePickerState
import app.expenses.core.domain.SearchDates
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.expenses.CategoryUi
import app.expenses.core.domain.formatted
import app.expenses.RowUi
import app.expenses.SearchInput
import app.expenses.SearchKind
import app.expenses.SearchRange
import app.expenses.SearchUi
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.withStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    tabBar: @Composable () -> Unit = {},
    state: SearchUi,
    categories: List<CategoryUi>,
    onChange: (SearchInput) -> Unit,
    /** Leaves the page, from its back arrow. Null on the tab (a tab has no back arrow: the bar and the phone's Back leave it); set when it was opened from an account, a trip or an entry. */
    onBack: (() -> Unit)?,
    onOpen: (RowUi) -> Unit,
    accounts: List<app.expenses.AccountUi>,
    onBulkCategory: (List<String>, String) -> Unit,
    onBulkAccount: (List<String>, String) -> Unit,
    onBulkDelete: (List<String>) -> Unit,
    onBulkTransfer: ((List<String>, String) -> Unit)? = null,
    tags: List<String>,
    onBulkAddTag: (List<String>, String) -> Unit,
    onBulkRemoveTag: (List<String>, String) -> Unit,
    onUndo: (app.expenses.UndoUi) -> Unit,
    saved: List<app.expenses.SavedSearchUi>,
    onSaveSearch: (String, SearchInput, (String?) -> Unit) -> Unit,
    onDeleteSaved: (String) -> Unit,
    recent: List<String> = emptyList(),
    onRemember: (String) -> Unit = {},
    onForgetRecent: (String) -> Unit = {},
    onClearRecent: () -> Unit = {},
    /** An account to search inside from the start (Home's "Search this account"); the person may change it. */
    initialAccountId: String? = null,
    /** A tag and days to search with from the start (a trip's "See all entries"); the person may change them. */
    initialTag: String? = null,
    initialFromDay: Long? = null,
    initialToDay: Long? = null,
    /** Words Activity starts with (an entry's "See all"; the box then shows them and the results are already of this year's expenses): the cursor is not put in the box. */
    initialText: String? = null,
    /**
     * What the person has typed and chosen here (the words, the filters, the entries ticked, whether the Filters panel is open, the scroll position). Kept by the caller, outside the screen, so that
     * a window that changes size (a foldable folded or unfolded: the open entry then goes beside the results or over them) takes the screen down and brings it back as it was. By default
     * the screen keeps its own, saved with the page.
     */
    fields: SearchFields = rememberSaveable(saver = SearchFields.Saver) { SearchFields(initialAccountId, initialTag, initialFromDay, initialToDay) },
    /** The box takes the focus when this changes while the page is showing (Ctrl+F from a hardware keyboard while Search is already open). */
    focusTick: Int = 0,
    /** The search the page starts with (this month, from the tab; or what was restored): run at once, without the wait for more typing. */
    onStart: (SearchInput) -> Unit = onChange,
    /** The trip under way, as its name and tag (a chip shows its entries), or null. From what Home already has: no query. */
    trip: Pair<String, String>? = null,
) {
    var savingName by rememberSaveable { mutableStateOf<String?>(null) }
    var savingProblem by remember { mutableStateOf<String?>(null) }
    var deletingSaved by remember { mutableStateOf<app.expenses.SavedSearchUi?>(null) }
    var selected by fields.selected
    // the Filters panel (SearchFilters.kt) is open
    var filtersOpen by fields.filtersOpen
    // registered only while they apply: a back handler is called in the order its owner was first composed, not by what is enabled, so one registered at the start would sit under the entry open beside the results
    // (two panes) and Back would close that entry before the selection or the Filters panel
    if (selected.isNotEmpty()) PlatformBackHandler(enabled = true) { selected = emptyList() }
    val focusManager = LocalFocusManager.current
    // measurement builds only (see Platform.trace): when the page is first composed, when anything the search is made of changes, and when results are shown
    val platform = LocalPlatform.current
    LaunchedEffect(Unit) { platform.trace("search: composed") }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val feel = rememberFeel()
    // Done on the keyboard, choosing entries and scrolling the results all put the keyboard away, so the results can be seen
    val dismissKeyboard = { focusManager.clearFocus(); keyboard?.hide() }
    var text by fields.text
    val hideOnScroll = remember(keyboard) {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset { if (available.y != 0f) { keyboard?.hide(); focusManager.clearFocus() }; return androidx.compose.ui.geometry.Offset.Zero }
        }
    }
    // whatever made the results change (an Undo, a bulk change, a refresh), a selection never holds an entry that is not listed
    LaunchedEffect(state.results) {
        if (state.results.isNotEmpty()) platform.trace("search: results")
        if (selected.isNotEmpty()) { val listed = state.results.mapTo(HashSet()) { it.id }; if (selected.any { it !in listed }) selected = selected.filter { it in listed } }
    }
    // choosing entries is done with the keyboard out of the way
    LaunchedEffect(selected.isNotEmpty()) { if (selected.isNotEmpty()) { keyboard?.hide(); focusManager.clearFocus(); filtersOpen = false } }
    if (filtersOpen) PlatformBackHandler(enabled = true) { filtersOpen = false }
    // whatever made the results change (an Undo, a bulk change, a refresh), a selection never holds an entry that is not listed
    var min by fields.min
    var max by fields.max
    var categoryId by fields.categoryId
    var kind by fields.kind
    var range by fields.range
    var tag by fields.tag
    // chosen days (since 1970-01-01, both included, either may be open) and the one account searched in
    var fromDay by fields.fromDay
    var toDay by fields.toDay
    var accountId by fields.accountId
    var pickingDay by rememberSaveable { mutableStateOf<String?>(null) }
    val dateProblem = SearchDates.problem(fromDay, toDay)
    val focus = remember { FocusRequester() }
    // the box has the cursor: its saved and recent searches show under it (Slice 144); kept in [fields], so a fold or a rotation puts the cursor back where it was
    var boxFocused by fields.boxFocused
    val refocus = remember { boxFocused }
    val fieldsEmpty = text.isEmpty() && min.isEmpty() && max.isEmpty() && categoryId == null && kind == SearchKind.ANY && range == SearchRange.ANY && tag == null && fromDay == null && toDay == null && accountId == null
    // Activity from the tab opens on this month's list, which is what is wanted, not the keyboard over it; with nothing chosen at all (the start page) the cursor is put in the box. Opened from an account
    // the list of that account is already there to read, and a keyboard over it hid more than half of it: the box is one tap away. Coming back from an entry opened out of the results is the same.
    val windowInfo = androidx.compose.ui.platform.LocalWindowInfo.current
    // Back put the card away (see the box below)
    var cardAway by remember { mutableStateOf(false) }
    val wantsCursor = refocus || (initialAccountId == null && initialTag == null && initialText == null && !state.hasConditions && fieldsEmpty)
    val firstTick = remember { focusTick }
    LaunchedEffect(focusTick) { if (focusTick != firstTick) focus.requestFocus() }
    /** [typing]: the change is the text or an amount being typed, so the keyboard stays; any other change (a chip, a day, a saved search) is the person looking at results, so the keyboard goes. */
    fun changed(t: String = text, lo: String = min, hi: String = max, c: String? = categoryId, k: SearchKind = kind, r: SearchRange = range, g: String? = tag, fd: Long? = fromDay, td: Long? = toDay, ac: String? = accountId, typing: Boolean = false) {
        if (!typing) dismissKeyboard()
        // The month the tab opened on was not the person's choice (Slice 142 follow-up): words typed search every date (the chip says "All time") and clearing them brings the month back. Dates the person
        // changes themselves (a chip, Filters, a saved search, clearing everything) are theirs from then on.
        var from = fd; var to = td
        if (fields.autoMonth.value) {
            val month = monthDays(app.expenses.todayLocal())
            when {
                fd != fromDay || td != toDay || r != range -> fields.autoMonth.value = false
                t.isNotBlank() && fromDay == month.first && toDay == month.second -> { from = null; to = null }
                t.isBlank() && fromDay == null && toDay == null -> { from = month.first; to = month.second }
            }
        }
        if (t != text || lo != min || hi != max || c != categoryId || k != kind || r != range || g != tag || from != fromDay || to != toDay || ac != accountId) platform.trace("search: input")
        selected = emptyList() // the results are about to be different: a selection made on the old ones would be of entries no longer listed
        text = t; min = lo; max = hi; categoryId = c; kind = k; range = r; tag = g; fromDay = from; toDay = to; accountId = ac
        onChange(SearchInput(t, lo, hi, c, k, r, g, from, to, ac))
    }
    fun changedAll(i: SearchInput) = changed(t = i.text, lo = i.minRupees, hi = i.maxRupees, c = i.categoryId, k = i.kind, r = i.range, g = i.tag, fd = i.fromDay, td = i.toDay, ac = i.accountId)
    // The screen may be re-created (rotation, back from an entry, a fold) with its inputs restored: search again only when the view model has lost the results (the process was recreated), so a result list that is
    // still held is not blanked and the "Searching…" line does not flash. A search the page starts with (this month, from the tab) runs at once, without the wait for more typing.
    LaunchedEffect(Unit) { if (!state.hasConditions && !fieldsEmpty) onStart(SearchInput(text, min, max, categoryId, kind, range, tag, fromDay, toDay, accountId)) }

    pickingDay?.let { which ->
        // the date picker counts days as UTC midnights
        val picker = rememberDatePickerState(initialSelectedDateMillis = (if (which == "from") fromDay else toDay)?.times(86_400_000L))
        DatePickerDialog(
            onDismissRequest = { pickingDay = null },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { ms -> val d = ms.floorDiv(86_400_000L); if (which == "from") changed(r = SearchRange.ANY, fd = d) else changed(r = SearchRange.ANY, td = d) }
                    pickingDay = null
                }, modifier = Modifier.testTag("search_date_ok")) { Text("Done") }
            },
            dismissButton = { TextButton(onClick = { pickingDay = null }) { Text("Cancel") } },
        ) { DatePicker(state = picker) }
    }

    savingName?.let { n ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { savingName = null; savingProblem = null }, title = { Text("Save this search") },
            text = {
                Column {
                    OutlinedTextField(n, { savingName = it; savingProblem = null }, label = { Text("Name") }, singleLine = true, modifier = Modifier.testTag("saved_name"))
                    savingProblem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("saved_problem")) }
                }
            },
            confirmButton = { TextButton(onClick = { onSaveSearch(n, SearchInput(text, min, max, categoryId, kind, range, tag, fromDay, toDay, accountId)) { p -> if (p == null) { savingName = null; savingProblem = null } else savingProblem = p } }, modifier = Modifier.testTag("saved_ok")) { Text("Save") } },
            dismissButton = { TextButton(onClick = { savingName = null; savingProblem = null }) { Text("Cancel") } },
        )
    }
    deletingSaved?.let { d ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deletingSaved = null }, title = { Text("Remove \"${d.name}\"?") }, text = { Text("Only the saved search goes. No entries are touched.") },
            confirmButton = { TextButton(onClick = { onDeleteSaved(d.id); deletingSaved = null }, modifier = Modifier.testTag("saved_delete_ok")) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { deletingSaved = null }) { Text("Keep") } },
        )
    }
    val input = SearchInput(text, min, max, categoryId, kind, range, tag, fromDay, toDay, accountId)
    val rows = state.results
    val showResults = dateProblem == null && state.problem == null && state.hasConditions && !state.searching && rows.isNotEmpty()
    val listedIds = remember(rows) { rows.map { it.id } }
    val allSelected = listedIds.isNotEmpty() && selected.size >= listedIds.size && selected.toHashSet().containsAll(listedIds)
    // rows under a heading for their day, like the home list
    val listItems = remember(rows) { buildList<Any> { var last = Long.MIN_VALUE; rows.forEach { r -> if (r.day != last) { add(r.day); last = r.day }; add(r) } } }
    val listState = fields.listState
    // On a two-pane window the results are in a list pane only 340 to 480 dp wide (Search used to have up to 960 dp there): with larger text a row says what it is on two lines instead of cutting the
    // name short. A phone's one pane is as it was.
    val resultLines = if (rememberIsWide() && androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) 2 else 1
    Box(Modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier.semantics { if (filtersOpen) hideFromAccessibility() },
        bottomBar = {
            if (selected.isNotEmpty()) BulkBar(
                selected.size, categories, accounts,
                onCategory = { c -> onBulkCategory(selected, c); selected = emptyList() },
                onAccount = { a -> onBulkAccount(selected, a); selected = emptyList() },
                onAddTag = { t -> onBulkAddTag(selected, t); selected = emptyList() },
                onRemoveTag = { t -> onBulkRemoveTag(selected, t); selected = emptyList() },
                tags = tags,
                onDelete = { onBulkDelete(selected); selected = emptyList() },
                onCancel = { selected = emptyList() },
                selection = bulkSelectionOf(state.results, selected),
                onMakeTransfer = onBulkTransfer?.let { go -> { to -> go(selected, to); selected = emptyList() } },
            )
            else tabBar()
        },
        topBar = {
            if (selected.isNotEmpty()) TopAppBar(
                title = { Text("Choosing entries") },
                navigationIcon = { IconButton(onClick = { selected = emptyList() }, modifier = Modifier.testTag("search_selection_clear")) { Icon(Icons.Outlined.Close, contentDescription = "Stop choosing") } },
                // every listed entry, not only the ones composed on screen
                actions = {
                    TextButton(
                        onClick = { selected = if (allSelected) emptyList() else listedIds },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("search_select_all"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    ) { Text(if (allSelected) "Clear selection" else "Select all ${listedIds.size}") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            )
            else ActivityHeader(onBack)
        }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TipSlot("search")
            // What stays in place (it does not scroll away): the box and the Filters button, the one row of chips, and the summary line. Under them only the results move.
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SearchBox(
                    // clearing the words is to type others: the cursor goes (back) in the box, where the saved and recent searches are
                    text, onText = { cardAway = false; changed(t = it, typing = true) }, onClear = { cardAway = false; changed(t = "", typing = true); focus.requestFocus() }, onDone = { onRemember(text); dismissKeyboard() },
                    // a focus lost because the window went (a rotation, a fold, another app) is not the person leaving the box: the cursor comes back with the page
                    modifier = Modifier.weight(1f).focusRequester(focus)
                        // a touch on the box asks for the card again after Back put it away (it watches the touch, it does not take it)
                        .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial); cardAway = false } }
                        .onFocusChanged { if (it.isFocused) boxFocused = true else if (windowInfo.isWindowFocused) boxFocused = false },
                )
                FiltersButton(input.filterCount(), onClick = { dismissKeyboard(); filtersOpen = true })
            }
            // asked here, where the box is composed (the page's content is composed after the page itself, so a request made above it went to a box not yet there), and once the window has the focus
            var cursorAsked by remember { mutableStateOf(false) }
            LaunchedEffect(windowInfo.isWindowFocused) { if (windowInfo.isWindowFocused && wantsCursor && !cursorAsked) { cursorAsked = true; focus.requestFocus() } }
            // Saved and recent searches (Slice 144) are a card over what is under the box while it has the cursor and nothing is typed yet; typing (or choosing anything) shows the results again
            val suggesting = boxFocused && !cardAway && text.isEmpty() && selected.isEmpty() && !filtersOpen && (saved.isNotEmpty() || recent.isNotEmpty())
            // Back puts the card away and stays on the page; before Android 11 the box takes the focus straight back once it is cleared, so the card is put away by its own flag, not by the focus alone
            if (suggesting) PlatformBackHandler(enabled = true) { cardAway = true; keyboard?.hide(); focusManager.clearFocus(force = true) }
            Box(Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.fillMaxSize()) {
            FilterStrip(input, categories, accounts, onEdit = { changedAll(it) }, modifier = Modifier.padding(top = 4.dp), trip = trip, onMoreDates = { dismissKeyboard(); filtersOpen = true }, onDates = { fields.autoMonth.value = false; changedAll(it) })
            // a line of text, nothing to touch (Select all moved to the bar of a selection): a little space above it and the day heading's own space under it
            if (dateProblem != null || state.problem != null || state.searching || (state.hasConditions && rows.isNotEmpty())) Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).padding(horizontal = 20.dp).padding(top = 4.dp).testTag("search_summary"), verticalAlignment = Alignment.CenterVertically) {
                when {
                    dateProblem != null || state.problem != null -> Text(dateProblem ?: state.problem.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).testTag("search_problem"))
                    state.searching -> Text("Searching…", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f).testTag("search_working"))
                    // the totals of everything found (not only the 100 listed), a moment after the list
                    // too much to count (no dates, many matches): the count of the list alone, "100+" when it is cut short, and no amounts
                    state.sumsSkipped -> Text(if (state.truncated) "${rows.size}+ entries" else if (rows.size == 1) "1 entry" else "${rows.size} entries", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("search_count"))
                    else -> state.sums?.let { SummaryLine(it, Modifier.weight(1f)) }
                }
            }
            // what a bulk change just did, and its Undo
            state.notice?.let { n ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(n, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).testTag("search_notice"))
                    state.undo?.let { u -> TextButton(onClick = { onUndo(u) }, modifier = Modifier.heightIn(min = 48.dp).testTag("search_undo")) { Text("Undo") } }
                }
            }
            // the results (or, before anything is asked, the start page): the only part that scrolls; a drag puts the keyboard away
            LazyColumn(Modifier.fillMaxSize().nestedScroll(hideOnScroll).testTag("search_results"), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
                when {
                    dateProblem != null || state.problem != null -> {} // the summary line says it
                    !state.hasConditions -> item(key = "search_start", contentType = "start") {
                        SearchStart(categories = categories, onTry = { i -> changedAll(i.copy(accountId = accountId)) })
                    }
                    showResults -> {
                        itemsIndexed(listItems, key = { i, it -> if (it is RowUi) it.seq else "day$i" }, contentType = { _, it -> if (it is RowUi) "row" else "day" }) { index, item ->
                        // the day's expenses: the whole day's, from the totals (a day the list cuts short at 100 still gets its full figure), like Home's day totals
                        if (item !is RowUi) { DayHeader(item as Long, state.sums?.expenseByDay?.get(item)?.let { signedAmount(app.expenses.core.domain.Money(it, app.expenses.core.domain.BaseCurrency.current).formatted(), Flow3.OUT) }); return@itemsIndexed }
                        val row = item
                        val isSelected = row.id in selected
                        val pos = CardPos.of(first = listItems.getOrNull(index - 1) !is RowUi, last = listItems.getOrNull(index + 1) !is RowUi)
                        Row(
                            Modifier.animateItem().entryCardClip(pos).fillMaxWidth().entryCardFill(pos, isSelected)
                                // UI S9 (U-24): right-click selects, as a long press does (no haptic for a mouse); the keyboard's focus shows as a ring
                                .then(if (LocalLargeWindow.current) Modifier.focusRing(Radius.S).secondaryClick { selected = selected.toggled(row.id) } else Modifier)
                                .combinedClickable(onClick = { if (selected.isNotEmpty()) selected = selected.toggled(row.id) else { onRemember(text); dismissKeyboard(); onOpen(row) } }, onLongClick = { if (selected.isEmpty()) feel(Feel.LONG_PRESS); selected = selected.toggled(row.id) })
                                .padding(horizontal = 16.dp, vertical = rowPadding(12.dp)).testTag("result_${row.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (selected.isNotEmpty()) androidx.compose.material3.Checkbox(checked = isSelected, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
                            else if (row.unreviewed) Box(Modifier.padding(end = 14.dp)) {
                                EntryTile(row.title, row.category, row.kind)
                                UnreviewedDot(row.id, Modifier.align(Alignment.TopEnd))
                            } else EntryTile(row.title, row.category, row.kind, Modifier.padding(end = 14.dp))
                            // from 150% text the amount goes under the name (redesign rule 4, as on Home), so a long name wraps instead of being cut beside it
                            val flow = flowOf(row.kind, row.inflow)
                            val stacked = isLargeText()
                            Column(Modifier.weight(1f)) {
                                MatchText(row.title, text, style = MaterialTheme.typography.bodyLarge, maxLines = if (stacked) 3 else resultLines)
                                MatchText(row.subtitle, text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (stacked) 3 else resultLines)
                                if (stacked) SpokenAmount(row.amount, flow, Modifier.padding(top = 2.dp)) { MoneyText(signedAmount(row.amount, flow), style = NumberStyle.Row, color = amountColor(flow)) }
                            }
                            if (!stacked) SpokenAmount(row.amount, flow) { MoneyText(signedAmount(row.amount, flow), style = NumberStyle.Row, color = amountColor(flow)) }
                        }
                    }
                        // the list stops at the newest 100; the summary line counts everything
                        if (state.truncated) item(key = "search_more", contentType = "message") {
                            Text(
                                state.sums?.let { "Showing the newest ${rows.size} of ${it.count}. Narrow the search to see the others." } ?: "Showing the newest ${rows.size}. Choose dates to see the others and the totals.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp).testTag("search_more"),
                            )
                        }
                    }
                    state.searching -> {} // "Searching…" is in the summary line
                    else -> item(key = "search_empty", contentType = "message") {
                        SearchEmpty(
                            filters = input.filterCount() > 0, words = text.isNotBlank(),
                            onClearFilters = { changedAll(input.withoutFilters()) }, onClearAll = { changedAll(SearchInput()) },
                        )
                    }
                }
            }
            }
            if (suggesting) SearchSuggestions(
                saved = saved, recent = recent, onUseSaved = { i -> changedAll(i) }, onRemoveSaved = { deletingSaved = it },
                onPick = { t -> changed(t = t) }, onForget = onForgetRecent, onClearRecent = onClearRecent,
                modifier = Modifier.align(Alignment.TopCenter),
            )
            }
        }
    }
    // the panel and the dimming animate themselves (SearchFilters.kt); this only keeps them composed until the exit is over
    androidx.compose.animation.AnimatedVisibility(visible = filtersOpen, enter = androidx.compose.animation.EnterTransition.None, exit = androidx.compose.animation.ExitTransition.None) {
        FiltersPanel(
            input = input, state = state, dateProblem = dateProblem, canSave = state.hasConditions && state.problem == null,
            categories = categories, tags = tags, accounts = accounts, saved = saved,
            onEdit = { i, typing -> changed(t = i.text, lo = i.minRupees, hi = i.maxRupees, c = i.categoryId, k = i.kind, r = i.range, g = i.tag, fd = i.fromDay, td = i.toDay, ac = i.accountId, typing = typing) },
            onSave = { savingName = "" },
            onPickDay = { which -> dismissKeyboard(); pickingDay = which }, onDone = { dismissKeyboard() }, onClose = { filtersOpen = false },
        )
    }
    }
}

/**
 * A row of chips that scrolls sideways, fading out at an edge that has more chips behind it, so a chip cut off by the screen's edge is a visible hint to
 * scroll and not something that is simply missing.
 */
@Composable
internal fun ChipRow(modifier: Modifier = Modifier, resetKey: Any? = null, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val scroll = rememberScrollState()
    // back to the first chip when [resetKey] changes (a filter came or went), so what is on is in sight
    LaunchedEffect(resetKey) { if (scroll.value != 0) scroll.animateScrollTo(0) }
    val fade = 36.dp
    Row(
        modifier.fillMaxWidth()
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val w = fade.toPx()
                if (scroll.canScrollForward) drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = size.width - w, endX = size.width), blendMode = androidx.compose.ui.graphics.BlendMode.DstOut)
                if (scroll.canScrollBackward) drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = 0f, endX = w), blendMode = androidx.compose.ui.graphics.BlendMode.DstOut)
            }
            .horizontalScroll(scroll).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = content,
    )
}

/** What shows before anything is asked: the hint and a few searches to start from (the saved and recent searches are under the box while it has the cursor: [SearchSuggestions]). */
@Composable
private fun SearchStart(categories: List<CategoryUi>, onTry: (SearchInput) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Type a merchant or note, or open Filters to choose dates, an account, a category or an amount.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("search_hint"))
        Text("TRY", style = MaterialTheme.typography.labelSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
        TryCard("Expenses this period", "Everything you spent, this period", Icons.Outlined.TrendingDown, "try_expenses") { onTry(SearchInput(kind = SearchKind.EXPENSE, range = SearchRange.THIS_PERIOD)) }
        TryCard("Income this year", "Money that came in", Icons.Outlined.TrendingUp, "try_income") { onTry(SearchInput(kind = SearchKind.INCOME, range = SearchRange.THIS_YEAR)) }
        categories.firstOrNull { it.name == "Other" }?.let { c ->
            TryCard("Entries in \"Other\"", "A good place to tidy up", Icons.Outlined.Label, "try_other") { onTry(SearchInput(categoryId = c.id)) }
        }
    }
}

/**
 * Saved and recent searches (Slice 144; board Activity: "Saved and recent searches when the field is focused"): a card under the box, over the chips and the list, while the box has the cursor and nothing
 * is typed. One tap runs a saved search (press and hold removes it, with its question) or searches a recent word again; either puts the keyboard away and the card with it. Both lists are what the page
 * already holds (no query of their own). Scrolls inside itself when long (large text).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchSuggestions(
    saved: List<app.expenses.SavedSearchUi>, recent: List<String>, onUseSaved: (SearchInput) -> Unit, onRemoveSaved: (app.expenses.SavedSearchUi) -> Unit,
    onPick: (String) -> Unit, onForget: (String) -> Unit, onClearRecent: () -> Unit, modifier: Modifier = Modifier,
) {
    androidx.compose.material3.Surface(
        modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 4.dp).testTag("search_suggestions"),
        shape = Radius.M, color = MaterialTheme.colorScheme.surface, tonalElevation = Elevation.Chrome, shadowElevation = Elevation.Held,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
            if (saved.isNotEmpty()) {
                Text("SAVED SEARCHES", style = MaterialTheme.typography.labelSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() })
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    saved.forEach { s -> LongPressChip(label = s.name, onClick = { onUseSaved(s.input) }, onLongClick = { onRemoveSaved(s) }, leading = Icons.Outlined.Star, modifier = Modifier.heightIn(min = 48.dp).testTag("saved_${s.name}")) }
                }
                Text("Press and hold one to remove it.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            }
            if (recent.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("RECENT SEARCHES", style = MaterialTheme.typography.labelSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f).semantics { heading() })
                    TextButton(onClick = onClearRecent, modifier = Modifier.heightIn(min = 48.dp).testTag("recent_clear")) { Text("Clear") }
                }
                recent.forEach { r ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onPick(r) }.padding(start = 16.dp).testTag("recent_$r"), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        Text(r, maxLines = 2, modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp))
                        IconButton(onClick = { onForget(r) }, modifier = Modifier.testTag("recent_forget_$r")) { Icon(Icons.Outlined.Close, contentDescription = "Forget \"$r\"", modifier = Modifier.size(18.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TryCard(title: String, line: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tag: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().standardCard().clickable(onClick = onClick).padding(14.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).clip(Radius.S).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp)) }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
            Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
    }
}

/**
 * The "nothing found" page under a small picture: what to do next is one tap. With filters on, "Clear filters" takes them off and keeps the words; with words as well, "Clear the search" takes
 * everything off (with only words typed, that is the one button).
 */
@Composable
private fun SearchEmpty(filters: Boolean, words: Boolean, onClearFilters: () -> Unit, onClearAll: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        EmptyArt(EmptyKind.SEARCH, Modifier.padding(top = 16.dp))
        Text("No entries match", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp).testTag("search_none"))
        Text(
            if (filters) "Try fewer words, or take a filter off." else "Try fewer words or a different spelling.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(vertical = 8.dp),
        )
        if (filters) androidx.compose.material3.Button(onClick = onClearFilters, modifier = Modifier.heightIn(min = 48.dp).testTag(if (words) "search_none_clear_filters" else "search_none_clear")) { Text("Clear filters") }
        if (words && filters) TextButton(onClick = onClearAll, modifier = Modifier.heightIn(min = 48.dp).testTag("search_none_clear")) { Text("Clear the search") }
        else if (words) OutlinedButton(onClick = onClearAll, modifier = Modifier.heightIn(min = 48.dp).testTag("search_none_clear")) { Text("Clear the search") }
    }
}

/**
 * Activity's title (board Activity): "Activity" in the headline font. A tab has no back arrow; opened from an account, a trip or an entry's "See all" ([onBack] set) it has one, which goes back to
 * where it was opened from. Like every header its text stops growing at [HEADER_TEXT_SCALE].
 */
@Composable
private fun ActivityHeader(onBack: (() -> Unit)?) {
    CappedFontScale(HEADER_TEXT_SCALE) {
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(TopAppBarDefaults.windowInsets)
                .padding(start = if (onBack != null) 4.dp else 20.dp, end = 20.dp, top = if (onBack != null) 4.dp else 24.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.testTag("search_back")) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
            Text("Activity", style = MaterialTheme.typography.headlineMedium, maxLines = 1, modifier = Modifier.semantics { heading() }.testTag("search_title"))
        }
    }
}

/**
 * The search box (board Activity): 48 dp high at normal text, the card colour with the hairline (the accent's line while typing), a magnifier, "Merchant or note" while empty, and a cross that
 * clears it. Read as "Search entries". The words match the merchant and the note; amounts are found with Filters.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchBox(text: String, onText: (String) -> Unit, onClear: () -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val colors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        focusedBorderColor = MaterialTheme.colorScheme.primary, unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
    )
    androidx.compose.foundation.text.BasicTextField(
        value = text, onValueChange = onText, singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onDone() }),
        interactionSource = interaction,
        modifier = modifier.heightIn(min = 48.dp).semantics { contentDescription = "Search entries" }.testTag("search_text"),
        decorationBox = { inner ->
            OutlinedTextFieldDefaults.DecorationBox(
                value = text, innerTextField = inner, enabled = true, singleLine = true, visualTransformation = androidx.compose.ui.text.input.VisualTransformation.None, interactionSource = interaction,
                placeholder = { Text("Merchant or note", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
                trailingIcon = if (text.isNotEmpty()) ({ IconButton(onClick = onClear, modifier = Modifier.testTag("search_clear")) { Icon(Icons.Outlined.Close, contentDescription = "Clear the search") } }) else null,
                colors = colors, contentPadding = PaddingValues(vertical = 12.dp),
                container = { OutlinedTextFieldDefaults.Container(enabled = true, isError = false, interactionSource = interaction, colors = colors, shape = Radius.S, focusedBorderThickness = 2.dp, unfocusedBorderThickness = 1.dp) },
            )
        },
    )
}

/**
 * The line over the list (board Activity): "₹49,305.00 out  ₹82,000.00 in" on the left (money out in the text colour, money in in the accent; a total that is nothing is left out, so a search of
 * expenses says only what went out) and "68 entries" on the right. They are the totals of EVERYTHING the search found, however few are listed. A screen reader hears it as one sentence, and again
 * when it changes. From larger text the parts wrap rather than run off the edge.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SummaryLine(sums: app.expenses.core.storage.SearchSums, modifier: Modifier = Modifier) {
    val base = app.expenses.core.domain.BaseCurrency.current
    val out = if (sums.outMinor != 0L) app.expenses.core.domain.Money(sums.outMinor, base).formatted() else null
    val moneyIn = if (sums.inMinor != 0L) app.expenses.core.domain.Money(sums.inMinor, base).formatted() else null
    val count = if (sums.count == 1L) "1 entry" else "${sums.count} entries"
    val spoken = privately(listOfNotNull(out?.let { "$it out" }, moneyIn?.let { "$it in" }, count).joinToString(", "))
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val style = MaterialTheme.typography.bodyMedium
    @Composable
    fun Figure(amount: String, word: String, ink: Color) {
        val shown = privately(amount)
        androidx.compose.material3.Text(
            androidx.compose.ui.text.buildAnnotatedString {
                withStyle(androidx.compose.ui.text.SpanStyle(color = ink, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)) { append(shown) }
                append(" $word")
            },
            style = style, color = muted, maxLines = 1,
        )
    }
    FlowRow(
        // the tag is set inside: a modifier after clearAndSetSemantics is cleared with the rest
        modifier.clearAndSetSemantics { text = androidx.compose.ui.text.AnnotatedString(spoken); liveRegion = LiveRegionMode.Polite; testTag = "search_count" },
        horizontalArrangement = Arrangement.spacedBy(16.dp), itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        out?.let { Figure(it, "out", MaterialTheme.colorScheme.onSurface) }
        moneyIn?.let { Figure(it, "in", MaterialTheme.colorScheme.primary) }
        // pushed to the right by an empty weight; measured at its own width, so at large text it moves to its own line instead of being cut to "25"
        Spacer(Modifier.weight(1f))
        Text(count, style = style, color = muted, maxLines = 1)
    }
}
