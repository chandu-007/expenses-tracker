package app.expenses.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.expenses.core.domain.NotificationPrefs
import app.expenses.core.domain.NotificationTimings
import app.expenses.core.domain.NudgePause

/** Moves a time of day by whole hours, wrapping around midnight. */
private fun shiftHours(minute: Int, hours: Int) = (minute + hours * 60).mod(NotificationPrefs.MINUTES_PER_DAY)

/** [onShift] receives -1 or +1 hours; the change is applied to the stored time, not the one shown, so quick taps are never lost. */
@Composable
private fun TimeRow(label: String, minute: Int, tag: String, enabled: Boolean, onShift: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.L), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { onShift(-1) }, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp).testTag("${tag}_down").semantics { contentDescription = "$label, one hour earlier" }) { Text("−") }
        Text(NotificationTimings.clock(minute), style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag(tag))
        TextButton(onClick = { onShift(1) }, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp).testTag("${tag}_up").semantics { contentDescription = "$label, one hour later" }) { Text("+") }
    }
}

/** What a pause holds back, said on each row it covers (0.19 decision 11; [NudgePause.pausesNotice]). */
private const val SUGGESTION = "A suggestion · paused with suggestions"

/** The three "When" sheets: the controls behind a row's timing line (decision 7). */
private enum class When { BILLS, BUDGETS, QUIET }

