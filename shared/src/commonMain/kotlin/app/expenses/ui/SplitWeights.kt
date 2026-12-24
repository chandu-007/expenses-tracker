package app.expenses.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.expenses.core.domain.BillSplit
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.formatted
import app.expenses.core.domain.SplitWeighting

/** One friend in the split by percent or by shares: [tag] is what their field's tag ends with (a name on the Add form, an id on an entry's split dialog). */
internal data class SplitFriend(val name: String, val tag: String)

/**
 * Release 0.21 (Slice 182): the fields of a bill shared by percent or by shares, used by the Add form's Details sheet and by an entry's split dialog.
 * By percent: one field per friend ("Priya's %"), and your part, what is left of 100%, said under them. By shares: a row each for you and every friend with − and + (48 dp) around the number.
 * [weights] are as typed, in the order of [friends]; [prefix] starts every tag (`split` or `detail_split`).
 */
@Composable
internal fun SplitWeightFields(
    mode: SplitWeighting, friends: List<SplitFriend>, weights: List<String>, myShares: String, prefix: String,
    onWeights: (List<String>) -> Unit, onMyShares: (String) -> Unit,
) {
    fun set(i: Int, v: String) = onWeights(weights.toMutableList().also { l -> while (l.size < friends.size) l += ""; l[i] = v })
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.S)) {
        when (mode) {
            SplitWeighting.PERCENT -> {
                friends.forEachIndexed { i, f ->
                    OutlinedTextField(
                        weights.getOrElse(i) { "" }, { v -> if (v.length <= 5 && v.all { it.isDigit() || it == '.' }) set(i, v) },
                        label = { Text("${f.name}'s %") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth().testTag("${prefix}_percent_${f.tag}"),
                    )
                }
                val typed = friends.indices.map { BillSplit.parsePercent(weights.getOrElse(it) { "" }) }
                if (typed.none { it == null }) {
                    val left = 10_000L - typed.sumOf { it!! }
                    Text(
                        if (left > 0) "You: ${percentText(left)}" else "Their percents leave nothing for you.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("${prefix}_percent_me"),
                    )
                }
            }
            SplitWeighting.SHARES -> {
                SharesRow("You", myShares, "${prefix}_shares_me", onMyShares)
                friends.forEachIndexed { i, f -> SharesRow(f.name, weights.getOrElse(i) { "1" }, "${prefix}_shares_${f.tag}") { set(i, it) } }
            }
        }
    }
}

@Composable
private fun SharesRow(name: String, value: String, tag: String, onValue: (String) -> Unit) {
    val n = BillSplit.parseShares(value)
    // the name wraps only between words; when its longest word does not fit beside the controls they go under it (360 dp at 200%: "Ravi Shankar" broke inside the word)
    TrailingOrBelow(
        Modifier.fillMaxWidth().heightIn(min = 48.dp), gap = Space.S, belowAtEnd = true,
        main = { Text(name, style = MaterialTheme.typography.bodyLarge) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onValue(((n ?: 1) - 1).coerceAtLeast(1).toString()) }, enabled = n != null && n > 1, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("${tag}_minus")) {
                    Icon(Icons.Filled.Remove, contentDescription = "Fewer shares for $name")
                }
                OutlinedTextField(
                    value, { v -> if (v.length <= 2 && v.all { it.isDigit() }) onValue(v) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(72.dp).testTag(tag),
                )
                IconButton(onClick = { onValue(((n ?: 0) + 1).coerceAtMost(BillSplit.MAX_SHARES.toLong()).toString()) }, enabled = n == null || n < BillSplit.MAX_SHARES, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("${tag}_plus")) {
                    Icon(Icons.Filled.Add, contentDescription = "More shares for $name")
                }
            }
        },
    )
}

/** "33.33%", "40%" from hundredths of a percent. */
internal fun percentText(hundredths: Long): String = if (hundredths % 100 == 0L) "${hundredths / 100}%" else "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0').trimEnd('0')}%"

/**
 * The line under a split by percent or by shares: "You pay ₹X of it; Priya owes ₹Y, Arjun ₹Z." when it works out, else what is missing. [names] in the order of the weights.
 */
internal fun weightedSplitLine(mode: SplitWeighting, totalMinor: Long?, names: List<String>, weights: List<String>, myShares: String, currency: Currency): String {
    if (names.isEmpty()) return "Choose who shares this bill."
    if (totalMinor == null || totalMinor <= 0) return "Enter the whole bill to see each part."
    val split = when (mode) {
        SplitWeighting.PERCENT -> {
            val p = names.indices.map { BillSplit.parsePercent(weights.getOrElse(it) { "" }) }
            if (p.any { it == null }) return "Type each friend's percent; yours is what is left."
            BillSplit.byPercent(totalMinor, p.map { it!! }) ?: return if (p.sumOf { it!! } >= 10_000L) "Their percents have to leave a part for you." else "That amount is too small to share this way."
        }
        SplitWeighting.SHARES -> {
            val mine = BillSplit.parseShares(myShares) ?: return "Shares are 1 to ${BillSplit.MAX_SHARES}."
            val s = names.indices.map { BillSplit.parseShares(weights.getOrElse(it) { "1" }) }
            if (s.any { it == null }) return "Shares are 1 to ${BillSplit.MAX_SHARES}."
            BillSplit.byShares(totalMinor, mine, s.map { it!! }) ?: return "That amount is too small to share this way."
        }
    }
    val each = names.indices.joinToString(", ") { i -> (if (i == 0) "${names[i]} owes " else "${names[i]} ") + Money(split.first[i], currency).formatted() }
    return "You pay ${Money(split.second, currency).formatted()} of it; $each. The whole bill leaves your account."
}
