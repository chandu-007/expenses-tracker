package app.expenses.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.expenses.core.domain.HomeNudges
import app.expenses.core.domain.wholeAmounts

/** One place in the More page. [switchOn] non-null makes the row a switch (Hide amounts) instead of a way in. */
class MoreRow(val tag: String, val icon: ImageVector, val title: String, val subtitle: String, val switchOn: Boolean? = null, val onClick: () -> Unit)

/** A group of rows in one card under its heading (board More: six groups, one neutral tile for every icon). */
class MoreSection(val heading: String, val rows: List<MoreRow>)

/**
 * One of the two waiting cards at the top of More (owner decision 13): To review (the accent's soft colour) and No category (amber's) while something waits, always drawn, with the count big. At 0 the
 * line says "All caught up" and the card is the plain card.
 * [tag] is the way in it replaces (`open_inbox`, `open_categorise`), which is no longer a row.
 */
class MoreCard(val tag: String, val title: String, val line: String, val count: Int, val amber: Boolean, val onClick: () -> Unit)

/**
 * The More page (board More, Slice 149): the title, a search box, the two waiting cards, the backup reminder as one slim row, then six groups of rows with one neutral icon tile, and a footer with the
 * version. Typing in the box lists only the cards and rows that match (a row by its title, subtitle or group). Back from a screen opened here returns to this page.
 */
@Composable
fun MorePage(modifier: Modifier = Modifier, cards: List<MoreCard>, reminder: (@Composable () -> Unit)?, sections: List<MoreSection>, version: String) {
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim()
    val shownCards = if (q.isEmpty()) cards else cards.filter { it.title.contains(q, ignoreCase = true) || it.line.contains(q, ignoreCase = true) }
    val shown = if (q.isEmpty()) sections
    else sections.mapNotNull { s ->
        s.rows.filter { r -> r.title.contains(q, ignoreCase = true) || r.subtitle.contains(q, ignoreCase = true) || s.heading.contains(q, ignoreCase = true) }
            .takeIf { it.isNotEmpty() }?.let { r -> MoreSection(s.heading, r) }
    }
    val focus = LocalFocusManager.current
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        FadeIn {
            Column(Modifier.widthIn(max = 640.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp).testTag("more_page")) {
                Text("More", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    placeholder = { Text("Search settings and tools") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }, modifier = Modifier.testTag("more_search_clear")) { Icon(Icons.Outlined.Close, contentDescription = "Clear") } },
                    shape = Radius.S,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = standardCardColor(), unfocusedContainerColor = standardCardColor(),
                        focusedBorderColor = MaterialTheme.colorScheme.primary, unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth().testTag("more_search"),
                )
                // one notice at a time (HomeNudges.moreNotice): the iPhone build's expiry warning first, else the backup reminder; the other is still in Your data
                val notice = HomeNudges.moreNotice(signingShowing = signingNoticeText() != null, backupDue = reminder != null)
                if (q.isEmpty() && notice == HomeNudges.MoreNotice.SIGNING) SigningNotice(Modifier.padding(top = 14.dp))
                // side by side, each as tall as its own words: a row of intrinsic height (equal cards) cost a slow first frame on opening More (frame A/B, Slice 149)
                if (shownCards.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    shownCards.forEach { c -> WaitingCard(c, Modifier.weight(1f)) }
                    if (shownCards.size == 1) Box(Modifier.weight(1f))
                }
                if (q.isEmpty() && reminder != null && notice == HomeNudges.MoreNotice.BACKUP) Box(Modifier.padding(top = 8.dp)) { reminder() }
                if (shown.isEmpty() && shownCards.isEmpty()) Text("Nothing matches \"$q\".", style = MaterialTheme.typography.bodyMedium, color = quiet, modifier = Modifier.padding(24.dp).testTag("more_nothing"))
                shown.forEach { s ->
                    Text(s.heading.uppercase(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = quiet, modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp))
                    Column(Modifier.fillMaxWidth().standardCard()) {
                        s.rows.forEachIndexed { i, r ->
                            if (i > 0) Box(Modifier.padding(start = 62.dp).fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)))
                            RowView(r)
                        }
                    }
                }
                Text(
                    "Your data stays on this phone" + if (version.isNotEmpty()) " · Version $version" else "",
                    style = MaterialTheme.typography.bodySmall, color = quiet, modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 20.dp).testTag("more_footer"),
                )
            }
        }
    }
}

/** A row (board More): a 36 dp neutral tile with the icon, the title and one line, a chevron (or the switch), at least 56 dp. */
@Composable
private fun RowView(r: MoreRow) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = r.onClick).padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 8.dp).testTag(r.tag), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(Radius.XS).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            Icon(r.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
            // two lines each, ellipsized, at the usual sizes; at large text every word shows (200% cut "Why isn't capture work…" and "says w…")
            val lines = if (isLargeText()) Int.MAX_VALUE else 2
            Text(r.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = lines, overflow = TextOverflow.Ellipsis)
            // a line can carry a figure (the budget left, the accounts' net): whole units, as the board (the app's Text masks it under Hide amounts)
            Text(r.subtitle.wholeAmounts(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = lines, overflow = TextOverflow.Ellipsis)
        }
        if (r.switchOn != null) Switch(checked = r.switchOn, onCheckedChange = null)
        else Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
    }
}

/** A waiting card: the count big (the app's figure face), the title, one line; the soft accent or amber, no gradient (rule 1). One stop for a screen reader, a button. */
@Composable
private fun WaitingCard(c: MoreCard, modifier: Modifier) {
    // the colour says something waits: at 0 ("All caught up") the card is the plain card, never the amber of a warning nor the accent (owner, Slice 149 follow-up)
    val waiting = c.count > 0
    val ink = when { !waiting -> MaterialTheme.colorScheme.onSurface; c.amber -> Signal.watch; else -> MaterialTheme.colorScheme.primary }
    val words = when { !waiting -> MaterialTheme.colorScheme.onSurfaceVariant; c.amber -> MaterialTheme.colorScheme.onSurface; else -> MaterialTheme.colorScheme.onPrimaryContainer }
    val surface = if (!waiting) Modifier.standardCard() else Modifier.clip(Radius.M).background(if (c.amber) Signal.watchSoft else MaterialTheme.colorScheme.primaryContainer)
    Column(
        modifier.fillMaxWidth().then(surface).clickable(onClick = c.onClick).semantics(mergeDescendants = true) { role = Role.Button }.padding(14.dp).testTag(c.tag),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(c.count.toString(), style = MaterialTheme.typography.headlineMedium, color = ink, maxLines = 1)
        Text(c.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = words)
        Text(c.line, style = MaterialTheme.typography.bodySmall, color = words.copy(alpha = 0.8f))
    }
}
