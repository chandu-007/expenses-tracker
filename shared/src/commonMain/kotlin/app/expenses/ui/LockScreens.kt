package app.expenses.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.expenses.core.domain.LockSettings
import app.expenses.core.domain.LockTimeout

/**
 * Shown instead of everything else while the app is locked (Slice 155, board `Locked`): a lock in a soft tile, "RupeeLog is locked", what stays hidden, Unlock, and the line that the system's prompt takes
 * a fingerprint, a face or the phone PIN (decision 19: no separate "Use phone PIN instead": the prompt already offers it, and Android 8 to 10 cannot ask for the PIN alone). After an attempt that did not
 * unlock ([message], the system's own words), the board's "Didn't match" and "Try again", in ink, not red (decision 20); the system's words stay under `lock_message` (a lockout says how long).
 * Backing out of the prompt is not a failure and changes nothing. Nothing about the ledger is drawn here.
 */
@Composable
fun LockedScreen(message: String?, onUnlock: () -> Unit) {
    val failed = message != null
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.SECTION, vertical = Space.XXL).testTag("locked_screen"), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 420.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.L)) {
            Box(Modifier.size(72.dp).clip(Radius.L).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(32.dp))
            }
            Text(
                if (failed) "Didn’t match" else "RupeeLog is locked", textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = LocalDisplayFamily.current), fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() }.testTag("lock_title"),
            )
            Text(
                if (failed) "Try your fingerprint or face again, or use your phone PIN." else "Your entries stay hidden until you unlock. Widgets show no amounts while locked.",
                textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            message?.let { Text(it, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.testTag("lock_message")) }
            Button(onClick = onUnlock, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(top = Space.S).testTag("unlock")) {
                Icon(Icons.Outlined.Fingerprint, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(if (failed) "Try again" else "Unlock", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = Space.S))
            }
            Text("Fingerprint, face or phone PIN", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.testTag("lock_how"))
        }
    }
}

private val TIMEOUT_LABELS = listOf(
    LockTimeout.IMMEDIATELY to "Every time I leave",
    LockTimeout.ONE_MINUTE to "After 1 minute",
    LockTimeout.FIVE_MINUTES to "After 5 minutes",
    LockTimeout.FIFTEEN_MINUTES to "After 15 minutes",
)

/**
 * App lock settings (Slice 155; no board of its own, so built from the settings parts): the lock switch, the notice when the phone has no screen lock (amber, not red), "Lock again" as one card of four
 * choices, what the lock covers behind "How?", and "Allow widgets".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityScreen(
    settings: LockSettings,
    availability: () -> LockAvailability,
    message: String?,
    onEnable: (LockTimeout) -> Unit,
    onDisable: () -> Unit,
    onTimeout: (LockTimeout) -> Unit,
    onBack: () -> Unit,
    /** UI S8: the "Allow widgets" switch (GLOBAL I31). */
    widgetsAllowed: Boolean = true,
    onWidgetsAllowed: (Boolean) -> Unit = {},
) {
    val openSecuritySettings = rememberOpenSecuritySettings()
    val platform = LocalPlatform.current
    var available by remember { mutableStateOf(availability()) }
    // The user may set a screen lock in system settings and come back, so look again every time this screen is resumed.
    LifecycleResumeEffect(Unit) { available = availability(); onPauseOrDispose { } }
    var chosen by rememberSaveable { mutableStateOf(LockTimeout.ONE_MINUTE) }
    val shown = if (settings.enabled) settings.timeout else chosen

    Scaffold(topBar = { ScreenHeader("App lock", onBack, "security_back") }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = Space.L, vertical = Space.S), verticalArrangement = Arrangement.spacedBy(Space.M)) {
            if (!platform.supportsAppLock) Text(NOT_ON_IPHONE, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("lock_unavailable"))
            else SettingsCard {
                SettingsSwitchRow(
                    "Lock the app", "Fingerprint, face or phone PIN, when the app is opened", settings.enabled, { on -> if (on) onEnable(chosen) else onDisable() }, "lock_switch",
                    enabled = settings.enabled || available == LockAvailability.READY,
                )
            }
            if (platform.supportsAppLock && !settings.enabled && available != LockAvailability.READY) {
                // amber, not red (rule 1): something to set up, not an error
                Column(Modifier.fillMaxWidth().inlineCard(Signal.watch).padding(Space.L).testTag("lock_needs_screen_lock"), verticalArrangement = Arrangement.spacedBy(Space.S)) {
                    Text(
                        if (available == LockAvailability.NO_SCREEN_LOCK) "Your phone has no screen lock yet. Set a PIN, pattern, password or fingerprint in its settings; the app lock uses it."
                        else "This phone cannot ask for a fingerprint or PIN right now.",
                        color = Signal.watch,
                    )
                    if (available == LockAvailability.NO_SCREEN_LOCK) {
                        OutlinedButton(onClick = { openSecuritySettings() }, modifier = Modifier.heightIn(min = 48.dp).testTag("open_system_security")) { Text("Open phone settings") }
                    }
                }
            }
            message?.let { Text(it, color = Signal.watch, modifier = Modifier.padding(horizontal = Space.XS).testTag("security_message")) }
            Row(Modifier.fillMaxWidth().padding(top = Space.S), verticalAlignment = Alignment.CenterVertically) {
                SettingsGroupLabel("Lock again", Modifier.weight(1f))
                HowLink(
                    "What the lock covers",
                    "While locked the screens are blank, and this app is hidden from the recent-apps view and screenshots.\n\n" +
                        "The home-screen widgets, the quick-settings tile, the launcher shortcuts and notifications are not behind the lock: they only add an expense, show a short alert, or (the Mark paid button on a bill notice) mark a bill you are tracking as paid. " +
                        "While the lock is on the widgets keep the month's total, every other figure and the quick entries' amounts hidden (they say so), and tapping a figure opens the app.\n\n" +
                        "Your data is always encrypted on the phone, whether or not the lock is on.",
                    "lock_how_covers", textTag = "lock_covers_text",
                )
            }
            SettingsCard(Modifier.selectableGroup()) {
                TIMEOUT_LABELS.forEachIndexed { i, (t, label) ->
                    if (i > 0) SettingsDivider()
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).selectable(selected = shown == t, role = Role.RadioButton, onClick = { chosen = t; if (settings.enabled) onTimeout(t) })
                            .testTag("lock_timeout_${t.name}").padding(horizontal = Space.L),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.M),
                    ) {
                        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        RadioButton(selected = shown == t, onClick = null)
                    }
                }
            }
            // UI S8 (GLOBAL I31): one switch that takes everything of the ledger off the widgets, the Lock Screen widgets and the launcher shortcuts
            SettingsGroupLabel("Widgets")
            SettingsCard(tag = "widgets_allowed_row") {
                SettingsSwitchRow(
                    "Allow widgets",
                    if (widgetsAllowed) "Widgets and shortcuts may show your quick entries, and your spending when you tap their eye."
                    else "Widgets and shortcuts show nothing from your data; they only offer Add, which opens the app.",
                    widgetsAllowed, onWidgetsAllowed, "widgets_allowed_switch", lineTag = "widgets_allowed_line",
                )
            }
        }
    }
}
