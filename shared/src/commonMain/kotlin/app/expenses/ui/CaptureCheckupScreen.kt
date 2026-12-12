package app.expenses.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PriorityHigh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.expenses.CheckupUi
import app.expenses.MessageCheckUi
import app.expenses.MessageIngest
import app.expenses.core.domain.CaptureCheckup
import app.expenses.core.domain.CheckAct
import app.expenses.core.domain.CheckAction
import app.expenses.core.domain.CheckLevel
import app.expenses.core.domain.CheckRow

/**
 * Google Play's rule for the text permission: a prominent disclosure, answered with a tap, before Android's own permission question. One dialog for every place that asks (Capture, the checkup, the
 * guided setup), so the words and the two answers are the same everywhere.
 */
@Composable
internal fun SmsDisclosure(onAgree: () -> Unit, onDecline: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDecline,
        title = { Text("Allow Expenses to read your bank texts?", modifier = Modifier.testTag("sms_disclosure")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("This app uses the permission to receive text messages (RECEIVE_SMS) for one purpose: to find the payments, credits and bills in texts from your bank, card or biller, and put them in a list for you to approve, so you can track your money.")
                Text("Each text is read on this phone, and the sender is checked first. Texts from people, one-time passwords and senders that are not a known bank or biller are ignored and thrown away: only a count is kept. Nothing is sent anywhere: the app has no internet access at all.")
                Text("You can turn this off in this screen at any time. Android will ask you next; if you say no, the app works as before and you can add entries by hand.")
            }
        },
        confirmButton = { TextButton(onClick = onAgree, modifier = Modifier.testTag("sms_disclosure_agree")) { Text("Agree and continue") } },
        dismissButton = { TextButton(onClick = onDecline, modifier = Modifier.testTag("sms_disclosure_decline")) { Text("No thanks") } },
    )
}

/** The two prominent buttons at the top of the capture screens: the checkup ("Why isn't capture working?") and the guided setup. Nothing is drawn for one that is null. */
@Composable
internal fun CheckupButtons(onOpenCheckup: (() -> Unit)?, onOpenSetup: (() -> Unit)?) {
    if (onOpenCheckup == null && onOpenSetup == null) return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        onOpenCheckup?.let { Button(onClick = it, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("open_capture_checkup")) { Text("Why isn't capture working?") } }
        onOpenSetup?.let { OutlinedButton(onClick = it, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("open_capture_setup")) { Text("Set up step by step") } }
    }
}

/** The tag of a row's button: `capture_checkup_action_<row>_<ACT>`, with the name it acts on after a second underscore (Treat ICICIT as my bank). */
internal fun checkupActionTag(rowId: String, a: CheckAction) = "capture_checkup_action_${rowId}_${a.act.name}" + if (a.arg.isNotEmpty()) "_${a.arg}" else ""

