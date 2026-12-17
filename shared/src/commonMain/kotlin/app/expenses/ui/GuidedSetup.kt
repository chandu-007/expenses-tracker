package app.expenses.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.expenses.AccountRowUi
import app.expenses.SetupUi
import app.expenses.core.domain.CaptureSetup
import app.expenses.core.domain.CaptureWay
import app.expenses.core.domain.SetupState
import app.expenses.core.domain.SetupStep
import app.expenses.core.parsers.BankChoices
import app.expenses.core.parsers.TrustedSenders

/**
 * What the setup knows about the phone right now: the permission and switches, as the host and the settings say. [lastReceived] is when the last bank message reached capture, in words ("3 days ago"),
 * from the capture log; null when none ever did.
 */
class SetupFacts(
    val way: CaptureWay, val smsPermission: Boolean, val smsOn: Boolean, val notifOn: Boolean, val notifAccess: Boolean, val messageReceived: Boolean, val extraHeaders: String,
    val lastReceived: String? = null,
)

/** Every action the setup can take. All of them are things the Capture screen does already: the setup only walks the person through them. */
class SetupActions(
    val onStep: (SetupStep) -> Unit, val onLeave: (SetupStep) -> Unit, val onAllowTexts: () -> Unit, val onTurnOnPaymentApps: () -> Unit,
    val onOpenShortcuts: () -> Unit, val onOpenCaptureSteps: () -> Unit, val onChooseBank: (String, Boolean) -> Unit, val onHeaders: (String) -> Unit,
    val onSaveDigits: (row: AccountRowUi, digits: String, done: (String?) -> Unit) -> Unit, val onOpenAccounts: () -> Unit, val onOpenCheckup: () -> Unit, val onDone: () -> Unit,
)

/** The bank accounts and cards the setup asks digits for. */
private fun bankRows(accounts: List<AccountRowUi>) = accounts.filter { !it.archived && (it.type == "BANK" || it.type == "CREDIT_CARD") }

/**
 * "Set up reading bank texts" (board Setup, Slice 157): four short steps, each one a calm page with one thing to do. 1 the permission (Android; on the iPhone the Shortcuts automation), 2 the banks you
 * use, 3 the last digits of each account, 4 what is set up and the check-up. Nothing here is new machinery: the permission is the one the Capture screen asks for, the sender box is the Capture
 * screen's own editor, the digits are saved by the same call as the Accounts page's form. Leaving at any step keeps the place ("Continue" on Home).
 *  - The header says the step ("Step 1 of 4") with four segment bars under it (`setup_progress`, read as the step).
 *  - The way on is pinned at the bottom (owner decision 27): the step's primary button over Back (disabled on step 1) and "Skip this step". The window shrinks above the keyboard (`adjustResize`), so the
 *    bar rides on it and the focused digits box is scrolled into view above it. Step 1's primary is "Turn on and give access" until capture is on, then "Next"; step 3's saves the digits typed and
 *    goes on ("Save and continue").
 *  - Step 3 is per account (owner decision 25), step 4 claims only what is known (owner decision 26).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GuidedSetupScreen(step: SetupStep, setup: SetupUi, facts: SetupFacts, accounts: List<AccountRowUi>, actions: SetupActions) {
    var disclosing by rememberSaveable { mutableStateOf(false) }
    if (disclosing) SmsDisclosure(onAgree = { disclosing = false; actions.onAllowTexts() }, onDecline = { disclosing = false })
    // the digits typed on step 3, by account: the rows draw them and the pinned "Save and continue" saves them
    val typed = rememberSaveable(saver = digitsSaver) { mutableStateMapOf<String, String>() }
    val problems = remember { mutableStateMapOf<String, String>() }
    val next = { actions.onStep(CaptureSetup.stepAfter(step)) }
    // "Save and continue": the save answers before the account list is published again, so step 4 is opened only once the saved digits are in the list (its summary never says "0 of 2" first)
    var advanceWhenListed by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(advanceWhenListed, accounts) {
        if (advanceWhenListed.isNotEmpty() && accounts.filter { it.id in advanceWhenListed }.all { !it.last4.isNullOrBlank() }) { advanceWhenListed = emptySet(); next() }
    }
    val word = CaptureSetup.stepWord(step)
    Scaffold(
        topBar = { ScreenHeader(word, { actions.onLeave(step) }, "setup_close", backLabel = "Close") },
        bottomBar = {
            StepperBar(
                primary = { PrimaryButton(step, facts, bankRows(accounts), typed, problems, actions, askForTexts = { disclosing = true }, next = next, onAllSaved = { advanceWhenListed = it }) },
                onBack = { actions.onStep(CaptureSetup.stepBefore(step)) }, backEnabled = step != SetupStep.PERMISSION, backTag = "setup_back_step",
                onSkip = if (step != SetupStep.DONE) next else null, skipTag = "setup_skip_step",
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp).testTag("setup_screen"), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            // four segment bars, the steps done and this one in the accent; read as "Step 1 of 4"
            StepperBars(step.number, SetupStep.COUNT, word, "setup_progress")
            Column(Modifier.fillMaxWidth().testTag("setup_step_${step.name.lowercase()}"), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                when (step) {
                    SetupStep.PERMISSION -> PermissionStep(facts, actions)
                    SetupStep.BANKS -> BanksStep(setup, facts, actions)
                    SetupStep.ACCOUNTS -> AccountsStep(setup, accounts, typed, problems, actions)
                    SetupStep.DONE -> DoneStep(setup, facts, accounts, actions)
                }
            }
            if (step != SetupStep.DONE) Small("You can stop at any step and carry on later. Nothing here is needed for the app to work.", Modifier.padding(horizontal = 4.dp).testTag("setup_no_pressure"))
        }
    }
}

private val digitsSaver = listSaver<SnapshotStateMap<String, String>, String>(
    save = { m -> m.flatMap { (k, v) -> listOf(k, v) } },
    restore = { l -> mutableStateMapOf<String, String>().apply { l.chunked(2).forEach { (k, v) -> put(k, v) } } },
)

/**
 * The segment bars of a stepper (the guided setup, the iPhone's Shortcuts steps): [count] bars, the first [number] in the accent. Decoration for the eye; for a screen reader one stop that says [word]
 * ("Step 1 of 4") with its progress value. [tag] is on that stop.
 */
