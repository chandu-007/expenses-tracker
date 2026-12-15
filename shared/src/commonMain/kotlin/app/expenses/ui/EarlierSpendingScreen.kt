package app.expenses.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.expenses.AccountUi
import app.expenses.CategoryUi
import app.expenses.core.domain.EarlierSpending
import app.expenses.epochDay
import app.expenses.formatDate
import app.expenses.localDateOfEpochDay
import app.expenses.todayLocal

/** How many category chips the fast form shows before "More". */
private const val EARLIER_CHIPS = 8

/** How many of the entries added in this visit are listed. */
private const val EARLIER_LISTED = 5

/**
 * "Bring in earlier spending": for a person who started the app after already spending, so balances and cards look wrong. One calm page with the three ways to catch up and the order to try them in,
 * and no new importer: the first opens the statement importer that already exists (More, Your data), the second is a fast form that keeps its date and category between entries so the next one is only
 * an amount, the third opens Accounts, where the opening balance and "Fix this balance" are. Texts cannot be searched back in time, and the page says why.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EarlierSpendingScreen(
    accounts: List<AccountUi>, categories: List<CategoryUi>,
    onImportStatement: () -> Unit, onOpenAccounts: () -> Unit,
    onAdd: (amount: String, categoryId: String, accountId: String, epochDay: Long, note: String, done: (String?) -> Unit) -> Unit,
    onBack: () -> Unit,
) {
    // board Earlier (Slice 167, decisions 33 and 34): the board's question and line, three numbered cards in order, the long words behind "How?", the note about old texts at the end
    var adding by rememberSaveable { mutableStateOf(false) }
    Scaffold(topBar = { ScreenHeader("Earlier spending", onBack, "earlier_spending_back") }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.L, vertical = Space.S).testTag("earlier_spending"), verticalArrangement = Arrangement.spacedBy(Space.M)) {
            Text("Started after you'd already spent?", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() }.testTag("earlier_spending_title"))
            Text(
                "Three ways to fill the gap. Do them in this order and your balances will match your bank.",
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("earlier_spending_intro"),
            )
            HowLink(
                "The best order", "Best order: 1, then 2 for what the statement missed, then 3 so the balances match your bank app. Do as many as you like and stop whenever you want.",
                "earlier_spending_order_how", textTag = "earlier_spending_order",
            )
            Way(1, "Bring in a statement", "The most exact way: a statement from your bank or card app, checked before anything is saved.", "earlier_spending_way_statement") {
                HowLink(
                    "Bring in a statement", "Download it as a CSV, Excel or PDF file (or take a photo of one) and choose it here. You check how it was read before anything is saved, and importing the same file twice adds nothing new.",
                    "earlier_spending_statement_details",
                )
                Button(onClick = onImportStatement, modifier = Modifier.heightIn(min = 48.dp).testTag("earlier_spending_import")) { Text("Choose a statement") }
            }
            Way(2, "Add what it missed", "Each one an expense on the day you choose; the date, category and account stay for the next.", "earlier_spending_way_manual") {
                if (!adding) OutlinedButton(onClick = { adding = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("earlier_spending_add_open")) { Text("Add an old expense") }
                else QuickAdd(accounts, categories, onAdd)
            }
            Way(3, "Match your balances", "Give each account the balance it had when you started, or match what your bank app says today.", "earlier_spending_way_balances") {
                HowLink(
                    "Match your balances", "If an account already held money, or a card already owed some, when you started, give it that opening balance. Or use Fix this balance on an account to match what your bank app says today: it moves the opening balance and adds no entry.",
                    "earlier_spending_balances_details",
                )
                OutlinedButton(onClick = onOpenAccounts, modifier = Modifier.heightIn(min = 48.dp).testTag("earlier_spending_balances")) { Text("Open Accounts") }
            }
            Text(
                "The app never looks through texts already on your phone. It only reads bank texts that arrive after you turn capture on.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.XS).testTag("earlier_spending_no_scan"),
            )
        }
    }
}

/** A numbered card (board): the round number, the title, one line, then its action. */
@Composable
private fun Way(n: Int, title: String, line: String, tag: String, content: @Composable () -> Unit) {
    ListCard(tag = tag) {
        Row(Modifier.fillMaxWidth().padding(Space.L), horizontalArrangement = Arrangement.spacedBy(Space.M)) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Text("$n", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.S)) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                content()
            }
        }
    }
}

