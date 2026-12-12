package app.expenses.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.expenses.core.domain.Appearance
import app.expenses.core.domain.Appearances
import app.expenses.core.domain.Density
import app.expenses.core.domain.ThemeMode

/**
 * Light or dark, an accent colour, and how tight the lists are. Changes apply at once. Slice 151 (board `Appearance`): a live preview on top; Theme, List spacing, Motion and Simplify as segmented controls
 * with a one-line hint each (decisions 3 to 5: Simplify stays under Motion, Motion keeps four speeds in the board's order); the accent swatches with the chosen name under them; one card of three switches;
 * "Show tips again". The wallpaper's colour is a swatch only where the phone has one. Everything is one appearance setting plus the motion, haptics, spending-red and simplify settings, which backups carry.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(current: Appearance, onChange: (Appearance) -> Unit, onBack: () -> Unit, motionSpeed: String = "relaxed", onMotionSpeed: (String) -> Unit = {}, showSpendingRed: Boolean = false, onShowSpendingRed: (Boolean) -> Unit = {}, onShowTipsAgain: () -> Unit = {}, hapticsOn: Boolean = true, onHaptics: (Boolean) -> Unit = {}, simplifyMode: String = "auto", onSimplifyMode: (String) -> Unit = {}, simplifyLine: String = "") {
    Scaffold(topBar = { ScreenHeader("Appearance", onBack, "appearance_back") }) { pad ->
        // the page itself carries `appearance_summary` (the summary sentence left with Slice 151: the preview shows what the page does)
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.L, vertical = Space.S).testTag("appearance_summary"),
            verticalArrangement = Arrangement.spacedBy(Space.XL),
        ) {
            AppearancePreview()
            SettingsSegmented(
                "Theme", ThemeMode.entries.map { Segment(it, it.label, "theme_${it.name}") }, current.mode, { onChange(current.copy(mode = it)) },
                hint = THEME_HINT[current.mode], hintTag = "theme_hint",
            )
            SettingsSegmented(
                "List spacing", Density.entries.map { Segment(it, it.label, "density_${it.name}") }, current.density, { onChange(current.copy(density = it)) },
                hint = DENSITY_HINT[current.density], hintTag = "density_hint",
            )
            // the motion hint carries the old Details fold's tag: the fold's first sentence (how long things take to move) is this line now
            SettingsSegmented(
                "Motion", MOTION.map { (key, label) -> Segment(key, label, "motion_$key") }, motionSpeed, onMotionSpeed,
                hint = MOTION_HINT[motionSpeed], hintTag = "appearance_details",
            )
            // UI S7 (D15): the app simplifies itself on a weak phone; the person can force it on or off, and the line says what is happening (decision 3: kept, under Motion)
            SettingsSegmented(
                "Simplify for this phone", listOf("auto" to "Automatic", "on" to "Always", "off" to "Never").map { (key, label) -> Segment(key, label, "simplify_$key") }, simplifyMode, onSimplifyMode,
                hint = simplifyLine, hintTag = "simplify_line",
            )
            AccentChoice(current, onChange)
            SettingsCard {
                // UI S9 (D18): true black for the dark theme (OLED screens); it does nothing while the app is light
                SettingsSwitchRow("True black when dark", "Easier on OLED screens at night", current.black, { onChange(current.copy(black = it)) }, "black_row", switchTag = "black_switch")
                SettingsDivider()
                // UI S7 (D14): one switch for every haptic in the app
                SettingsSwitchRow("Haptics", "A small tap for presses, saves and swipes", hapticsOn, onHaptics, "haptics_row", switchTag = "haptics_switch")
                SettingsDivider()
                SettingsSwitchRow("Show spending in red", "Off keeps spending in the normal text colour", showSpendingRed, onShowSpendingRed, "spend_red_row", switchTag = "spend_red_switch")
            }
            var tipsBack by remember { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().padding(bottom = Space.L)) {
                TextButton(onClick = { onShowTipsAgain(); tipsBack = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("tips_reset")) { Text("Show tips again", fontWeight = FontWeight.SemiBold) }
                if (tipsBack) Text("Done. Each tip will show once more, the next time you open its screen.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = Space.M).testTag("tips_reset_done").semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
    }
}

private val THEME_HINT = mapOf(ThemeMode.SYSTEM to "Follows your phone.", ThemeMode.LIGHT to "Always light.", ThemeMode.DARK to "Always dark.")
private val DENSITY_HINT = mapOf(Density.COMFORTABLE to "Easier to tap and read.", Density.COMPACT to "Fits more entries on a screen.")

/** The four speeds in the board's order (decision 4: Slow is kept, after Quick). */
private val MOTION = listOf("relaxed" to "Relaxed", "quick" to "Quick", "slow" to "Slow", "off" to "Off")
private val MOTION_HINT = mapOf(
    "relaxed" to "Screens and charts settle gently.",
    "quick" to "Shorter movement.",
    "slow" to "Longer, gentler movement.",
    "off" to "Everything changes at once, as the phone's \"Remove animations\" does.",
)

