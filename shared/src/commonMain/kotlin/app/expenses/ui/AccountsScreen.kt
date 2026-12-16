package app.expenses.ui

import app.expenses.core.domain.BaseCurrency
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.RequestQuote
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import app.expenses.core.domain.AccountsPage
import app.expenses.core.domain.ledger.AccountType
import app.expenses.core.domain.wholeAmounts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.FlowRow
import app.expenses.ACCOUNT_TYPE_LABELS
import app.expenses.AccountRowUi
import app.expenses.core.domain.CardNetwork
import app.expenses.core.domain.CardTier
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.formatted

/**
 * Where the money is kept: banks, cash, wallets, cards and loans, each with its balance. A card or loan shows what is owed. An account
 * that has entries cannot be deleted, only archived (hidden from pickers, history and balance kept); one with none can be deleted.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsScreen(
    rows: List<AccountRowUi>,
    onBack: () -> Unit,
    onSave: (id: String?, name: String, type: String, opening: String, network: String?, tier: String?, last4: String, done: (String?) -> Unit) -> Unit,
    onArchive: (String, Boolean) -> Unit,
    onDelete: (String) -> Unit,
    onSaveCard: (id: String, statementDay: String, dueDay: String, minPercent: String, remindDays: String, done: (String?) -> Unit) -> Unit,
    onClearCard: (String) -> Unit,
    onSetCreditLimit: (id: String, limit: String) -> Unit = { _, _ -> },
    /** "See its transactions": Home's list narrowed to this account. */
    onShowEntries: ((String) -> Unit)? = null,
    /** The balance-based safe to spend, once it is worked out (a moment after the page opens), and the switch for showing it on Home. */
    safeToSpend: app.expenses.SafeToSpendUi? = null,
    onSafeToSpendOnHome: (Boolean) -> Unit = {},
    /** "Fix this balance": the account, what the bank app says, whether it is the second choice (in credit or overdrawn), and where the reason goes if it is refused (null: done). */
    onFixBalance: (id: String, amount: String, other: Boolean, done: (String?) -> Unit) -> Unit = { _, _, _, done -> done(null) },
    /** "Dismiss" on the hint that earlier spending seems to be missing from a card. */
    onDismissFixHint: (String) -> Unit = {},
) {
    var editing by remember { mutableStateOf<AccountRowUi?>(null) }
    var fixing by rememberSaveable { mutableStateOf<String?>(null) } // the account whose balance is being fixed: its dialog is drawn over the Edit account one (or over the page, from the hint or the chooser)
    var choosing by rememberSaveable { mutableStateOf(false) } // "A balance looks wrong?": which account (decision 6)
    var archivedOpen by rememberSaveable { mutableStateOf(false) }
    var safeOpen by rememberSaveable { mutableStateOf(false) }
    if (safeOpen && safeToSpend != null) SafeToSpendDialog(safeToSpend, onClose = { safeOpen = false }, onShowOnHome = onSafeToSpendOnHome)
    var creating by rememberSaveable { mutableStateOf(false) }
    val active = rows.filter { !it.archived }
    val archived = rows.filter { it.archived }
    val currency = BaseCurrency.current
    val totals = remember(active) { AccountsPage.totals(active.map { AccountsPage.Balance(AccountType.valueOf(it.type), it.balanceMinor) }) }
    val whole = { m: Long -> Money(m, currency).formatted().wholeAmounts() }
    Scaffold(
        // the board's "+" in the header (decision 3): the old button's words are its spoken name and its tag is the old one
        topBar = { ScreenHeader("Accounts", onBack, "back", actions = { HeaderAddButton("Add account", "add_account") { creating = true } }) },
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize().testTag("accounts_list"),
            contentPadding = PaddingValues(start = Space.L, end = Space.L, bottom = Space.XXL), verticalArrangement = Arrangement.spacedBy(Space.S),
        ) {
            item(key = "head") {
                HeroFigure(
                    AccountsPage.label(totals), whole(totals.net), AccountsPage.heldOwed(totals, whole),
                    labelTag = "net_worth_label", figureTag = "net_worth", lineTag = "accounts_held_owed", figureSpoken = Money(totals.net, currency).formatted(),
                )
            }
            // the balance-based safe to spend stays as one row under the header line (decision 7)
            if (safeToSpend != null) item(key = "safe") { ListCard { SafeToSpendLine(safeToSpend, "safe_to_spend_line", onClick = { safeOpen = true }, compact = true) } }
            // a credit card that shows extra money after a payment: a gentle hint, once, for the first such card (answering it shows the next)
            rows.firstOrNull { it.fixHint }?.let { card ->
                item(key = "fix_hint_${card.id}") { FixBalanceHint(card, onFix = { fixing = card.id }, onDismiss = { onDismissFixHint(card.id) }, modifier = Modifier.animateItem()) }
            }
            // the board's groups (decision 5): Bank and cash, Credit cards, Loans and others; a card is a card of its own (its limit and due lines)
            for (g in AccountsPage.Group.entries) {
                val inGroup = active.filter { AccountsPage.group(AccountType.valueOf(it.type)) == g }
                if (inGroup.isEmpty()) continue
                item(key = "group_${g.name}") { ListGroupLabel(g.label, tag = "accounts_group_${g.name.lowercase()}") }
                if (g == AccountsPage.Group.CARDS) items(inGroup, key = { it.id }) { a -> ListCard(Modifier.animateItem()) { AccountListRow(a) { editing = a } } }
                else item(key = "card_${g.name}") {
                    ListCard(Modifier.animateItem()) { inGroup.forEachIndexed { i, a -> if (i > 0) ListDivider(); AccountListRow(a) { editing = a } } }
                }
            }
            item(key = "tools") {
                ListCard(Modifier.padding(top = Space.S)) {
                    ListRow(
                        "A balance looks wrong?", "Type what your bank shows; the starting balance moves to match", "fix_balance_row",
                        onClick = { if (active.size == 1) fixing = active.first().id else choosing = true }, onClickLabel = "Fix a balance",
                    )
                    if (archived.isNotEmpty()) {
                        ListDivider()
                        ListRow(
                            "Archived · ${archived.size}", null, "accounts_archived", onClick = { archivedOpen = !archivedOpen }, chevron = false, titleTag = "accounts_archived_title",
                            onClickLabel = if (archivedOpen) "Fold" else "Unfold",
                            amountLine = if (archivedOpen) "Hide" else "Show",
                        )
                        if (archivedOpen) archived.forEach { a -> ListDivider(); AccountListRow(a) { editing = a } }
                    }
                }
            }
        }
    }
    if (choosing) AccountChooser(active, onPick = { choosing = false; fixing = it }, onClose = { choosing = false })
    if (creating) AccountDialog(null, rows, { creating = false }, onSave, onArchive, onDelete, onSaveCard, onClearCard, onSetCreditLimit)
    editing?.let { e -> AccountDialog(rows.firstOrNull { it.id == e.id } ?: e, rows, { editing = null }, onSave, onArchive, onDelete, onSaveCard, onClearCard, onSetCreditLimit, onShowEntries, onFixThis = { fixing = it }) }
    // once fixed, the page already shows the new balance: the dialog goes, and the Edit account dialog under it with it
    fixing?.let { id -> rows.firstOrNull { it.id == id }?.let { row -> FixBalanceDialog(row, onFixBalance, onClose = { fixing = null }, onFixed = { fixing = null; editing = null }) } }
}

