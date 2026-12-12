package app.expenses.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.expenses.CaptureOverviewUi
import app.expenses.core.domain.CaptureBanks

/*
 * The parts of the Capture page (board CaptureSettings; Slice 159 for the iPhone, Slice 156 for Android): the main card with what is read, its state in words and three counters; "Your banks"; and a
 * card of links. The iPhone's page and Android's draw the same parts (owner decision 31); only the main card's switch is Android's.
 */

/** The page's main card: 24 dp corners, the hairline, the card colour. */
@Composable
internal fun Modifier.captureMainCard(): Modifier = this.clip(Radius.L).background(standardCardColor()).border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), Radius.L)

/**
 * The state line under the main card's title: "On · last bank text today" in the accent when [on], else in the muted colour. [tag] is the line's test tag.
 */
@Composable
internal fun CaptureStatusLine(text: String, on: Boolean, tag: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag(tag))
}

/**
 * The three counters of the main card: found this month, waiting in To review, senders skipped. Side by side; from 150% text one under the other (rule 4). Each is one stop for a screen reader
 * ("38 found in Nov"). Counts, not amounts: nothing to hide under Hide amounts.
 */
@Composable
internal fun CaptureCounters(overview: CaptureOverviewUi?, skipped: Int) {
    val tiles = listOf(
        Triple(overview?.found?.toString() ?: "–", "found in ${overview?.month.orEmpty()}".trim(), "capture_found"),
        Triple(overview?.toReview?.toString() ?: "–", "to review", "capture_to_review"),
        Triple(skipped.toString(), if (skipped == 1) "sender skipped" else "senders skipped", "capture_skipped_count"),
    )
    @Composable
    fun Tile(t: Triple<String, String, String>, modifier: Modifier) {
        Column(
            modifier.clip(Radius.S).background(MaterialTheme.colorScheme.background).padding(10.dp).testTag(t.third).clearAndSetSemantics { contentDescription = "${t.first} ${t.second}" },
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(t.first, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(t.second, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (isLargeText()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { tiles.forEach { Tile(it, Modifier.fillMaxWidth()) } }
    // the three tiles share the height of the tallest (a label that wraps, "senders skipped", must not leave the other two short)
    else Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) { tiles.forEach { Tile(it, Modifier.weight(1f).fillMaxHeight()) } }
}

/** The promise under the counters (`capture_intro`). */
@Composable
internal fun CapturePromise(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("capture_intro"))
}

/** "YOUR BANKS" ([SettingsGroupLabel]) with an optional link at the right ("Add a bank"). */
@Composable
private fun GroupLabelWithLink(text: String, link: String?, linkTag: String, onLink: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SettingsGroupLabel(text, Modifier.weight(1f))
        if (link != null) TextButton(onClick = onLink, modifier = Modifier.heightIn(min = 48.dp).testTag(linkTag)) { Text(link) }
    }
}

/**
 * "Your banks" (owner decision 22): one row per bank with its two-letter mark, the account its texts go to ("Account ··4417 → Bank") and its state at the right: "Seen today" in the accent, "Choose
 * account" in amber (a tap opens To review, where the card asks), "Not seen in 90 days" muted; the state goes under the words when they would break mid-word beside it or get less than 140 dp (large text).
 * "Add a bank" opens the setup's bank picker. Rows: `capture_bank_<bank>`, states `capture_bank_state_<bank>`.
 */
@Composable
internal fun YourBanks(banks: List<CaptureBanks.Row>?, onAddBank: (() -> Unit)?, onChooseAccount: () -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("capture_banks"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GroupLabelWithLink("Your banks", if (onAddBank != null) "Add a bank" else null, "capture_add_bank", onAddBank ?: {})
        SettingsCard {
            when {
                banks == null -> Text("Reading…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                banks.isEmpty() -> Text(
                    "No bank yet. A bank shows here once you pick it or its first text arrives.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp).testTag("capture_banks_none"),
                )
                else -> banks.forEachIndexed { i, b ->
                    if (i > 0) SettingsDivider()
                    BankRow(b, onChooseAccount)
                }
            }
        }
    }
}

@Composable
private fun BankRow(b: CaptureBanks.Row, onChooseAccount: () -> Unit) {
    val choose = b.state == CaptureBanks.State.CHOOSE_ACCOUNT
    val stateColor: Color = when (b.state) {
        CaptureBanks.State.CHOOSE_ACCOUNT -> Signal.watch
        CaptureBanks.State.SEEN -> MaterialTheme.colorScheme.primary
        CaptureBanks.State.NOT_SEEN -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).then(if (choose) Modifier.clickable(onClickLabel = "Open To review", role = Role.Button, onClick = onChooseAccount) else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp).semantics(mergeDescendants = true) {}.testTag("capture_bank_${b.issuer}"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(36.dp).clip(Radius.XS).background(MaterialTheme.colorScheme.primaryContainer).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            Text(b.mark, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        TrailingOrBelow(Modifier.weight(1f), gap = 12.dp, minMain = 140.dp, belowGap = 4.dp, main = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(b.issuer, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Text(b.line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }) {
            Text(b.stateText, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = stateColor, modifier = Modifier.testTag("capture_bank_state_${b.issuer}"))
        }
    }
}

/**
 * "Senders we skipped" (owner decision 24): a link row that unfolds under itself, as the old "Bank sender names" fold did (`capture_group_senders`, its state read out); [content] is the sender editor
 * and the skipped list.
 */
@Composable
internal fun CaptureSendersFold(skipped: Int, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingsRow(
        "Senders we skipped", when (skipped) { 0 -> "None skipped · add your bank's name if it is missing"; 1 -> "1 name · it may be your bank"; else -> "$skipped names · one may be your bank" },
        "capture_group_senders", onClick = { open = !open }, chevron = false, onClickLabel = if (open) "Fold" else "Open",
        modifier = Modifier.semantics { stateDescription = if (open) "Open" else "Folded" },
        trailing = { Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
    )
    if (open) Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

/** "41 shops filed under a category", the line of "What the app has learned". */
internal fun learnedLine(overview: CaptureOverviewUi?): String = when (val n = overview?.learned) {
    null -> "Your category rules and learned shops"
    0 -> "Nothing learned yet · your category rules"
    1 -> "1 shop filed under a category"
    else -> "$n shops filed under a category"
}