/** "Accent colour": the four accents and, where the phone has one, its wallpaper colour; the chosen one's name under the row ("Teal (default)"). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AccentChoice(current: Appearance, onChange: (Appearance) -> Unit) {
    val wallpaperRgb = systemAccentRgb()
    val dark = isDarkTheme()
    val wallpaperOn = wallpaperRgb != null && current.accent == Appearances.WALLPAPER
    // the wallpaper accent on a phone without one draws Teal (Appearances.resolve), so Teal is the one shown as chosen
    val chosen = if (current.accent == Appearances.WALLPAPER && wallpaperRgb == null) Appearances.ACCENTS.first() else current.accent
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.S)) {
        Text("Accent colour", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = Space.XS).semantics { heading() })
        // 48 dp swatches that wrap at a large text size or on a narrow phone, the wallpaper's colour last where the phone has one
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.M), verticalArrangement = Arrangement.spacedBy(Space.M)) {
            Appearances.ACCENTS.forEach { a ->
                AccentSwatch(if (dark) a.darkRgb ?: a.rgb else a.rgb, accentName(a), chosen == a, "accent_${a.key}") { onChange(current.copy(accent = a)) }
            }
            if (wallpaperRgb != null) AccentSwatch(wallpaperRgb, WALLPAPER_NAME, wallpaperOn, "accent_wallpaper", wallpaper = true) { onChange(current.copy(accent = Appearances.WALLPAPER)) }
        }
        Text(
            if (wallpaperOn) WALLPAPER_NAME else accentName(chosen), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Space.XS).testTag("accent_name"),
        )
        if (wallpaperOn) Text("Changes when the wallpaper does. Money colours stay the same.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = Space.XS).testTag("accent_wallpaper_line"))
    }
}

private const val WALLPAPER_NAME = "From your wallpaper"

private fun accentName(a: app.expenses.core.domain.Accent) = if (a == Appearances.ACCENTS.first()) "${a.label} (default)" else a.label

/**
 * One accent: a 48 dp ring in its own colour around the colour itself; the chosen one's ring is in the ink colour (the name under the row says which, so colour is not the only sign). The wallpaper's carries
 * a small palette mark. A screen reader hears the name and whether it is chosen.
 */
@Composable
private fun AccentSwatch(rgb: Int, label: String, chosen: Boolean, tag: String, wallpaper: Boolean = false, onClick: () -> Unit) {
    val fill = rgbColor(rgb)
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick)
            .border(2.dp, if (chosen) MaterialTheme.colorScheme.onSurface else fill, CircleShape).padding(Space.XS)
            .testTag(tag).semantics { contentDescription = label + if (chosen) ", chosen" else ""; selected = chosen },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxSize().background(fill, CircleShape), contentAlignment = Alignment.Center) {
            if (wallpaper) androidx.compose.material3.Icon(Icons.Outlined.Palette, contentDescription = null, tint = rgbColor(Appearances.onColor(rgb)), modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * UI S9 (U-18), Slice 151 (board): what the choices on this page look like, drawn in the app's real theme (accent, light or dark, black, list spacing and spending in red at once): "₹25,695 left" with
 * On pace, a bar and one row. Invented figures; under Hide amounts they are masked and the bar loses its length like every figure (decision 6); a screen reader hears only that it is an example.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AppearancePreview() {
    val hide = LocalHideAmounts.current
    // the tag comes first: clearAndSetSemantics clears whatever is chained after it (the tag was lost and every test waiting for it timed out)
    Column(
        Modifier.fillMaxWidth().standardCard().padding(Space.L).testTag("appearance_preview").clearAndSetSemantics { contentDescription = "Example of the look you chose, not your data" },
        verticalArrangement = Arrangement.spacedBy(Space.M),
    ) {
        Text("PREVIEW", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // words wrap only between words (200% text, 360 dp): "left" goes under the figure, On pace under both, the amount under the name
        TrailingOrBelow(Modifier.fillMaxWidth(), gap = Space.S, main = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.XS)) {
                MoneyText("₹25,695", style = NumberStyle.Hero.copy(fontSize = 32.sp, lineHeight = 38.sp))
                Text("left", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.Bottom).padding(bottom = Space.XS))
            }
        }) {
            Text(
                "On pace", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.clip(Radius.Full).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = Space.M, vertical = Space.XS),
            )
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(Radius.Full).background(MaterialTheme.colorScheme.surfaceVariant)) {
            if (!hide) Box(Modifier.fillMaxWidth(0.66f).height(8.dp).clip(Radius.Full).background(MaterialTheme.colorScheme.primary))
        }
        Row(Modifier.fillMaxWidth().padding(vertical = rowPadding(Space.XS)), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.M)) {
            CategoryTilePreview("preview", "Food", null, null, size = 40.dp)
            TrailingOrBelow(Modifier.weight(1f), gap = Space.M, main = { Text("Barbeque Nation", style = MaterialTheme.typography.bodyLarge) }) {
                Text(signedAmount("₹1,240", Flow3.OUT), style = NumberStyle.Row, color = amountColor(Flow3.OUT))
            }
        }
    }
}
