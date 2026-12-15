package app.expenses.ui

import androidx.compose.foundation.background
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
) {
    val selected = ui.selected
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
