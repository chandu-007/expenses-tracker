package app.expenses.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import app.expenses.core.domain.wholeAmounts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.expenses.GoalRowUi
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.animateFloatAsState
import app.expenses.GoalsUi

/** Things to save up for: each with how far along it is and, with a date, what to put aside each month. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoalsScreen(
    state: GoalsUi?, onBack: () -> Unit,
    onSave: (id: String?, name: String, target: String, months: String, accountId: String?, done: (String?) -> Unit) -> Unit,
    onAdjust: (id: String, amount: String, add: Boolean, done: (String?) -> Unit) -> Unit,
    onDelete: (String) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf<String?>(null) } // a goal's id, or "" for a new one
    var adjusting by rememberSaveable { mutableStateOf<String?>(null) } // "put|id" or "take|id" (decision 22: the card's two buttons open the dialog in that mode)
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val rows = state?.rows.orEmpty()
    editing?.let { id -> GoalDialog(rows.firstOrNull { it.id == id }, state, onSave, { editing = null }) }
    adjusting?.let { key -> rows.firstOrNull { it.id == key.substringAfter('|') }?.let { AdjustDialog(it, key.startsWith("put|"), onAdjust) { adjusting = null } } }
    deleting?.let { id -> rows.firstOrNull { it.id == id }?.let { g ->
        AlertDialog(
            onDismissRequest = { deleting = null }, title = { Text("Remove \"${g.name}\"?") }, text = { Text("Only the goal goes. No entries or accounts are touched.") },
            confirmButton = { TextButton(onClick = { onDelete(g.id); deleting = null }, modifier = Modifier.heightIn(min = 48.dp).testTag("goal_delete_ok")) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { deleting = null }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Keep") } },
        )
    } }
    // board Goals (Slice 169): the header's "+", one card per goal, the footer
    Scaffold(topBar = { ScreenHeader("Savings goals", onBack, "goals_back", actions = { HeaderAddButton("New goal", "goal_new") { editing = "" } }) }) { padding ->
        if (state == null) return@Scaffold
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).testTag("goals_list"),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = Space.L, end = Space.L, bottom = Space.XXL), verticalArrangement = Arrangement.spacedBy(Space.S),
        ) {
            item(key = "tip") { TipSlot("goals") }
            if (rows.isEmpty()) item(key = "empty") { EmptyLine("Nothing to save for yet. A trip, a laptop: tap + to start one.", "goals_empty") }
            items(rows, key = { it.id }) { g ->
                GoalCard(g, onPut = { adjusting = "put|${g.id}" }, onTake = { adjusting = "take|${g.id}" }, onEdit = { editing = g.id }, onRemove = { deleting = g.id })
            }
            item(key = "footer") {
                Text(
                    "A goal is a note of money set aside. It does not move money between accounts.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.XS, vertical = Space.S).testTag("goals_footer"),
                )
            }
        }
    }
}

/**
 * One goal (board, decision 23): the name with a chip ("42%", "Reached") and the ⋯ menu, "₹42,000 of ₹90,000", a bar (empty under Hide amounts; the chip stays), what is left and by when, the monthly
 * amount or "Done. Well saved.", and "Take out | Put in" when the goal is kept by hand; a goal that follows an account says so and has no buttons (decision 22).
 */
