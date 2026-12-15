package app.expenses.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.expenses.TransferCandidateRowUi
import app.expenses.TransferCandidatesUi
import app.expenses.TransferGroupUi
import androidx.compose.foundation.layout.PaddingValues
import app.expenses.core.domain.wholeAmounts
import app.expenses.core.domain.formatted
import app.expenses.core.domain.BaseCurrency
import app.expenses.core.domain.Money

/**
 * Entries already in the ledger that look like money moving between the person's own accounts (cash taken out at an ATM, a move from one account to another, a transfer to oneself), found for
 * the person to turn into transfers. Nothing changes until "Make transfers" is pressed for the ticked rows of a group, and that is one step with one Undo. "Not a transfer" keeps a suggestion
 * from coming back. Rows start ticked only for cash withdrawals, and only when there is exactly one Cash account to move the money to.
 *
 * [onMake] gets the group key, the ticked rows' ids and the account to move them to (blank for a move between two accounts, which names both). [onNotOne] gets the group key and the row ids.
 */
@Composable
fun TransferCandidatesScreen(
    state: TransferCandidatesUi?, onBack: () -> Unit, onMake: (String, List<String>, String) -> Unit, onNotOne: (String, List<String>) -> Unit, onShowDismissed: () -> Unit,
    onCreateCash: () -> Unit, onUndo: (String) -> Unit, onUndoGone: (String) -> Unit,
) {
    // board Transfers (Slice 168, decisions 35 to 37): the total, then one card per candidate with "Real spending" and its action, each one step with an Undo; "Mark all N" above a group of 3 or
    // more; the account the money went to is chosen once per group, and only when there is a choice (two or more Cash accounts, or any account for a transfer to yourself)
    var chosen by rememberSaveable { mutableStateOf(listOf<String>()) }
    var creating by rememberSaveable { mutableStateOf(false) }
    val snackbar = rememberUndoSnackbar(state?.undo, onUndo, onUndoGone)
    fun destination(g: TransferGroupUi): String? = chosen.firstOrNull { it.startsWith("${g.key}|") }?.substringAfter('|')?.takeIf { id -> g.destinations.any { it.id == id } } ?: g.suggested
    val currency = BaseCurrency.current

    Scaffold(
        topBar = { ScreenHeader("Transfers counted as spending", onBack, "transfer_candidates_back") },
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbar) },
    ) { padding ->
        if (state == null) return@Scaffold
        if (creating) AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text("Create a Cash account?") },
            text = { Text("You have no Cash account yet. This adds one named Cash with nothing in it, so withdrawals have somewhere to go. You can rename or remove it under Accounts.") },
            confirmButton = { TextButton(onClick = { creating = false; onCreateCash() }, modifier = Modifier.heightIn(min = 48.dp).testTag("transfer_candidates_create_cash_confirm")) { Text("Create Cash") } },
            dismissButton = { TextButton(onClick = { creating = false }, modifier = Modifier.heightIn(min = 48.dp).testTag("transfer_candidates_create_cash_cancel")) { Text("Not now") } },
        )
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).testTag("transfer_candidates_list"),
            contentPadding = PaddingValues(start = Space.L, end = Space.L, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(Space.S),
        ) {
            item(key = "head") {
                Column(verticalArrangement = Arrangement.spacedBy(Space.XS)) {
                    if (state.loading) Text("Looking through your entries…", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = Space.S).testTag("transfer_candidates_loading"))
                    else if (state.groups.isEmpty()) {
                        Text("All sorted.", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = Space.S).testTag("transfer_candidates_empty"))
                        Text("Nothing left to fix. Your spending figures now count only real spending.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        val total = state.groups.sumOf { g -> g.rows.sumOf { it.amountMinor } }
                        HeroFigure(
                            null, Money(total, currency).formatted().wholeAmounts(),
                            "may be counted as spending but only moved between your own accounts. Nothing changes until you choose.",
                            figureTag = "transfer_candidates_total", lineTag = "transfer_candidates_intro",
                        )
                    }
                    state.notice?.let { Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = Space.XS).testTag("transfer_candidates_notice")) }
                }
            }
            for (g in state.groups) {
                val dest = destination(g)
                val destName = g.destinations.firstOrNull { it.id == dest }?.name
                val cash = g.destinations.filter { it.type == "CASH" }
                // a cash withdrawal goes to Cash: a choice only with two or more Cash accounts; a transfer to yourself needs the other account
                val chooser = if (g.key == "cash") cash.size >= 2 else g.destinations.isNotEmpty()
                val offered = if (g.key == "cash") cash else g.destinations
                val ready = g.key == "own" || dest != null
                item(key = "g_${g.key}") {
                    Column(Modifier.fillMaxWidth().testTag("transfer_candidates_group_${g.key}"), verticalArrangement = Arrangement.spacedBy(Space.XS)) {
                        ListGroupLabel("${g.title} · ${g.rows.size}", tag = "transfer_candidates_title_${g.key}")
                        if (chooser) {
                            var menu by rememberSaveable(g.key) { mutableStateOf(false) }
                            TrailingOrBelow(Modifier.fillMaxWidth(), minMain = 120.dp, main = {
                                Text(if (g.key == "cash") "The money went to" else "The other account", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }, trailing = {
                                androidx.compose.foundation.layout.Box {
                                    OutlinedButton(onClick = { menu = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("transfer_candidates_dest_${g.key}")) { Text(destName ?: "Choose an account") }
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        offered.forEach { a -> DropdownMenuItem(text = { Text(a.name) }, onClick = { menu = false; chosen = chosen.filterNot { it.startsWith("${g.key}|") } + "${g.key}|${a.id}" }, modifier = Modifier.heightIn(min = 48.dp).testTag("transfer_candidates_to_${g.key}_${a.name}")) }
                                    }
                                }
                            })
                        }
                        if (g.canCreateCash) TextButton(onClick = { creating = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("transfer_candidates_create_cash")) { Text("Create a Cash account") }
                        if (g.rows.size >= 3) Button(
                            onClick = { onMake(g.key, g.rows.map { it.id }, dest.orEmpty()) }, enabled = ready,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("transfer_candidates_make_${g.key}"),
                        ) { Text("Mark all ${g.rows.size} as transfers") }
                    }
                }
                items(g.rows, key = { "r_${g.key}_${it.id}" }) { r ->
                    CandidateCard(
                        r, g.key, destName, ready,
                        onReal = { onNotOne(g.key, listOf(r.id)) }, onDo = { if (ready) onMake(g.key, listOf(r.id), dest.orEmpty()) },
                    )
                }
            }
            if (state.dismissed > 0) item(key = "dismissed") {
                TextButton(onClick = onShowDismissed, modifier = Modifier.heightIn(min = 48.dp).testTag("transfer_candidates_show_dismissed")) {
                    Text("Show the ${state.dismissed} you marked as real spending")
                }
            }
        }
    }
}

