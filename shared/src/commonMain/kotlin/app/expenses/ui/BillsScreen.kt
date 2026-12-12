package app.expenses.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import app.expenses.AccountUi
import app.expenses.BillRowUi
import app.expenses.BillsUi
import app.expenses.core.domain.BillTick
import app.expenses.core.domain.DesignTokens
import app.expenses.core.domain.Money
import app.expenses.core.domain.wholeAmounts

/**
 * Bills (board Bills, Slice 160): what is left to pay this week as one figure; the bills due this week as one card of rows, each with its date block, its amount and a round tick; bills due later
 * under them; each card's statement as its own card (total, minimum, the share of its limit used, Record a payment); bills found in messages as dashed cards with Skip and Track it; and one line
 * "Paid this month: …" whose See all unfolds the paid bills. A bill paid while the page is open stays in its place, struck through, until the page is left. Remove, the due date, the message and Skip
 * of a repeating item are in each row's ⋯ menu. Nothing is entered in your books until you say so.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillsScreen(
    ui: BillsUi, accounts: List<AccountUi>, onBack: () -> Unit,
    onAdd: (String) -> Unit, onSkip: (String) -> Unit, onSetDue: (String, Long) -> Unit, onUnpay: (String) -> Unit,
    onPay: (id: String, payFromId: String, cardId: String, amount: String, record: Boolean, done: (String?) -> Unit) -> Unit,
    onPostRepeat: (itemId: String, epochDay: Long, amount: Money?) -> Unit, onSkipRepeat: (itemId: String, epochDay: Long) -> Unit,
    /** "Skipped X · Undo" after a bill is skipped or removed: what to offer, taking it back, and the bar going away. */
    undo: app.expenses.ScreenUndo? = null, onUndo: (String) -> Unit = {}, onUndoGone: (String) -> Unit = {},
    /** The empty page's one first step: the Capture screen, where reading texts is turned on. Null where there is none. */
    onSetUpCapture: (() -> Unit)? = null,
    /** "Move to To review": bills an earlier version made from the confirmation of a payment leave Bills and wait in To review as bill payments (the person's tap; Undo on the bar). */
    onRepair: () -> Unit = {},
    /** The tick's one tap (decision 32): records a bill's payment with its own amount and account; only for a bill [BillTick.route] sends there. */
    onTick: (String) -> Unit = {},
    /** The second tap on a filled tick: a payment made on this visit is taken back whole, an earlier one is set back to unpaid. */
    onUntick: (String) -> Unit = onUnpay,
) {
    val undoHost = rememberUndoSnackbar(undo, onUndo, onUndoGone)
    var askingFor by remember { mutableStateOf<BillRowUi?>(null) }
    askingFor?.let { r -> AmountDialog("Amount for ${r.title}", onConfirm = { onPostRepeat(r.repeatItemId, r.repeatDay, it); askingFor = null }, onDismiss = { askingFor = null }) }
    var paying by rememberSaveable { mutableStateOf<String?>(null) }
    var dating by rememberSaveable { mutableStateOf<String?>(null) }
    var paidOpen by rememberSaveable { mutableStateOf(false) }
    val all = ui.found + ui.coming
    // the bills already paid when the page opened do not celebrate again; one that becomes paid while it is open does
    val baselinePaid = remember(ui.loaded) { if (ui.loaded) ui.paid.map { it.id }.toSet() else null }
    all.firstOrNull { it.id == paying }?.let { PayDialog(it, accounts, onPay, onClose = { paying = null }) }
    dating?.let { id ->
        val state = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { dating = null },
            confirmButton = { TextButton(onClick = { state.selectedDateMillis?.let { ms -> onSetDue(id, ms.floorDiv(86_400_000L)) }; dating = null }, modifier = Modifier.testTag("bill_date_ok")) { Text("Done") } },
            dismissButton = { TextButton(onClick = { dating = null }) { Text("Cancel") } },
        ) { DatePicker(state = state) }
    }
    val actions = RowActions(
        // the tick (decision 32): at once when the amount and the account are the bill's own, else what asks (the dialog, or the amount of a repeating item that differs each time)
        onTick = { r ->
            when (BillTick.route(cardStatement = r.kind == CARD_KIND, repeating = r.isRepeat, amountKnown = r.amountPlain.isNotEmpty() && r.amountPlain.toDoubleOrNull() != 0.0, accountKnown = r.accountKnown, ledgerCurrency = r.inLedgerCurrency)) {
                BillTick.Route.ONE_TAP -> if (r.isRepeat) onPostRepeat(r.repeatItemId, r.repeatDay, null) else onTick(r.id)
                BillTick.Route.ASK_AMOUNT -> askingFor = r
                BillTick.Route.DIALOG -> if (r.isRepeat) askingFor = r else paying = r.id
            }
        },
        onDialog = { r -> if (r.isRepeat) askingFor = r else paying = r.id },
        onUnpay = onUntick, onSkip = onSkip, onSetDate = { dating = it },
        onSkipRepeat = { r -> onSkipRepeat(r.repeatItemId, r.repeatDay) },
        flourish = { id -> baselinePaid != null && id !in baselinePaid },
    )
    Scaffold(topBar = { ScreenHeader("Bills", onBack, "bills_back") }, snackbarHost = { androidx.compose.material3.SnackbarHost(undoHost) }) { pad ->
        if (ui.loaded && all.isEmpty() && ui.paid.isEmpty()) {
            Column(Modifier.padding(pad).padding(24.dp).fillMaxSize()) {
                EmptyArt(EmptyKind.BILLS, Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp))
                Text("No bills yet.", style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("bills_empty"))
                Text(
                    "Bills found in your bank texts show up here, and we remind you before they are due.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (onSetUpCapture != null) OutlinedButton(onClick = onSetUpCapture, modifier = Modifier.padding(top = 12.dp).testTag("bills_empty_setup")) { Text("Set up reading texts") }
            }
        } else LazyColumn(Modifier.padding(pad).fillMaxSize().testTag("bills_list"), contentPadding = PaddingValues(vertical = 12.dp)) {
            val side = Modifier.padding(horizontal = 16.dp)
            if (ui.repairable > 0) item(key = "repair") {
                Column(side.padding(bottom = 12.dp).fillMaxWidth().inlineCard(MaterialTheme.colorScheme.tertiary, 0.12f).padding(12.dp).testTag("bills_repair_card"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (ui.repairable == 1) "1 bill below is really the confirmation of a payment (\"bill payment ... was successful\"), made by an earlier version. Nothing is due. Move it to To review, where it can mark the bill it paid."
                        else "${ui.repairable} bills below are really confirmations of payments (\"bill payment ... was successful\"), made by an earlier version. Nothing is due. Move them to To review, where each can mark the bill it paid.",
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("bills_repair_text"),
                    )
                    Button(onClick = onRepair, modifier = Modifier.testTag("bills_repair_move")) { Text("Move to To review") }
                    Text("Nothing is deleted: the text waits in To review, and Undo puts the bill back.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item(key = "week") { WeekHeadline(ui, side) }
            val cards = ui.coming.filter { it.kind == CARD_KIND }
            val schedule = ui.coming.filter { it.kind != CARD_KIND }
            val thisWeek = schedule.filter { it.inWeek }
            val later = schedule.filter { !it.inWeek }
            // `bills_coming_title` stays on the first schedule heading: Due this week, else Coming up, else Card statements (decision 34)
            if (thisWeek.isNotEmpty()) {
                item(key = "week_title") { GroupLabel("Due this week", "bills_coming_title", side.animateItem()) }
                dueRows(thisWeek, "w", actions)
            }
            if (later.isNotEmpty()) {
                item(key = "later_title") { GroupLabel(if (thisWeek.isEmpty()) "Coming up" else "Later", if (thisWeek.isEmpty()) "bills_coming_title" else "bills_later_title", side.animateItem()) }
                dueRows(later, "l", actions)
            }
            if (cards.isNotEmpty()) {
                item(key = "cards_title") { GroupLabel("Card statements", if (schedule.isEmpty()) "bills_coming_title" else "bills_cards_title", side.animateItem()) }
                cards.forEach { c -> item(key = "c" + c.id) { CardStatement(c, actions, side.padding(bottom = 12.dp).animateItem()) } }
            }
            if (ui.found.isNotEmpty()) {
                item(key = "found_title") { GroupLabel("Found in your texts", "bills_found_title", side.animateItem()) }
                ui.found.forEach { f -> item(key = "f" + f.id) { FoundCard(f, onAdd, onSkip, onSetDate = { dating = it }, modifier = side.padding(bottom = 12.dp).animateItem()) } }
            }
            if (ui.paid.isNotEmpty()) {
                // a bill struck through above is already one tap away there; the unfolded list holds the others
                val shownAbove = ui.coming.map { it.id }.toSet()
                val listed = ui.paid.filter { it.id !in shownAbove }
                item(key = "paid") { PaidLine(ui.paid, open = paidOpen, canOpen = listed.isNotEmpty(), onToggle = { paidOpen = !paidOpen }, modifier = side.padding(top = 4.dp).animateItem()) }
                if (paidOpen) itemsIndexed(listed, key = { _, it -> "p" + it.id }) { i, p -> PaidRow(p, CardPos.of(i == 0, i == listed.lastIndex), onUnpay, Modifier.padding(top = if (i == 0) 8.dp else 0.dp).animateItem()) }
            }
        }
    }
}

/** [BillRowUi.kind] of a card's statement (a tracked card bill, or a card with something left on its statement). */
private const val CARD_KIND = "CREDIT_CARD"

/** What a row can ask the page to do. */
private class RowActions(
    val onTick: (BillRowUi) -> Unit, val onDialog: (BillRowUi) -> Unit, val onUnpay: (String) -> Unit, val onSkip: (String) -> Unit, val onSetDate: (String) -> Unit, val onSkipRepeat: (BillRowUi) -> Unit,
    /** Whether a paid bill became paid while the page is open (its tick is drawn once). */
    val flourish: (String) -> Boolean,
)

/** "3 bills left this week" over the total in the figure face (board), whole rupees; the node keeps the exact total. The same count and total as Home's Bills card. */
@Composable
private fun WeekHeadline(ui: BillsUi, modifier: Modifier) {
    val n = ui.weekCount
    Column(modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            if (n == 0) "Nothing due this week" else "$n ${if (n == 1) "bill" else "bills"} left this week",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("bills_week_line"),
        )
        if (n > 0 && ui.weekTotal.isNotEmpty()) {
            val exact = privately(ui.weekTotal)
            MoneyText(ui.weekTotal.wholeAmounts(), Modifier.testTag("bills_week_total").clearAndSetSemantics { text = AnnotatedString(exact) })
        }
    }
}

/** A group's label in capitals (board: "DUE THIS WEEK"), a heading for a screen reader. */
@Composable
private fun GroupLabel(title: String, tag: String, modifier: Modifier = Modifier) {
    Text(
        title.uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, top = 12.dp, bottom = 8.dp).semantics { heading() }.testTag(tag),
    )
}

