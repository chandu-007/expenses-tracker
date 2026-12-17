package app.expenses.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.expenses.CaptureOverviewUi
import app.expenses.CaptureSettingsUi
import app.expenses.PasteOutcome

/** Where the words come from on a platform with no access to texts: the steps of the Shortcuts automation are [SHORTCUTS_STEPS]. Shown only where `Platform.supportsShortcutsCapture` is true. */
internal val SHORTCUTS_STEPS = listOf(
    "Open the Shortcuts app (the button below does it), tap + to make a new shortcut, and name it Capture bank message.",
    "Tap Add Action, search for RupeeLog, and choose Capture bank message.",
    "In the action, tap Message and choose Shortcut Input (its Content). Optionally tap Sender and choose Shortcut Input, then Sender.",
    "Tap Edit, then Automation (on iOS 27 an automation belongs to a shortcut). Choose the Message trigger.",
    "Under Message Contains, type words your bank's texts always have, for example: debited. Leave Sender empty. Add a second shortcut for credited if you want those too.",
    "To make it run without asking: open the shortcut's Info (i) button, tap Privacy, and turn on Allow Running When Locked. If the action asks to be allowed, choose Always Allow.",
    "Tap Done. From now on a text containing those words is handed to this app, which reads it on this phone.",
)

/** The same for a bank's alert email: Shortcuts has a "When I get an email" automation, and the action Capture bank email hands the email to the app. */
internal val SHORTCUTS_EMAIL_STEPS = listOf(
    "In Shortcuts make a new shortcut called Capture bank email, tap Add Action, search for RupeeLog and choose Capture bank email.",
    "In the action, tap Email and choose Shortcut Input (its Content), tap Sender and choose Shortcut Input (its Sender), and Subject the same way.",
    "Tap Edit, then Automation, and choose the Email trigger. Under Sender, choose your bank's alert address (a bank's name is enough: it is matched to the list of banks).",
    "Turn on Allow Running When Locked in the shortcut's Privacy and choose Always Allow, as for texts. Only emails from known banks are kept; any other email is dropped unread.",
)

/** The name the steps ask the person to give the shortcut. */
internal const val SHORTCUT_NAME = "Capture bank message"

/** The first steps of [SHORTCUTS_STEPS] (make the shortcut and its action) are step 1 on the screen; the rest (the automation that runs it) are step 2. */
private const val SHORTCUT_STEPS_IN_STAGE_1 = 3

