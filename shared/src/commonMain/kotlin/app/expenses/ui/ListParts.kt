package app.expenses.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

/*
 * The list parts of the money tools (0.20, Slice 164, decision 1; boards Accounts, Categories, Recurring, Subscriptions, Goals, Trip, Loans, Earlier, Transfers): an upper-case group label that keeps its
 * words ([ListGroupLabel]), a card of rows split by hairlines ([ListCard], [ListDivider]), a row with an icon tile, a title, one muted line and a trailing amount that goes under the words when it does not
 * fit beside them ([ListRow], through [TrailingOrBelow]), a hero figure block ([HeroFigure]), a pair of 48 dp buttons that stack when they do not fit side by side ([ButtonPair]), a bar that loses its
 * length under Hide amounts ([ListBar], rule 6), one line and one action for an empty page ([EmptyLine], decision 42), and the header's "+" and text buttons that replace the floating buttons
 * ([HeaderAddButton], [HeaderTextButton], decision 3).
 *
 * Frozen after Slice 164: the three groups of 0.20 build on them in parallel, so a change goes through Main as one commit on `redesign-0.20`. `SettingsParts.kt` stays the settings pages' own.
 * Every tag is written before any semantics that clear it (rule 3).
 */

/** The height of a row: the boards draw 56 to 72 dp; two-line rows never touch at 48 dp. */
private val ROW_MIN = 56.dp

/** The icon tile of a row (40 dp, [Radius.S]). */
private val TILE = 40.dp

/**
 * A group label above a card ("BANK AND CASH", "COMING UP", "PEOPLE"): small capitals in the muted colour and a heading for a screen reader. Unlike [SettingsGroupLabel] it keeps its words as its text, so
 * a test and a screen reader find it as written ([text] upper-cased).
 */
@Composable
fun ListGroupLabel(text: String, modifier: Modifier = Modifier, tag: String? = null) {
    Text(
        text.uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().then(if (tag != null) Modifier.testTag(tag) else Modifier).padding(start = Space.XS, top = Space.M, bottom = Space.S).semantics { heading() },
    )
}

/** A white card of rows (the standard card: hairline border, [Radius.M]); put a [ListDivider] between rows. */
@Composable
fun ListCard(modifier: Modifier = Modifier, tag: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().then(if (tag != null) Modifier.testTag(tag) else Modifier).standardCard(), content = content)
}

/** The hairline between two rows of a [ListCard]. */
@Composable
fun ListDivider() {
    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
}

