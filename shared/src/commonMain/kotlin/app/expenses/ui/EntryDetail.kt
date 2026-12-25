// Entry detail (UI S2, laid out as the redesign board in Slice 137)
package app.expenses.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.runtime.produceState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.expenses.AccountUi
import app.expenses.AttachmentUi
import app.expenses.CategoryUi
import app.expenses.Editable
import app.expenses.OriginUi
import app.expenses.PersonUi
import app.expenses.core.domain.BaseCurrency
import app.expenses.core.domain.DraftKind
import app.expenses.core.domain.EntryDraft
import app.expenses.core.domain.EntryDrafts
import app.expenses.core.domain.Money
import app.expenses.core.domain.formatted
import app.expenses.core.domain.parseAmount
import app.expenses.formatMillis
import app.expenses.systemZone

/** How an expense compares with what the person usually pays the same payee: the difference in minor units (above is positive) and the payee as the person wrote it. */
data class UsualAmountUi(val diffMinor: Long, val payee: String)

/** How often the person went to a merchant this calendar year and what it came to (minor units): [truncated] when there were more than a page of results (then [totalMinor] is 0 and [visits] is "or more"). */
data class MerchantYearUi(val visits: Int, val totalMinor: Long, val truncated: Boolean)

/** What the detail needs to put an entry back as a new one ("Duplicate"): the amount, category, account and note of an expense or income. Null for the kinds that have no sensible copy. */
fun EntryDraft.duplicable(): Boolean = id != null && (kind == DraftKind.EXPENSE || kind == DraftKind.INCOME) && !EntryDrafts.isSplit(this) && foreignCode.isEmpty()

/** The kind's own flow, for the sign and colour of the amount. */
internal fun EntryDraft.flow(): Flow3 = when (kind) {
    DraftKind.EXPENSE -> Flow3.OUT
    DraftKind.INCOME, DraftKind.REFUND -> Flow3.IN
    DraftKind.TRANSFER -> Flow3.MOVE
    DraftKind.LOAN -> if (gave) Flow3.OUT else Flow3.IN
}

/**
 * The read-only detail of an entry (UI S2; laid out as the redesign board in Slice 137): tapping an entry opens this, not the editor. A glyph tile and the merchant, the amount big with its kind and date (the figure and
 * the date are one tap that opens the form), one white card of the facts (category with its colour dot, account, tags, note, receipt: each row a tap that opens the form until Slice 138 changes them in place), where it was
 * read from, a quiet list (Split with someone, Record a refund, Duplicate, Edit history) and Delete alone at the end (Home offers Undo). The ⋯ menu has "Edit all details". The tapped row grows into it
 * ([sharedContainer]); Back or Close leaves it. Amounts are drawn with this package's [Text] and [MoneyText], so Hide amounts masks them, and the spoken amount is the exact one.
 */
