package app.expenses.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.RequestQuote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.expenses.AccountUi

/*
 * Slice 141: the two controls that say where an entry from a text goes, drawn so they cannot be mistaken for each other. The category is a chip with its colour dot; the account is a chip with the icon of its
 * kind (bank, card, cash, wallet). Each opens its own titled picker ("Choose a category" is the category dialog in EntryForm.kt; "Choose the account" is [AccountChoiceDialog] here). The same icons and
 * digits are on the Add form's account chip and its menu and on the entry detail's "Paid from" picker.
 */

/** The icon of an account's kind: a bank account, a credit card, cash, a wallet; a loan and anything else use the bank's. */
fun accountTypeIcon(type: String): ImageVector = when (type) {
    "CREDIT_CARD" -> Icons.Outlined.CreditCard
    "CASH" -> Icons.Outlined.Payments
    "WALLET" -> Icons.Outlined.AccountBalanceWallet
    "LOAN" -> Icons.Outlined.RequestQuote
    else -> Icons.Outlined.AccountBalance
}

/** What an account is, in words, for the picker's second line: "Bank account", "Credit card", "Cash", "Wallet". */
fun accountTypeWord(type: String): String = when (type) {
    "CREDIT_CARD" -> "Credit card"
    "CASH" -> "Cash"
    "WALLET" -> "Wallet"
    "LOAN" -> "Loan"
    else -> "Bank account"
}

/** "··4821" for an account that has digits, "" otherwise: the card's own number is never shown, only the last digits its texts carry. */
fun accountDigitsLabel(last4: String): String = if (last4.isBlank()) "" else "··$last4"

/**
 * A pill that opens a picker: [leading] (a colour dot or an icon), the [label], a drop-down arrow. 48 dp to touch, a thinner pill drawn. Read as [spoken] ("Category: Food", "Paid from: HDFC Savings"); the
 * node carries [label] as its text and [tag], so a test (or a person) finds it by what it says. [warn] draws it in the amber of the "watch" signal: something is still to be chosen.
 */
@Composable
internal fun PickChip(
    label: String, spoken: String, tag: String, onClick: () -> Unit, modifier: Modifier = Modifier, warn: Boolean = false, muted: Boolean = false,
    leading: @Composable (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val open = onClick
    val line = if (warn) Signal.watch else colors.outlineVariant
    val ink = if (warn) Signal.watch else if (muted) colors.onSurfaceVariant else colors.onSurface
    Box(
        modifier.heightIn(min = 48.dp).clip(Radius.Full).clickable(role = Role.Button, onClick = open)
            .clearAndSetSemantics { role = Role.Button; contentDescription = spoken; text = AnnotatedString(label); onClick { open(); true }; testTag = tag },
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier.heightIn(min = 36.dp).border(BorderStroke(1.dp, line), Radius.Full).padding(start = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leading != null) { leading(); Spacer(Modifier.width(8.dp)) }
            Text(label, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            DropArrow(ink, Modifier.size(20.dp))
        }
    }
}

/** A small round dot in a category's colour (the dot of the chip). */
@Composable
internal fun ColorDot(color: Color, modifier: Modifier = Modifier) { Box(modifier.size(12.dp).background(color, CircleShape)) }

/**
 * The painters of the account kinds' icons, made once for a list of cards: a vector icon costs a vector painter (a small composition of its own) on each use, and a card of To review used four. The
 * list gives every card the same few painters through [LocalAccountPainters]; anywhere else the icon is drawn the ordinary way.
 */
internal val LocalAccountPainters = compositionLocalOf<Map<String, Painter>?> { null }

/** One painter per kind of account (bank, card, cash, wallet, loan); a painter that is never drawn costs nothing. */
@Composable
internal fun rememberAccountPainters(): Map<String, Painter> {
    val bank = rememberVectorPainter(accountTypeIcon("BANK")); val card = rememberVectorPainter(accountTypeIcon("CREDIT_CARD")); val cash = rememberVectorPainter(accountTypeIcon("CASH"))
    val wallet = rememberVectorPainter(accountTypeIcon("WALLET")); val loan = rememberVectorPainter(accountTypeIcon("LOAN"))
    return androidx.compose.runtime.remember(bank, card, cash, wallet, loan) { mapOf("BANK" to bank, "CREDIT_CARD" to card, "CASH" to cash, "WALLET" to wallet, "LOAN" to loan) }
}

/** The icon of an account's kind (the account chip and the rows of the account picker). */
@Composable
internal fun AccountGlyph(type: String, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 20.dp, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    val shared = LocalAccountPainters.current?.get(type) ?: LocalAccountPainters.current?.get("BANK")
    if (shared != null) Icon(shared, contentDescription = null, tint = tint, modifier = modifier.size(size))
    else Icon(accountTypeIcon(type), contentDescription = null, tint = tint, modifier = modifier.size(size))
}

/** A small drop-down triangle, drawn straight onto the canvas: no vector icon (each would be a painter of its own on every chip of every card). */
@Composable
internal fun DropArrow(tint: Color, modifier: Modifier = Modifier) {
    Box(modifier.drawWithCache {
        val w = size.width; val h = size.height
        val path = Path().apply { moveTo(w * 0.30f, h * 0.42f); lineTo(w * 0.70f, h * 0.42f); lineTo(w * 0.50f, h * 0.62f); close() }
        onDrawBehind { drawPath(path, tint) }
    })
}

/**
 * "Choose the account": one row each with the icon of its kind, its name and, under it, what it is and the digits its texts carry; the chosen one is ticked. [subtitle] says what the choice is for
 * ("Paid from", "Received in"). The row tag defaults to the one the entry detail has always had (`account_chip_<name>`); To review gives its own.
 */
@Composable
internal fun AccountChoiceDialog(
    title: String, accounts: List<AccountUi>, selectedId: String, onPick: (String) -> Unit, onClose: () -> Unit,
    subtitle: String? = null, listTag: String = "detail_account_list", closeTag: String = "detail_picker_close", itemTag: (AccountUi) -> String = { "account_chip_${it.name}" },
    digits: (AccountUi) -> String = { it.last4 },
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Column {
                Text(title, modifier = Modifier.semantics { heading() }.testTag("account_picker_title"))
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp).testTag(listTag)) {
                items(accounts, key = { it.id }) { a ->
                    val chosen = a.id == selectedId
                    val more = listOf(accountTypeWord(a.type), accountDigitsLabel(digits(a))).filter { it.isNotEmpty() }.joinToString(" · ")
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.RadioButton) { onPick(a.id) }.padding(vertical = 8.dp)
                            .semantics(mergeDescendants = true) { selected = chosen; contentDescription = a.name + (if (more.isNotEmpty()) ", $more" else "") + if (chosen) ", chosen" else "" }.testTag(itemTag(a)),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.size(40.dp).clip(Radius.M).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { AccountGlyph(a.type) }
                        Column(Modifier.weight(1f)) {
                            Text(a.name, style = MaterialTheme.typography.bodyLarge)
                            if (more.isNotEmpty()) Text(more, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (chosen) Icon(Icons.Outlined.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose, modifier = Modifier.testTag(closeTag)) { Text("Close") } },
    )
}