/** What a row says under the name (board): "Visa ··9012" for a card, "Bank ··4417", "In your wallet" for cash. */
private fun AccountRowUi.kindLine(): String {
    val digits = last4?.takeIf { it.isNotEmpty() }?.let { "\u00B7\u00B7$it" }
    return when (type) {
        "CREDIT_CARD" -> listOfNotNull(network?.let { n -> CardNetwork.entries.firstOrNull { it.name == n }?.takeIf { it != CardNetwork.OTHER }?.label } ?: typeLabel, digits).joinToString(" ")
        "CASH" -> if (digits == null) "In your wallet" else "Cash $digits"
        else -> listOfNotNull(typeLabel, digits).joinToString(" ")
    }
}

private fun AccountRowUi.icon() = when (type) {
    "CASH" -> Icons.Outlined.Payments
    "WALLET" -> Icons.Outlined.AccountBalanceWallet
    "CREDIT_CARD" -> Icons.Outlined.CreditCard
    "LOAN" -> Icons.Outlined.RequestQuote
    else -> Icons.Outlined.AccountBalance
}

/**
 * One account as a row (board): its tile, name and kind, the balance at the end (what is owed without a minus, with "owed" under it), and for a card the limit bar with "15% of ₹50,000 limit" and where
 * its latest statement stands ("Due 28 Nov · ₹7,297.00 left · minimum about ₹365.00", amber while something is left to pay). The row is one button that opens the account. Tags: `account_<name>` (row),
 * `balance_<name>`, `tile_limit_bar_<name>`, `tile_limit_use_<name>`, `card_status_<name>`.
 */