/**
 * One candidate (board): its name and amount, "Bank · 9 Nov · probably went into Cash", the reason, then "Real spending" (`transfer_candidates_not_<id>`) and the action
 * (`transfer_candidates_do_<id>`: "Move to Cash" for a withdrawal, "Mark as transfer" otherwise), off until the account the money went to is known.
 */
@Composable
private fun CandidateCard(r: TransferCandidateRowUi, group: String, destName: String?, ready: Boolean, onReal: () -> Unit, onDo: () -> Unit) {
    val other = if (group == "own") r.toName else destName ?: "…"
    val route = if (r.outgoing) "${r.fromName} → $other" else "$other → ${r.fromName}"
    ListCard(tag = "transfer_candidates_row_${r.id}") {
        ListRow(
            r.title, "${r.dateText} · $route", "transfer_candidates_card_${r.id}", onClick = null,
            titleTag = "transfer_candidates_title_${r.id}", lineTag = "transfer_candidates_route_${r.id}",
            amount = r.amountText, amountTag = "transfer_candidates_amount_${r.id}",
            below = { Text(r.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        )
        ButtonPair(
            "Real spending", onReal, "transfer_candidates_not_${r.id}",
            if (group == "cash") "Move to ${destName ?: "Cash"}" else "Mark as transfer", onDo, "transfer_candidates_do_${r.id}",
            Modifier.padding(start = Space.L, end = Space.L, bottom = Space.M), enabled = true,
        )
        if (!ready) Text(
            if (group == "cash") "Choose where the money went, above." else "Choose the other account, above.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = Space.L, end = Space.L, bottom = Space.M),
        )
    }
}
