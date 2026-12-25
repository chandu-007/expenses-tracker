package app.expenses.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.expenses.AccountUi
import app.expenses.AskUi
import app.expenses.PayUi
import app.expenses.UpiPendingUi
import app.expenses.core.domain.AskMessage
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.formatted
import app.expenses.core.domain.parseAmount
import app.expenses.core.domain.toPlainString
import app.expenses.core.domain.UpiId
import app.expenses.core.domain.wholeAmounts

/**
 * "Pay via UPI" (release 0.21, plan decision 1): who and how much, their UPI ID with Copy, and the UPI apps on the phone; a tap copies the ID and opens that app at its own start screen,
 * where the person pastes it, types the amount and pays. UPI apps refuse a payment to a person that another app fills in (NPCI OC 76A), so nothing is handed over but the clipboard.
 * Nothing is recorded here: "Did you pay …?" asks when the person comes back.
 */
@Composable
internal fun PaySheet(
    p: PayUi, apps: List<Pair<String, String>>, onCopy: (String) -> Unit, onOpen: (appId: String, amountMinor: Long) -> Unit, onOpenFilled: (appId: String, amountMinor: Long) -> Unit,
    onAddUpi: () -> Unit, onClose: () -> Unit,
) {
    var copied by remember { mutableStateOf(false) }
    // TRIAL (try-upi-filled): the amount can be changed before opening (the owner's ₹1 test against a real balance); "Did you pay …?" then asks about this amount
    var amountText by rememberSaveable(p.personId, p.amountMinor) { mutableStateOf(Money(p.amountMinor, Currency.INR).toPlainString()) }
    val amount = parseAmount(amountText, Currency.INR)?.minorUnits?.takeIf { it > 0 }
    val amountShown = amount?.let { Money(it, Currency.INR).formatted().wholeAmounts() }
    AlertDialog(
        onDismissRequest = onClose, modifier = Modifier.testTag("upi_sheet"),
        title = { Text("Pay ${p.name} ${p.amountText.wholeAmounts()}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.S)) {
                ListCard {
                    if (p.upiId.isNotEmpty()) ListRow("UPI ID", p.upiId, "upi_id_row", onClick = { onCopy(p.upiId); copied = true }, onClickLabel = "Copy", chevron = false, lineTag = "upi_id_line",
                        below = { TextButton(onClick = { onCopy(p.upiId); copied = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("upi_copy")) { Text(if (copied) "Copied" else "Copy UPI ID", fontWeight = FontWeight.SemiBold) } })
                    else ListRow("No UPI ID yet", "Add it, or pay them by phone number in your UPI app", "upi_add_id", onClick = onAddUpi, onClickLabel = "Add")
                }
                OutlinedTextField(
                    value = amountText, onValueChange = { amountText = it }, label = { Text("Amount to pay (₹)") }, singleLine = true, isError = amount == null,
                    supportingText = { if (amount == null) Text("Enter an amount above zero") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("upi_amount"),
                )
                if (apps.isEmpty()) Text("No UPI app on this phone. Copy the UPI ID and pay from another phone or the bank's app.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("upi_none"))
                else {
                    ListGroupLabel("Open a UPI app", tag = "upi_apps_label")
                    apps.forEachIndexed { n, (id, name) ->
                        ListCard {
                            ListRow(
                                name, if (p.upiId.isNotEmpty()) "Copy UPI ID and open" else null, "upi_app_$n",
                                onClick = { if (amount != null) { if (p.upiId.isNotEmpty()) onCopy(p.upiId); onOpen(id, amount) } }, onClickLabel = "Copy the UPI ID and open",
                                leading = { ListIconTile(Icons.Outlined.AccountBalanceWallet) },
                            )
                            // the main choice: the app opens on their UPI ID with the amount filled in (the owner's ₹1 test decides whether this ships)
                            if (p.upiId.isNotEmpty()) Button(
                                onClick = { if (amount != null) { onCopy(p.upiId); onOpenFilled(id, amount) } }, enabled = amount != null,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = Space.M, end = Space.M, bottom = Space.M)
                                    .semantics { contentDescription = "Open $name with ${amountShown ?: "the amount"} filled in" }.testTag("upi_app_filled_$n"),
                            ) { Text(if (amountShown != null) "Open with $amountShown filled in" else "Open with the amount filled in", textAlign = TextAlign.Center) }
                        }
                    }
                }
                Text(
                    (if (p.upiId.isNotEmpty()) "The UPI ID is copied either way, so you can paste it if the app does not fill it in. Check the name and ${amountShown ?: "the amount"} in the app before you pay. " else "Pay ${amountShown ?: p.amountText} in the app. ") + "RupeeLog never moves money; it asks you afterwards.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("upi_note"),
                )
            }
        },
        confirmButton = { TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp).testTag("upi_close")) { Text("Close") } },
    )
}

