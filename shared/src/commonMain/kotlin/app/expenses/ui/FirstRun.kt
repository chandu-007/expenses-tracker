package app.expenses.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.expenses.core.domain.BackupNudge
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.MoneyParts
import app.expenses.core.domain.formatted

/**
 * Shown in place of the empty list on a fresh install (board Welcome, Slice 175, decisions 38 to 40): the currency tile, one promise ("Know where your money goes."), one line, the dimmed Example card
 * ([example], drawn by [ExampleMonthBlock] while it is not hidden), "Add my first expense", "I have old data" and "Show me around" side by side (one above the other when they do not fit), a quiet Skip,
 * and two short lines about where the data lives and what that means for a backup. It is an item of Home's list with the bottom bar (no screen of its own), so it goes away by itself with the first
 * entry, or with Skip, and scrolls on a short screen or with large text. The headline stops growing at 54 sp, as the figures do.
 */
@Composable
fun WelcomeCard(currency: Currency, onAdd: () -> Unit, onImportOrRestore: () -> Unit, onSkip: () -> Unit, onTour: () -> Unit = {}, example: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(start = Space.XL, end = Space.XL, top = Space.SECTION, bottom = Space.L).testTag("welcome"), verticalArrangement = Arrangement.spacedBy(Space.XXL)) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.M)) {
            // the tile is decorative: the headline says what the app is for
            val symbol = MoneyParts.split(Money(0, currency).formatted()).symbol.trim()
            Box(Modifier.size(56.dp).clip(Radius.M).background(MaterialTheme.colorScheme.primary).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
                CappedFontScale(1f) {
                    Text(symbol, color = MaterialTheme.colorScheme.onPrimary, maxLines = 1, style = TextStyle(fontFamily = LocalDisplayFamily.current, fontSize = if (symbol.length == 1) 28.sp else 16.sp, fontWeight = FontWeight.Bold))
                }
            }
            CappedFontScale(54f / HEADLINE_SP) {
                Text(
                    "Know where your money goes.", modifier = Modifier.padding(top = Space.S).semantics { heading() },
                    style = MaterialTheme.typography.displaySmall.copy(fontSize = HEADLINE_SP.sp, lineHeight = (HEADLINE_SP * 1.1f).sp, letterSpacing = (-0.8).sp),
                )
            }
            Text("Note an expense in two taps. Sort it later. Everything stays on this phone.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        example?.invoke()
        Column(verticalArrangement = Arrangement.spacedBy(Space.S)) {
            Button(onClick = onAdd, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("welcome_add")) { Text("Add my first expense", textAlign = TextAlign.Center) }
            ButtonPair(
                first = "I have old data", onFirst = onImportOrRestore, firstTag = "welcome_import",
                second = "Show me around", onSecond = onTour, secondTag = "welcome_tour", secondFilled = false,
            )
            // quiet: the way out for someone who wants the empty page
            TextButton(onClick = onSkip, modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp).testTag("welcome_skip")) {
                Text("Skip", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 6.dp).size(14.dp))
                Text("No account. Nothing is sent anywhere.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("welcome_privacy"))
            }
            // honest about where the data lives (UI S6): one short line
            Text(
                "Uninstalling the app deletes your entries. Back up from More.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().testTag("welcome_backup"),
            )
        }
    }
}

/** The headline's size (board Welcome: 34 px); it stops growing at 54 sp. */
private const val HEADLINE_SP = 34f

/** A single dismissible reminder, shown only when [BackupNudge] says so. */
@Composable
fun BackupRow(title: String, onBackUp: () -> Unit, onLater: () -> Unit) {
    // board More (Slice 149): one slim row, "Last backup: 34 days ago" over "Your entries live only on this phone", a dark "Back up" pill and a small × that puts it off like Later did
    // (owner decision 14). From 140% text the pill and the × go under the words, which keep the row's width.
    val stacked = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.4f
    val words: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, modifier = Modifier.testTag("backup_nudge_title"))
            Text("Your entries live only on this phone", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val buttons: @Composable () -> Unit = {
        Button(
            onClick = onBackUp, modifier = Modifier.testTag("nudge_backup"),
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onSurface, contentColor = MaterialTheme.colorScheme.surface),
        ) { Text("Back up") }
        androidx.compose.material3.IconButton(onClick = onLater, modifier = Modifier.testTag("nudge_later")) {
            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.Close, contentDescription = "Remind me later", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val bar = Modifier.fillMaxWidth().standardCard().testTag("backup_nudge")
    if (stacked) Column(bar.padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 4.dp)) {
        words(Modifier.padding(end = 12.dp))
        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp, androidx.compose.ui.Alignment.End), itemVerticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { buttons() }
    } else Row(bar.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        words(Modifier.weight(1f).padding(end = 8.dp))
        buttons()
    }
}