/**
 * "Capture from texts" on a phone where the system gives no access to texts (iPhone; board CaptureSettings, owner decision 31, Slice 159). The page takes Android's layout:
 *  - the main card "Bank texts on iPhone" (`shortcuts_title`) with no switch: the newest message through Shortcuts in words (`shortcuts_status`, the accent within 7 days), "How?" (`shortcuts_how`: why
 *    a Shortcuts automation, bank emails, the share sheet, what happens to the words, what iPhone does not allow; their tags kept on the dialog's text), the three counters and the promise;
 *  - "Your banks" ([YourBanks]);
 *  - one card of links: the Shortcuts steps (`shortcuts_open_steps`), Senders we skipped (the fold with the sender editor), What the app has learned (`open_rules`), How capture is doing
 *    (`open_health`), Why isn't capture working? (`open_capture_checkup`), Set up again, step by step (`open_capture_setup`).
 * The steps themselves are a three-step stepper with the guided setup's parts ([ShortcutsStepper]): Add the shortcut, Create the automation, Test. [startWithSteps]: the page opens on them (the
 * setup's "See the steps").
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShortcutsCaptureScreen(
    settings: CaptureSettingsUi, onHeaders: (String) -> Unit, onOpenRules: () -> Unit, onOpenHealth: () -> Unit, onBack: () -> Unit,
    onTestMessage: ((String, (PasteOutcome) -> Unit) -> Unit)? = null, skipped: List<app.expenses.SkippedSenderUi> = emptyList(), onTrustSkipped: (String) -> Unit = {},
    onOpenCheckup: (() -> Unit)? = null, onOpenSetup: (() -> Unit)? = null,
    overview: CaptureOverviewUi? = null, onOpenInbox: () -> Unit = {}, onAddBank: (() -> Unit)? = null, startWithSteps: Boolean = false,
) {
    // the step of the Shortcuts stepper on screen, 0 for the page itself
    var stepping by rememberSaveable { mutableStateOf(if (startWithSteps) 1 else 0) }
    if (stepping > 0) {
        ShortcutsStepper(stepping, onStep = { stepping = it }, onClose = { stepping = 0 }, onTestMessage = onTestMessage)
        return
    }
    var how by rememberSaveable { mutableStateOf(false) }
    Scaffold(topBar = { ScreenHeader("Capture from texts", onBack, "capture_back") }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.fillMaxWidth().captureMainCard().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Bank texts on iPhone", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() }.testTag("shortcuts_title"))
                        // is it working? the time of the newest text that reached capture (from the capture log, which keeps counts and times only, never the words)
                        CaptureStatusLine(settings.lastReceivedText?.let { "Last message through Shortcuts $it" } ?: "Nothing received yet", settings.lastReceivedFresh, "shortcuts_status")
                    }
                    TextButton(onClick = { how = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("shortcuts_how")) { Text("How?") }
                }
                CaptureCounters(overview, skipped.size)
                CapturePromise("Nothing is added on its own: every message waits in To review until you say yes. Texts from people and OTPs are skipped unread.")
            }
            YourBanks(overview?.banks, onAddBank, onOpenInbox)
            SettingsCard(tag = "capture_links") {
                SettingsRow("Shortcuts steps", "Add the shortcut, the automation, a test", "shortcuts_open_steps", onClick = { stepping = 1 })
                SettingsDivider()
                CaptureSendersFold(skipped.size) {
                    TrustedSendersEditor(settings.extraHeaders, onHeaders)
                    Text("Used when the automation passes Sender. If your bank is missing, add the name after the first dash, like HDFCBK from AX-HDFCBK-S.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("shortcuts_senders"))
                    SkippedSendersSection(settings.extraHeaders, skipped, onTrustSkipped)
                }
                SettingsDivider()
                SettingsRow("What the app has learned", learnedLine(overview), "open_rules", onOpenRules)
                SettingsDivider()
                SettingsRow("How capture is doing", "Last 30 days, and what was skipped", "open_health", onOpenHealth)
                onOpenCheckup?.let { SettingsDivider(); SettingsRow("Why isn't capture working?", "Checks every step on this phone", "open_capture_checkup", it) }
                onOpenSetup?.let { SettingsDivider(); SettingsRow("Set up again, step by step", "Shortcuts, banks, accounts", "open_capture_setup", it) }
            }
            Text("Add expense and Capture bank message also appear in Shortcuts and in Siri without any setup, and Add expense can be put on the Action button.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
    if (how) ShortcutsHowDialog { how = false }
}

/** "How?": the long words of the iPhone's capture page in one scrolling dialog (owner decision 2), every tag they had kept on their text. */
@Composable
private fun ShortcutsHowDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Capture on iPhone") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("iPhone does not let any app read your text messages. What it does allow is an automation in the Shortcuts app that runs when a message arrives and hands that message to this app. Set it up once and bank texts land in To review by themselves, with nothing added to your ledger until you say so.", style = MaterialTheme.typography.bodyMedium)
                Text("Bank emails", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("shortcuts_email_title"))
                Text("The same way works for the alert emails a bank sends for each transaction: Shortcuts can hand each new email from your bank to this app.", style = MaterialTheme.typography.bodyMedium)
                Column(Modifier.testTag("shortcuts_email_steps"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SHORTCUTS_EMAIL_STEPS.forEachIndexed { i, step -> Text("${i + 1}. $step", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("shortcuts_email_step_${i + 1}")) }
                }
                Text("For a text or an email you already have, no setup is needed: touch and hold the message, tap Share (in Mail, the share button), choose RupeeLog, then open RupeeLog and look in To review. Or copy it and use Paste there.", style = MaterialTheme.typography.bodyMedium)
                Text("What happens to the words", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("The words of a text that is not a bank transaction (a person's message, a one-time password, an offer) are thrown away as soon as they are looked at: only a count is kept, shown in How capture is doing. The words of a transaction or a bill are kept until you add or skip it; after that only the amount, date and reference stay. Everything is read on this phone and nothing is sent anywhere.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("shortcuts_privacy"))
                Text("What iPhone does not allow", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("This depends on iOS, not on this app: it may show a banner when the automation runs, even with Run Immediately. It works only for messages in the Messages app (SMS, iMessage, RCS), not for WhatsApp or other apps. Messages from unknown senders, or ones iOS files under Unknown Senders or Junk, may not start the automation at all, and a bank's alphabetic sender is often treated that way. It cannot run before you have unlocked the phone once after a restart. If a transaction is missing, copy its text and use Paste a bank message in To review.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("shortcuts_limits"))
            }
        },
        confirmButton = { TextButton(onClick = onClose, modifier = Modifier.testTag("shortcuts_how_ok")) { Text("OK") } },
    )
}

/**
 * The Shortcuts steps as a stepper with the guided setup's parts (owner decision 31): "Step 1 of 3" with the close, the segment bars (`shortcuts_progress`), a title, the step's numbered instructions in a
 * white card, and the pinned bar (Next / Done, Back disabled on step 1). 1 Add the shortcut (Open Shortcuts, Copy the name), 2 Create the automation (the trigger words to copy), 3 Test (Send a test now).
 * Every tag of the old long page is on the step that holds it (`shortcuts_steps`, `shortcuts_stage_<n>`, `shortcuts_step_<n>`, `shortcuts_open`, `shortcuts_copy_*`, `shortcuts_test*`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShortcutsStepper(step: Int, onStep: (Int) -> Unit, onClose: () -> Unit, onTestMessage: ((String, (PasteOutcome) -> Unit) -> Unit)?) {
    val platform = LocalPlatform.current
    val word = "Step $step of $SHORTCUTS_STAGES"
    var copiedName by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<PasteOutcome?>(null) }
    Scaffold(
        topBar = { ScreenHeader(word, onClose, "shortcuts_steps_close", backLabel = "Close") },
        bottomBar = {
            StepperBar(
                primary = { if (step < SHORTCUTS_STAGES) StepperPrimary("Next", "shortcuts_next") { onStep(step + 1) } else StepperPrimary("Done", "shortcuts_done", onClose) },
                onBack = { onStep(step - 1) }, backEnabled = step > 1, backTag = "shortcuts_back_step", onSkip = null, skipTag = "",
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp).testTag("shortcuts_steps"), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            StepperBars(step, SHORTCUTS_STAGES, word, "shortcuts_progress")
            when (step) {
                1 -> {
                    StepHeading("Add the shortcut", "In the Shortcuts app, once. It hands a bank text to this app.", "shortcuts_stage_1")
                    StepsCard(SHORTCUTS_STEPS.take(SHORTCUT_STEPS_IN_STAGE_1), first = 1)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { platform.openExternalUrl("shortcuts://") }, modifier = Modifier.heightIn(min = 48.dp).testTag("shortcuts_open")) { Text("Open Shortcuts") }
                        // the name to give the shortcut: copied so it is pasted rather than typed
                        OutlinedButton(onClick = { if (platform.copyText(SHORTCUT_NAME)) copiedName = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("shortcuts_copy_name")) { Text("Copy the name") }
                    }
                    if (copiedName) Small("Copied \"$SHORTCUT_NAME\". Paste it as the shortcut's name.", "shortcuts_copied_name")
                }
                2 -> {
                    StepHeading("Create the automation", "It runs the shortcut when a bank text arrives.", "shortcuts_stage_2")
                    StepsCard(SHORTCUTS_STEPS.drop(SHORTCUT_STEPS_IN_STAGE_1), first = SHORTCUT_STEPS_IN_STAGE_1 + 1)
                    // the words to type under "Message Contains": one tap copies them, then they are pasted in the automation
                    Text("Words for the trigger: copy, then paste under Message Contains", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("debited", "credited").forEach { w ->
                            OutlinedButton(onClick = { if (platform.copyText(w)) copied = w }, modifier = Modifier.heightIn(min = 48.dp).testTag("shortcuts_copy_$w")) { Text(w) }
                        }
                    }
                    copied?.let { Small("Copied \"$it\". Paste it in the automation.", "shortcuts_copied") }
                    Small("Adding the automation is iOS's own step: an app cannot make it for you.")
                }
                else -> {
                    StepHeading("Test", "Hand the app a made-up bank text the way the automation does.", "shortcuts_stage_3")
                    if (onTestMessage != null) {
                        Button(onClick = {
                            val ref = (1..12).map { (0..9).random() }.joinToString("")
                            val day = app.expenses.DatePattern("dd-MM-yy").format(app.expenses.nowMillis())
                            onTestMessage("Rs.250.00 debited from a/c XX1234 on $day at TEST SHOP. Ref $ref. -HDFC Bank") { result = it }
                        }, modifier = Modifier.heightIn(min = 48.dp).testTag("shortcuts_test")) { Text("Send a test now") }
                        result?.let { Text(it.message + (it.detail?.let { d -> ": $d" } ?: ""), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 4.dp).testTag("shortcuts_test_result")) }
                        Small("It should appear in To review as a TEST SHOP expense: skip it there. It proves the app side; whether the automation fires is up to iOS and the Shortcuts setup.")
                    }
                    Text(
                        "To test the automation too, have someone send you a text such as: Rs.250.00 debited from a/c XX1234 on 18-10-26 at TEST SHOP. Ref 123456789012. -HDFC Bank. A minute later it should be in To review. If you filled in Sender, a text from a phone number counts as a person's and is ignored: leave Sender empty to test with a friend's phone.",
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth().standardCard().padding(16.dp).testTag("shortcuts_test"),
                    )
                }
            }
        }
    }
}

/** The numbered instructions of a step, in one white card; each line keeps its tag `shortcuts_step_<n>`. */
@Composable
private fun StepsCard(steps: List<String>, first: Int) {
    Column(Modifier.fillMaxWidth().standardCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        steps.forEachIndexed { i, s -> Text("${i + first}. $s", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("shortcuts_step_${i + first}")) }
    }
}

@Composable
private fun Small(text: String, tag: String? = null) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp).then(if (tag != null) Modifier.testTag(tag) else Modifier))

