package app.expenses.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.expenses.AccountUi
import app.expenses.PersonUi
import app.expenses.core.domain.BaseCurrency
import app.expenses.core.domain.BillSplit
import app.expenses.core.domain.EntryDraft
import app.expenses.core.domain.Money
import app.expenses.core.domain.formatted
import app.expenses.core.domain.parseAmount

/*
 * The pickers behind the rows of the entry detail (Slice 138). Each is a plain dialog (the app's alert dialog, as the category list and the date picker of the form already are) that asks for ONE thing and hands the
 * changed entry back; the detail saves it as one field and stays open. They carry the same tags as the form's own controls where they are the same control (`category_option_<id>`, `account_chip_<name>`, `tag_input`).
 */

/** Which account: one row each, the chosen one ticked. */
@Composable
internal fun AccountChoiceDialog(title: String, accounts: List<AccountUi>, selectedId: String, onPick: (String) -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose, title = { Text(title) },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp).testTag("detail_account_list")) {
                items(accounts, key = { it.id }) { a ->
                    Text(
                        a.name + if (a.id == selectedId) "  ✓" else "", style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onPick(a.id) }.padding(vertical = 12.dp).testTag("account_chip_${a.name}"),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose, modifier = Modifier.testTag("detail_picker_close")) { Text("Close") } },
    )
}

/** The tags of the entry: take one off, add a used one with a tap or type a new one; Done saves what is there now (nothing is saved when it is as it was). */
@Composable
internal fun TagsDialog(tags: List<String>, allTags: List<String>, onDone: (List<String>) -> Unit, onClose: () -> Unit) {
    var edited by remember { mutableStateOf(tags) }
    AlertDialog(
        onDismissRequest = onClose, title = { Text("Tags") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { TagsEditor(edited, allTags) { edited = it } } },
        confirmButton = { TextButton(onClick = { if (edited != tags) onDone(edited) else onClose() }, modifier = Modifier.testTag("detail_tags_done")) { Text("Done") } },
        dismissButton = { TextButton(onClick = onClose, modifier = Modifier.testTag("detail_picker_close")) { Text("Cancel") } },
    )
}

/** The note: one field with the keyboard up; Save keeps what is typed. */
@Composable
internal fun NoteDialog(note: String, onSave: (String) -> Unit, onClose: () -> Unit) {
    var typed by rememberSaveable { mutableStateOf(note) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onClose, title = { Text("Note") },
        text = {
            OutlinedTextField(
                typed, { typed = it }, label = { Text("Note") }, modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("detail_note_input"),
                keyboardOptions = KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(typed.trim()) }, modifier = Modifier.testTag("detail_note_save")) { Text("Save") } },
        dismissButton = { TextButton(onClick = onClose, modifier = Modifier.testTag("detail_picker_close")) { Text("Cancel") } },
    )
}

/** A receipt: take a photo or attach a file; the picked one is copied in and attached, and the dialog closes. A refusal is said under the buttons. */
@Composable
internal fun ReceiptDialog(problem: String?, onAttach: (String) -> Unit, onClose: () -> Unit) {
    val picker = rememberFilePickers()
    LaunchedEffect(picker.recoveredPhoto) { picker.recoveredPhoto?.let { onAttach(it); picker.consumeRecoveredPhoto(); onClose() } }
    AlertDialog(
        onDismissRequest = onClose, title = { Text("Add a receipt") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (picker.canTakePhoto) OutlinedButton(onClick = { picker.takePhoto { it?.let { u -> onAttach(u); onClose() } } }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("attachment_camera")) { Text("Take a photo") }
                OutlinedButton(onClick = { picker.openDocument(listOf("image/*", "application/pdf", "*/*")) { it?.let { u -> onAttach(u); onClose() } } }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("attachment_add")) { Text("Attach a photo or file") }
                Text("Kept on this phone, and included in a backup unless you switch that off under Your data.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("attachment_problem")) }
            }
        },
        confirmButton = { TextButton(onClick = onClose, modifier = Modifier.testTag("detail_picker_close")) { Text("Close") } },
    )
}