@Composable
fun EntryDetailScreen(
    form: Editable.Form,
    categories: List<CategoryUi>,
    accounts: List<AccountUi>,
    people: List<PersonUi>,
    attachments: List<AttachmentUi>,
    onEdit: () -> Unit,
    onBack: () -> Unit,
    onDuplicate: (() -> Unit)?,
    onDelete: () -> Unit,
    onHistory: (() -> Unit)?,
    onRefund: (() -> Unit)?,
    onOpenAttachment: (AttachmentUi) -> Unit,
    /** Slice 138: a change made to one field of the entry (the entry as it now is, and what to say about it: "Category changed"). Null where the screen cannot save one (the rows then open the form). */
    onChange: ((EntryDraft, String) -> Unit)? = null,
    /** The tags used so far (offered in the Tags row's picker). */
    allTags: List<String> = emptyList(),
    /** A receipt picked or photographed from the Receipt row (its copy and attachment are the caller's), and why the last one was refused. */
    onAttach: (String) -> Unit = {},
    attachmentProblem: String? = null,
    /** A person made from the Split row's sheet (name, then the id). */
    onCreatePerson: (String, (String) -> Unit) -> Unit = { _, _ -> },
    /** Why the last change was refused, said once on the detail's bar ([onProblemShown] when it has been). */
    problem: String? = null, onProblemShown: () -> Unit = {},
    /** "Category changed · Undo" after a change made here. */
    undo: app.expenses.ScreenUndo? = null, onUndo: () -> Unit = {}, onUndoGone: (String) -> Unit = {},
    /** How the amount compares with what the person usually pays the same payee, asked once the detail is on screen (it never delays the open); null where the screen has no such source. */
    usualAmount: (suspend (entryId: String?, note: String, amountMinor: Long) -> UsualAmountUi?)? = null,
    /** "At Barbeque Nation this year": the visits of this calendar year to the merchant of this expense and what they came to, asked once the detail is on screen; null where the screen has no such source. */
    merchantYear: (suspend (String) -> MerchantYearUi?)? = null,
    /** "See all" on that line: Activity with the same search (expenses, this year, these words). */
    onSeeAll: ((String) -> Unit)? = null,
    /** Release 0.21 (plan decision 11): "Priya owes ₹350 of this · Ask" on an expense shared with friends: the person, their part, and what it was for ("Dinner (23 Dec)"). Null: no such rows. */
    onAskShare: ((personId: String, amountMinor: Long, forWhat: String) -> Unit)? = null,
) {
    val d = form.draft
    val currency = BaseCurrency.current
    val zone = systemZone()
    val flow = d.flow()
    val amountText = parseAmount(d.amountText, currency)?.formatted() ?: d.amountText
    val insight by produceState<UsualAmountUi?>(null, d.id, d.amountText, d.note) {
        value = if (usualAmount != null && d.kind == DraftKind.EXPENSE && !EntryDrafts.isSplit(d)) usualAmount(d.id, d.note, parseAmount(d.amountText, currency)?.minorUnits ?: 0L) else null
    }
    fun account(id: String) = accounts.firstOrNull { it.id == id }?.name ?: "—"
    val categoryName = categories.firstOrNull { it.id == d.category }?.let { displayName(categories, it) }
    val personName = people.firstOrNull { it.id == d.personId }?.name
    val title = when (d.kind) {
        DraftKind.TRANSFER -> "${account(d.accountId)} to ${account(d.toAccountId)}"
        DraftKind.LOAN -> personName ?: d.kind.label
        else -> d.note.trim().ifEmpty { d.kind.label }
    }
    val sub = listOfNotNull(
        // the kind is in the date line under the amount, so a loan or a transfer does not say it twice here
        when { EntryDrafts.isSplit(d) -> "Split"; d.kind == DraftKind.EXPENSE || d.kind == DraftKind.INCOME -> categoryName ?: "No category"; else -> null },
        account(d.accountId).takeIf { d.kind != DraftKind.TRANSFER },
    ).joinToString(" · ")
    var dialog by remember { mutableStateOf<String?>(null) }
    val accountRowLabel = when (d.kind) { DraftKind.TRANSFER -> "From"; DraftKind.INCOME -> "Received in"; DraftKind.REFUND -> "Refunded to"; DraftKind.LOAN -> if (d.gave) "Paid from" else "Received in"; else -> "Paid from" }
    Surface(Modifier.fillMaxSize().sharedContainer("entry:${d.id}"), shape = Sheet.Shape, color = MaterialTheme.colorScheme.background) {
        val host = rememberUndoSnackbar(undo, { onUndo() }, onUndoGone)
        LaunchedEffect(problem) { problem?.let { host.showSnackbar(it); onProblemShown() } }
        Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            SheetHandle(Modifier.testTag("sheet_handle"))
            var menuOpen by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back")) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("detail_more")) { Icon(Icons.Outlined.MoreVert, contentDescription = "More actions") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Edit all details") }, leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) }, onClick = { menuOpen = false; onEdit() }, modifier = Modifier.testTag("detail_menu_edit"))
                        if (onDuplicate != null) DropdownMenuItem(text = { Text("Duplicate") }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) }, onClick = { menuOpen = false; onDuplicate() }, modifier = Modifier.testTag("detail_menu_duplicate"))
                        if (onHistory != null) DropdownMenuItem(text = { Text("Edit history") }, leadingIcon = { Icon(Icons.Outlined.History, contentDescription = null) }, onClick = { menuOpen = false; onHistory() }, modifier = Modifier.testTag("detail_menu_history"))
                    }
                }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                // the tile, the merchant, what it was and the amount in the middle, as the board has it
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    EntryTile(title, if (d.kind == DraftKind.EXPENSE || d.kind == DraftKind.INCOME) categoryName.orEmpty() else "", d.kind.name, size = 56.dp)
                    Text(title, style = MaterialTheme.typography.titleLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp).semantics { heading() }.testTag("detail_title"))
                    if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("detail_sub"))
                    // the figure and the date line are one tap target: they are not rows (the amount and the time have no picker of their own), so they open the whole form
                    Column(
                        Modifier.padding(top = 4.dp).clip(Radius.S).clickable(onClickLabel = "Edit amount and date", role = Role.Button, onClick = onEdit).heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 4.dp).testTag("detail_edit"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CappedFontScale(LARGE_TEXT_SCALE) {
                            SpokenAmount(amountText, flow) { MoneyText(signedAmount(amountText, flow), style = NumberStyle.Hero, color = amountColor(flow), minFontSize = androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp), modifier = Modifier.testTag("detail_amount")) }
                        }
                        Text(d.kind.label + " · " + formatMillis(d.occurredAt, "EEE, d MMM yyyy · HH:mm", zone), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.testTag("detail_date"))
                    }
                    insight?.let { u ->
                        val reduce = LocalReduceMotion.current
                        AnimatedVisibility(
                            visibleState = remember { MutableTransitionState(false).apply { targetState = true } },
                            enter = if (reduce) EnterTransition.None else expandVertically(tween(Motion.CHIP)) + fadeIn(tween(Motion.CHIP)),
                        ) {
                            Row(
                                Modifier.padding(top = 8.dp).clip(Radius.Full).background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                                val gap = Money(if (u.diffMinor < 0) -u.diffMinor else u.diffMinor, currency).formatted()
                                Text("$gap ${if (u.diffMinor > 0) "above" else "below"} your usual at ${u.payee}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.testTag("detail_insight"))
                            }
                        }
                    }
                }

                // the facts: one white card; a row changes its one field in place (Slice 138) or opens the form
                val plain = d.kind == DraftKind.EXPENSE || d.kind == DraftKind.INCOME
                // a row changes its one field in place when the screen can save it (onChange); otherwise, and for what has no picker here, it opens the form as Edit does
                fun rowAction(key: String, applies: Boolean = true): () -> Unit = if (onChange != null && applies) ({ dialog = key }) else onEdit
                // sharing with friends: an ordinary saved expense (not split across categories, not expected back, not paid by a friend)
                val canSplitWith = onChange != null && d.kind == DraftKind.EXPENSE && !EntryDrafts.isSplit(d) && !d.expectBack && d.paidBy.isEmpty() && d.foreignCode.isEmpty()
                val rows = buildList<@Composable () -> Unit> {
                    if (plain) add {
                        DetailRow("Category", "detail_category", rowAction("category", !EntryDrafts.isSplit(d))) {
                            if (EntryDrafts.isSplit(d)) RowValue(d.splits.joinToString(" · ") { p -> (categories.firstOrNull { it.id == p.category }?.let { displayName(categories, it) } ?: "No category") + " " + (parseAmount(p.amountText, currency)?.formatted() ?: p.amountText) }, "detail_category")
                            else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val dot = categoryName?.let { categoryDot(it) }
                                if (dot != null) Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
                                RowValue(categoryName ?: "None", "detail_category")
                            }
                        }
                    }
                    add { DetailRow(accountRowLabel, "detail_account", rowAction("account", d.kind != DraftKind.REFUND)) { RowValue(account(d.accountId), "detail_account") } }
                    if (d.kind == DraftKind.TRANSFER) add { DetailRow("To", "detail_to_account", rowAction("to")) { RowValue(account(d.toAccountId), "detail_to_account") } }
                    if (d.kind == DraftKind.LOAN && personName != null) add { DetailRow(if (d.gave) "Gave to" else "Got from", "detail_person", onEdit) { RowValue(personName, "detail_person") } }
                    // an expense's note is its name (the title above); every other kind has a note of its own
                    if (d.kind != DraftKind.EXPENSE) add { DetailRow("Note", "detail_note", rowAction("note")) { if (d.note.isNotBlank()) RowValue(d.note.trim(), "detail_note") else RowPrompt("Add a note", "detail_note") } }
                    if (plain || d.tags.isNotEmpty()) add {
                        DetailRow("Tags", "detail_tags", rowAction("tags")) {
                            if (d.tags.isEmpty()) RowPrompt("Add tags", "detail_tags")
                            else Text(d.tags.joinToString(", "), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.clip(Radius.Full).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp, vertical = 4.dp).testTag("detail_tags"))
                        }
                    }
                    if (d.expectBack) add { DetailRow("Expecting back", "detail_expect", onEdit) { RowValue(listOfNotNull(people.firstOrNull { it.id == d.expectPersonId }?.name ?: d.expectFrom.takeIf { it.isNotBlank() }, d.expectAmount.takeIf { it.isNotBlank() }?.let { parseAmount(it, currency)?.formatted() }).joinToString(" · ").ifEmpty { "all of it" }, "detail_expect") } }
                    if (d.kind == DraftKind.REFUND && form.refundOf != null) add { DetailRow("Refund of", "detail_refund_of", null) { RowValue(form.refundOf, "detail_refund_of") } }
                    // receipts and files: each opens, then one line to add another (a photo or a file is picked in the form)
                    attachments.forEachIndexed { i, a -> add { DetailRow(if (i == 0) "Receipt" else "", "detail_receipt_${a.id}", { onOpenAttachment(a) }, rowTag = "attachment_open_${a.name}") { Text("${a.name} · ${a.sizeText}", style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) } } }
                    add { DetailRow(if (attachments.isEmpty()) "Receipt" else "", "detail_receipt", rowAction("receipt")) { RowPrompt(if (attachments.isEmpty()) "Take a photo or attach" else "Attach another", "detail_receipt") } }
                }
                Column(Modifier.fillMaxWidth().standardCard()) {
                    rows.forEachIndexed { i, row -> if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant); row() }
                }

                // "At Barbeque Nation this year · 4 visits · ₹4,860 · See all": asked once the detail is up (never in the first frame) and shown by expanding in, so nothing waits for it. An expense of this
                // calendar year with a name (not split across categories); fewer than two visits says nothing.
                val yearLabel = d.note.trim()
                val sameYear = formatMillis(d.occurredAt, "yyyy", zone).toIntOrNull() == app.expenses.todayLocal().year
                val yearAsked = merchantYear != null && onSeeAll != null && d.kind == DraftKind.EXPENSE && !EntryDrafts.isSplit(d) && yearLabel.length >= 3 && sameYear
                val year by produceState<MerchantYearUi?>(null, d.id, yearLabel, yearAsked) {
                    value = null
                    if (yearAsked) { androidx.compose.runtime.withFrameNanos { }; value = merchantYear!!(yearLabel) }
                }
                year?.takeIf { it.visits >= 2 }?.let { y ->
                    val reduce = LocalReduceMotion.current
                    AnimatedVisibility(
                        visibleState = remember { MutableTransitionState(false).apply { targetState = true } },
                        enter = if (reduce) EnterTransition.None else expandVertically(tween(Motion.CHIP)) + fadeIn(tween(Motion.CHIP)),
                    ) {
                        // from 140% text "See all" goes under the words (beside them the name was left a few letters wide); the name is never cut: it wraps
                        val stacked = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.4f
                        val frame = Modifier.fillMaxWidth().clip(Radius.M).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClickLabel = "See all", role = Role.Button) { onSeeAll!!(yearLabel) }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp).testTag("detail_year")
                        val words: @Composable (Modifier) -> Unit = { m ->
                            Column(m) {
                                Text("At $yearLabel this year", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("detail_year_title"))
                                Text(
                                    if (y.truncated) "${y.visits}+ visits" else "${y.visits} visits · ${Money(y.totalMinor, currency).formatted()}",
                                    style = MaterialTheme.typography.bodyLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, modifier = Modifier.testTag("detail_year_text"),
                                )
                            }
                        }
                        val seeAll: @Composable (Modifier) -> Unit = { m -> Text("See all", style = MaterialTheme.typography.bodyLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, modifier = m.testTag("detail_year_all")) }
                        if (stacked) Column(frame, verticalArrangement = Arrangement.spacedBy(4.dp)) { words(Modifier.fillMaxWidth()); seeAll(Modifier.align(Alignment.End)) }
                        else Row(frame, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { words(Modifier.weight(1f)); seeAll(Modifier) }
                    }
                }

                form.origin?.let { DetailOrigin(it) }

                // the quiet list: what else can be done with this entry
                // release 0.21: each friend's part of a shared bill, with Ask (rupees only); their balance as a whole is on Lent and borrowed
                val owedParts = if (onAskShare != null && currency.code == "INR" && d.kind == DraftKind.EXPENSE) d.splitWith.mapIndexedNotNull { i, id ->
                    parseAmount(d.splitAmounts.getOrElse(i) { "" }, currency)?.minorUnits?.takeIf { it > 0 }?.let { id to it }
                } else emptyList()
                if (owedParts.isNotEmpty()) Column(Modifier.fillMaxWidth().standardCard().testTag("detail_settle_card")) {
                    val forWhat = d.note.ifBlank { "a shared bill" } + " (" + app.expenses.DatePattern("d MMM").format(d.occurredAt) + ")"
                    owedParts.forEachIndexed { n, (id, minor) ->
                        if (n > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        val name = people.firstOrNull { it.id == id }?.name ?: "A friend"
                        QuietRow(Icons.Outlined.Groups, "$name owes ${Money(minor, currency).formatted()} of this · Ask", "detail_settle_$id") { onAskShare!!(id, minor, forWhat) }
                    }
                }

                if (canSplitWith || onRefund != null || onDuplicate != null || onHistory != null) Column(Modifier.fillMaxWidth().standardCard()) {
                    val actions = buildList<@Composable () -> Unit> {
                        if (canSplitWith) add { QuietRow(Icons.Outlined.Groups, if (d.splitWith.isEmpty()) "Split with someone" else "Shared with " + d.splitWith.joinToString(", ") { id -> people.firstOrNull { it.id == id }?.name ?: "a friend" }, "detail_split") { dialog = "split" } }
                        if (onRefund != null) add { QuietRow(Icons.Outlined.Replay, "Record a refund", "refund_start", onRefund) }
                        if (onDuplicate != null) add { QuietRow(Icons.Outlined.ContentCopy, "Duplicate", "detail_duplicate", onDuplicate) }
                        if (onHistory != null) add { QuietRow(Icons.Outlined.History, "Edit history", "history_open", onHistory) }
                    }
                    actions.forEachIndexed { i, row -> if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant); row() }
                }

                // Delete stands alone at the very end, in red; Home offers Undo
                TextButton(
                    onClick = onDelete, modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp).testTag("detail_delete"),
                    colors = ButtonDefaults.textButtonColors(contentColor = Signal.over),
                ) {
                    Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                    Text("Delete entry", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                }
                Spacer(Modifier.navigationBarsPadding())
            }
        }
            androidx.compose.material3.SnackbarHost(host, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
        }
    }

    // the pickers behind the rows (Slice 138): each asks for one thing and hands the changed entry to onChange
    val change = onChange
    if (change != null) when (dialog) {
        "category" -> CategoryPickerDialog(
            offeredCategories(categories, d.kind == DraftKind.INCOME, d.category), d.category,
            onPick = { id -> dialog = null; if (id != d.category) change(d.copy(category = id), "Category changed") }, onClose = { dialog = null },
        )
        "account" -> AccountChoiceDialog("Choose the account", accounts, d.accountId, subtitle = accountRowLabel, onPick = { id -> dialog = null; if (id != d.accountId) change(d.copy(accountId = id), "Account changed") }, onClose = { dialog = null })
        "to" -> AccountChoiceDialog("Choose the account", accounts, d.toAccountId, subtitle = "To", onPick = { id -> dialog = null; if (id != d.toAccountId) change(d.copy(toAccountId = id), "Account changed") }, onClose = { dialog = null })
        "tags" -> TagsDialog(d.tags, allTags, onDone = { t -> dialog = null; change(d.copy(tags = t), "Tags changed") }, onClose = { dialog = null })
        "note" -> NoteDialog(d.note, onSave = { n -> dialog = null; if (n != d.note.trim()) change(d.copy(note = n), "Note changed") }, onClose = { dialog = null })
        "receipt" -> ReceiptDialog(attachmentProblem, onAttach = onAttach, onClose = { dialog = null })
        "split" -> SplitWithDialog(d, people, onCreatePerson, onSave = { nd -> dialog = null; change(nd, if (nd.splitWith.isEmpty()) "Stopped sharing" else "Shared with friends") }, onClose = { dialog = null })
    }
}