/**
 * The capture check-up (board Checkup, Slice 158): one screen that checks every link between a bank's text and a line in To review and puts one fix on each thing that can be fixed.
 *  - The header says "Capture check-up" (owner decision 28; More, the heartbeat chip and the setup keep "Why isn't capture working?").
 *  - The headline counts the problems in the headline face ("2 things to fix", `capture_checkup_headline`) with "Checked just now, on this phone" under it; the block (`capture_checkup_status`) is a polite live region.
 *  - ONE card of rows (`capture_checkup_row_<id>`): a round mark (✓ accent, ! amber, i neutral: three levels kept, owner decision 29; amber, not red, rule 1), the title, one line, the person's tick where
 *    there is one, and one filled fix button; any second action is a text button. The level word ("OK", "Fix this", "Note") is not drawn but stays the mark's text for screen readers (`capture_checkup_level_<id>`).
 *  - "Test a text that was missed": the paste box, Paste and Check, the sender folded under "Add the sender (optional)" (owner decision 30), the long words behind "How?", the result in the accent's soft tint.
 * [ui] is null while it is being worked out.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun CaptureCheckupScreen(
    ui: CheckupUi?, result: MessageCheckUi?,
    /** Words shared from another app: they start in the text box and are checked as the screen appears (the screen is started again for each new share). */
    initialText: String = "",
    onAct: (CheckAct, String) -> Unit, onTick: (key: String, on: Boolean) -> Unit,
    onCheck: (sender: String, text: String) -> Unit, onClearResult: () -> Unit, onBack: () -> Unit,
) {
    // what the person pastes lives here and nowhere else: not saved with the screen's state, not in the database, gone when the screen is
    var sender by remember { mutableStateOf("") }
    var senderOpen by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf(initialText) }
    var how by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { onClearResult() } }
    LaunchedEffect(Unit) { if (initialText.isNotBlank()) onCheck("", initialText) }
    val platform = LocalPlatform.current
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Scaffold(topBar = { ScreenHeader("Capture check-up", onBack, "capture_checkup_back") }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("capture_checkup"), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if (ui == null) { Text("Checking…", modifier = Modifier.testTag("capture_checkup_loading")); return@Column }
            val head = ui.headline
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.testTag("capture_checkup_status"),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(head.text, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() }.testTag("capture_checkup_headline"))
                Text("Checked just now, on this phone. Nothing was sent anywhere.", style = MaterialTheme.typography.bodyMedium, color = quiet)
                if (head.notes > 0) Text(if (head.notes == 1) "1 note below. Nothing is broken." else "${head.notes} notes below. Nothing is broken.", style = MaterialTheme.typography.bodyMedium, color = quiet, modifier = Modifier.testTag("capture_checkup_notes"))
            }
            if (ui.rows.isEmpty()) Text("This phone has no way to bring in bank messages, so there is nothing to check.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 4.dp).testTag("capture_checkup_none"))
            else Column(Modifier.fillMaxWidth().standardCard()) {
                ui.rows.forEachIndexed { i, r ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    CheckRowView(r, onAct, onTick)
                }
            }

            // ---- test a text that was missed ----
            Column(Modifier.fillMaxWidth().standardCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Test a text that was missed", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).semantics { heading() }.testTag("capture_checkup_check_title"))
                    TextButton(onClick = { how = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("capture_checkup_check_how")) { Text("How?") }
                }
                OutlinedTextField(
                    text, { text = it }, label = { Text("Paste the bank's text") }, minLines = 3, maxLines = 8, keyboardOptions = KeyboardOptions.Default,
                    modifier = Modifier.fillMaxWidth().testTag("capture_checkup_message"),
                )
                if (senderOpen || sender.isNotEmpty()) OutlinedTextField(
                    sender, { sender = it }, label = { Text("Sender name, like AX-HDFCBK-S") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("capture_checkup_sender"),
                ) else TextButton(onClick = { senderOpen = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("capture_checkup_sender_open")) { Text("Add the sender (optional)") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { platform.readClipboardText()?.let { text = it.take(MessageIngest.MAX_BODY) } }, shape = Radius.S, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("capture_checkup_paste")) { Text("Paste") }
                    Button(onClick = { onCheck(sender, text) }, enabled = text.isNotBlank(), shape = Radius.S, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("capture_checkup_check")) { Text("Check") }
                }
                if (result != null) CheckResultView(result, onAct)
                if (text.isNotEmpty() || sender.isNotEmpty() || result != null) TextButton(
                    onClick = { sender = ""; senderOpen = false; text = ""; onClearResult() }, modifier = Modifier.heightIn(min = 48.dp).testTag("capture_checkup_clear"),
                ) { Text("Clear") }
            }
        }
    }
    if (how) AlertDialog(
        onDismissRequest = { how = false },
        title = { Text("Test a text") },
        text = {
            Text(
                "Paste a bank text here to see how the app would read it: who sent it, what amount, which account and category. Nothing is saved, counted or sent, and the text is gone when you leave this screen. This check reads only the words you paste or share here; it does not open your messages.",
                modifier = Modifier.testTag("capture_checkup_check_intro"),
            )
        },
        confirmButton = { TextButton(onClick = { how = false }, modifier = Modifier.testTag("capture_checkup_check_how_ok")) { Text("OK") } },
    )
}