@Composable
private fun AccountListRow(a: AccountRowUi, onClick: () -> Unit) {
    val card = a.card?.takeIf { a.type == "CREDIT_CARD" }
    val limit = card?.limitShort.orEmpty()
    val status = card?.statusText.orEmpty()
    ListRow(
        a.name, a.kindLine(), "account_${a.name}", onClick = onClick, onClickLabel = "Open ${a.name}", chevron = false,
        leading = { ListIconTile(a.icon()) },
        amount = shownBalance(a), amountTag = "balance_${a.name}",
        amountLine = if (a.owed) "owed" else null,
        below = if (card == null || (limit.isEmpty() && status.isEmpty())) null else ({
            if (limit.isNotEmpty()) {
                ListBar(card.limitFraction, Modifier.padding(top = Space.XS), color = if (card.limitFraction >= 1f) Signal.over else MaterialTheme.colorScheme.primary, tag = "tile_limit_bar_${a.name}")
                Text(limit, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("tile_limit_use_${a.name}"))
            }
            if (status.isNotEmpty()) Text(
                status, style = MaterialTheme.typography.bodySmall, color = if (card.dueShort.isNotEmpty()) Signal.watch else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("card_status_${a.name}"),
            )
        }),
    )
}

/** "A balance looks wrong?" with several accounts: which one (decision 6). Each is a 48 dp row (`fix_balance_pick_<name>`); a tap opens Fix balance for it. */
@Composable
private fun AccountChooser(accounts: List<AccountRowUi>, onPick: (String) -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Which balance looks wrong?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).testTag("fix_balance_chooser")) {
                accounts.forEach { a ->
                    // names only: a dialog is narrow, and Fix balance shows the balance next
                    ListRow(a.name, a.kindLine(), "fix_balance_pick_${a.name}", onClick = { onPick(a.id) }, leading = { ListIconTile(a.icon()) })
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp).testTag("fix_balance_chooser_cancel")) { Text("Cancel") } },
    )
}