/**
 * One row of the facts card (Slice 137): the name small at the left, the value, and a chevron when the row can be tapped. A tappable row opens the form as Edit does (from Slice 138 it changes the field in place);
 * its tag is `<tag>_change`, the value carries `<tag>` itself. From 140% text the name goes over the value so neither is cut.
 */
@Composable
private fun DetailRow(label: String, tag: String, onClick: (() -> Unit)?, rowTag: String = "${tag}_change", value: @Composable () -> Unit) {
    val stacked = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.4f
    val base = Modifier.fillMaxWidth().heightIn(min = 56.dp)
    val rowModifier = (if (onClick != null) base.clickable(onClickLabel = if (rowTag.startsWith("attachment_open_")) "Open" else "Change ${label.lowercase()}", role = Role.Button, onClick = onClick).testTag(rowTag) else base).padding(horizontal = 16.dp, vertical = 8.dp)
    val chevron: @Composable () -> Unit = { if (onClick != null) Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    if (stacked) Row(rowModifier, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (label.isNotEmpty()) Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            value()
        }
        chevron()
    } else Row(rowModifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(96.dp))
        Box(Modifier.weight(1f)) { value() }
        chevron()
    }
}

/** The text of a row that has no value yet ("Add a note"): the accent, so it reads as the thing to tap. */
@Composable
private fun RowPrompt(text: String, tag: String) = Text(text, style = MaterialTheme.typography.bodyLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag(tag))

