package app.expenses.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextAlign
import app.expenses.core.domain.BaseCurrency
import app.expenses.core.domain.Money
import app.expenses.core.domain.formatted
import app.expenses.core.domain.wholeAmounts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.expenses.LoanEntryUi
import app.expenses.LoanRowUi
import app.expenses.LoansUi

/**
 * What the person has lent and borrowed. The list shows everyone with what they owe you (green) or what you owe them (red); a person's page shows the
 * history with them and the shortcuts that fill in the add form: "I gave", "I got" and "Settle up" (the whole amount, the other way).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoansScreen(
    ui: LoansUi,
    onBack: () -> Unit,
    onSelect: (String?) -> Unit,
    onNew: (personId: String?, gave: Boolean, amountMinor: Long) -> Unit,
    onOpenEntry: (String) -> Unit,
    onRemove: (String) -> Unit,
    /** For "Got it back": the accounts the money can come into. */
    accounts: List<app.expenses.AccountUi> = emptyList(),
    onGotItBack: (entryId: String, accountId: String, amount: String, done: (String?) -> Unit) -> Unit = { _, _, _, _ -> },
    onNotExpecting: (String) -> Unit = {},
    /** "Got X back · Undo" and "Not expecting it · Undo", and the bar going away. */
    undo: app.expenses.ScreenUndo? = null,
    onUndo: (String) -> Unit = {},
    onUndoGone: (String) -> Unit = {},
    /** Release 0.21: a person's UPI ID (blank removes it; the callback gets the reason it was refused, else null) and the day their balance is due back (null removes it). */
    onSetUpi: (personId: String, text: String, done: (String?) -> Unit) -> Unit = { _, _, _ -> },
    onSetDue: (personId: String, day: Long?) -> Unit = { _, _ -> },
    /** Release 0.21, "Ask for ₹X": your own UPI ID (blank removes it; the callback gets why it was refused, else null), and the share sheet with the message. */
    onSetMyUpi: (text: String, done: (String?) -> Unit) -> Unit = { _, _ -> },
    onShareText: (String) -> Unit = {},
) {
    val selected = ui.selected
    var editingUpi by rememberSaveable { mutableStateOf(false) }
    var pickingDue by rememberSaveable { mutableStateOf(false) }
    if (selected != null && editingUpi) UpiIdDialog(selected, onSetUpi, onClose = { editingUpi = false })
    if (selected != null && pickingDue) DueDateDialog(selected, onSet = { onSetDue(selected.id, it) }, onClose = { pickingDue = false })
    var asking by rememberSaveable { mutableStateOf(false) }
    if (selected != null && asking) AskDialog(selected, ui.myUpiId, onSetMyUpi, onShareText, onClose = { asking = false })
    val undoHost = rememberUndoSnackbar(undo, onUndo, onUndoGone)
    var gettingBack by rememberSaveable { mutableStateOf<String?>(null) }
    ui.waiting.firstOrNull { it.id == gettingBack }?.let { w -> GotItBackDialog(w, accounts, onGotItBack, onClose = { gettingBack = null }) }
    Scaffold(
        snackbarHost = { androidx.compose.material3.SnackbarHost(undoHost) },
        topBar = {
            ScreenHeader(selected?.name ?: "Lent and borrowed", { if (selected != null) onSelect(null) else onBack() }, "loans_back")
        },
    ) { padding ->
        if (selected == null) {
            LazyColumn(Modifier.fillMaxSize().padding(padding).testTag("loans_list"), contentPadding = PaddingValues(start = Space.L, end = Space.L, bottom = Space.XXL)) {
                item(key = "head") { PeopleHead(ui) }
                if (ui.rows.isEmpty()) item(key = "empty") {
                    EmptyLine("Nobody yet. Note money you lend or borrow and who owes what is kept, part payments too.", "loans_empty")
                } else {
                    item(key = "people_label") { ListGroupLabel("People", tag = "loans_people") }
                    item(key = "people") {
                        ListCard {
                            ui.rows.forEachIndexed { n, r ->
                                if (n > 0) ListDivider()
                                // decision 31: amounts in ink, "owes you" / "you owe" in the muted colour; no red
                                ListRow(
                                    r.name, r.state, "loan_row_${r.name}", onClick = { onSelect(r.id) }, onClickLabel = "Open", chevron = false,
                                    leading = { Initial(r.name) },
                                    amount = r.amountText.takeIf { r.minor != 0L }, amountTag = "loan_amount_${r.name}", lineTag = "loan_state_${r.name}",
                                    // release 0.21: the due date on its own line, so the "owes you" / "you owe" line keeps its words; overdue in the watch colour, in words (never red)
                                    below = if (r.dueText.isEmpty()) null else { { DueLine(r, "loan_due_${r.name}") } },
                                )
                            }
                        }
                    }
                }
                item(key = "buttons") {
                    ButtonPair("I gave money", { onNew(null, true, 0) }, "loan_give", "I got money", { onNew(null, false, 0) }, "loan_got_btn", Modifier.padding(top = Space.M), secondFilled = false)
                }
                if (ui.waiting.isNotEmpty()) {
                    item(key = "waiting_head") {
                        Column(Modifier.fillMaxWidth().padding(top = Space.S).testTag("waiting_section")) {
                            ListGroupLabel("Waiting to get back", tag = "waiting_title")
                        }
                    }
                    items(ui.waiting, key = { "w" + it.id }) { w -> WaitingCard(w, onGot = { gettingBack = w.id }, onNotExpecting = { onNotExpecting(w.id) }, Modifier.animateItem()) }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding).testTag("loan_detail"), contentPadding = PaddingValues(start = Space.L, end = Space.L, bottom = Space.XXL)) {
                item {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.M)) {
                        // one thing for a screen reader and a test: "Chandu owes you ₹5,000.00"
                        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.testTag("loan_balance")) {
                            if (selected.minor == 0L) {
                                Text("Settled up", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("No balance", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                            } else HeroFigure(
                                if (selected.minor > 0) "${selected.name} owes you" else "You owe ${selected.name}", selected.amountText.wholeAmounts(), null, figureSpoken = selected.amountText,
                            )
                        }
                        ButtonPair("I gave money", { onNew(selected.id, true, 0) }, "loan_give", "I got money", { onNew(selected.id, false, 0) }, "loan_got_btn", secondFilled = false)
                        if (selected.minor != 0L) TextButton(onClick = { onNew(selected.id, selected.minor < 0, kotlin.math.abs(selected.minor)) }, modifier = Modifier.heightIn(min = 48.dp).testTag("loan_settle")) {
                            Text(if (selected.minor > 0) "${selected.name} paid it back" else "I paid it back", fontWeight = FontWeight.SemiBold)
                        }
                        // release 0.21 (plan decision 2): they owe you: a message through the share sheet (rupees only: decision 13)
                        if (selected.minor > 0 && ui.upi) OutlinedButton(onClick = { asking = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("loan_ask")) {
                            Text("Ask for ${selected.amountText.wholeAmounts()}", fontWeight = FontWeight.SemiBold)
                        }
                        // release 0.21: their UPI ID, and (while something is owed either way) the day it is due back
                        ListCard {
                            ListRow("UPI ID", selected.upiId.ifEmpty { "Add their UPI ID" }, "loan_upi_row", onClick = { editingUpi = true }, onClickLabel = "Change", lineTag = "loan_upi_line")
                            if (selected.minor != 0L) {
                                ListDivider()
                                ListRow(
                                    if (selected.minor > 0) "Due back by" else "Pay back by", selected.dueDateText.ifEmpty { "Add a date" }, "loan_due_row", onClick = { pickingDue = true }, onClickLabel = "Change",
                                    lineTag = "loan_due_line", lineColor = if (selected.overdue) Signal.watch else androidx.compose.ui.graphics.Color.Unspecified,
                                )
                            }
                        }
                    }
                }
                if (ui.history.isNotEmpty()) {
                    item { ListGroupLabel("History", tag = "loan_history_title") }
                    item {
                        ListCard {
                            ui.history.forEachIndexed { n, e ->
                                if (n > 0) ListDivider()
                                ListRow(
                                    if (e.gave) "You gave" else "You got", listOf(e.dateText, e.account, e.note).filter { it.isNotEmpty() }.joinToString(" · "), "loan_history_${e.id}",
                                    onClick = { onOpenEntry(e.id) }, onClickLabel = "Open", chevron = false, amount = e.amountText,
                                )
                            }
                        }
                    }
                }
                if (selected.entries == 0) item {
                    TextButton(onClick = { onRemove(selected.id) }, modifier = Modifier.padding(top = Space.S).heightIn(min = 48.dp).testTag("loan_remove")) { Text("Remove ${selected.name} from the list") }
                }
            }
        }
    }
}