@Composable
private fun GoalCard(g: GoalRowUi, onPut: () -> Unit, onTake: () -> Unit, onEdit: () -> Unit, onRemove: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val reached = g.percent >= 100
    ListCard(tag = "goal_${g.name}") {
        Column(Modifier.fillMaxWidth().padding(start = Space.L, end = Space.XS, top = Space.M, bottom = Space.M), verticalArrangement = Arrangement.spacedBy(Space.S)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TrailingOrBelow(Modifier.weight(1f), minMain = 120.dp, main = {
                    Text(g.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }, trailing = {
                    Text(
                        if (reached) "Reached" else "${g.percent}%", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("goal_percent_${g.name}").clip(Radius.Full).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)).padding(horizontal = Space.M, vertical = Space.XS),
                    )
                })
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.testTag("goal_more_${g.name}")) { Icon(Icons.Outlined.MoreVert, contentDescription = "More for ${g.name}: edit or remove") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Edit") }, onClick = { menu = false; onEdit() }, modifier = Modifier.heightIn(min = 48.dp).testTag("goal_edit_${g.name}"))
                        DropdownMenuItem(text = { Text("Remove") }, onClick = { menu = false; onRemove() }, modifier = Modifier.heightIn(min = 48.dp).testTag("goal_remove_${g.name}"))
                    }
                }
            }
            Column(Modifier.padding(end = Space.M), verticalArrangement = Arrangement.spacedBy(Space.S)) {
                Text("${g.savedText.wholeAmounts()} of ${g.targetText.wholeAmounts()}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("goal_saved_${g.name}"))
                ListBar(g.percent / 100f, tag = "goal_bar_${g.name}")
                if (!reached) Text(g.leftText + if (g.dueText.isNotEmpty()) " · ${g.dueText}" else "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("goal_line_${g.name}"))
                if (reached) Text("Done. Well saved.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("goal_line_${g.name}"))
                else if (g.monthlyText.isNotEmpty()) Text(g.monthlyText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("goal_monthly_${g.name}"))
                if (g.accountName.isNotEmpty()) Text("Follows ${g.accountName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("goal_follows_${g.name}"))
                if (g.accountId.isEmpty()) ButtonPair("Take out", onTake, "goal_takeout_${g.name}", "Put in", onPut, "goal_add_${g.name}", secondLabel = "Put money in ${g.name}", firstLabel = "Take money out of ${g.name}")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GoalDialog(
    goal: GoalRowUi?, state: GoalsUi?,
    onSave: (String?, String, String, String, String?, (String?) -> Unit) -> Unit, onClose: () -> Unit,
) {
    var name by rememberSaveable(goal?.id) { mutableStateOf(goal?.name.orEmpty()) }
    var target by rememberSaveable(goal?.id) { mutableStateOf(goal?.targetPlain.orEmpty()) }
    var months by rememberSaveable(goal?.id) { mutableStateOf(goal?.monthsPlain.orEmpty()) }
    var account by rememberSaveable(goal?.id) { mutableStateOf(goal?.accountId.orEmpty()) }
    var problem by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onClose, title = { Text(if (goal == null) "New goal" else "Edit goal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it; problem = null }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("goal_name"))
                OutlinedTextField(target, { v -> if (v.all { it.isDigit() || it == '.' }) { target = v; problem = null } }, label = { Text("How much") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().testTag("goal_target"))
                OutlinedTextField(months, { v -> if (v.all { it.isDigit() } && v.length <= 3) { months = v; problem = null } }, label = { Text("Reach it in (months), optional") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth().testTag("goal_months"))
                val accounts = state?.accounts.orEmpty()
                if (accounts.isNotEmpty()) {
                    Text("Follow an account (optional)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        accounts.forEach { a -> FilterChip(selected = account == a.id, onClick = { account = if (account == a.id) "" else a.id }, label = { Text(a.name) }, modifier = Modifier.testTag("goal_account_${a.name}")) }
                    }
                }
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("goal_problem")) }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(goal?.id, name, target, months, account.ifEmpty { null }) { p -> if (p == null) onClose() else problem = p } }, modifier = Modifier.testTag("goal_save")) { Text("Save") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

/** Put in or take out (the card's button chooses which): an amount, then the one button. `goal_put` / `goal_take` on it. */
@Composable
private fun AdjustDialog(goal: GoalRowUi, put: Boolean, onAdjust: (String, String, Boolean, (String?) -> Unit) -> Unit, onClose: () -> Unit) {
    var amount by rememberSaveable(goal.id) { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onClose, title = { Text(if (put) "Put in: ${goal.name}" else "Take out: ${goal.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("A note of what you have set aside. It does not move money between accounts.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(amount, { v -> if (v.all { it.isDigit() || it == '.' }) { amount = v; problem = null } }, label = { Text("Amount") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().testTag("goal_amount"))
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("goal_problem")) }
            }
        },
        confirmButton = { TextButton(onClick = { onAdjust(goal.id, amount, put) { p -> if (p == null) onClose() else problem = p } }, modifier = Modifier.heightIn(min = 48.dp).testTag(if (put) "goal_put" else "goal_take")) { Text(if (put) "Put in" else "Take out") } },
        dismissButton = { TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") } },
    )
}
