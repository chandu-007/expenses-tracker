package app.expenses.ui

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * The five areas of the More page. The redesign has no multi-colour section tiles: every area is drawn in the accent (one colour for the rows that open its screens, so the page reads calm), and the
 * enum stays so a page can still ask which area a row belongs to.
 */
enum class Area {
    MONEY, CAPTURE, LOOK, PRIVACY, HELP;
    val top: Color @Composable get() = MaterialTheme.colorScheme.primary
    val bottom: Color @Composable get() = MaterialTheme.colorScheme.primary
}

/**
 * THE header of every screen that is not a tab (UI S1): a back arrow (48 dp, with its [backTag]; [backLabel] is what a screen reader says: "Back", "Close", "Cancel"), the title and at most two actions on the right. No icon
 * tile, no area colour wash, no "Back" in words: one look on all 40 screens. A long title ("Privacy: what this app can see") takes a smaller size and a second line rather than being cut off. Like the bottom bar its text
 * stops growing at 130% of the phone's text size (the page below it goes on to 200%): at 200% a title beside a word action ("Categories" and "Suggested") has no room, and the bar is chrome, not content.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenHeader(title: String, onBack: () -> Unit, backTag: String, backLabel: String = "Back", actions: @Composable RowScope.() -> Unit = {}, backAlias: String? = null) {
    CappedFontScale(HEADER_TEXT_SCALE) {
        TopAppBar(
            title = { Text(title, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = if (title.length > 22) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge) },
            navigationIcon = {
                val button: @Composable () -> Unit = { IconButton(onClick = onBack, modifier = Modifier.testTag(backTag)) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = backLabel) } }
                // a screen made of two keeps the other one's back tag too ([backAlias], on a box exactly around the same button; Privacy since Slice 150)
                if (backAlias != null) androidx.compose.foundation.layout.Box(Modifier.testTag(backAlias)) { button() } else button()
            },
            actions = actions,
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
    }
}

/** The largest text scale the header draws at (the phone's setting still applies to everything below it). */
const val HEADER_TEXT_SCALE = 1.3f

/**
 * THE header of a tab (Slice 145; board Activity and Reports): the title in the headline font at the left, no back arrow, and at most one control at the right (Reports' "Month ▾"). A page that is a tab
 * but was opened from somewhere else (Activity from an account or a trip) passes [onBack] and gets the arrow, with [backTag]. The title carries [titleTag]. Like [ScreenHeader] its text stops growing at
 * [HEADER_TEXT_SCALE].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabHeader(title: String, titleTag: String, onBack: (() -> Unit)? = null, backTag: String = "", actions: @Composable RowScope.() -> Unit = {}) {
    CappedFontScale(HEADER_TEXT_SCALE) {
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth().windowInsetsPadding(TopAppBarDefaults.windowInsets)
                .padding(start = if (onBack != null) 4.dp else 20.dp, end = 16.dp, top = if (onBack != null) 4.dp else 24.dp, bottom = 12.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.testTag(backTag)) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
            Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 1, modifier = Modifier.weight(1f).semantics { heading() }.testTag(titleTag))
            actions()
        }
    }
}