@Composable
internal fun StepperBars(number: Int, count: Int, word: String, tag: String) {
    Row(
        // the tag before clearAndSetSemantics: a tag to its right would be cleared with the rest
        Modifier.fillMaxWidth().padding(horizontal = 4.dp).testTag(tag).clearAndSetSemantics { text = AnnotatedString(word); progressBarRangeInfo = ProgressBarRangeInfo(number.toFloat(), 0f..count.toFloat()) },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(count) { i ->
            Box(Modifier.weight(1f).height(4.dp).clip(Radius.Full).background(if (i < number) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
        }
    }
}

/**
 * The pinned bottom of a stepper (owner decision 27): the step's [primary] button over Back (disabled when [backEnabled] is false, so the focus order never changes) and "Skip this step" ([onSkip]
 * null: none). The window shrinks above the keyboard (`adjustResize`), so the bar sits on the keyboard.
 */
@Composable
internal fun StepperBar(primary: @Composable () -> Unit, onBack: () -> Unit, backEnabled: Boolean, backTag: String, onSkip: (() -> Unit)?, skipTag: String) {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        primary()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onBack, enabled = backEnabled, modifier = Modifier.heightIn(min = 48.dp).testTag(backTag)) { Text("Back") }
            if (onSkip != null) TextButton(onClick = onSkip, modifier = Modifier.heightIn(min = 48.dp).testTag(skipTag)) {
                Text("Skip this step", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The full-width primary button of [StepperBar]: 54 dp, the step's own words. */
@Composable
internal fun StepperPrimary(label: String, tag: String, onClick: () -> Unit) {
    Button(onClick = onClick, shape = Radius.M, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag(tag)) { Text(label, style = MaterialTheme.typography.titleMedium) }
}

/** The step's one primary button, full width at the top of the pinned bar. */
@Composable
private fun PrimaryButton(
    step: SetupStep, f: SetupFacts, banks: List<AccountRowUi>, typed: SnapshotStateMap<String, String>, problems: SnapshotStateMap<String, String>,
    a: SetupActions, askForTexts: () -> Unit, next: () -> Unit,
    onAllSaved: (Set<String>) -> Unit,
) {
    val (label, tag, onClick) = when (step) {
        SetupStep.PERMISSION -> when (f.way) {
            CaptureWay.TEXTS -> if (f.smsPermission && f.smsOn) Triple("Next", "setup_next", next)
                else Triple("Turn on and give access", "setup_allow_texts", { if (f.smsPermission) a.onAllowTexts() else askForTexts() })
            CaptureWay.APPS_ONLY -> if (f.notifOn && f.notifAccess) Triple("Next", "setup_next", next) else Triple("Turn on and give access", "setup_allow_apps", a.onTurnOnPaymentApps)
            CaptureWay.SHORTCUTS -> if (f.messageReceived) Triple("Next", "setup_next", next) else Triple("Open Shortcuts", "setup_open_shortcuts", a.onOpenShortcuts)
            CaptureWay.NONE -> Triple("Next", "setup_next", next)
        }
        SetupStep.ACCOUNTS -> {
            // the digits typed and not yet saved: saved here, then on to the last step once every one is in
            val pending = banks.filter { it.last4.isNullOrBlank() && (typed[it.id]?.length ?: 0) >= 3 }
            if (pending.isEmpty()) Triple("Next", "setup_next", next)
            else Triple("Save and continue", "setup_next", {
                var left = pending.size
                var allSaved = true
                pending.forEach { row ->
                    a.onSaveDigits(row, typed[row.id].orEmpty()) { p ->
                        if (p == null) { typed.remove(row.id); problems.remove(row.id) } else { problems[row.id] = p; allSaved = false }
                        left--
                        if (left == 0 && allSaved) onAllSaved(pending.map { it.id }.toSet())
                    }
                }
            })
        }
        SetupStep.DONE -> Triple("Done", "setup_done", a.onDone)
        else -> Triple("Next", "setup_next", next)
    }
    StepperPrimary(label, tag, onClick)
}

/** A line with its state in words as well as a mark: ✓ on the accent's soft tint when done, i on a neutral one when not yet. */
@Composable
private fun StateLine(done: Boolean, doneText: String, todoText: String, tag: String, modifier: Modifier = Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = modifier.semantics(mergeDescendants = true) {}.testTag(tag)) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(if (done) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            Icon(if (done) Icons.Outlined.Check else Icons.Outlined.Info, contentDescription = null, tint = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
        }
        Text(if (done) doneText else todoText, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PermissionStep(f: SetupFacts, a: SetupActions) {
    when (f.way) {
        CaptureWay.TEXTS -> {
            Heading("Let the app see bank texts as they arrive", "Each new bank text becomes an entry waiting for your OK. It saves typing almost every expense.")
            // the four promises, ticked (board)
            Column(Modifier.fillMaxWidth().standardCard().padding(16.dp).semantics(mergeDescendants = true) {}.testTag("setup_promises"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(
                    "Only texts from banks are read, on this phone", "Texts from people and OTPs are skipped unread",
                    "Nothing is added until you approve it", "Old texts on your phone are never looked at",
                ).forEach { p ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Outlined.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp).size(18.dp))
                        Text(p, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    }
                }
            }
            val on = f.smsPermission && f.smsOn
            StateLine(on, "Reading bank texts is on", if (f.smsPermission) "Allowed by Android, but the switch is off" else "Not allowed yet", "setup_permission_state", Modifier.padding(horizontal = 4.dp))
            if (!on) Small("Android asks you next. If you say no, nothing breaks: you can add entries by hand.", Modifier.padding(horizontal = 4.dp))
        }
        CaptureWay.APPS_ONLY -> {
            Heading("Read payment app alerts", "The alert Google Pay, PhonePe, Paytm or BHIM shows after a payment becomes an entry waiting for your OK. Alerts from other apps are never read.")
            val on = f.notifOn && f.notifAccess
            StateLine(on, "Reading payment apps is on", if (f.notifOn) "Switched on, but notification access is not given" else "Not on yet", "setup_permission_state", Modifier.padding(horizontal = 4.dp))
            if (!on) Small("Android opens its list of apps that may see notifications: choose RupeeLog and come back.", Modifier.padding(horizontal = 4.dp))
        }
        CaptureWay.SHORTCUTS -> {
            Heading("Hand your bank texts to the app", "iPhone lets no app read your messages. An automation in Shortcuts can pass each bank text to this app as it arrives. It takes a few minutes, once.")
            StateLine(f.messageReceived, "A message has reached the app", "No message has reached the app yet", "setup_permission_state", Modifier.padding(horizontal = 4.dp))
            OutlinedButton(onClick = a.onOpenCaptureSteps, modifier = Modifier.heightIn(min = 48.dp).testTag("setup_open_steps")) { Text("See the steps") }
            Small("You can skip this and use Paste a bank message in To review instead.", Modifier.padding(horizontal = 4.dp))
        }
        CaptureWay.NONE -> Heading("Nothing to set up here", "This phone has no way to bring in bank messages. You can still add every payment by hand.")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BanksStep(setup: SetupUi, f: SetupFacts, a: SetupActions) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    var notListed by rememberSaveable { mutableStateOf(false) }
    Heading("Which banks text you?", "Pick every bank and card you use. Texts from people and other senders stay unread.")
    val shown = if (showAll) BankChoices.all else BankChoices.all.take(BankChoices.POPULAR)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        shown.forEach { c -> BankPill(c.issuer, c.issuer in setup.banks, a) }
        // a chosen bank that is further down the list stays visible
        if (!showAll) BankChoices.all.drop(BankChoices.POPULAR).filter { it.issuer in setup.banks }.forEach { c -> BankPill(c.issuer, true, a) }
        if (BankChoices.all.size > BankChoices.POPULAR) OutlinedButton(onClick = { showAll = !showAll }, shape = Radius.Full, modifier = Modifier.heightIn(min = 48.dp).testTag("setup_more_banks")) {
            Text(if (showAll) "Show fewer banks" else "More banks (${BankChoices.all.size - BankChoices.POPULAR})")
        }
        OutlinedButton(onClick = { notListed = !notListed }, shape = Radius.Full, modifier = Modifier.heightIn(min = 48.dp).testTag("setup_bank_not_listed")) {
            Text("My bank isn't listed", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (setup.banks.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(horizontal = 4.dp).semantics(mergeDescendants = true) {}.testTag("setup_bank_names")) {
        setup.banks.forEach { issuer -> Text("$issuer texts from ${BankChoices.senderNamesOf(issuer).joinToString(" or ")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    if (notListed) Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("setup_not_listed_box")) {
        Small("Type the name your bank's texts come from. It is at the top of the text, like AX-HDFCBK-S: the part after the first dash (HDFCBK) is the name.", Modifier.padding(horizontal = 4.dp))
        TrustedSendersEditor(f.extraHeaders, a.onHeaders)
    }
}

/** A bank as a pill: the accent's soft tint and a tick when picked. */
@Composable
private fun BankPill(issuer: String, on: Boolean, a: SetupActions) {
    FilterChip(selected = on, onClick = { a.onChooseBank(issuer, !on) }, label = { Text(issuer) }, shape = Radius.Full, modifier = Modifier.heightIn(min = 48.dp).testTag("setup_bank_$issuer"))
}

@Composable
private fun AccountsStep(setup: SetupUi, accounts: List<AccountRowUi>, typed: SnapshotStateMap<String, String>, problems: SnapshotStateMap<String, String>, a: SetupActions) {
    Heading("Add the last digits of each account", "The last digits in a bank's text tell the app which of your accounts it is.")
    val banks = bankRows(accounts)
    if (banks.isEmpty()) {
        Body(if (setup.banks.isEmpty()) "You have no bank account or card yet." else "You picked ${setup.banks.joinToString(", ")}. Add an account for each, with its last 3 or 4 digits.")
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { banks.forEach { row -> DigitsRow(row, typed, problems, a) } }
    Column {
        TextButton(onClick = a.onOpenAccounts, modifier = Modifier.heightIn(min = 48.dp).testTag("setup_open_accounts")) { Text(if (banks.isEmpty()) "Add an account" else "Add or change accounts") }
        Small("This opens your Accounts page. Come back with Back.", Modifier.padding(horizontal = 12.dp))
    }
}

/** One bank account or card as the board's row: its name, then "··" and the digits with Save, or the digits it has. */
@Composable
private fun DigitsRow(row: AccountRowUi, typed: SnapshotStateMap<String, String>, problems: SnapshotStateMap<String, String>, a: SetupActions) {
    val has = !row.last4.isNullOrBlank()
    val value = typed[row.id].orEmpty()
    val problem = problems[row.id]
    Column(Modifier.fillMaxWidth().standardCard().padding(horizontal = 16.dp, vertical = 14.dp).testTag("setup_account_${row.id}"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(row.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(
                if (has) "Digits ending ${row.last4}" else "No digits yet", style = MaterialTheme.typography.bodyMedium,
                color = if (has) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("setup_account_state_${row.id}"),
            )
        }
        if (!has) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value, { typed[row.id] = it.filter { c -> c.isDigit() }.take(4); problems.remove(row.id) }, label = { Text("Last digits") }, prefix = { Text("·· ") }, singleLine = true, isError = problem != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f).testTag("setup_digits_${row.id}"),
                )
                OutlinedButton(
                    onClick = { a.onSaveDigits(row, value) { p -> if (p == null) { typed.remove(row.id); problems.remove(row.id) } else problems[row.id] = p } },
                    enabled = value.length >= 3, shape = Radius.S, modifier = Modifier.heightIn(min = 48.dp).testTag("setup_digits_save_${row.id}"),
                ) { Text("Save") }
            }
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("setup_digits_problem_${row.id}")) }
        }
    }
}

@Composable
private fun DoneStep(setup: SetupUi, f: SetupFacts, accounts: List<AccountRowUi>, a: SetupActions) {
    Heading("All set", "Everything was checked just now, on this phone.")
    val banks = bankRows(accounts)
    val withDigits = banks.count { !it.last4.isNullOrBlank() }
    val reading = when (f.way) {
        CaptureWay.TEXTS -> f.smsPermission && f.smsOn
        CaptureWay.APPS_ONLY -> f.notifOn && f.notifAccess
        CaptureWay.SHORTCUTS -> f.messageReceived
        CaptureWay.NONE -> false
    }
    val added = TrustedSenders.parse(f.extraHeaders)
    // one card of ticked lines (board); a bank message that reached the app is said only when the capture log has one (owner decision 26)
    val lines = buildList {
        add(Line(reading, when (f.way) { CaptureWay.SHORTCUTS -> "A message has reached the app"; CaptureWay.APPS_ONLY -> "Reading payment apps is on"; else -> "Reading bank texts is on" }, when (f.way) { CaptureWay.SHORTCUTS -> "No message has reached the app yet"; CaptureWay.APPS_ONLY -> "Payment apps are not being read yet"; else -> "Reading bank texts is not on yet" }, "setup_summary_reading"))
        add(Line(setup.banks.isNotEmpty(), "Banks: ${setup.banks.joinToString(", ")}", "No bank picked", "setup_summary_banks"))
        add(Line(banks.isNotEmpty() && withDigits == banks.size, "Accounts: $withDigits of ${banks.size} have their digits", if (banks.isEmpty()) "No bank account added yet" else "Accounts: $withDigits of ${banks.size} have their digits", "setup_summary_accounts"))
        if (added.isNotEmpty()) add(Line(true, "Names you added: ${added.joinToString(", ")}", "", "setup_summary_names"))
        if (f.lastReceived != null && f.way != CaptureWay.SHORTCUTS) add(Line(true, "A bank ${if (f.way == CaptureWay.TEXTS) "text" else "message"} reached the app ${f.lastReceived}", "", "setup_summary_received"))
    }
    Column(Modifier.fillMaxWidth().standardCard().testTag("setup_summary")) {
        lines.forEachIndexed { i, l ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            StateLine(l.done, l.doneText, l.todoText, l.tag, Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Small("The check-up looks at every link between a bank's text and your To review list, and says what to fix.", Modifier.padding(horizontal = 4.dp))
        OutlinedButton(onClick = a.onOpenCheckup, modifier = Modifier.heightIn(min = 48.dp).testTag("setup_open_checkup")) { Text("Check that everything works") }
    }
}

private class Line(val done: Boolean, val doneText: String, val todoText: String, val tag: String)

/** The step's title in the headline face ([tag], a heading) and its one line under it; the setup's steps and the iPhone's Shortcuts steps. */
@Composable
internal fun StepHeading(title: String, line: String, tag: String = "setup_title") {
    Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() }.testTag(tag))
        Text(line, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Heading(title: String, line: String) = StepHeading(title, line)

@Composable
private fun Body(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 4.dp))

@Composable
private fun Small(text: String, modifier: Modifier = Modifier) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)

/**
 * The Home card for the guided setup (see [CaptureSetup.nudgeCount]): where the person is, one button to start or carry on, and the close, which puts it off for a day. Hiding it for good is offered by the
 * caller right after the close ("Hidden for today. Hide for good"): the setup stays in More, Capture. The look is every nudge's ([NudgeCard]).
 */
@Composable
fun SetupNudgeCard(state: SetupState, onOpen: () -> Unit, onNotNow: () -> Unit, modifier: Modifier = Modifier) {
    NudgeCard(
        tag = "setup_nudge", title = "Set up reading bank texts", titleTag = "setup_nudge_title", line = CaptureSetup.cardLine(state), lineTag = "setup_nudge_line",
        actionLabel = CaptureSetup.cardButton(state), actionTag = "setup_nudge_open", onAction = onOpen,
        dismissTag = "nudge_notnow_setup", dismissLabel = "Not now: hide for today", onDismiss = onNotNow, modifier = modifier,
    )
}
