package app.expenses.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/*
 * The settings parts of the redesign (Slice 151; boards Appearance, Notifications, Data, HomeLayout, CaptureSettings): a card of rows split by hairlines ([SettingsCard], [SettingsDivider]), a row with a
 * title, one muted line and a switch ([SettingsSwitchRow]) or a chevron, a value or nothing ([SettingsRow]), an upper-case group label ([SettingsGroupLabel]), a segmented control with its label and a
 * one-line hint ([SettingsSegmented]) and the "How?" link that keeps the long words in a dialog ([HowLink], rule 5). Settings pages only: Add, Home, Reports and Activity never use them, so changing
 * one moves no daily screen (0.19 decision 1). Every row is at least 56 dp high (the boards), a switch row is one toggleable stop for a screen reader.
 */

/** The height of a settings row (the boards draw 56 to 64 dp); above the 48 dp target on purpose, so two-line rows never touch. */
private val ROW_MIN = 56.dp

/** A group label above a card ("SEND ME", "BRING BACK"): small capitals in the muted colour, a heading for a screen reader, which hears the words as written (not spelled out). */
@Composable
fun SettingsGroupLabel(text: String, modifier: Modifier = Modifier, tag: String? = null) {
    Text(
        text.uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.then(if (tag != null) Modifier.testTag(tag) else Modifier).padding(start = Space.XS, top = Space.S).clearAndSetSemantics { heading(); contentDescription = text },
    )
}

/** A white card of settings rows (the standard card: hairline border, [Radius.M]); put a [SettingsDivider] between rows. */
@Composable
fun SettingsCard(modifier: Modifier = Modifier, tag: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().standardCard().then(if (tag != null) Modifier.testTag(tag) else Modifier), content = content)
}

/** The hairline between two rows of a [SettingsCard]. */
@Composable
fun SettingsDivider() {
    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
}

/**
 * A row with a switch at the right: the whole row is the switch ([Role.Switch], one stop that says the title, the line and on or off), [tag] on the row, [switchTag] on the drawn switch. The words wrap
 * at a large text size and the switch stays at the right. [lineColor] is for a line that carries a state (amber when something needs doing).
 *
 * With [onOpen] (Slice 152, Notifications' "When"): the words are a button that opens the row's details ([openTag]) and the switch is a control of its own (named by the title for a screen reader), so
 * a tap on the words never flips the setting. [tag] stays on the row, [switchTag] on the switch.
 */
@Composable
fun SettingsSwitchRow(
    title: String, line: String?, checked: Boolean, onChange: (Boolean) -> Unit, tag: String,
    modifier: Modifier = Modifier, switchTag: String? = null, enabled: Boolean = true, lineTag: String? = null, lineColor: Color = Color.Unspecified,
    onOpen: (() -> Unit)? = null, openTag: String? = null, openLabel: String = "Change when",
) {
    if (onOpen != null) {
        Row(modifier.fillMaxWidth().heightIn(min = ROW_MIN).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
            RowWords(
                title, line, enabled, lineTag, lineColor,
                Modifier.weight(1f).heightIn(min = ROW_MIN).clickable(onClickLabel = openLabel, role = Role.Button, onClick = onOpen).then(if (openTag != null) Modifier.testTag(openTag) else Modifier)
                    .padding(start = Space.L, end = Space.S, top = Space.M, bottom = Space.M),
            )
            Switch(
                checked = checked, onCheckedChange = onChange, enabled = enabled,
                modifier = Modifier.padding(end = Space.L).semantics { contentDescription = title }.then(if (switchTag != null) Modifier.testTag(switchTag) else Modifier),
            )
        }
        return
    }
    Row(
        modifier.fillMaxWidth().heightIn(min = ROW_MIN).toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange).testTag(tag)
            .padding(horizontal = Space.L, vertical = Space.M),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.L),
    ) {
        RowWords(title, line, enabled, lineTag, lineColor, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled, modifier = if (switchTag != null) Modifier.testTag(switchTag) else Modifier)
    }
}

/**
 * A row that opens something ([onClick]: a chevron at the right unless [chevron] is false) or only says something (no [onClick]: no chevron, not a button). [icon] draws a soft tile at the left (the Data
 * board's rows); [trailing] sits before the chevron (a value, a chip).
 */