/**
 * The head (decision 30): "You get back ₹X" / "You owe ₹X" / "All settled" from the people only, and "₹A owed to you · ₹B you owe" under it ([LoansUi.owedToYou], [LoansUi.youOwe], each part tagged).
 * Money expected back for an expense is not a loan: it stays in its own card below.
 */
@Composable
private fun PeopleHead(ui: LoansUi) {
    if (ui.rows.isEmpty()) return
    val net = ui.rows.sumOf { it.minor }
    val owed = ui.rows.filter { it.minor > 0 }.sumOf { it.minor }
    val owe = ui.rows.filter { it.minor < 0 }.sumOf { -it.minor }
    Column(Modifier.fillMaxWidth().padding(top = Space.XS), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (owed == 0L && owe == 0L) {
            Text("All settled", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("loans_net"))
        } else {
            val exact = Money(kotlin.math.abs(net), BaseCurrency.current).formatted()
            HeroFigure(if (net >= 0) "You get back" else "You owe", exact.wholeAmounts(), null, figureTag = "loans_net", figureSpoken = exact)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.XS)) {
            Text("${ui.owedToYou} owed to you", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("loans_owed"))
            Text("·", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("${ui.youOwe} you owe", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("loans_owe"))
        }
    }
}

/** A person's initial on a soft tile (decorative: the row says the name). */
@Composable
private fun Initial(name: String) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        Text(name.trim().take(1).uppercase(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One expense waiting for money to come back: title and what is still expected, who and when, the detail, then "Not expecting it | Got it back" (decision 32: the card goes, the Undo bar says what happened). */
@Composable
private fun WaitingCard(w: app.expenses.WaitingRowUi, onGot: () -> Unit, onNotExpecting: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(bottom = Space.S).standardCard().padding(Space.L).testTag("waiting_row_${w.title}"),
        verticalArrangement = Arrangement.spacedBy(Space.XS),
    ) {
        TrailingOrBelow(
            gap = Space.M, belowAtEnd = true,
            main = { Text(w.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium) },
            trailing = { Text(w.remainingText, style = NumberStyle.Row, textAlign = TextAlign.End, modifier = Modifier.testTag("waiting_amount_${w.title}")) },
        )
        Text(listOf(w.whoText, w.dateText).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("waiting_who_${w.title}"))
        Text(w.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("waiting_detail_${w.title}"))
        ButtonPair("Not expecting it", onNotExpecting, "waiting_close_${w.title}", "Got it back", onGot, "waiting_got_${w.title}", Modifier.padding(top = Space.S))
    }
}

/**
 * Money came back for an expense: where it came into (the expense's own account to start with) and how much (what is still expected to start with, part of it is fine).
 * It is recorded as a refund of the expense, so the spending goes down by that much.
 */
@Composable
private fun GotItBackDialog(w: app.expenses.WaitingRowUi, accounts: List<app.expenses.AccountUi>, onGot: (String, String, String, (String?) -> Unit) -> Unit, onClose: () -> Unit) {
    var account by rememberSaveable(w.id) { mutableStateOf(w.accountId.ifEmpty { accounts.firstOrNull()?.id.orEmpty() }) }
    var amount by rememberSaveable(w.id) { mutableStateOf(w.remainingPlain) }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        modifier = Modifier.testTag("got_dialog"),
        title = { Text("Got it back: ${w.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                androidx.compose.material3.OutlinedTextField(
                    value = amount, onValueChange = { v -> if (v.all { it.isDigit() || it == '.' }) { amount = v; problem = null } },
                    label = { Text("Amount that came back") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("got_amount"),
                )
                Text("Came into", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    accounts.forEach { a -> FilterChip(selected = a.id == account, onClick = { account = a.id }, label = { Text(a.name) }, modifier = Modifier.testTag("got_account_${a.name}")) }
                }
                Text("Part of it is fine: the rest stays waiting. It is recorded as a refund of the expense.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("got_problem")) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { busy = true; onGot(w.id, account, amount) { p -> busy = false; if (p == null) onClose() else problem = p } },
                enabled = account.isNotEmpty() && !busy, modifier = Modifier.testTag("got_ok"),
            ) { Text("Record") }
        },
        dismissButton = { TextButton(onClick = onClose, modifier = Modifier.testTag("got_cancel")) { Text("Cancel") } },
    )
}

/** "due 15 Jan" / "overdue since 2 Jan" under a person's row (release 0.21). */
@Composable
private fun DueLine(r: LoanRowUi, tag: String) {
    Text(
        r.dueText, style = MaterialTheme.typography.bodySmall, color = if (r.overdue) Signal.watch else MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = if (r.overdue) FontWeight.SemiBold else null, modifier = Modifier.testTag(tag),
    )
}

/** A person's UPI ID: typed, checked when saved ("Enter a UPI ID like name@bank."), removed when left empty. Only stored on this phone. */
@Composable
private fun UpiIdDialog(p: LoanRowUi, onSet: (String, String, (String?) -> Unit) -> Unit, onClose: () -> Unit) {
    var text by rememberSaveable(p.id) { mutableStateOf(p.upiId) }
    var problem by remember { mutableStateOf<String?>(null) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose, modifier = Modifier.testTag("loan_upi_dialog"),
        title = { Text("${p.name}'s UPI ID") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.S)) {
                androidx.compose.material3.OutlinedTextField(
                    text, { text = it.take(app.expenses.core.domain.UpiId.MAX); problem = null }, singleLine = true, placeholder = { Text("name@bank") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth().testTag("loan_upi_field"),
                )
                Text(problem ?: "It stays on this phone. Leave it empty to remove it.", style = MaterialTheme.typography.bodySmall,
                    color = if (problem != null) Signal.watch else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("loan_upi_note"))
            }
        },
        confirmButton = { TextButton(onClick = { onSet(p.id, text) { why -> if (why == null) onClose() else problem = why } }, modifier = Modifier.heightIn(min = 48.dp).testTag("loan_upi_save")) { Text("Save") } },
        dismissButton = { TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp).testTag("loan_upi_cancel")) { Text("Cancel") } },
    )
}