@Composable
private fun AccountDialog(
    existing: AccountRowUi?,
    all: List<AccountRowUi>,
    onClose: () -> Unit,
    onSave: (String?, String, String, String, String?, String?, String, (String?) -> Unit) -> Unit,
    onArchive: (String, Boolean) -> Unit,
    onDelete: (String) -> Unit,
    onSaveCard: (String, String, String, String, String, (String?) -> Unit) -> Unit,
    onClearCard: (String) -> Unit,
    onSetCreditLimit: (id: String, limit: String) -> Unit = { _, _ -> },
    onShowEntries: ((String) -> Unit)? = null,
    /** "Fix this balance" for this account: the page opens that dialog over this one. */
    onFixThis: (String) -> Unit = {},
) {
    var cardOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var name by rememberSaveable(existing?.id) { mutableStateOf(existing?.name ?: "") }
    var type by rememberSaveable(existing?.id) { mutableStateOf(existing?.type ?: "BANK") }
    var opening by rememberSaveable(existing?.id) { mutableStateOf(existing?.openingText ?: "") }
    var network by rememberSaveable(existing?.id) { mutableStateOf(existing?.network) }
    var tier by rememberSaveable(existing?.id) { mutableStateOf(existing?.tier) }
    var last4 by rememberSaveable(existing?.id) { mutableStateOf(existing?.last4 ?: "") }
    var problem by remember { mutableStateOf<String?>(null) }
    val liability = type == "CREDIT_CARD" || type == "LOAN"
    val onlyActive = existing != null && !existing.archived && all.count { !it.archived } == 1
    if (cardOpen && existing != null) CardTermsDialog(existing, onSaveCard, onClearCard, onSetCreditLimit) { cardOpen = false }
    // deleting cannot be taken back (an account with no entries has nothing to restore it from), so it is asked about once more
    if (confirmDelete && existing != null) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete ${existing.name}?") },
        text = { Text("It has no entries, so no history is lost, but the account is gone for good. You can make a new one any time.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete(existing.id); onClose() }, modifier = Modifier.testTag("account_delete_confirm")) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }, modifier = Modifier.testTag("account_delete_cancel")) { Text("Keep it") } },
    )
    AlertDialog(
        modifier = Modifier.padding(bottom = dialogKeyboardRoom()),
        onDismissRequest = onClose,
        title = { Text(if (existing == null) "New account" else "Edit account") },
        text = {
            // The dialog always leaves room for the keyboard below it (it comes up by itself when the dialog opens), so its content scrolls above the keyboard and Save and Cancel stay in view.
            // The room is fixed, so nothing moves when the keyboard comes: resizing the window for it made taps miss.
            // what the balance is now comes right under the name, so at 200% it is in view; while more is below, the last lines fade out (as the Add form's): a line half under the edge reads as "scroll", not as cut
            val scroll = rememberScrollState()
            Column(Modifier.then(if (scroll.canScrollForward) Modifier.fadeBottomEdge(FORM_EDGE_FADE_DP.dp) else Modifier).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it; problem = null }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("account_name"))
                // what the balance is now and the way to correct it (the opening balance below is what the balance started from, which is not what most people mean by a wrong balance)
                if (existing != null) FixBalanceSection(existing, onOpen = { onFixThis(existing.id) })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ACCOUNT_TYPE_LABELS.forEach { (key, label) -> FilterChip(selected = type == key, onClick = { type = key; problem = null }, label = { Text(label) }, modifier = Modifier.testTag("type_$key")) }
                }
                OutlinedTextField(
                    opening, { opening = it; problem = null },
                    label = { Text(if (liability) "Amount owed today (optional)" else "Balance today (optional)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().testTag("account_opening"),
                )
                Text(
                    if (liability) "What you owe before your first entry here. Leave empty if nothing." else "What it holds before your first entry here. Later entries add to or take from this.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (type == "CREDIT_CARD") {
                    if (existing != null && existing.type == "CREDIT_CARD") {
                        TextButton(onClick = { cardOpen = true }, modifier = Modifier.testTag("card_dates")) { Text(if (existing.card == null) "Set billing dates and reminders" else "Billing dates: ${existing.card.termsText}") }
                    } else Text("Save the card first, then add its billing dates to get due-date reminders.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (existing != null && existing.hasCardSummary) existing.card?.let { c ->
                        Text("Card summary", style = MaterialTheme.typography.labelMedium, modifier = Modifier.testTag("card_summary_title"))
                        CardSummaryLines(c, Triple("card_cycle_spend", "card_limit_use", "card_due_line"), MaterialTheme.colorScheme.onSurface, barColor = limitBarColors(), trackColor = MaterialTheme.colorScheme.surfaceVariant)
                    }
                
                    Text("Card network", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CardNetwork.entries.forEach { n -> FilterChip(selected = network == n.name, onClick = { network = if (network == n.name) null else n.name }, label = { Text(n.label) }, modifier = Modifier.testTag("network_${n.name}")) }
                    }
                    Text("Card tier", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CardTier.entries.forEach { t -> FilterChip(selected = tier == t.name, onClick = { tier = if (tier == t.name) null else t.name }, label = { Text(t.label) }, modifier = Modifier.testTag("tier_${t.name}")) }
                    }
                    Text("The tile takes the look of its network and tier. Premium is for Signature, Infinite, World and similar cards.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                
                }
                OutlinedTextField(
                    last4, { v ->
                        // a paste such as "XX7710" or "**** 7710" keeps its digits (the last four); a fifth key typed after four digits is ignored
                        val digits = v.filter { it.isDigit() }
                        last4 = if (digits.length > 4 && v.length - last4.length <= 1) last4 else digits.takeLast(4)
                        problem = null
                    }, label = { Text("Last 3 or 4 digits (optional)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth().testTag("account_last4"),
                )
                Text("Of the card or the account number, as your bank's texts show it. It lets a text or a bill find this account by itself. Some banks show only 3 digits; enter what your bank texts show.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("account_last4_help"))
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("account_problem")) }
                if (existing != null) {
                    Spacer(Modifier.height(4.dp))
                    if (onShowEntries != null && !existing.archived) TextButton(onClick = { onShowEntries(existing.id); onClose() }, modifier = Modifier.testTag("account_show_entries")) { Text("See its transactions on Home") }
                    if (existing.archived) TextButton(onClick = { onArchive(existing.id, false); onClose() }, modifier = Modifier.testTag("account_unarchive")) { Text("Restore to the pickers") }
                    else TextButton(onClick = { onArchive(existing.id, true); onClose() }, enabled = !onlyActive && existing.savedItems == 0L, modifier = Modifier.testTag("account_archive")) { Text(if (onlyActive) "Archive (keep one active account)" else "Archive: hide it, keep its history") }
                    if (!existing.archived && existing.savedItems > 0L) Text("${existing.savedItems} repeating items or quick entries post to it. Change them first, then archive it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("account_saved_note"))
                    if (existing.usage == 0L) TextButton(onClick = { confirmDelete = true }, enabled = !onlyActive, modifier = Modifier.testTag("account_delete")) { Text("Delete") }
                    else Text("It has ${existing.usage} entries or saved items, so it can be archived but not deleted.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(existing?.id, name, type, opening, network, tier, last4) { p -> if (p == null) onClose() else problem = p } }, modifier = Modifier.testTag("account_save")) { Text("Save") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

/** The billing dates of a credit card. Days are 1 to 28 so every month has them. */
@Composable
private fun CardTermsDialog(a: AccountRowUi, onSave: (String, String, String, String, String, (String?) -> Unit) -> Unit, onClear: (String) -> Unit, onSetLimit: (String, String) -> Unit, onClose: () -> Unit) {
    var limit by rememberSaveable(a.id) { mutableStateOf(a.card?.creditLimit.orEmpty()) }
    var statement by rememberSaveable(a.id) { mutableStateOf(a.card?.statementDay?.toString() ?: "") }
    var due by rememberSaveable(a.id) { mutableStateOf(a.card?.dueDay?.toString() ?: "") }
    var percent by rememberSaveable(a.id) { mutableStateOf(a.card?.minDuePercent?.toString() ?: "5") }
    var remind by rememberSaveable(a.id) { mutableStateOf(a.card?.remindDaysBefore?.toString() ?: "3") }
    var problem by remember { mutableStateOf<String?>(null) }
    @Composable fun field(value: String, label: String, tag: String, set: (String) -> Unit) =
        OutlinedTextField(value, { v -> if (v.all { it.isDigit() } && v.length <= 3) { set(v); problem = null } }, label = { Text(label) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth().testTag(tag))
    AlertDialog(
        modifier = Modifier.padding(bottom = dialogKeyboardRoom()),
        onDismissRequest = onClose,
        title = { Text("${a.name}: billing dates") },
        text = {
            // As in Edit account: room is left for the keyboard, so Save and Cancel stay above it.
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                field(statement, "Statement day (1 to 28)", "card_statement_day") { statement = it }
                field(due, "Payment due day (1 to 28)", "card_due_day") { due = it }
                field(percent, "Minimum due, percent of the statement", "card_min_percent") { percent = it }
                field(remind, "Remind this many days before (0 to 10)", "card_remind_days") { remind = it }
                OutlinedTextField(limit, { v -> if (v.all { it.isDigit() || it == '.' } && v.length <= 12) limit = v }, label = { Text("Credit limit, optional") }, supportingText = { Text("For a notice at 80% and 100% of it") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().testTag("card_limit"))
                Text("Both days are on your card statement. The minimum is only an estimate; your statement has the exact figure. You get one reminder ahead and one on the due day, and none once the statement is paid.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("card_problem")) }
                if (a.card != null) TextButton(onClick = { onClear(a.id); onClose() }, modifier = Modifier.testTag("card_clear")) { Text("Remove billing dates") }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(a.id, statement, due, percent, remind) { p -> if (p == null) { onSetLimit(a.id, limit); onClose() } else problem = p } }, modifier = Modifier.testTag("card_save")) { Text("Save") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}