/** The Shortcuts steps' stages: add the shortcut, create the automation, test. */
private const val SHORTCUTS_STAGES = 3

/** What the paste box shows, kept above the list so it survives the list changing from "nothing to review" to "1 to review". */
internal class PasteState {
    var result by mutableStateOf<PasteOutcome?>(null)
    var typing by mutableStateOf(false)
    var typed by mutableStateOf("")
}

@Composable
internal fun rememberPasteState(): PasteState = remember { PasteState() }

/**
 * To review, iPhone: reads the clipboard when the button is pressed (the only time it is read; iOS may ask the person to allow the paste), and has a text box for
 * when the clipboard is empty or the person would rather type or paste there. [onPaste] gets the words, or null for "the clipboard", and calls back with what was done.
 */
@Composable
internal fun PasteBox(onPaste: (String?, (PasteOutcome) -> Unit) -> Unit, state: PasteState, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { onPaste(null) { r -> state.result = r; if (r.clipboardEmpty) state.typing = true } }, modifier = Modifier.testTag("inbox_paste")) { Text("Paste a bank message") }
        if (state.typing) {
            OutlinedTextField(state.typed, { state.typed = it }, label = { Text("Bank message") }, minLines = 3, modifier = Modifier.fillMaxWidth().testTag("inbox_paste_field"))
            Button(onClick = { onPaste(state.typed) { r -> state.result = r; if (r.kept) state.typed = "" } }, enabled = state.typed.isNotBlank(), modifier = Modifier.testTag("inbox_paste_add")) { Text("Add this message") }
        } else TextButton(onClick = { state.typing = true }, modifier = Modifier.testTag("inbox_paste_type")) { Text("Type or paste it here instead") }
        state.result?.let { r ->
            Text(r.message + (r.detail?.let { ": $it" } ?: ""), fontWeight = if (r.kept) FontWeight.Bold else null, modifier = Modifier.testTag("inbox_paste_result"))
        }
        Text("Read on this phone only. Anything that is not a bank transaction is thrown away; only a count is kept.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