/** The tile at the start of a row: [icon] on a soft tile; [tint] colours the icon and, faintly, the tile (a category's colour), the muted colour by default. Decorative: the row says what it is. */
@Composable
fun ListIconTile(icon: ImageVector, tint: Color = Color.Unspecified) {
    val ink = tint.takeOrElseMuted()
    val ground = if (tint == Color.Unspecified) MaterialTheme.colorScheme.surfaceVariant else tint.copy(alpha = 0.14f)
    Box(Modifier.size(TILE).clip(Radius.S).background(ground), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun Color.takeOrElseMuted(): Color = if (this == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else this

/**
 * A row of a [ListCard]: [leading] (a [ListIconTile], an initial), the [title] and one muted [line], and at the end the [amount] (row figure face; masked under Hide amounts by the app's `Text`) with an
 * optional [amountLine] under it ("owes you", "a year"). The amount sits beside the words while both fit and goes under them, at the end, when they do not (360 dp at 200%: [TrailingOrBelow]), so no word
 * is cut. [below] draws under the words, full width (a limit bar, a due line). With [onClick] the row is one button ([onClickLabel]) with a chevron unless [chevron] is false. [tag] is on the row.
 */
@Composable
fun ListRow(
    title: String, line: String?, tag: String, onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    amount: String? = null, amountTag: String? = null, amountColor: Color = Color.Unspecified, amountLine: String? = null, amountLineColor: Color = Color.Unspecified,
    titleTag: String? = null, lineTag: String? = null, lineColor: Color = Color.Unspecified,
    onClickLabel: String? = null, chevron: Boolean = onClick != null, enabled: Boolean = true,
    below: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = ROW_MIN).testTag(tag)
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, onClickLabel = onClickLabel, role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = Space.L, vertical = Space.M),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.M),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.XS)) {
            TrailingOrBelow(
                // the amount goes under the words when beside it they would get less than 140 dp (360 dp at 200%: one word a line otherwise)
                gap = Space.M, belowAtEnd = true, minMain = 140.dp,
                main = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = if (titleTag != null) Modifier.testTag(titleTag) else Modifier,
                        )
                        if (!line.isNullOrEmpty()) Text(
                            line, style = MaterialTheme.typography.bodySmall, color = lineColor.takeOrElseMuted(),
                            modifier = if (lineTag != null) Modifier.testTag(lineTag) else Modifier,
                        )
                    }
                },
                trailing = {
                    if (amount != null || amountLine != null) Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (amount != null) Text(
                            amount, style = NumberStyle.Row, color = if (amountColor == Color.Unspecified) MaterialTheme.colorScheme.onSurface else amountColor, textAlign = TextAlign.End,
                            modifier = if (amountTag != null) Modifier.testTag(amountTag) else Modifier,
                        )
                        if (!amountLine.isNullOrEmpty()) Text(amountLine, style = MaterialTheme.typography.bodySmall, color = amountLineColor.takeOrElseMuted(), textAlign = TextAlign.End)
                    } else Box(Modifier)
                },
            )
            below?.invoke(this)
        }
        if (chevron) Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * The hero figure block of a page ("Net worth across 3 accounts" · ₹1,80,931 · "₹1,88,228 held · ₹7,297 owed on cards"): the [label] in the muted colour, the [figure] in the headline face (whole rupees
 * are the caller's; it stops growing at 54 sp and is masked under Hide amounts by [MoneyText]) and one [line] under it. Tags on each part. [figureSpoken] replaces what a screen reader and a test read
 * for the figure (the exact amount behind a whole-rupee figure, as Bills' headline); it is masked under Hide amounts as the figure is.
 */
@Composable
fun HeroFigure(
    label: String?, figure: String, line: String?,
    modifier: Modifier = Modifier,
    labelTag: String? = null, figureTag: String? = null, lineTag: String? = null,
    figureColor: Color = Color.Unspecified, lineColor: Color = Color.Unspecified, figureSpoken: String? = null,
) {
    Column(modifier.fillMaxWidth().padding(top = Space.XS, bottom = Space.S), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (!label.isNullOrEmpty()) Text(
            label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = if (labelTag != null) Modifier.testTag(labelTag) else Modifier,
        )
        val spoken = figureSpoken?.let { privately(it) }
        MoneyText(
            figure,
            Modifier.then(if (figureTag != null) Modifier.testTag(figureTag) else Modifier).then(if (spoken != null) Modifier.clearAndSetSemantics { text = AnnotatedString(spoken) } else Modifier),
            color = if (figureColor == Color.Unspecified) MaterialTheme.colorScheme.onSurface else figureColor,
        )
        if (!line.isNullOrEmpty()) Text(
            line, style = MaterialTheme.typography.bodyMedium, color = lineColor.takeOrElseMuted(),
            modifier = if (lineTag != null) Modifier.testTag(lineTag) else Modifier,
        )
    }
}

/**
 * Two 48 dp buttons ("Take out | Put in", "Skip this time | Post ₹4,000", "Real spending | Move to Cash", "Not expecting it | Got it back"): side by side in equal halves while both labels fit, else one
 * above the other at full width (360 dp at 200%), the [second] first in reading order either way. [second] is the filled one when [secondFilled], else both are outlined.
 */
@Composable
fun ButtonPair(
    first: String, onFirst: () -> Unit, firstTag: String,
    second: String, onSecond: () -> Unit, secondTag: String,
    modifier: Modifier = Modifier, secondFilled: Boolean = true, enabled: Boolean = true,
    firstLabel: String? = null, secondLabel: String? = null,
) {
    val a: @Composable () -> Unit = {
        OutlinedButton(onClick = onFirst, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp).testTag(firstTag).then(if (firstLabel != null) Modifier.semantics { contentDescription = firstLabel } else Modifier)) {
            Text(first, textAlign = TextAlign.Center)
        }
    }
    val b: @Composable () -> Unit = {
        val m = Modifier.heightIn(min = 48.dp).testTag(secondTag).then(if (secondLabel != null) Modifier.semantics { contentDescription = secondLabel } else Modifier)
        if (secondFilled) Button(onClick = onSecond, enabled = enabled, modifier = m) { Text(second, textAlign = TextAlign.Center) }
        else OutlinedButton(onClick = onSecond, enabled = enabled, modifier = m) { Text(second, textAlign = TextAlign.Center) }
    }
    val gap = Space.S
    Layout(contents = listOf(a, b), modifier = modifier.fillMaxWidth()) { (ma, mb), c ->
        val first = ma.first(); val sec = mb.first()
        val g = gap.roundToPx()
        val half = (c.maxWidth - g) / 2
        val side = first.maxIntrinsicWidth(Constraints.Infinity) <= half && sec.maxIntrinsicWidth(Constraints.Infinity) <= half
        if (side) {
            val h = maxOf(first.minIntrinsicHeight(half), sec.minIntrinsicHeight(half))
            val pa = first.measure(Constraints.fixed(half, h)); val pb = sec.measure(Constraints.fixed(half, h))
            layout(c.maxWidth, h) { pa.place(0, 0); pb.place(half + g, 0) }
        } else {
            val pa = first.measure(Constraints(minWidth = c.maxWidth, maxWidth = c.maxWidth)); val pb = sec.measure(Constraints(minWidth = c.maxWidth, maxWidth = c.maxWidth))
            // the main action on top when stacked (the board's right-hand button is the one most people want)
            layout(c.maxWidth, pa.height + g + pb.height) { pb.place(0, 0); pa.place(0, pb.height + g) }
        }
    }
}

/**
 * A bar of a share (a card's limit used, a goal's saved part): [fraction] of the track in [color] (the accent by default). Under Hide amounts it has no length (rule 6): the track only. Decorative;
 * the words beside it say the share.
 */
@Composable
fun ListBar(fraction: Float, modifier: Modifier = Modifier, color: Color = Color.Unspecified, tag: String? = null) {
    val shown = if (LocalHideAmounts.current) 0f else fraction.coerceIn(0f, 1f)
    Box(
        modifier.fillMaxWidth().height(6.dp).then(if (tag != null) Modifier.testTag(tag) else Modifier).clip(Radius.XS).background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        if (shown > 0f) Box(Modifier.fillMaxWidth(shown).fillMaxHeight().clip(Radius.XS).background(if (color == Color.Unspecified) MaterialTheme.colorScheme.primary else color))
    }
}

/** An empty page (decision 42): one line in the muted colour and at most one action under it ([action], a 48 dp text button). [tag] on the line, [actionTag] on the button. */
@Composable
fun EmptyLine(text: String, tag: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null, actionTag: String? = null) {
    Column(modifier.fillMaxWidth().padding(horizontal = Space.L, vertical = Space.XL), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.S)) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.testTag(tag))
        if (action != null && onAction != null) TextButton(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp).then(if (actionTag != null) Modifier.testTag(actionTag) else Modifier)) { Text(action) }
    }
}

/** The header's "+" (decision 3): a 48 dp button in the header's actions that replaces a floating button; [label] is the old button's words ("Add account"), said by a screen reader and Voice Access; [tag] is the old button's tag. */
@Composable
fun HeaderAddButton(label: String, tag: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp).testTag(tag)) { Icon(Icons.Outlined.Add, contentDescription = label, tint = MaterialTheme.colorScheme.primary) }
}

/** A word in the header's actions ("Reorder", "Edit", "Done"), 48 dp high, in the accent. */
@Composable
fun HeaderTextButton(label: String, tag: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp).testTag(tag)) { Text(label, fontWeight = FontWeight.SemiBold) }
}