/**
 * Notifications (Slice 152, board `Notifications`): "Pause suggestions" first, then "Send me": one card of rows, each a switch with the timing under it built from the settings ([NotificationTimings]);
 * a tap on the words of a row with timings opens its "When" sheet with the controls (the hour, the days ahead, the warning level, quiet hours; decision 7, every setting and tag kept). Card statements and
 * Near the credit limit stay rows of their own (decision 8); "A bill found in a text" is a row with no switch (decision 9); Occasional milestones is its own group "On Home" (decision 10). The test button
 * and "How do they arrive?" close the page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationSettingsScreen(
    prefs: NotificationPrefs, onChange: ((NotificationPrefs) -> NotificationPrefs) -> Unit, onSendTest: () -> Unit, onBack: () -> Unit,
    /** UI S6: Pause suggestions (the stored time; 0 when not paused) and the Occasional milestones opt-in. */
    nudgesPausedUntil: Long = 0L, onPause: (NudgePause.Choice?) -> Unit = {}, milestonesOn: Boolean = false, onMilestones: (Boolean) -> Unit = {},
) {
    val platform = LocalPlatform.current
    // The user may change this in system settings and come back: read again whenever the app returns to the foreground and right after the permission question closes.
    val allowedState = rememberResumeState { platform.notificationsAllowed() }
    val allowed = allowedState.value
    val askPermission = rememberNotificationPermissionRequest { allowedState.refresh() }
    var sheet by rememberSaveable { mutableStateOf<When?>(null) }

    Box(Modifier.fillMaxSize()) {
        Scaffold(topBar = { ScreenHeader("Notifications", onBack, "notif_back") }) { padding ->
            // the page carries `notif_summary` (its summary sentence left with Slice 152: the rows say what each notice is)
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = Space.L, vertical = Space.S).testTag("notif_summary"),
                verticalArrangement = Arrangement.spacedBy(Space.M),
            ) {
                PauseCard(nudgesPausedUntil, onPause)
                if (!platform.supportsNotifications) {
                    // the pause and the milestones are about Home, which the iPhone build has too: only the notices are not there
                    MilestonesGroup(milestonesOn, onMilestones)
                    Text(NOT_ON_IPHONE, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("notif_unavailable"))
                } else {
                    if (!allowed) {
                        // amber, not red (rule 1: red is only for over a limit): something to do, not an error
                        Column(Modifier.fillMaxWidth().inlineCard(Signal.watch).padding(Space.L).testTag("notif_blocked"), verticalArrangement = Arrangement.spacedBy(Space.S)) {
                            Text("Notifications are off for this app, so nothing below reaches you.", color = Signal.watch, fontWeight = FontWeight.Medium)
                            OutlinedButton(onClick = askPermission, modifier = Modifier.heightIn(min = 48.dp).testTag("notif_allow")) { Text("Allow notifications") }
                        }
                    }
                    SettingsGroupLabel("Send me")
                    SettingsCard {
                        SettingsSwitchRow(
                            "Bills, repeating expenses and card due dates", NotificationTimings.bills(prefs), prefs.bills, { on -> onChange { p -> p.copy(bills = on) } }, "notif_bills_row",
                            switchTag = "notif_bills", onOpen = { sheet = When.BILLS }, openTag = "notif_bills_when",
                        )
                        SettingsDivider()
                        SettingsSwitchRow("Card statements", "When a statement is made: what is owed and the due date", prefs.cardStatement, { on -> onChange { p -> p.copy(cardStatement = on) } }, "notif_card_statement", enabled = prefs.bills)
                        SettingsDivider()
                        SettingsSwitchRow("Near the credit limit", "At 80% and 100% of the limit you set on the card", prefs.cardLimit, { on -> onChange { p -> p.copy(cardLimit = on) } }, "notif_card_limit", enabled = prefs.bills)
                        SettingsDivider()
                        // release 0.21 (plan decision 7): the day set on a person's page, under the bills switch, never held back by Pause suggestions
                        SettingsSwitchRow("Money lent or borrowed", NotificationTimings.loans(prefs), prefs.loans, { on -> onChange { p -> p.copy(loans = on) } }, "notif_loans", enabled = prefs.bills)
                        SettingsDivider()
                        SettingsSwitchRow(
                            "Budget near or over", NotificationTimings.budgets(prefs), prefs.budgets, { on -> onChange { p -> p.copy(budgets = on) } }, "notif_budgets_row",
                            switchTag = "notif_budgets", onOpen = { sheet = When.BUDGETS }, openTag = "notif_budgets_when",
                        )
                        SettingsDivider()
                        SettingsSwitchRow("Spending ahead of the month", SUGGESTION, prefs.budgetPace, { on -> onChange { p -> p.copy(budgetPace = on) } }, "notif_pace", enabled = prefs.budgets)
                        SettingsDivider()
                        SettingsSwitchRow("Month-end note", "How last month went · paused with suggestions", prefs.budgetWrapUp, { on -> onChange { p -> p.copy(budgetWrapUp = on) } }, "notif_wrapup", enabled = prefs.budgets)
                        SettingsDivider()
                        // no setting of its own (decision 9): it is always on, held back only by the pause
                        SettingsRow("A bill found in a text", SUGGESTION, "notif_bill_found", onClick = null)
                        SettingsDivider()
                        SettingsSwitchRow("Weekly recap", NotificationTimings.recap(prefs), prefs.recap, { on -> onChange { p -> p.copy(recap = on) } }, "notif_recap")
                        SettingsDivider()
                        SettingsSwitchRow(
                            "Quiet hours", NotificationTimings.quiet(prefs), prefs.quietEnabled, { on -> onChange { p -> p.copy(quietEnabled = on) } }, "notif_quiet_row",
                            switchTag = "notif_quiet", onOpen = { sheet = When.QUIET }, openTag = "notif_quiet_when",
                        )
                    }
                    MilestonesGroup(milestonesOn, onMilestones)
                    OutlinedButton(onClick = onSendTest, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = Space.S).testTag("notif_test")) { Text("Send a test notification", fontWeight = FontWeight.SemiBold) }
                    HowLink(
                        "How notifications arrive",
                        "This app only sends the kinds above. It never sends promotions.\n\n" +
                            (platform.notificationTimingNote ?: "The app checks about once an hour in the background, so a notice can arrive up to an hour late. Your phone's battery saver can delay it further."),
                        "notif_details", label = "How do they arrive?", textTag = "notif_details_text",
                    )
                }
            }
        }
        when (sheet) {
            When.BILLS -> SettingsSheet("When: bills", "notif_when_sheet", onClose = { sheet = null }) {
                TimeRow("Remind me from", prefs.billHour * 60, "notif_bill_hour", prefs.bills) { d -> onChange { p -> p.copy(billHour = (p.billHour + d).mod(24)) } }
                SettingsSwitchRow("3 days before", "A heads-up for a bill or a card due date", prefs.billAhead3, { on -> onChange { p -> p.copy(billAhead3 = on) } }, "notif_ahead3", enabled = prefs.bills)
                SettingsSwitchRow("The day before", "One more reminder the day before", prefs.billAhead1, { on -> onChange { p -> p.copy(billAhead1 = on) } }, "notif_ahead1", enabled = prefs.bills)
                Text("On the day itself always, then once a day for a week while it is overdue.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.L))
            }
            When.BUDGETS -> SettingsSheet("When: budgets", "notif_when_sheet", onClose = { sheet = null }) {
                Text("Warn me when a budget reaches", color = if (prefs.budgets) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.L))
                Row(Modifier.padding(horizontal = Space.L), horizontalArrangement = Arrangement.spacedBy(Space.S)) {
                    listOf(50, 70, 80, 90).forEach { percent ->
                        FilterChip(selected = prefs.budgetNearPercent == percent, onClick = { onChange { p -> p.copy(budgetNearPercent = percent) } }, enabled = prefs.budgets, label = { Text("$percent%") }, modifier = Modifier.testTag("notif_near_$percent"))
                    }
                }
                Text("And once when it goes over.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.L))
            }
            When.QUIET -> SettingsSheet("When: quiet hours", "notif_when_sheet", onClose = { sheet = null }) {
                TimeRow("From", prefs.quietStartMinute, "notif_quiet_start", prefs.quietEnabled) { d -> onChange { p -> p.copy(quietStartMinute = shiftHours(p.quietStartMinute, d)) } }
                TimeRow("Until", prefs.quietEndMinute, "notif_quiet_end", prefs.quietEnabled) { d -> onChange { p -> p.copy(quietEndMinute = shiftHours(p.quietEndMinute, d)) } }
                Text("Nothing is shown in this window; it arrives when it ends.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.L))
            }
            null -> Unit
        }
    }
}