@Composable
fun SettingsRow(
    title: String, line: String?, tag: String, onClick: (() -> Unit)?,
    modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, chevron: Boolean = onClick != null, lineTag: String? = null, lineColor: Color = Color.Unspecified,
    onClickLabel: String? = null, trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = ROW_MIN)
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, onClickLabel = onClickLabel, role = Role.Button, onClick = onClick) else Modifier)
            .testTag(tag).padding(horizontal = Space.L, vertical = Space.M),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.M),
    ) {
        // a neutral tile (the Data board): one icon style, no colour per row
        if (icon != null) Box(Modifier.size(40.dp).clip(Radius.S).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
        RowWords(title, line, enabled, lineTag, lineColor, Modifier.weight(1f))
        trailing?.invoke()
        if (chevron) Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RowWords(title: String, line: String?, enabled: Boolean, lineTag: String?, lineColor: Color, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        if (!line.isNullOrEmpty()) Text(
            line, style = MaterialTheme.typography.bodySmall,
            color = if (lineColor != Color.Unspecified && enabled) lineColor else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = if (lineTag != null) Modifier.testTag(lineTag) else Modifier,
        )
    }
}

/**
 * A segmented control with its label above and a one-line hint under it ("Theme" · System / Light / Dark · "Follows your phone."). The control is the app's [SegmentedChoice] as it is (decision 1);
 * the hint follows the choice and is announced politely when it changes.
 */
@Composable
fun <T> SettingsSegmented(
    label: String, segments: List<Segment<T>>, selected: T, onSelect: (T) -> Unit, hint: String?,
    modifier: Modifier = Modifier, hintTag: String? = null,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.S)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = Space.XS).semantics { heading() })
        SegmentedChoice(segments, selected, onSelect)
        if (!hint.isNullOrEmpty()) Text(
            hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Space.XS).semantics { liveRegion = LiveRegionMode.Polite }.then(if (hintTag != null) Modifier.testTag(hintTag) else Modifier),
        )
    }
}

/**
 * "How?" (rule 5, decision 2): a 48 dp text link that opens a dialog with the long words a page used to carry in a Details fold. [tag] on the link, [textTag] on the dialog's words (a test that read the old
 * fold reads them here), `<tag>_ok` on OK.
 */
@Composable
fun HowLink(title: String, text: String, tag: String, modifier: Modifier = Modifier, label: String = "How?", textTag: String? = null) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { open = true }, modifier = modifier.heightIn(min = 48.dp).testTag(tag)) { Text(label) }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        confirmButton = { TextButton(onClick = { open = false }, modifier = Modifier.testTag("${tag}_ok")) { Text("OK") } },
        title = { Text(title) },
        text = { Text(text, modifier = if (textTag != null) Modifier.testTag(textTag) else Modifier) },
    )
}

/**
 * A sheet for the settings that would crowd a row (Notifications' "When", Your data's "Back up now"): the app's one sheet (handle, [Sheet.Shape], the [Sheet.Scrim]), the title with Done at the right, the
 * content scrolling under it; Back, Done and a tap on the scrim close it. It rises above the keyboard. Draw it over the page: in the screen's root `Box`, after the `Scaffold`. [tag] on the panel,
 * `<tag>_done` on Done, `<tag>_scrim` on the scrim.
 */
@Composable
fun SettingsSheet(title: String, tag: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onClose)
    BoxWithConstraints(Modifier.fillMaxSize().semantics { paneTitle = title; isTraversalGroup = true }) {
        Box(
            Modifier.fillMaxSize().background(Sheet.Scrim)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close", onClick = onClose).testTag("${tag}_scrim"),
        )
        Surface(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding().heightIn(max = maxHeight * 0.9f).testTag(tag),
            shape = Sheet.Shape, color = MaterialTheme.colorScheme.surface, tonalElevation = Elevation.Chrome,
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
                SheetHandle()
                Row(Modifier.fillMaxWidth().padding(start = Space.XL, end = Space.XS, top = Space.XS), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
                    TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp).testTag("${tag}_done")) { Text("Done") }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = Space.L), verticalArrangement = Arrangement.spacedBy(Space.XS), content = content)
            }
        }
    }
}