/** The round mark of a level: ✓ on the accent's soft tint, ! on the amber's, i on a neutral one. Its text for a screen reader (and the tests) is the level word. */
@Composable
private fun LevelMark(r: CheckRow) {
    val (icon, tint, soft) = when (r.level) {
        CheckLevel.GOOD -> Triple(Icons.Outlined.Check, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
        CheckLevel.ATTENTION -> Triple(Icons.Outlined.PriorityHigh, Signal.watch, Signal.watchSoft)
        CheckLevel.NOTE -> Triple(Icons.Outlined.Info, MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceContainerHigh)
    }
    val word = CaptureCheckup.levelWord(r.level)
    Box(
        // the tag before clearAndSetSemantics: a tag to its right would be cleared with the rest
        Modifier.padding(top = 1.dp).size(24.dp).clip(CircleShape).background(soft).testTag("capture_checkup_level_${r.id}").clearAndSetSemantics { this.text = AnnotatedString(word) },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp)) }
}

@Composable
private fun CheckRowView(r: CheckRow, onAct: (CheckAct, String) -> Unit, onTick: (String, Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp).testTag("capture_checkup_row_${r.id}"), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.semantics(mergeDescendants = true) {}) { LevelMark(r) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(r.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, modifier = Modifier.testTag("capture_checkup_title_${r.id}"))
                if (r.detail.isNotBlank()) Text(r.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("capture_checkup_detail_${r.id}"))
            }
            r.tick?.let { t ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = t.ticked, role = Role.Checkbox, onValueChange = { onTick(t.key, it) }).testTag("capture_checkup_tick_${t.key}"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(checked = t.ticked, onCheckedChange = null)
                    Text(t.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                }
            }
            // one filled fix (ink, as the board) on a problem, a quiet outlined one elsewhere; any other action is a text button (owner decision 29)
            r.actions.forEachIndexed { i, a ->
                val mod = Modifier.padding(top = if (i == 0) 4.dp else 0.dp).heightIn(min = 48.dp).testTag(checkupActionTag(r.id, a))
                when {
                    i == 0 && r.level == CheckLevel.ATTENTION -> Button(
                        onClick = { onAct(a.act, a.arg) }, modifier = mod,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onSurface, contentColor = MaterialTheme.colorScheme.surface),
                    ) { Text(a.label) }
                    i == 0 -> OutlinedButton(onClick = { onAct(a.act, a.arg) }, modifier = mod) { Text(a.label) }
                    else -> TextButton(onClick = { onAct(a.act, a.arg) }, modifier = mod) { Text(a.label) }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CheckResultView(r: MessageCheckUi, onAct: (CheckAct, String) -> Unit) {
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(r) { requester.bringIntoView() }
    val read = r.verdict != "ignore"
    val tint = if (read) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.fillMaxWidth().bringIntoViewRequester(requester).clip(Radius.S)
            .background(if (read) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp).testTag("capture_checkup_result"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Icon(if (read) Icons.Outlined.CheckCircle else Icons.Outlined.Info, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(r.headline, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = tint, modifier = Modifier.testTag("capture_checkup_result_headline"))
        }
        r.lines.forEach { (label, value) -> ResultLine(label, value, "capture_checkup_result_") }
        Text(r.explain, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("capture_checkup_result_explain"))
        if (r.trustRoot != null) {
            Text("If you treat ${r.trustRoot} as your bank, the app would read it like this:", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp).testTag("capture_checkup_result_if"))
            r.ifAdded.forEach { (label, value) -> ResultLine(label, value, "capture_checkup_result_if_") }
            Button(onClick = { onAct(CheckAct.TRUST_SENDER, r.trustRoot) }, modifier = Modifier.heightIn(min = 48.dp).testTag("capture_checkup_result_trust")) { Text("Treat ${r.trustRoot} as my bank") }
        }
        Text("Nothing was saved, counted or sent.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("capture_checkup_result_note"))
    }
}

@Composable
private fun ResultLine(label: String, value: String, tagPrefix: String) {
    // label and value are two texts that wrap under each other at a large font, so neither is cut off
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.testTag(tagPrefix + label.lowercase().replace(' ', '_'))) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