/** The rows of one schedule group as one card (each row its own list item, so a row that goes slides out). */
private fun LazyListScope.dueRows(rows: List<BillRowUi>, prefix: String, actions: RowActions) {
    itemsIndexed(rows, key = { _, it -> prefix + it.id }) { i, r -> DueRow(r, CardPos.of(i == 0, i == rows.lastIndex), actions, Modifier.animateItem()) }
}

/**
 * One bill due (board): the date block (amber when it is due within three days or overdue, the word "overdue" in the line: never red, rule 1), the name, one line ("Due today · from Bank · repeats
 * monthly"), the amount, a round tick and the ⋯ menu. The amount goes under the name (owner, Option A; paise kept, REDESIGN §1 rule 3) from 150% text, when the name column beside it would be
 * narrower than 140 dp, or when a word of the name would break there; when a word or the amount still would not fit beside the tick and the ⋯ (200% text on a narrow phone), they go under the
 * amount at the end. A bill paid while the page is open is struck through and its tick is filled.
 */
@Composable
private fun DueRow(b: BillRowUi, pos: CardPos, actions: RowActions, modifier: Modifier = Modifier) {
    val paid = b.status == "PAID"
    val large = isLargeText()
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val watch = !paid && (b.overdue || b.soon)
    val strike = if (paid) MaterialTheme.typography.bodyLarge.copy(textDecoration = TextDecoration.LineThrough) else MaterialTheme.typography.bodyLarge
    Column(modifier.entryCardClip(pos)) {
        Row(Modifier.fillMaxWidth().entryCardFill(pos).heightIn(min = 64.dp).padding(start = 14.dp, top = 8.dp, bottom = 8.dp).testTag("bill_${b.id}"), verticalAlignment = Alignment.CenterVertically) {
            DateBlock(b, watch)
            val amount = NumberStyle.Row.let { if (paid) it.copy(textDecoration = TextDecoration.LineThrough) else it }
            TrailingOrBelow(Modifier.weight(1f).padding(start = 12.dp), gap = 0.dp, belowGap = 0.dp, belowAtEnd = true, main = {
                TrailingOrBelow(gap = 8.dp, minMain = 140.dp, below = large, main = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(b.title, style = strike, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (paid) quiet else MaterialTheme.colorScheme.onSurface, modifier = Modifier.testTag("bill_title_${b.id}"))
                        Text(dueLine(b), style = MaterialTheme.typography.bodySmall, color = if (watch && b.overdue) Signal.watch else quiet, fontWeight = if (watch && b.overdue) FontWeight.SemiBold else null, modifier = Modifier.testTag("bill_due_${b.id}"))
                    }
                }) {
                    Text(b.amountText, style = amount, color = if (paid) quiet else MaterialTheme.colorScheme.onSurface, maxLines = 1, modifier = Modifier.testTag("bill_amount_${b.id}"))
                }
            }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // one tag for both states (decision 32): the tick marks paid, and a second tap is "Not paid after all"
                    Tick(b, paid = paid, flourish = paid && actions.flourish(b.id), tag = "bill_tick_${b.id}") { if (paid) actions.onUnpay(b.id) else actions.onTick(b) }
                    RowMenu(b, buildList {
                        if (paid) return@buildList
                        // the dialog's way in keeps its tag: another amount, another account, or only marking it
                        add(MenuEntry(if (b.isRepeat) "Post another amount" else "Change amount or account", "bill_pay_${b.id}") { actions.onDialog(b) })
                        if (b.isRepeat) add(MenuEntry("Skip this time", "bill_remove_${b.id}") { actions.onSkipRepeat(b) })
                        else {
                            if (b.dueEpochDay == null || b.overdue) add(MenuEntry(if (b.dueEpochDay == null) "Set the due date" else "Change the due date", "bill_setdate_${b.id}") { actions.onSetDate(b.id) })
                            add(MenuEntry("Remove", "bill_remove_${b.id}") { actions.onSkip(b.id) })
                        }
                    })
                }
            }
        }
    }
}