/**
 * The fast form: the date starts on the last day of last month and stays where it was put, the category and the account stay too, so each following entry is an amount and one tap. What was added in
 * this visit is listed under it, so it is plain that the entry went in.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun QuickAdd(accounts: List<AccountUi>, categories: List<CategoryUi>, onAdd: (String, String, String, Long, String, (String?) -> Unit) -> Unit) {
    var day by rememberSaveable { mutableStateOf(EarlierSpending.lastMonthEnd(todayLocal()).epochDay()) }
    var amount by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("") }
    var account by rememberSaveable { mutableStateOf("") }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var pickingCategory by rememberSaveable { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val added = remember { mutableStateListOf<String>() }
    var addedCount by rememberSaveable { mutableStateOf(0) }
    val offered = offeredCategories(categories, income = false)
    val chips = (offered.take(EARLIER_CHIPS) + offered.filter { it.id == category }).distinctBy { it.id }
    val accountId = account.ifEmpty { accounts.firstOrNull()?.id.orEmpty() }
    val date = localDateOfEpochDay(day)
    fun save() {
        if (busy) return
        busy = true; problem = null
        val shown = amount.trim()
        onAdd(amount, category, accountId, day, note) { p ->
            busy = false
            if (p == null) {
                val name = offered.firstOrNull { it.id == category }?.name
                added.add(0, "$shown on ${formatDate(date, "d MMM yyyy")}" + (name?.let { " · $it" } ?: ""))
                addedCount++
                amount = ""; note = ""
            } else problem = p
        }
    }

    Text("Each entry is an expense on the day you choose. The date, category and account stay as they are, so the next one is only an amount.", style = MaterialTheme.typography.bodyMedium)
    OutlinedButton(onClick = { pickingDate = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("earlier_spending_date")) { Text("Date: ${formatDate(date, "EEE, d MMM yyyy")}") }
    OutlinedTextField(
        amount, { amount = it; problem = null }, label = { Text("Amount") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { if (amount.isNotBlank()) save() }),
        modifier = Modifier.fillMaxWidth().testTag("earlier_spending_amount"),
    )
    if (offered.isNotEmpty()) {
        Text("Category", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            chips.forEach { c -> FilterChip(selected = c.id == category, onClick = { category = if (category == c.id) "" else c.id }, label = { Text(c.name) }, modifier = Modifier.heightIn(min = 48.dp).testTag("earlier_spending_category_${c.id}")) }
            if (offered.size > chips.size) AssistChip(onClick = { pickingCategory = true }, label = { Text("More (${offered.size - chips.size})") }, modifier = Modifier.heightIn(min = 48.dp).testTag("earlier_spending_more_categories"))
        }
    }
    if (accounts.size > 1) {
        Text("Account", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            accounts.forEach { a -> FilterChip(selected = a.id == accountId, onClick = { account = a.id }, label = { Text(a.name) }, modifier = Modifier.heightIn(min = 48.dp).testTag("earlier_spending_account_${a.id}")) }
        }
    }
    OutlinedTextField(note, { note = it }, label = { Text("Note (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("earlier_spending_note"))
    problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("earlier_spending_problem")) }
    Button(onClick = { save() }, enabled = amount.isNotBlank() && accountId.isNotEmpty() && !busy, modifier = Modifier.heightIn(min = 48.dp).testTag("earlier_spending_add")) { Text("Add this expense") }
    if (accounts.isEmpty()) Text("Add an account first (step 3): an expense needs somewhere to come from.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("earlier_spending_no_account"))
    if (addedCount > 0) Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("earlier_spending_added"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(if (addedCount == 1) "1 expense added in this visit" else "$addedCount expenses added in this visit", style = MaterialTheme.typography.labelLarge, modifier = Modifier.testTag("earlier_spending_added_count"))
        added.take(EARLIER_LISTED).forEachIndexed { i, line -> Text(line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("earlier_spending_added_$i")) }
    }

    if (pickingDate) {
        val picker = rememberDatePickerState(initialSelectedDateMillis = utcMidnightMillis(date))
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = { TextButton(onClick = { picker.selectedDateMillis?.let { day = pickerDate(it).epochDay() }; pickingDate = false }, modifier = Modifier.testTag("earlier_spending_date_ok")) { Text("Done") } },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text("Cancel") } },
        ) { DatePicker(state = picker) }
    }
    if (pickingCategory) CategoryPickerDialog(offered, category, onPick = { id -> category = id; pickingCategory = false }, onClose = { pickingCategory = false })
}
