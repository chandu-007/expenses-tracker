package app.expenses.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.expenses.CaptureSettingsUi

/**
 * Capture from texts, Android (board CaptureSettings, Slice 156; owner decisions 21 to 24). On the iPhone the page is [ShortcutsCaptureScreen], drawn with the same parts.
 *  - The main card: "Read bank texts" as one switch row (`capture_sms_switch`, the whole row; the Play rule's disclosure comes first, unchanged) with its state in words under it (`capture_sms_status`:
 *    "On · last bank message today", "Off · nothing is read"; amber "Android has not allowed it…" is `capture_permission_missing`), "How?" (`capture_details_sms`), the three counters and the promise
 *    (`capture_intro`). The Play build reads no texts: its main card is the payment-app switch, titled "Capture from payment apps" (decision 21).
 *  - "Your banks" ([YourBanks], decision 22).
 *  - "Also read" (decision 21): the payment-app alerts and the bank emails as switch rows (`capture_notif_switch`, `email_capture_switch`), their missing access in amber
 *    (`capture_notif_access_missing`, `email_capture_access_missing`), the notification access row (`capture_notif_settings`) and their "How?" links (`capture_details_notif`, `capture_details_email`).
 *  - One card of links: Senders we skipped (the fold, decision 24: `capture_group_senders`, the sender editor and the skipped list), What the app has learned (`open_rules`, decision 23), How capture is
 *    doing (`open_health`), Why isn't capture working? (`open_capture_checkup`), Set up again, step by step (`open_capture_setup`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureSettingsScreen(
    settings: CaptureSettingsUi, permissionGranted: Boolean, notifAccess: Boolean, onToggle: (Boolean) -> Unit, onToggleNotif: (Boolean) -> Unit, onToggleEmail: (Boolean) -> Unit, onOpenAccessSettings: () -> Unit, onHeaders: (String) -> Unit, onOpenRules: () -> Unit, onOpenHealth: () -> Unit, onBack: () -> Unit,
    /** Runs a text through the same reading as a message from the Shortcuts automation (iPhone's setup page uses it for "Send a test now"). */
    onTestMessage: ((String, (app.expenses.PasteOutcome) -> Unit) -> Unit)? = null,
    /** Payment-looking texts skipped from senders not on the list, with a one-tap "Treat NAME as my bank" ([SkippedSendersSection]); empty when there are none. */
    skipped: List<app.expenses.SkippedSenderUi> = emptyList(), onTrustSkipped: (String) -> Unit = {},
    /** "Why isn't capture working?" (the checkup) and "Set up again, step by step" (the guided setup): a link each; null where there is none. */
    onOpenCheckup: (() -> Unit)? = null, onOpenSetup: (() -> Unit)? = null,
    /** The page's counters and "Your banks" ([app.expenses.CaptureOverviewUi], read as the page opens); "Choose account" opens To review, "Add a bank" the setup's bank step. */
    overview: app.expenses.CaptureOverviewUi? = null, onOpenInbox: () -> Unit = {}, onAddBank: (() -> Unit)? = null,
    /** iPhone: open on the Shortcuts steps (the setup's "See the steps"). */
    startWithSteps: Boolean = false,
) {
    if (LocalPlatform.current.supportsShortcutsCapture) { ShortcutsCaptureScreen(settings, onHeaders, onOpenRules, onOpenHealth, onBack, onTestMessage, skipped, onTrustSkipped, onOpenCheckup, onOpenSetup, overview, onOpenInbox, onAddBank, startWithSteps); return }
    // the Google Play build has no SMS permission: only the payment-app notifications are offered there (every other build keeps the text switch)
    val readsTexts = LocalPlatform.current.supportsSmsCapture
    // Google Play's rule for the text permission: a prominent disclosure, answered with a tap, before Android's own permission question
    var disclosing by rememberSaveable { mutableStateOf(false) }
    if (disclosing) SmsDisclosure(onAgree = { disclosing = false; onToggle(true) }, onDecline = { disclosing = false })
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val notifOn = settings.notifOn && notifAccess
    val notifLine = if (settings.notifOn && !notifAccess) "Notification access is not given to this app yet" else "Google Pay, PhonePe, Paytm and BHIM alerts"
    val notifLineTag = if (settings.notifOn && !notifAccess) "capture_notif_access_missing" else null
    Scaffold(topBar = { ScreenHeader(if (readsTexts) "Capture from texts" else "Capture from payment apps", onBack, "capture_back") }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            // ---- the main card ----
            Column(Modifier.fillMaxWidth().captureMainCard().padding(vertical = 4.dp)) {
                if (readsTexts) {
                    val on = settings.smsOn && permissionGranted
                    val missing = settings.smsOn && !permissionGranted
                    SettingsSwitchRow(
                        "Read bank texts",
                        when {
                            missing -> "Android has not allowed it · turn it on again to be asked"
                            on -> settings.lastReceivedText?.let { "On · last bank message $it" } ?: "On · no bank message yet"
                            else -> "Off · nothing is read"
                        },
                        on, { want -> if (want && !permissionGranted) disclosing = true else onToggle(want) }, "capture_sms_switch",
                        lineTag = if (missing) "capture_permission_missing" else "capture_sms_status",
                        lineColor = when { missing -> Signal.watch; on -> MaterialTheme.colorScheme.primary; else -> Color.Unspecified },
                    )
                } else {
                    SettingsSwitchRow(
                        "Read payment app alerts", if (notifLineTag != null) notifLine else if (notifOn) settings.lastReceivedText?.let { "On · last alert $it" } ?: "On · no alert yet" else "Off · nothing is read",
                        notifOn, onToggleNotif, "capture_notif_switch", lineTag = notifLineTag,
                        lineColor = when { notifLineTag != null -> Signal.watch; notifOn -> MaterialTheme.colorScheme.primary; else -> Color.Unspecified },
                    )
                }
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CaptureCounters(overview, skipped.size)
                    CapturePromise(
                        if (readsTexts) "Nothing is added on its own: every text waits in To review until you say yes. Texts from people and OTPs are skipped unread."
                        else "Nothing is added on its own: every alert waits in To review until you say yes. Alerts from every other app are never read.",
                    )
                    if (readsTexts) HowLink("Reading bank texts", SMS_HOW, "capture_details_sms", label = "How it reads texts")
                    else HowLink("Reading payment app alerts", NOTIF_HOW, "capture_details_notif", label = "How it reads alerts")
                }
            }

            YourBanks(overview?.banks, onAddBank, onOpenInbox)

            // ---- also read (decision 21) ----
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsGroupLabel("Also read")
                SettingsCard(tag = "capture_also") {
                    if (readsTexts) {
                        SettingsSwitchRow(
                            "Payment app alerts", notifLine, notifOn, onToggleNotif, "capture_notif_switch",
                            lineTag = notifLineTag, lineColor = if (notifLineTag != null) Signal.watch else Color.Unspecified,
                        )
                        SettingsDivider()
                    }
                    SettingsSwitchRow(
                        "Bank alert emails", if (settings.emailOn && !notifAccess) "Notification access is not given to this app yet" else "From the notification Gmail or Outlook shows",
                        settings.emailOn && notifAccess, onToggleEmail, "email_capture_switch",
                        lineTag = if (settings.emailOn && !notifAccess) "email_capture_access_missing" else null, lineColor = if (settings.emailOn && !notifAccess) Signal.watch else Color.Unspecified,
                    )
                    SettingsDivider()
                    SettingsRow(
                        "Notification access", if (notifAccess) "Given · both use it" else "Not given · both need it", "capture_notif_settings", onOpenAccessSettings,
                        lineColor = if (!notifAccess && (settings.notifOn || settings.emailOn)) Signal.watch else Color.Unspecified, onClickLabel = "Open notification access settings",
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (readsTexts) HowLink("Reading payment app alerts", NOTIF_HOW, "capture_details_notif", label = "How alerts are read")
                    HowLink("Reading bank alert emails", EMAIL_HOW, "capture_details_email", label = "How emails are read", textTag = "email_capture_note")
                }
            }

            // ---- links ----
            SettingsCard(tag = "capture_links") {
                CaptureSendersFold(skipped.size) {
                    TrustedSendersEditor(settings.extraHeaders, onHeaders)
                    Text("Only senders on the built-in list of banks and billers are read. If yours is missing, add the name after the first dash, like HDFCBK from AX-HDFCBK-S.", style = MaterialTheme.typography.bodySmall, color = quiet)
                    SkippedSendersSection(settings.extraHeaders, skipped, onTrustSkipped)
                }
                SettingsDivider()
                SettingsRow("What the app has learned", learnedLine(overview), "open_rules", onOpenRules)
                SettingsDivider()
                SettingsRow("How capture is doing", "Last 30 days, and what was skipped", "open_health", onOpenHealth)
                onOpenCheckup?.let { SettingsDivider(); SettingsRow("Why isn't capture working?", "Checks every step on this phone", "open_capture_checkup", it) }
                onOpenSetup?.let { SettingsDivider(); SettingsRow("Set up again, step by step", if (readsTexts) "Permission, banks, accounts" else "Access, banks, accounts", "open_capture_setup", it) }
            }
        }
    }
}