/**
 * "Pause suggestions" (UI S6 "Pause nudges", the board's words since Slice 152): a switch, its line (what it pauses, or until when: `pause_nudges_status`), the three lengths, and what always comes through.
 * [pausedUntil] is the stored time (0: not paused, [NudgePause.FOREVER]: until turned back on). What a pause covers is written in [NudgePause].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PauseCard(pausedUntil: Long, onPause: (NudgePause.Choice?) -> Unit) {
    val now = app.expenses.nowMillis()
    val status = NudgePause.status(pausedUntil, now, app.expenses.systemZone())
    val paused = status != null
    // the length that is on: from the stored time, so a restart shows the same choice
    val chosen = when {
        !paused -> null
        pausedUntil == NudgePause.FOREVER -> NudgePause.Choice.FOREVER
        pausedUntil - now > 8 * 86_400_000L -> NudgePause.Choice.MONTH
        else -> NudgePause.Choice.WEEK
    }
    SettingsCard {
        SettingsSwitchRow(
            "Pause suggestions", status ?: "Home cards and nudges that only suggest something", paused, { on -> onPause(if (on) NudgePause.Choice.WEEK else null) }, "pause_nudges_row",
            switchTag = "pause_nudges_switch", lineTag = if (paused) "pause_nudges_status" else null, lineColor = MaterialTheme.colorScheme.primary.takeIf { paused } ?: androidx.compose.ui.graphics.Color.Unspecified,
        )
        Column(Modifier.fillMaxWidth().padding(start = Space.L, end = Space.L, bottom = Space.L), verticalArrangement = Arrangement.spacedBy(Space.M)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.S), verticalArrangement = Arrangement.spacedBy(Space.S)) {
                FilterChip(selected = chosen == NudgePause.Choice.WEEK, onClick = { onPause(NudgePause.Choice.WEEK) }, label = { Text("A week") }, modifier = Modifier.testTag("pause_nudges_week"))
                FilterChip(selected = chosen == NudgePause.Choice.MONTH, onClick = { onPause(NudgePause.Choice.MONTH) }, label = { Text("A month") }, modifier = Modifier.testTag("pause_nudges_month"))
                FilterChip(selected = chosen == NudgePause.Choice.FOREVER, onClick = { onPause(NudgePause.Choice.FOREVER) }, label = { Text("Until I turn it back on") }, modifier = Modifier.testTag("pause_nudges_forever"))
            }
            Text("Bills that are due, card due dates and budget alerts always come through.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "On Home": Occasional milestones, the opt-in (off by default); a Home card, never a notification (decision 10, `docs/HOME_NUDGES.md`). */
@Composable
private fun MilestonesGroup(milestonesOn: Boolean, onMilestones: (Boolean) -> Unit) {
    SettingsGroupLabel("On Home")
    SettingsCard {
        SettingsSwitchRow("Occasional milestones", "A calm note on Home, never a notification", milestonesOn, onMilestones, "milestones_row", switchTag = "milestones_switch")
    }
}