@Composable
private fun RowValue(text: String, tag: String) = Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag(tag))

/** One line of the quiet list under the facts: an icon, the action in words, a tap. */
@Composable
private fun QuietRow(icon: ImageVector, label: String, tag: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

/** "Read from": a card naming where the entry came from (a text, a notification, an email, a statement line) with a "Show text" line that opens the words the entry was read from ([OriginSection]). */
@Composable
private fun DetailOrigin(origin: OriginUi) {
    var shown by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().inlineCard(MaterialTheme.colorScheme.primary).padding(horizontal = 16.dp, vertical = 8.dp).testTag("detail_origin_card"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // the sender's code ("AX-HDFCBK-S") never breaks: its hyphens are drawn non-breaking and Show text goes under when the words do not fit beside it (360 dp at 200% broke "AX-HDFC|BK-S");
        // a screen reader and the tests read the words as they are
        TrailingOrBelow(Modifier.fillMaxWidth().heightIn(min = 48.dp), gap = 12.dp, main = {
            Text(unbrokenCodes(origin.kindLabel), style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("detail_origin_kind").clearAndSetSemantics { text = androidx.compose.ui.text.AnnotatedString(origin.kindLabel) })
        }, trailing = { TextButton(onClick = { shown = !shown }, modifier = Modifier.heightIn(min = 48.dp).testTag("entry_origin_show")) { Text(if (shown) "Hide text" else "Show text") } })
        if (shown) OriginSection(origin)
    }
}

/** [s] with every hyphen between two letters or digits made non-breaking (U+2011), so a code such as a bank's sender "AX-HDFCBK-S" stays on one line. */
internal fun unbrokenCodes(s: String): String = buildString(s.length) {
    s.forEachIndexed { i, ch -> append(if (ch == '-' && i > 0 && i < s.length - 1 && s[i - 1].isLetterOrDigit() && s[i + 1].isLetterOrDigit()) '\u2011' else ch) }
}
