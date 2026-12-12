package app.expenses.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.expenses.CategoriseSuggestionUi
import app.expenses.CategoriseUi
import app.expenses.CategoryUi
import app.expenses.ScreenUndo
import app.expenses.core.domain.UncategorisedNudge
import app.expenses.core.domain.wholeAmounts

/**
 * The calm card on Home: how many expenses have no category, a Review button and the close ("Not now", quiet for a week). It holds a count and no amounts, so Hide amounts has nothing to hide in it.
 * Shown only when [UncategorisedNudge] says so; the count is worked out with Home's other slow figures, never on the save path. The look is every nudge's ([NudgeCard]).
 */
@Composable
fun CategoriseNudgeCard(count: Int, onReview: () -> Unit, onNotNow: () -> Unit) {
    NudgeCard(
        tag = "categorise_nudge", title = UncategorisedNudge.text(count), titleTag = "categorise_nudge_text", line = "Sort them one at a time.", lineTag = null,
        actionLabel = "Review", actionTag = "categorise_nudge_review", onAction = onReview,
        dismissTag = "categorise_nudge_later", dismissLabel = "Not now: hide for a week", onDismiss = onNotNow,
    )
}

/**
 * Fill in missing categories (board Categorise, Slice 162): "No category" with "1 of 4" at the right; the expense centred in a card (who, the amount in the figure face, the day and the account);
 * "Where does it go?" with six tiles, two to a row (one from 150% text), the suggestion first ("Suggested", or "Guess" when it rests on no choice of the person's; where it comes from is in the tile's
 * spoken words), then the most used; "All categories ›" for the rest. When the payee has earlier expenses waiting in this pass, "Also file N earlier X expenses" is on: one tap files them all, in one
 * step, and the one Undo of the bar takes them all back (decision 38). Skip leaves it as it is. The end says that every expense has a category, or what was filed and what was left.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriseScreen(
    state: CategoriseUi?, categories: List<CategoryUi>,
    onChoose: (categoryId: String, alsoEarlier: Boolean) -> Unit, onSkip: () -> Unit, onBack: () -> Unit,
    undo: ScreenUndo? = state?.undo, onUndo: (String) -> Unit = {}, onUndoGone: (String) -> Unit = {},
) {
    val undoHost = rememberUndoSnackbar(undo, onUndo, onUndoGone)
    var picking by rememberSaveable { mutableStateOf(false) }
    val s = state
    val item = s?.current?.takeIf { !s.done }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Scaffold(
        topBar = {
            ScreenHeader("No category", onBack, "categorise_back", actions = {
                if (s != null && item != null) {
                    val total = s.left + s.filed + s.skipped
                    val at = s.filed + s.skipped + 1
                    Text(
                        "$at of $total", style = MaterialTheme.typography.titleSmall, color = quiet,
                        modifier = Modifier.padding(end = 16.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = "Expense $at of $total" }.testTag("categorise_left"),
                    )
                }
            })
        },
        bottomBar = {
            if (item != null) Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Skipped ones stay as they are.", style = MaterialTheme.typography.bodySmall, color = quiet, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = onSkip, modifier = Modifier.heightIn(min = 48.dp).testTag("categorise_skip")) { Text("Skip") }
            }
        },
        snackbarHost = { SnackbarHost(undoHost) },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("categorise_screen"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when {
                s == null -> Text("Looking for expenses with no category...", style = MaterialTheme.typography.bodyMedium)
                s.done || item == null -> Column(Modifier.fillMaxWidth().padding(top = 24.dp).testTag("categorise_done"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (s.filed > 0) SuccessCheck(size = 40.dp)
                    // decision 41: nothing left behind, the board's words; else what was filed and what was left as it was
                    val clean = s.skipped == 0
                    Text(if (clean) "Every expense has a category" else "All done", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.testTag("categorise_done_title"))
                    Text(
                        if (clean) "Reports and budgets now add up." else "Filed ${s.filed} · Left ${s.skipped} as they were",
                        style = MaterialTheme.typography.bodyMedium, color = quiet, textAlign = TextAlign.Center, modifier = Modifier.testTag("categorise_done_text"),
                    )
                    Button(onClick = onBack, modifier = Modifier.padding(top = 8.dp).testTag("categorise_finish")) { Text("Done") }
                }
                else -> {
                    Column(
                        Modifier.fillMaxWidth().standardCard().padding(horizontal = 16.dp, vertical = 20.dp).testTag("categorise_item_${item.id}"),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(item.title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("categorise_title"))
                        val exact = privately(item.amountText)
                        MoneyText(item.amountText.wholeAmounts(), Modifier.testTag("categorise_amount").clearAndSetSemantics { text = AnnotatedString(exact) })
                        Text(listOf(item.dateText, item.accountName).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = quiet, textAlign = TextAlign.Center)
                    }
                    var also by rememberSaveable(item.id) { mutableStateOf(true) }
                    Text("Where does it go?", style = MaterialTheme.typography.labelLarge, color = quiet, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                    val offered = offeredCategories(categories, income = false)
                    val suggested = item.suggestions.filter { sg -> offered.any { it.id == sg.categoryId } }
                    val rest = offered.filter { c -> suggested.none { it.categoryId == c.id } }.sortedByDescending { it.uses }
                    val tiles: List<Pair<CategoryUi, CategoriseSuggestionUi?>> =
                        (suggested.mapNotNull { sg -> offered.firstOrNull { it.id == sg.categoryId }?.let { it to sg } } + rest.map { it to null }).take(CATEGORISE_TILES)
                    val columns = if (isLargeText()) 1 else 2
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        tiles.chunked(columns).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                row.forEach { (c, sg) ->
                                    CategoryChoiceTile(c, displayName(categories, c), sg, first = sg != null && sg === suggested.firstOrNull(), Modifier.weight(1f)) { onChoose(c.id, also && item.alsoCount > 0) }
                                }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                    if (offered.size > tiles.size) TextButton(onClick = { picking = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("categorise_more")) { Text("All categories ›") }
                    if (picking) CategoryPickerDialog(offered, "", onPick = { id -> picking = false; onChoose(id, also && item.alsoCount > 0) }, onClose = { picking = false })
                    // decision 38: on by default; counted from this pass (the same payee), never for a person (the app learns from every choice already)
                    if (item.alsoCount > 0) Row(
                        Modifier.fillMaxWidth().clip(Radius.S).toggleable(value = also, role = Role.Checkbox, onValueChange = { also = it }).heightIn(min = 48.dp).padding(end = 8.dp).testTag("categorise_also"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = also, onCheckedChange = null, modifier = Modifier.padding(horizontal = 12.dp))
                        Text(
                            "Also file ${item.alsoCount} earlier ${item.alsoLabel} ${if (item.alsoCount == 1) "expense" else "expenses"}",
                            style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("categorise_also_text"),
                        )
                    }
                }
            }
        }
    }
}

/**
 * A category tile (board): the colour dot and the name; the suggestion in the accent's soft fill with "Suggested" (or "Guess" when it rests on no choice of the person's). One button for a screen
 * reader, "Shopping, suggested: you filed it here before": the suggestion's reason lives in the spoken words (decision 39). The suggestion carries `categorise_suggest_<id>`, any other `categorise_chip_<id>`.
 */