/** "Due today · from Bank · repeats monthly", "3 days overdue · from Bank", "No due date in the message"; a bill paid on this visit says when. */
private fun dueLine(b: BillRowUi): String {
    if (b.status == "PAID") return b.paidText
    val due = when {
        b.dueEpochDay == null -> b.dueText
        b.overdue -> b.dueIn
        else -> "Due ${b.dueIn}"
    }
    return listOfNotNull(due, b.fromName.takeIf { b.accountKnown && it.isNotEmpty() }?.let { "from $it" }, b.foundText.takeIf { b.isRepeat && it.isNotEmpty() }).joinToString(" · ")
}

/** The day of the week over the day of the month, in a 44 dp tile that widens with large text: amber when the bill needs attention, else the neutral tile. A screen reader hears the line instead. */
@Composable
private fun DateBlock(b: BillRowUi, watch: Boolean) {
    val ink = if (watch) Signal.watch else MaterialTheme.colorScheme.onSurface
    Column(
        Modifier.widthIn(min = 44.dp).clip(Radius.S).background(if (watch) Signal.watchSoft else MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 4.dp, vertical = 6.dp).clearAndSetSemantics { },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (b.dueDayOfMonth.isEmpty()) Text("–", style = MaterialTheme.typography.titleMedium, color = ink)
        else {
            Text(b.dueWeekday.uppercase(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
            Text(b.dueDayOfMonth, style = MaterialTheme.typography.titleMedium, color = ink, maxLines = 1)
        }
    }
}

/** The round tick (48 dp): empty while unpaid, filled with a check once paid (drawn once when it becomes paid on this visit). A checkbox for a screen reader, "Mark paid: X" / "Not paid after all: X". */
@Composable
private fun Tick(b: BillRowUi, paid: Boolean, flourish: Boolean, tag: String, onClick: () -> Unit) {
    val label = if (paid) "Not paid after all: ${b.title}" else "Mark paid: ${b.title}"
    Box(
        Modifier.size(48.dp).clip(Radius.Full).toggleable(value = paid, role = Role.Checkbox, onValueChange = { onClick() }).semantics { contentDescription = label }.testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        if (paid) Box(Modifier.size(26.dp).clip(Radius.Full).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
            if (flourish) SuccessCheck(Modifier.testTag("bill_paid_check_${b.id}"), size = 16.dp, color = MaterialTheme.colorScheme.onPrimary, key = b.id)
            else Icon(Icons.Outlined.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
        }
        else Box(Modifier.size(26.dp).border(2.dp, MaterialTheme.colorScheme.outline, Radius.Full))
    }
}

private class MenuEntry(val label: String, val tag: String, val onClick: () -> Unit)

/** The ⋯ of a row (decision 36): what the board leaves out (Remove, the due date, the message, Skip this time), each item with the tag its old button had. Nothing to offer, no ⋯. */
@Composable
private fun RowMenu(b: BillRowUi, entries: List<MenuEntry>) {
    if (entries.isEmpty()) { Spacer(Modifier.width(4.dp)); return }
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("bill_menu_${b.id}")) { Icon(Icons.Outlined.MoreVert, contentDescription = "More for ${b.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            entries.forEach { e -> DropdownMenuItem(text = { Text(e.label) }, onClick = { open = false; e.onClick() }, modifier = Modifier.testTag(e.tag)) }
        }
    }
}

/**
 * A card's statement (board): the card's name with the due date as a chip (amber when soon or overdue), Total and Minimum, the share of the credit limit used as a bar with its words (the bar loses its
 * length under Hide amounts, the share stays: a share is not an amount), and Record a payment (the payment dialog). Paid on this visit: "Paid" with Not paid after all.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CardStatement(b: BillRowUi, actions: RowActions, modifier: Modifier = Modifier) {
    val paid = b.status == "PAID"
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val watch = !paid && (b.overdue || b.soon)
    Column(modifier.fillMaxWidth().standardCard().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 16.dp).testTag("bill_${b.id}"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(b.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp).testTag("bill_title_${b.id}"))
                val chip = when { paid -> b.paidText; b.dueEpochDay == null -> b.dueText; b.overdue -> "Overdue · ${b.dueText.removePrefix("Due ")}"; else -> b.dueText }
                Text(
                    chip, style = MaterialTheme.typography.labelMedium, color = if (watch) Signal.watch else quiet,
                    modifier = Modifier.clip(Radius.Full).background(if (watch) Signal.watchSoft else MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 10.dp, vertical = 4.dp).testTag("bill_due_${b.id}"),
                )
            }
            RowMenu(b, buildList {
                if (paid || b.id.startsWith("card:")) return@buildList
                if (b.dueEpochDay == null || b.overdue) add(MenuEntry(if (b.dueEpochDay == null) "Set the due date" else "Change the due date", "bill_setdate_${b.id}") { actions.onSetDate(b.id) })
                add(MenuEntry("Remove", "bill_remove_${b.id}") { actions.onSkip(b.id) })
            })
        }
        // Total and Minimum in two halves (board); when either is wider than its half (large text), Minimum goes under Total rather than an amount being cut or breaking
        HalvesOrStacked(Modifier.fillMaxWidth().padding(end = 12.dp)) {
            Column {
                Text("Total", style = MaterialTheme.typography.bodySmall, color = quiet)
                Text(b.amountText, style = MaterialTheme.typography.titleLarge, maxLines = 1, modifier = Modifier.testTag("bill_amount_${b.id}"))
            }
            b.minDueText?.let { min ->
                Column {
                    Text("Minimum", style = MaterialTheme.typography.bodySmall, color = quiet)
                    Text(min, style = MaterialTheme.typography.titleLarge, maxLines = 1, modifier = Modifier.testTag("bill_min_${b.id}"))
                }
            }
        }
        if (b.limitText != null) Column(Modifier.padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val used = b.usedPercent
            val hide = LocalHideAmounts.current
            if (used != null) Box(Modifier.fillMaxWidth().height(6.dp).clip(Radius.Full).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                if (!hide && used > 0) Box(Modifier.fillMaxWidth((used.coerceAtMost(100)) / 100f).fillMaxHeight().clip(Radius.Full).background(if (used > 100) Signal.over else MaterialTheme.colorScheme.primary))
            }
            Text(
                if (used != null) "$used% of ${b.limitText.wholeAmounts()} limit used" else "Limit ${b.limitText.wholeAmounts()}",
                style = MaterialTheme.typography.bodySmall, color = if (used != null && used > 100) Signal.over else quiet, modifier = Modifier.testTag("bill_limit_${b.id}"),
            )
        }
        Box(Modifier.padding(end = 12.dp)) {
            if (paid) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Paid", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                if (actions.flourish(b.id)) SuccessCheck(Modifier.padding(end = 8.dp).testTag("bill_paid_check_${b.id}"), size = 18.dp, key = b.id)
                TextButton(onClick = { actions.onUnpay(b.id) }, modifier = Modifier.testTag("bill_unpay_${b.id}")) { Text("Not paid after all") }
            }
            else Button(
                onClick = { actions.onTick(b) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("bill_pay_${b.id}"), shape = Radius.S,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onSurface, contentColor = MaterialTheme.colorScheme.surface),
            ) { Text("Record a payment") }
        }
    }
}

/** Its children side by side, each at the start of its half; when one is wider than its half (large text), one under the other. */
@Composable
private fun HalvesOrStacked(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { ms, c ->
        val w = c.maxWidth; val half = w / 2
        val stacked = ms.size > 1 && ms.any { it.maxIntrinsicWidth(Constraints.Infinity) > half }
        val ps = ms.map { it.measure(Constraints(maxWidth = if (stacked || ms.size == 1) w else half)) }
        val vgap = 8.dp.roundToPx()
        val h = if (stacked) ps.sumOf { it.height } + vgap * (ps.size - 1) else ps.maxOfOrNull { it.height } ?: 0
        layout(w, h) {
            var y = 0
            ps.forEachIndexed { i, p -> if (stacked) { p.place(0, y); y += p.height + vgap } else p.place(i * half, 0) }
        }
    }
}

/**
 * A bill found in a message (board): a dashed card, "Tata Play · ₹449", the due date and where it came from, the minimum and the automatic debit when there are, then the ⋯ (the due date, the message),
 * Skip and Track it (it starts reminders).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FoundCard(b: BillRowUi, onAdd: (String) -> Unit, onSkip: (String) -> Unit, onSetDate: (String) -> Unit, modifier: Modifier = Modifier) {
    var showText by rememberSaveable(b.id) { mutableStateOf(false) }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val dash = MaterialTheme.colorScheme.outline
    Column(
        modifier.fillMaxWidth().clip(Radius.M).background(standardCardColor()).drawBehind {
            val stroke = 1.dp.toPx(); val r = DesignTokens.RADIUS_M.dp.toPx()
            drawRoundRect(dash, topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2), size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
                style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
        }.padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 10.dp).testTag("bill_${b.id}"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(b.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, modifier = Modifier.testTag("bill_title_${b.id}"))
            Text("·", style = MaterialTheme.typography.bodyLarge, color = quiet)
            Text(b.amountText, style = NumberStyle.Row, modifier = Modifier.testTag("bill_amount_${b.id}"))
        }
        Text(listOf(b.dueText, b.dueIn, b.foundText).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = if (b.overdue) Signal.watch else quiet, modifier = Modifier.testTag("bill_due_${b.id}"))
        b.minDueText?.let { Text("Minimum $it", style = MaterialTheme.typography.bodySmall, color = quiet, modifier = Modifier.testTag("bill_min_${b.id}")) }
        if (b.autoDebit) Text("Taken from your account automatically: track it to see it here until the debit arrives.", style = MaterialTheme.typography.bodySmall, color = quiet, modifier = Modifier.testTag("bill_auto_${b.id}"))
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RowMenu(b, buildList {
                if (b.dueEpochDay == null || b.overdue) add(MenuEntry(if (b.dueEpochDay == null) "Set the due date" else "Change the due date", "bill_setdate_${b.id}") { onSetDate(b.id) })
                if (b.body.isNotEmpty()) add(MenuEntry(if (showText) "Hide message" else "Show message", "bill_text_toggle_${b.id}") { showText = !showText })
            })
            // Track it goes under Skip rather than its words breaking (large text)
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onSkip(b.id) }, modifier = Modifier.heightIn(min = 48.dp).testTag("bill_skip_${b.id}")) { Text("Skip", maxLines = 1) }
                Button(onClick = { onAdd(b.id) }, modifier = Modifier.heightIn(min = 48.dp).testTag("bill_add_${b.id}")) { Text("Track it", maxLines = 1) }
            }
        }
        if (showText) Text(b.body, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth().clip(Radius.S).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp).testTag("bill_text_${b.id}"))
    }
}

/** "Paid this month: Rent, Netflix, Gas" with See all (decision 37), on the quiet tile. See all unfolds the paid bills under it. */
@Composable
private fun PaidLine(paid: List<BillRowUi>, open: Boolean, canOpen: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val month = paid.filter { it.paidThisMonth }.map { it.title }
    val names = if (month.size <= 3) month.joinToString(", ") else month.take(3).joinToString(", ") + " and ${month.size - 3} more"
    Row(modifier.fillMaxWidth().clip(Radius.M).background(MaterialTheme.colorScheme.surfaceContainerHigh).heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (month.isEmpty()) "Nothing paid yet this month" else "Paid this month: $names", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(vertical = 8.dp).testTag("bills_paid_title"))
        if (canOpen) TextButton(onClick = onToggle, modifier = Modifier.testTag("bills_paid_all")) { Text(if (open) "Hide" else "See all") }
    }
}

/** A paid bill in the unfolded list: the name, when it was paid, the amount, and Not paid after all. */
@Composable
private fun PaidRow(b: BillRowUi, pos: CardPos, onUnpay: (String) -> Unit, modifier: Modifier = Modifier) {
    val words: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            Text(b.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("bill_title_${b.id}"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(b.paidText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(b.amountText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("bill_amount_${b.id}"))
            }
        }
    }
    val unpay: @Composable () -> Unit = { TextButton(onClick = { onUnpay(b.id) }, modifier = Modifier.widthIn(min = 48.dp).testTag("bill_unpay_${b.id}")) { Text("Not paid after all") } }
    Column(modifier.entryCardClip(pos)) {
        // from 150% text the button goes under the words
        if (isLargeText()) Column(Modifier.fillMaxWidth().entryCardFill(pos).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp).testTag("bill_${b.id}")) { words(Modifier); unpay() }
        else Row(Modifier.fillMaxWidth().entryCardFill(pos).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp).testTag("bill_${b.id}"), verticalAlignment = Alignment.CenterVertically) {
            words(Modifier.weight(1f)); unpay()
        }
    }
}

