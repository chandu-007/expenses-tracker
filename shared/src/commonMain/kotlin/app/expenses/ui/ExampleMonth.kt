package app.expenses.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.expenses.core.domain.Currency
import app.expenses.core.domain.ExampleMonth
import app.expenses.core.domain.ExampleRow
import app.expenses.core.domain.Money
import app.expenses.core.domain.formatted
import app.expenses.core.domain.wholeAmounts

/**
 * The Example card inside the welcome (board Welcome, Slice 175): a dimmed white card with an "Example" chip, "Left to spend" and its figure, the bar of what is spent, and the latest two rows. It is a
 * drawing of the constants in [ExampleMonth]: nothing here reads or writes the ledger, so no total, widget, backup, report or notification can ever include it.
 *
 * A screen reader gets the chip ("Example month, not your data") and the × ("Hide example"), and nothing of the drawing itself. A tap on a row opens the Add form with that row's amount and merchant
 * filled in ([onRow]); the form saves nothing by itself. Under Hide amounts every figure is masked and the bar has no length.
 */
@Composable
fun ExampleMonthBlock(currency: Currency, onRow: (ExampleRow) -> Unit, onHide: () -> Unit) {
    fun whole(minor: Long) = Money(minor, currency).formatted().wholeAmounts()
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.fillMaxWidth().standardCard().testTag("example_month")) {
        Column(Modifier.fillMaxWidth().alpha(0.72f).padding(start = Space.L, end = Space.L, bottom = Space.L)) {
            // the top line: the label, then the chip and the × (48 dp) at the end
            Row(Modifier.fillMaxWidth().padding(end = Space.SECTION + Space.S), verticalAlignment = Alignment.CenterVertically) {
                Text("Left to spend", style = MaterialTheme.typography.bodyMedium, color = quiet, modifier = Modifier.weight(1f).padding(top = Space.L).clearAndSetSemantics { })
                Text(
                    "Example", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = quiet, maxLines = 1,
                    modifier = Modifier.padding(top = Space.M).testTag("example_ribbon").clearAndSetSemantics { contentDescription = "Example month, not your data" }
                        .clip(Radius.Full).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = Space.S, vertical = Space.XS),
                )
            }
            Column(Modifier.fillMaxWidth().clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(Space.S)) {
                MoneyText(whole(ExampleMonth.leftMinor), style = NumberStyle.Hero.copy(fontSize = 30.sp, lineHeight = 36.sp))
                ListBar(ExampleMonth.spentShare, Modifier.padding(bottom = Space.XS))
                ExampleMonth.rows.forEachIndexed { i, row ->
                    TrailingOrBelow(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(Radius.XS).testTag("example_row_$i").clickable { onRow(row) },
                        gap = Space.M,
                        main = { Text(row.merchant, style = MaterialTheme.typography.bodyMedium) },
                        trailing = { Text(whole(row.minor), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) },
                    )
                }
            }
        }
        IconButton(onClick = onHide, modifier = Modifier.align(Alignment.TopEnd).size(48.dp).testTag("example_hide")) {
            Icon(Icons.Outlined.Close, contentDescription = "Hide example", tint = quiet)
        }
    }
}