@Composable
private fun CategoryChoiceTile(c: CategoryUi, name: String, suggestion: CategoriseSuggestionUi?, first: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val badge = if (suggestion == null || !first) null else if (suggestion.sure) "Suggested" else "Guess"
    val said = when {
        suggestion == null -> name
        badge != null -> "$name, ${badge.lowercase()}: ${suggestion.why}"
        else -> "$name: ${suggestion.why}"
    }
    Row(
        modifier.heightIn(min = 56.dp).clip(Radius.S)
            .background(if (badge != null) colors.primaryContainer else standardCardColor())
            .border(1.dp, if (badge != null) colors.primary else colors.outlineVariant, Radius.S)
            // the tag before the cleared semantics: what comes after them is cleared too
            .testTag(if (suggestion != null) "categorise_suggest_${c.id}" else "categorise_chip_${c.id}")
            .clickable(onClick = onClick)
            .clearAndSetSemantics { text = AnnotatedString(said); role = Role.Button; onClick { onClick(); true } }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(10.dp).clip(Radius.XS).background(categoryDot(c.name) ?: colors.outline))
        Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (badge != null) Text(badge, style = MaterialTheme.typography.labelMedium, color = colors.primary)
    }
}

/** How many tiles the expense offers: two rows of three on the board, the suggestions first; the rest are behind "All categories". */
private const val CATEGORISE_TILES = 6
