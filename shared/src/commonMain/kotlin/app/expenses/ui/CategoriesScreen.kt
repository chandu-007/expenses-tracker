package app.expenses.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.material.icons.outlined.DragHandle
import app.expenses.core.domain.formatted
import app.expenses.core.domain.wholeAmounts
import app.expenses.core.domain.CategoryInside
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.sizeIn
import app.expenses.CategoryUi
import app.expenses.core.domain.Category
import app.expenses.core.domain.CategoryKind
import app.expenses.core.domain.CategoryRules

/** Colours offered for categories. Optional: a category without one is simply shown without a dot. */
/** The colours offered for a category: the 12 slot hues (UI S3), the first seven being the colour-blind-safe Okabe-Ito ones. "None" keeps the slot the app gives it. */
val CATEGORY_COLORS: List<Long> = app.expenses.core.domain.CategoryLook.SLOT_RGB.map { 0xFF000000L or it.toLong() }

/** The shared rules need the plain domain type; the screens carry a little extra (usage). */
internal fun List<CategoryUi>.asDomain(): List<Category> = mapIndexed { i, c -> Category(c.id, c.name, c.parentId, c.colorArgb, i, c.hidden, c.kind) }

/** How a category is named where there is little room: "Food › Cafe" for a subcategory. */
fun displayName(all: List<CategoryUi>, c: CategoryUi): String =
    c.parentId?.let { pid -> all.firstOrNull { it.id == pid }?.let { "${it.name} › ${c.name}" } } ?: c.name