/** "How?" of the text switch: what it does and what it does not do (the old Details fold's words). */
private const val SMS_HOW = "What this does: when a text arrives from a bank or card sender, this app reads it on your phone and, if it is a payment or a credit, puts it in your To review list. If it says a bill is due (a card statement, electricity, water, gas, mobile, broadband, an EMI, an insurance premium), it is shown on the Bills page and you are told. You decide whether to add either.\n\nWhat it does not do: texts from people, one-time passwords and anything from a sender that is not on the list are ignored without being read; the sender is checked first. The list is banks, cards and a few billers (for example BESCOM, Airtel, Jio, LIC). Nothing is sent anywhere: the reading happens on this phone. A text is kept only until you add or skip it; after that only the amount, date and reference stay."

/** "How?" of the payment-app switch. */
private const val NOTIF_HOW = "Reads the notification a payment app shows after a payment (Google Pay, PhonePe, Paytm, BHIM) and puts it in To review. Notifications from every other app are never read. This needs the phone's Notification access, which you turn on in its settings."

/** "How?" of the email switch (`email_capture_note`). */
private const val EMAIL_HOW = "Off by default. When a bank sends you an email, Gmail, Outlook or Yahoo Mail shows a notification, and this reads that notification (the sender's name, the subject and the start of the message the email app shows) on this phone. Only a notification from a bank or card issuer on the built-in list (or a name you add) whose words read like a payment, a credit or a bill is kept, and it goes to To review for you to add or skip. Every other email, one-time passwords and mail from people are ignored. Nothing is sent anywhere. The email app's own notification has to show the text: Gmail shows the subject and the start of the message, so an alert whose amount comes later in the email, or a phone set to hide notification contents, is missed. This uses the same Notification access as payment app alerts."