@Composable
internal fun PaidQuestion(q: UpiPendingUi, accounts: List<AccountUi>, onYes: (accountId: String) -> Unit, onChange: (accountId: String) -> Unit, onNotYet: () -> Unit, onClose: () -> Unit) {
    var account by rememberSaveable(q.personId) { mutableStateOf(q.accountId.takeIf { id -> accounts.any { it.id == id } }.orEmpty()) }
    AlertDialog(
        onDismissRequest = onClose, modifier = Modifier.testTag("paid_sheet"),
        title = { Text("Did you pay ${q.name} ${q.amountText.wholeAmounts()}?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.S)) {
                q.fallbackApp?.let { app -> Text("$app did not take the filled-in payment, so it opened at its start screen with the UPI ID copied.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("paid_fallback_note")) }
                Text("Only if the money left your account. Nothing is recorded until you say so.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("paid_note"))
                Text(if (account.isEmpty()) "Paid from: choose the account" else "Paid from", style = MaterialTheme.typography.labelMedium, modifier = Modifier.testTag("paid_from_label"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.S)) {
                    accounts.forEach { a -> FilterChip(selected = a.id == account, onClick = { account = a.id }, label = { Text(a.name) }, modifier = Modifier.heightIn(min = 48.dp).testTag("paid_account_${a.name}")) }
                }
                Column {
                    TextButton(onClick = { onChange(account) }, modifier = Modifier.heightIn(min = 48.dp).testTag("paid_change")) { Text("I paid a different amount") }
                    TextButton(onClick = onNotYet, modifier = Modifier.heightIn(min = 48.dp).testTag("paid_not_yet")) { Text("Not yet") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onYes(account) }, enabled = account.isNotEmpty(), modifier = Modifier.heightIn(min = 48.dp).testTag("paid_yes")) { Text("Yes, record it", fontWeight = FontWeight.SemiBold) } },
        dismissButton = { TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp).testTag("paid_later")) { Text("Later") } },
    )
}

/**
 * "Ask for ₹X" (decision 2): the message as it will be sent (figures masked here under Hide amounts; the message itself carries the amount), your own UPI ID (optional, kept for next time),
 * and Share, which hands the words to the apps the person picks. Nothing is sent by this app.
 */
@Composable
internal fun AskDialog(a: AskUi, onSetMyUpi: (String, (String?) -> Unit) -> Unit, onShare: (String) -> Unit, onClose: () -> Unit) {
    var upi by rememberSaveable(a.personId) { mutableStateOf(a.myUpiId) }
    var problem by remember { mutableStateOf<String?>(null) }
    val message = AskMessage.text(a.name, a.amountText, UpiId.normalize(upi), a.forWhat)
    AlertDialog(
        onDismissRequest = onClose, modifier = Modifier.testTag("ask_sheet"),
        title = { Text("Ask ${a.name} for ${a.amountText.wholeAmounts()}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.S)) {
                Text(message, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth().standardCard().padding(Space.M).testTag("ask_preview"))
                OutlinedTextField(
                    upi, { upi = it.take(UpiId.MAX); problem = null }, singleLine = true, label = { Text("Your UPI ID (optional)") }, placeholder = { Text("name@bank") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth().testTag("ask_my_upi"),
                )
                Text(problem ?: "The message includes the amount. You choose the app it goes through.", style = MaterialTheme.typography.bodySmall,
                    color = if (problem != null) Signal.watch else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("ask_note"))
            }
        },
        confirmButton = {
            TextButton(onClick = { onSetMyUpi(upi) { why -> if (why != null) problem = why else { onShare(message); onClose() } } }, modifier = Modifier.heightIn(min = 48.dp).testTag("ask_share")) { Text("Share") }
        },
        dismissButton = { TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp).testTag("ask_cancel")) { Text("Cancel") } },
    )
}