/** The day the balance with a person is due back: a date picker, with Remove when one is set. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DueDateDialog(p: LoanRowUi, onSet: (Long?) -> Unit, onClose: () -> Unit) {
    val state = androidx.compose.material3.rememberDatePickerState(initialSelectedDateMillis = p.dueDay?.let { it * 86_400_000L })
    androidx.compose.material3.DatePickerDialog(
        onDismissRequest = onClose, modifier = Modifier.testTag("loan_due_dialog"),
        confirmButton = { TextButton(onClick = { state.selectedDateMillis?.let { onSet(it.floorDiv(86_400_000L)) }; onClose() }, enabled = state.selectedDateMillis != null, modifier = Modifier.heightIn(min = 48.dp).testTag("loan_due_ok")) { Text("Done") } },
        dismissButton = {
            Row {
                if (p.dueDay != null) TextButton(onClick = { onSet(null); onClose() }, modifier = Modifier.heightIn(min = 48.dp).testTag("loan_due_remove")) { Text("Remove") }
                TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp).testTag("loan_due_cancel")) { Text("Cancel") }
            }
        },
    ) { androidx.compose.material3.DatePicker(state = state) }
}

/**
 * "Ask for ₹X" (release 0.21, plan decision 2): the message as it will be sent (figures masked here under Hide amounts; the message itself carries the amount), your own UPI ID (optional, kept
 * for next time), and Share, which hands the words to the apps the person picks. Nothing is sent by this app.
 */
