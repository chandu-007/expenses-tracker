package app.expenses.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.expenses.SubscriptionRowUi
import app.expenses.SubscriptionsUi
import app.expenses.core.domain.wholeAmounts

/**
 * Charges that keep coming (found from your own entries; board Subscriptions, Slice 171): what they cost a year and about a month, each with its next charge and yearly cost, a bell that adds it to
 * Repeating (decision 16: off makes the reminder, on opens that repeating item; it never deletes one), a ⋯ menu with "Not a subscription" (decision 17) and a price change as an amber line.
 */
@Composable
fun SubscriptionsScreen(
    state: SubscriptionsUi?, onBack: () -> Unit, onNotOne: (String) -> Unit, onShowIgnored: () -> Unit, onRepeat: (String) -> Unit = {},
    /** Opens the repeating item made for this subscription (by its name). */
    onOpenReminder: (String) -> Unit = {},
) {
    Scaffold(topBar = { ScreenHeader("Subscriptions", onBack, "subscriptions_back") }) { padding ->
        if (state == null) return@Scaffold
        LazyColumn(Modifier.fillMaxSize().padding(padding).testTag("subscriptions_list"), contentPadding = PaddingValues(start = Space.L, end = Space.L, bottom = Space.XXL)) {
            if (state.rows.isEmpty()) item(key = "empty") {
                EmptyLine("No subscriptions found yet.", "subscriptions_empty")
            } else item(key = "head") {
                YearlyHead(state)
            }
            if (state.rows.isNotEmpty()) item(key = "rows") {
                ListCard(Modifier.padding(top = Space.S)) {
                    state.rows.forEachIndexed { n, r ->
                        if (n > 0) ListDivider()
                        SubscriptionRow(r, onRepeat, onOpenReminder, onNotOne)
                    }
                }
            }
            item(key = "footer") {
                Text(
                    "Found when the same shop charges about the same amount again and again. The bell adds it to Repeating, so the bill reminders tell you before it is charged.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Space.XS, vertical = Space.L).testTag("subscriptions_footer"),
                )
            }
            if (state.ignored > 0) item(key = "ignored") {
                TextButton(onClick = onShowIgnored, modifier = Modifier.heightIn(min = 48.dp).testTag("subscriptions_show_ignored")) { Text("Show the ${state.ignored} you marked as not subscriptions") }
            }
        }
    }
}

/** "6 found in your entries cost" · ₹17,651 a year · "About ₹1,471 a month": whole rupees drawn, the exact amounts said (and read by the tests). */
@Composable
private fun YearlyHead(state: SubscriptionsUi) {
    val n = state.rows.size
    Column(Modifier.fillMaxWidth().padding(top = Space.XS, bottom = Space.S), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("$n found in your entries ${if (n == 1) "costs" else "cost"}", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("subscriptions_count"))
        val spoken = privately("${state.yearlyText} a year, from $n ${if (n == 1) "charge" else "charges"} that keep coming")
        FlowRow(
            Modifier.testTag("subscriptions_yearly").clearAndSetSemantics { text = AnnotatedString(spoken) },
            horizontalArrangement = Arrangement.spacedBy(Space.S), itemVerticalAlignment = Alignment.Bottom,
        ) {
            MoneyText(state.yearlyText.wholeAmounts())
            Text("a year", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = Space.S))
        }
        val monthSpoken = privately("About ${state.monthlyText} a month")
        Text(
            "About ${state.monthlyText.wholeAmounts()} a month", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("subscriptions_monthly").clearAndSetSemantics { text = AnnotatedString(monthSpoken) },
        )
    }
}

@Composable
private fun SubscriptionRow(r: SubscriptionRowUi, onRepeat: (String) -> Unit, onOpenReminder: (String) -> Unit, onNotOne: (String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    // the bell and the ⋯ sit at the end of the row's second line, so the name and the yearly cost keep the whole width (360 dp at 200%)
    ListRow(
        r.name, null, "subscription_${r.name}", onClick = null,
        amount = r.yearlyText.removeSuffix(" a year").wholeAmounts(), amountTag = "subscription_yearly_${r.name}", amountLine = "a year",
        below = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "${r.amountText} ${r.cadenceText} · ${r.nextText}" + (if (r.repeats) " · reminder set" else ""),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("subscription_when_${r.name}"),
                    )
                    if (r.priceNote.isNotEmpty()) {
                        // decision 17: a change of price is something to watch, not a limit gone over: amber when it went up
                        Text(r.priceNote, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = if (r.priceUp) Signal.watch else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("subscription_price_${r.name}"))
                        if (r.lastText.isNotEmpty()) Text(r.lastText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("subscription_last_${r.name}"))
                    }
                }
                // decision 16: the bell. Off: a tap adds it to Repeating with reminders. On: a tap opens that repeating item (never deletes it).
                if (r.repeats) IconButton(
                    onClick = { onOpenReminder(r.name) },
                    modifier = Modifier.size(48.dp).testTag("subscription_repeats_${r.name}").clip(Radius.Full).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                        .semantics { stateDescription = "Reminder set" },
                ) { Icon(Icons.Filled.Notifications, contentDescription = "Reminder for ${r.name}, open it in Repeating", tint = MaterialTheme.colorScheme.primary) }
                else IconButton(
                    onClick = { onRepeat(r.key) },
                    modifier = Modifier.size(48.dp).testTag("subscription_repeat_${r.name}").semantics { stateDescription = "No reminder" },
                ) { Icon(Icons.Outlined.NotificationsNone, contentDescription = "Remind me before ${r.name} charges", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp).testTag("subscription_menu_${r.name}")) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "More for ${r.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Not a subscription") }, onClick = { menu = false; onNotOne(r.key) }, modifier = Modifier.testTag("subscription_not_${r.name}"))
                    }
                }
            }
        },
    )
}