@Composable
fun ColorDot(colorArgb: Long?, size: Int = 12) {
    if (colorArgb != null) Box(Modifier.size(size.dp).background(Color(colorArgb), CircleShape))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen(
    categories: List<CategoryUi>,
    onBack: () -> Unit,
    onCreate: (name: String, parentId: String?, colorArgb: Long?, kind: CategoryKind) -> Unit,
    onUpdate: (id: String, name: String, colorArgb: Long?, hidden: Boolean, parentId: String?, glyph: String?) -> Unit,
    onMove: (id: String, direction: Int) -> Unit,
    onMerge: (fromId: String, intoId: String) -> Unit,
    onDelete: (id: String) -> Unit,
    onSetKind: (id: String, kind: CategoryKind, onDone: (String?) -> Unit) -> Unit = { _, _, done -> done(null) },
    onAddSuggested: (Map<String, Set<String>>) -> Unit = {},
    /** Names the person told the app to stop offering a category for: (key, name). */
    stopped: List<Pair<String, String>> = emptyList(),
    onAskAgain: (String) -> Unit = {},
    /** True once for a ledger that had categories before they got glyphs and colours (UI S3): a line at the top says so until the person taps "Got it". */
    lookNotice: Boolean = false,
    onLookNoticeSeen: () -> Unit = {},
    /** Slice 166: each category's top payees of the last 90 days and the words under the totals, read when the page opens. */
    inside: app.expenses.CategoryInsideUi = app.expenses.CategoryInsideUi(),
) {
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var suggesting by rememberSaveable { mutableStateOf(false) }
    var incomeTab by rememberSaveable { mutableStateOf(false) }
    var reordering by rememberSaveable { mutableStateOf(false) } // decision 10: the handle and the arrows only after "Reorder"
    if (suggesting) {
        PlatformBackHandler(true) { suggesting = false }
        SuggestedCategoriesScreen(categories, onAdd = { onAddSuggested(it); suggesting = false }, onBack = { suggesting = false })
        return
    }
    val domain = categories.asDomain()

    val editedCategory = categories.firstOrNull { it.id == editing }
    if (editedCategory != null) {
        CategoryEditorScreen(
            category = editedCategory, categories = categories, domain = domain,
            onSave = { name, color, hidden, parent, glyph -> onUpdate(editedCategory.id, name, color, hidden, parent, glyph); editing = null },
            onMerge = { into -> onMerge(editedCategory.id, into); editing = null },
            onDelete = { onDelete(editedCategory.id); editing = null },
            onSetKind = { kind, done -> onSetKind(editedCategory.id, kind, done) },
            onBack = { editing = null },
        )
        return
    }

    if (creating) {
        CategoryNameDialog(
            title = "New category",
            categories = categories,
            allowParent = true,
            tabIncome = incomeTab,
            onConfirm = { name, parent -> onCreate(name, parent, null, if (incomeTab) CategoryKind.INCOME else CategoryKind.EXPENSE); creating = false },
            onDismiss = { creating = false },
        )
    }

    Scaffold(
        topBar = {
            ScreenHeader(
                "Categories", onBack, "categories_back",
                actions = {
                    HeaderTextButton(if (reordering) "Done" else "Reorder", "cat_reorder", onClick = { reordering = !reordering })
                    // the board's "+" (decision 3): the old button's words and tag
                    if (!reordering) HeaderAddButton("New category", "new_category") { creating = true }
                },
            )
        },
    ) { padding ->
        val shown = categories.filter { it.kind.serves(incomeTab) }
        val feel = rememberFeel()
        // where each row is on the screen, for a drag: read only when a finger is down (a plain map, not state)
        val bounds = remember { HashMap<String, Pair<Float, Float>>() }
        var dragging by remember { mutableStateOf<String?>(null) }
        var dragDy by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
        val currency = app.expenses.core.domain.BaseCurrency.current
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).testTag("categories_list"),
            contentPadding = PaddingValues(start = Space.L, end = Space.L, bottom = Space.XXL), verticalArrangement = Arrangement.spacedBy(Space.S),
        ) {
            item(key = "tip") { TipSlot("categories") }
            if (lookNotice) item(key = "look") {
                Row(Modifier.fillMaxWidth().testTag("look_notice").inlineCard(MaterialTheme.colorScheme.primary).padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("New look: every category now has an icon and a colour of its own. Tap a category to change them.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = onLookNoticeSeen, modifier = Modifier.heightIn(min = 48.dp).testTag("look_notice_ok")) { Text("Got it") }
                }
            }
            item(key = "tabs") {
                KindTabs(
                    incomeTab = incomeTab, onSelect = { incomeTab = it },
                    expenses = categories.count { it.kind.serves(false) }, income = categories.count { it.kind.serves(true) },
                )
            }
            item(key = "rows_${incomeTab}") {
                ListCard(tag = "categories_card") {
                    shown.forEachIndexed { at, c ->
                        if (at > 0) ListDivider()
                        val level = if (c.parentId == null) 0 else 1
                        val siblings = shown.filter { it.parentId == c.parentId }
                        val index = siblings.indexOfFirst { it.id == c.id }
                        val lifted = dragging == c.id
                        val children = shown.filter { it.parentId == c.id }.map { it.name }
                        val what = CategoryInside.line(children, inside.payees[c.id], c.uses)
                        val note = listOfNotNull("Hidden".takeIf { c.hidden }, "Expenses and income".takeIf { c.kind == CategoryKind.BOTH }, what).joinToString(" · ")
                        val total = c.spentMinor.takeIf { it > 0 && !incomeTab && !reordering }?.let { app.expenses.core.domain.Money(it, currency).formatted().wholeAmounts() }
                        Column(
                            Modifier.fillMaxWidth()
                                .onGloballyPositioned { bounds[c.id] = it.positionInRoot().y to it.size.height.toFloat() }
                                .zIndex(if (lifted) 1f else 0f)
                                .graphicsLayer { translationY = if (lifted) dragDy else 0f; shadowElevation = if (lifted) 12f else 0f }
                                .background(if (lifted) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                                .padding(start = (28 * level).dp),
                        ) {
                            ListRow(
                                c.name, note, "cat_row_${c.id}", onClick = { editing = c.id }, onClickLabel = "Change ${c.name}", chevron = false, lineTag = "cat_note_${c.id}",
                                leading = { CategoryTilePreview(c.id, c.name, c.colorArgb, c.glyph, size = 40.dp) },
                                amount = total, amountTag = "cat_total_${c.id}", amountLine = total?.let { inside.totalLabel },
                            )
                            if (reordering) Row(Modifier.fillMaxWidth().padding(end = Space.S), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                                // the handle: press and hold, then drag to another place among the same level's categories (the arrows stay: a drag is not for everyone, WCAG 2.5.7)
                                Box(
                                    Modifier.size(48.dp).testTag("drag_${c.id}").semantics { contentDescription = "Drag to move ${c.name}, or use the arrows" }
                                        .pointerInput(c.id, index, siblings.size) {
                                            var last = index
                                            fun target(): Int {
                                                val me = bounds[c.id] ?: return index
                                                val centre = me.first + me.second / 2f + dragDy
                                                var best = index; var bestD = Float.MAX_VALUE
                                                siblings.forEachIndexed { i, sib -> bounds[sib.id]?.let { (top, h) -> val d = kotlin.math.abs(top + h / 2f - centre); if (d < bestD) { bestD = d; best = i } } }
                                                return best
                                            }
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = { dragging = c.id; dragDy = 0f; last = index; feel(Feel.LONG_PRESS) },
                                                onDrag = { change, amount -> change.consume(); dragDy += amount.y; val t = target(); if (t != last) { last = t; feel(Feel.STEP) } },
                                                onDragEnd = { val steps = target() - index; dragging = null; dragDy = 0f; repeat(kotlin.math.abs(steps)) { onMove(c.id, if (steps < 0) -1 else 1) } },
                                                onDragCancel = { dragging = null; dragDy = 0f },
                                            )
                                        },
                                    contentAlignment = Alignment.Center,
                                ) { Icon(Icons.Outlined.DragHandle, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                                TextButton(onClick = { onMove(c.id, -1) }, enabled = index > 0, contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("up_${c.id}").semantics { contentDescription = "Move ${c.name} up" }) { Text("▲") }
                                TextButton(onClick = { onMove(c.id, 1) }, enabled = index < siblings.lastIndex, contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("down_${c.id}").semantics { contentDescription = "Move ${c.name} down" }) { Text("▼") }
                            }
                        }
                    }
                }
            }
            // "Ideas: Rent, EMI, School fees, Pets… Browse" (decision 12): the suggested groups not made yet; Browse opens the suggested list. Expenses only, as before.
            if (!incomeTab && !reordering) {
                val have = categories.map { it.name.lowercase() }.toSet()
                val ideas = app.expenses.core.domain.CategoryCatalog.groups.map { it.name }.filter { it.lowercase() !in have }
                item(key = "ideas") {
                    ListCard {
                        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = Space.L, end = Space.XS), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (ideas.isEmpty()) "Ideas: every suggested group is here" else "Ideas: " + ideas.take(4).joinToString(", ") + if (ideas.size > 4) "…" else "",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f).testTag("cat_ideas"),
                            )
                            HeaderTextButton("Browse", "suggested_categories", onClick = { suggesting = true })
                        }
                    }
                }
            }
            item(key = "footer") {
                Text(
                    "Tap a category to rename it, change its icon and colour, nest it inside another, or merge it into one you keep.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.XS, vertical = Space.S),
                )
            }
            if (stopped.isNotEmpty()) {
                item(key = "stopped_heading") {
                    Column {
                        ListGroupLabel("Suggestions turned off")
                        Text("After you file an entry, the app offers the same category to earlier entries with the same name. For these names you chose \"Stop asking\".", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.XS))
                    }
                }
                item(key = "stopped") {
                    ListCard {
                        stopped.forEachIndexed { i, (key, name) ->
                            if (i > 0) ListDivider()
                            Row(Modifier.fillMaxWidth().padding(start = Space.L).testTag("similar_off_$key"), verticalAlignment = Alignment.CenterVertically) {
                                Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                TextButton(onClick = { onAskAgain(key) }, modifier = Modifier.heightIn(min = 48.dp).testTag("similar_ask_again_$key")) { Text("Ask again") }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The two lists of categories with their counts (board: "Expenses · 23 | Income · 4"): a white thumb on the muted track (decision 2: this private switch only). The words wrap at a large text size. */
@Composable
private fun KindTabs(incomeTab: Boolean, onSelect: (Boolean) -> Unit, expenses: Int, income: Int) {
    Row(Modifier.fillMaxWidth().padding(vertical = Space.XS).background(MaterialTheme.colorScheme.surfaceVariant, Radius.M).padding(3.dp)) {
        listOf(Triple(false, "Expenses", expenses), Triple(true, "Income", income)).forEach { (inc, label, n) ->
            val on = incomeTab == inc
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .then(if (on) Modifier.shadow(Elevation.Flat, Radius.M) else Modifier)
                    .background(if (on) MaterialTheme.colorScheme.surface else Color.Transparent, Radius.M)
                    .testTag(if (inc) "cat_tab_income" else "cat_tab_expense")
                    .selectable(selected = on, role = androidx.compose.ui.semantics.Role.Tab, onClick = { onSelect(inc) }).padding(horizontal = Space.S, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "$label \u00B7 $n", textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.SemiBold else null,
                )
            }
        }
    }
}

/**
 * A short dialog that asks only for a name, so it stays above the keyboard. The name is checked as the user types, and the
 * keyboard's "done" key confirms. [allowParent] adds a one-line choice of parent, in a dropdown so the dialog stays short.
 */
@Composable
fun CategoryNameDialog(
    title: String,
    categories: List<CategoryUi>,
    allowParent: Boolean,
    /** When set, only top-level categories of this list's kind are offered as parent (false = expenses, true = income). */
    tabIncome: Boolean? = null,
    onConfirm: (name: String, parentId: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var parentId by rememberSaveable { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    val domain = remember(categories) { categories.asDomain() }
    val problem = CategoryRules.checkName(domain, name, parentId)
    val canSave = name.isNotBlank() && problem == null
    val tops = categories.filter { it.parentId == null && (tabIncome == null || it.kind.serves(tabIncome)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true,
                    isError = name.isNotEmpty() && problem != null, supportingText = { if (name.isNotEmpty() && problem != null) Text(problem) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (canSave) onConfirm(name, parentId) }),
                    modifier = Modifier.fillMaxWidth().testTag("cat_name"),
                )
                if (allowParent && tops.isNotEmpty()) {
                    Box {
                        OutlinedButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("parent_menu")) {
                            Text("Inside: " + (tops.firstOrNull { it.id == parentId }?.name ?: "Top level"))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("Top level") }, onClick = { parentId = null; menuOpen = false }, modifier = Modifier.testTag("parent_item_none"))
                            tops.forEach { t -> DropdownMenuItem(text = { Text(t.name) }, onClick = { parentId = t.id; menuOpen = false }, modifier = Modifier.testTag("parent_item_${t.id}")) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(name, parentId) }, enabled = canSave, modifier = Modifier.testTag("cat_confirm")) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Edits one category on a full screen, like the expense form: the Save button is pinned above the keyboard and the rest
 * scrolls. (A dialog was tried first: it does not shrink for the keyboard, which pushed Save and Delete out of reach.)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryEditorScreen(
    category: CategoryUi,
    categories: List<CategoryUi>,
    domain: List<Category>,
    onSave: (name: String, colorArgb: Long?, hidden: Boolean, parentId: String?, glyph: String?) -> Unit,
    onMerge: (intoId: String) -> Unit,
    onDelete: () -> Unit,
    onSetKind: (kind: CategoryKind, onDone: (String?) -> Unit) -> Unit,
    onBack: () -> Unit,
) {
    var kindProblem by remember(category.id) { mutableStateOf<String?>(null) }
    var name by rememberSaveable(category.id) { mutableStateOf(category.name) }
    var color by rememberSaveable(category.id) { mutableStateOf(category.colorArgb) }
    var glyph by rememberSaveable(category.id) { mutableStateOf(category.glyph) }
    var hidden by rememberSaveable(category.id) { mutableStateOf(category.hidden) }
    var parentId by rememberSaveable(category.id) { mutableStateOf(category.parentId) }
    var merging by rememberSaveable(category.id) { mutableStateOf(false) }
    // the category picked in the merge list, asked about once more before anything moves (a wrong tap in a list of names cannot be taken back)
    var mergeTarget by rememberSaveable(category.id) { mutableStateOf<String?>(null) }
    val nameError = CategoryRules.checkName(domain, name, parentId, excludeId = category.id)
    val parentError = if (parentId != category.parentId) CategoryRules.checkParent(domain, category.id, parentId) else null
    val deleteError = CategoryRules.checkDelete(domain, category.id, category.usage)
    val hasChildren = categories.any { it.parentId == category.id }

    val confirming = mergeTarget?.let { id -> categories.firstOrNull { it.id == id } }
    if (merging && confirming != null) {
        AlertDialog(
            onDismissRequest = { mergeTarget = null },
            title = { Text("Merge into \"${displayName(categories, confirming)}\"?") },
            text = { Text("Everything in \"${category.name}\" moves to \"${displayName(categories, confirming)}\", and \"${category.name}\" is removed. This can't be undone.", modifier = Modifier.testTag("merge_confirm_text")) },
            confirmButton = { TextButton(onClick = { onMerge(confirming.id) }, modifier = Modifier.testTag("merge_confirm")) { Text("Merge") } },
            dismissButton = { TextButton(onClick = { mergeTarget = null }, modifier = Modifier.testTag("merge_back")) { Text("Choose another") } },
        )
    } else if (merging) {
        AlertDialog(
            onDismissRequest = { merging = false },
            title = { Text("Merge \"${category.name}\" into…") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Everything in \"${category.name}\" moves to the category you choose, and \"${category.name}\" is removed. This can't be undone.")
                    categories.filter { CategoryRules.checkMerge(domain, category.id, it.id) == null }.forEach { target ->
                        TextButton(onClick = { mergeTarget = target.id }, modifier = Modifier.fillMaxWidth().testTag("merge_into_${target.id}")) { Text(displayName(categories, target)) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { merging = false }) { Text("Cancel") } },
        )
    }

    Scaffold(
        topBar = { ScreenHeader("Edit category", onBack, "cat_cancel", backLabel = "Cancel") },
        bottomBar = {
            Button(
                onClick = { onSave(name, color, hidden, parentId, glyph) },
                enabled = nameError == null && parentError == null,
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).testTag("cat_save"),
            ) { Text("Save") }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            OutlinedTextField(
                value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true,
                isError = nameError != null, supportingText = { if (nameError != null) Text(nameError) },
                modifier = Modifier.fillMaxWidth().testTag("cat_name"),
            )
            // the tile as it will look, with the glyph and colour chosen below
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CategoryTilePreview(category.id, name.ifBlank { category.name }, color, glyph)
                Text("How it looks in lists", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("Colour", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { color = null }, modifier = Modifier.testTag("swatch_none")) { Text(if (color == null) "None ✓" else "None") }
                CATEGORY_COLORS.forEachIndexed { i, c ->
                    Box(
                        Modifier.size(36.dp).background(Color(c), CircleShape)
                            .border(if (color == c) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            .clickable { color = c }.testTag("swatch_$i").semantics { contentDescription = "Colour ${i + 1}" },
                    )
                }
            }
            Text("Icon", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { glyph = null }, modifier = Modifier.testTag("glyph_auto")) { Text(if (glyph == null) "Automatic ✓" else "Automatic") }
                app.expenses.core.domain.CategoryLook.GLYPHS.forEach { g ->
                    Box(
                        Modifier.size(48.dp).clip(Radius.S).background(if (glyph == g) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .border(if (glyph == g) 2.dp else 0.dp, MaterialTheme.colorScheme.primary, Radius.S)
                            .selectable(selected = glyph == g, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = { glyph = g })
                            .testTag("glyph_$g").semantics { contentDescription = g },
                        contentAlignment = Alignment.Center,
                    ) { Icon(categoryGlyph(g), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(24.dp)) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = hidden, onCheckedChange = { hidden = it }, modifier = Modifier.testTag("cat_hidden"))
                Spacer(Modifier.size(12.dp))
                Column { Text("Hidden"); Text("Not offered when adding an expense; existing entries keep it", style = MaterialTheme.typography.bodySmall) }
            }
            if (category.parentId == null) {
                Text("Used for", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(CategoryKind.EXPENSE to "Expenses", CategoryKind.INCOME to "Income", CategoryKind.BOTH to "Both").forEach { (k, label) ->
                        FilterChip(selected = category.kind == k, onClick = { if (category.kind != k) onSetKind(k) { kindProblem = it } else kindProblem = null }, label = { Text(label) }, modifier = Modifier.testTag("cat_kind_${k.name}"))
                    }
                }
                Text("A category can change only while nothing of the other kind uses it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                kindProblem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("cat_kind_problem")) }
            } else {
                Text("Follows ${categories.firstOrNull { it.id == category.parentId }?.name ?: "its parent"}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("cat_kind_follows"))
            }
            if (!hasChildren) {
                Text("Inside", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = parentId == null, onClick = { parentId = null }, label = { Text("Top level") }, modifier = Modifier.testTag("edit_parent_none"))
                    categories.filter { it.parentId == null && it.id != category.id }.forEach { t ->
                        FilterChip(selected = parentId == t.id, onClick = { parentId = t.id }, label = { Text(t.name) }, modifier = Modifier.testTag("edit_parent_${t.id}"))
                    }
                }
                if (parentError != null) Text(parentError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            HorizontalDivider()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { merging = true }, modifier = Modifier.testTag("cat_merge")) { Text("Merge into…") }
                OutlinedButton(onClick = onDelete, enabled = deleteError == null, modifier = Modifier.testTag("cat_delete")) { Text("Delete") }
            }
            if (deleteError != null) Text(deleteError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("cat_delete_reason"))
        }
    }
}

/** A category's tile drawn from its own parts (before they are saved): the glyph the person chose or the one its name suggests, on the colour they chose or its slot. */
@Composable
internal fun CategoryTilePreview(id: String, name: String, colorArgb: Long?, glyph: String?, size: androidx.compose.ui.unit.Dp = 48.dp, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val tile = remember(id, colorArgb, dark) { if (colorArgb != null) app.expenses.core.domain.CategoryLook.tileOfHue((colorArgb and 0xFFFFFF).toInt(), dark) else app.expenses.core.domain.CategoryLook.tileFor(app.expenses.core.domain.CategoryLook.slot(id), dark) }
    Box(modifier.size(size).clip(if (size >= 36.dp) Radius.M else Radius.S).background(rgbColor(tile.container)).testTag("cat_tile_$id"), contentAlignment = Alignment.Center) {
        Icon(categoryGlyph(glyph ?: app.expenses.core.domain.CategoryLook.defaultGlyph(name)), contentDescription = null, tint = rgbColor(tile.glyph), modifier = Modifier.size(size * 0.56f))
    }
}