/** Marking a bill paid: what was paid, from which account, and whether to enter it in your expenses. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PayDialog(
    b: BillRowUi, accounts: List<AccountUi>,
    onPay: (String, String, String, String, Boolean, (String?) -> Unit) -> Unit, onClose: () -> Unit,
) {
    var amount by rememberSaveable(b.id) { mutableStateOf(b.amountPlain) }
    var from by rememberSaveable(b.id) { mutableStateOf(b.payFromId) }
    var card by rememberSaveable(b.id) { mutableStateOf(b.cardAccountId) }
    var record by rememberSaveable(b.id) { mutableStateOf(true) }
    var problem by remember(b.id) { mutableStateOf<String?>(null) }
    val cards = accounts.filter { it.type == "CREDIT_CARD" }
    val isCard = b.kind == "CREDIT_CARD"
    val feel = rememberFeel()
    AlertDialog(
        onDismissRequest = onClose, title = { Text("Mark ${b.title} paid") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = record, onCheckedChange = { record = it }, modifier = Modifier.testTag("bill_pay_record"))
                    Text("Enter this payment in my expenses")
                }
                if (record) {
                    OutlinedTextField(amount, { v -> if (v.all { it.isDigit() || it == '.' }) amount = v }, label = { Text("Amount paid") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("bill_pay_amount"))
                    if (b.minDuePlain != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = amount == b.amountPlain, onClick = { amount = b.amountPlain }, label = { Text("Total ${b.amountText}") }, modifier = Modifier.testTag("bill_pay_total"))
                        FilterChip(selected = amount == b.minDuePlain, onClick = { amount = b.minDuePlain }, label = { Text("Minimum ${b.minDueText}") }, modifier = Modifier.testTag("bill_pay_min"))
                    }
                    Text("Paid from", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { accounts.filter { it.type != "CREDIT_CARD" || !isCard }.forEach { a -> FilterChip(selected = a.id == from, onClick = { from = a.id }, label = { Text(a.name) }, modifier = Modifier.testTag("bill_pay_from_${a.name}")) } }
                    if (isCard && cards.isNotEmpty()) {
                        Text("Which card", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { cards.forEach { a -> FilterChip(selected = a.id == card, onClick = { card = a.id }, label = { Text(a.name) }, modifier = Modifier.testTag("bill_pay_card_${a.name}")) } }
                        Text("It is recorded as a transfer to the card, not as spending.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (!isCard) Text("It is recorded as an expense in Bills.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else Text("Use this when you already entered the payment, or will add it from the bank's text.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("bill_pay_problem")) }
            }
        },
        confirmButton = { TextButton(onClick = { onPay(b.id, from, if (isCard) card else "", amount, record) { p -> if (p == null) { feel(Feel.PAID); onClose() } else problem = p } }, modifier = Modifier.testTag("bill_pay_ok")) { Text(if (record) "Record and mark paid" else "Mark paid") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}