/** What the expense is shared with: who owes a part, equally or by amounts typed, and what is left to you. The same data as a bill shared while adding it (`splitWith`, `splitAmounts`). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SplitWithDialog(draft: EntryDraft, people: List<PersonUi>, onCreatePerson: (String, (String) -> Unit) -> Unit, onSave: (EntryDraft) -> Unit, onClose: () -> Unit) {
    val currency = BaseCurrency.current
    val total = parseAmount(draft.amountText, currency)?.minorUnits ?: 0L
    var chosen by remember { mutableStateOf(draft.splitWith) }
    // equal when nothing is shared yet, or what is shared is the equal split; otherwise the amounts as they are
    val wasEqual = remember {
        val owed = draft.splitAmounts.mapNotNull { parseAmount(it, currency)?.minorUnits }
        draft.splitWith.isEmpty() || (owed.size == draft.splitWith.size && owed.distinct().size <= 1 && BillSplit.shares(total, owed.size)?.first == owed.firstOrNull())
    }
    var byAmounts by rememberSaveable { mutableStateOf(!wasEqual) }
    var typed by remember { mutableStateOf(draft.splitWith.zip(draft.splitAmounts).toMap()) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf("") }
    val shared = draft.splitWith.isNotEmpty()
    val owed = if (byAmounts) chosen.map { parseAmount(typed[it].orEmpty(), currency)?.minorUnits } else emptyList()
    val line = when {
        chosen.isEmpty() -> ""
        byAmounts -> if (owed.any { it == null }) "Type what each of them owes." else BillSplit.mineAfter(total, owed.filterNotNull())?.let { "You keep ${Money(it, currency).formatted()}." } ?: "What they owe has to be less than the whole bill."
        else -> BillSplit.shares(total, chosen.size)?.let { (each, mine) -> "Each of them owes ${Money(each, currency).formatted()}; you keep ${Money(mine, currency).formatted()}." } ?: "That amount is too small to share."
    }
    val ready = chosen.isNotEmpty() && (!byAmounts || (owed.none { it == null } && BillSplit.mineAfter(total, owed.filterNotNull()) != null)) && (byAmounts || BillSplit.shares(total, chosen.size) != null)
    if (creating) AlertDialog(
        onDismissRequest = { creating = false }, title = { Text("New person") },
        text = { OutlinedTextField(newName, { newName = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("detail_split_new_name")) },
        confirmButton = { TextButton(onClick = { onCreatePerson(newName.trim()) { id -> chosen = (chosen + id).distinct() }; newName = ""; creating = false }, enabled = newName.isNotBlank(), modifier = Modifier.testTag("detail_split_new_ok")) { Text("Add") } },
        dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancel") } },
    )
    AlertDialog(
        onDismissRequest = onClose, title = { Text(if (shared) "Shared with friends" else "Split with someone") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("They owe you their part; only your part counts as spending. It is kept on the Lent and borrowed page.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    people.forEach { p -> FilterChip(selected = p.id in chosen, onClick = { chosen = if (p.id in chosen) chosen - p.id else chosen + p.id }, label = { Text(p.name) }, modifier = Modifier.heightIn(min = 48.dp).testTag("detail_split_person_${p.id}")) }
                    FilterChip(selected = false, onClick = { creating = true }, label = { Text("+ New person") }, modifier = Modifier.heightIn(min = 48.dp).testTag("detail_split_new_person"))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !byAmounts, onClick = { byAmounts = false }, label = { Text("Equally") }, modifier = Modifier.heightIn(min = 48.dp).testTag("detail_split_mode_0"))
                    FilterChip(selected = byAmounts, onClick = { byAmounts = true }, label = { Text("My amounts") }, modifier = Modifier.heightIn(min = 48.dp).testTag("detail_split_mode_1"))
                }
                if (byAmounts) chosen.forEach { id ->
                    OutlinedTextField(
                        typed[id].orEmpty(), { v -> if (v.all { it.isDigit() || it == '.' }) typed = typed + (id to v) }, singleLine = true,
                        label = { Text("${people.firstOrNull { it.id == id }?.name ?: "Friend"} owes") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().testTag("detail_split_amount_$id"),
                    )
                }
                if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("detail_split_line"))
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(draft.copy(splitWith = chosen, splitAmounts = if (byAmounts) chosen.map { typed[it].orEmpty() } else emptyList())) }, enabled = ready,
                modifier = Modifier.heightIn(min = 48.dp).testTag("detail_split_save"),
            ) { Text("Save") }
        },
        dismissButton = {
            Column {
                if (shared) TextButton(onClick = { onSave(draft.copy(splitWith = emptyList(), splitAmounts = emptyList())) }, modifier = Modifier.heightIn(min = 48.dp).testTag("detail_split_remove")) { Text("Stop sharing") }
                TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp).testTag("detail_picker_close")) { Text("Cancel") }
            }
        },
    )
}