@Composable
private fun AskDialog(p: LoanRowUi, myUpiId: String, onSetMyUpi: (String, (String?) -> Unit) -> Unit, onShare: (String) -> Unit, onClose: () -> Unit) {
    var upi by rememberSaveable(p.id) { mutableStateOf(myUpiId) }
    var problem by remember { mutableStateOf<String?>(null) }
    val message = app.expenses.core.domain.AskMessage.text(p.name, p.amountText, app.expenses.core.domain.UpiId.normalize(upi))
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose, modifier = Modifier.testTag("ask_sheet"),
        title = { Text("Ask ${p.name} for ${p.amountText.wholeAmounts()}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.S)) {
                Text(message, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth().standardCard().padding(Space.M).testTag("ask_preview"))
                androidx.compose.material3.OutlinedTextField(
                    upi, { upi = it.take(app.expenses.core.domain.UpiId.MAX); problem = null }, singleLine = true, label = { Text("Your UPI ID (optional)") }, placeholder = { Text("name@bank") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth().testTag("ask_my_upi"),
                )
                Text(problem ?: "The message includes the amount. You choose the app it goes through.", style = MaterialTheme.typography.bodySmall,
                    color = if (problem != null) Signal.watch else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("ask_note"))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSetMyUpi(upi) { why -> if (why != null) problem = why else { onShare(message); onClose() } }
            }, modifier = Modifier.heightIn(min = 48.dp).testTag("ask_share")) { Text("Share") }
        },
        dismissButton = { TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp).testTag("ask_cancel")) { Text("Cancel") } },
    )
}
