package app.expenses.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DragIndicator
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.expenses.ScreenUndo
import app.expenses.core.domain.HomeLayout
import app.expenses.core.domain.HomeSection

/** What each block is, in one line (Slice 154; decisions 16 and 17: the lines say what Home draws, not the board's words where they differ). */
private fun HomeSection.line(): String = when (this) {
    HomeSection.BUDGET -> "The month card: left to spend, pace, the two a-day figures"
    HomeSection.BILLS -> "Repeating expenses due today, with Post and Skip"
    HomeSection.BALANCES -> "Three small tiles; a card shows what is owed"
    HomeSection.QUICK_ENTRIES -> "One-tap chips for things you add often"
}

/**
 * Which home blocks are shown and in what order (Slice 154, board `HomeLayout`). Changes apply at once; nothing is deleted by hiding a block. Two locked rows frame the four blocks: the header on top
 * (the month and Hide amounts are always there; decision 16: Home itself is unchanged, the month card is the Budget block and moves with it) and the entries last. Each block is a card with the drag
 * handle, its title and line, ▲ ▼ (for anyone who cannot drag) and the show switch; a hidden block is faded and says so. Reset (decision 18) puts the usual layout back, with Undo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeLayoutScreen(layout: HomeLayout, onChange: (HomeLayout) -> Unit, onBack: () -> Unit) {
    var undo by remember { mutableStateOf<ScreenUndo?>(null) }
    var beforeReset by remember { mutableStateOf<HomeLayout?>(null) }
    val undoHost = rememberUndoSnackbar(undo, onUndo = { beforeReset?.let(onChange); beforeReset = null }, onGone = { undo = null })
    Scaffold(
        topBar = {
            ScreenHeader("Customise home", onBack, "home_layout_back", actions = {
                TextButton(
                    onClick = { beforeReset = layout; onChange(HomeLayout.DEFAULT); undo = ScreenUndo("reset_${app.expenses.nowMillis()}", "Home is back to the usual layout") },
                    enabled = layout != HomeLayout.DEFAULT, modifier = Modifier.heightIn(min = 48.dp).testTag("home_layout_reset"),
                ) { Text("Reset") }
            })
        },
        snackbarHost = { SnackbarHost(undoHost) },
    ) { pad ->
        val feel = rememberFeel()
        var dragging by remember { mutableStateOf<HomeSection?>(null) }
        var dragDy by remember { mutableFloatStateOf(0f) }
        // the height of a block plus the gap under it: one step of a drag
        val rowHeights = remember { HashMap<HomeSection, Float>() }
        val gapPx = with(LocalDensity.current) { Space.S.toPx() }
        // from 150% text the arrows and the switch go under the words (the title, the line and five controls do not fit one row)
        val stacked = LocalDensity.current.fontScale >= 1.5f
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.L, vertical = Space.S).testTag("home_layout_page"), verticalArrangement = Arrangement.spacedBy(Space.S)) {
            TipSlot("home_layout")
            Text("Drag a block by its handle, or use the arrows. Your entries always come last.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.XS, vertical = Space.S))
            LockedRow("Month and Hide amounts", "home_locked_top")
            layout.order.forEachIndexed { i, section ->
                val hidden = section in layout.hidden
                val handle: @Composable () -> Unit = {
                    // press and hold the handle, then drag to another place (UI S5); the arrows stay for anyone who cannot drag (WCAG 2.5.7)
                    Box(
                        Modifier.size(48.dp).testTag("home_drag_${section.name}").semantics { contentDescription = "Drag to move ${section.label}, or use the arrows" }.pointerInput(section, i, layout) {
                            var last = 0
                            fun steps(): Int { val h = (rowHeights[section] ?: return 0) + gapPx; return (dragDy / h).let { if (it < 0) -kotlin.math.floor(-it + 0.5f).toInt() else kotlin.math.floor(it + 0.5f).toInt() }.coerceIn(-i, layout.order.size - 1 - i) }
                            detectDragGesturesAfterLongPress(
                                onDragStart = { dragging = section; dragDy = 0f; last = 0; feel(Feel.LONG_PRESS) },
                                onDrag = { change, amount -> change.consume(); dragDy += amount.y; val t = steps(); if (t != last) { last = t; feel(Feel.STEP) } },
                                onDragEnd = { val n = steps(); dragging = null; dragDy = 0f; if (n != 0) { var l = layout; repeat(kotlin.math.abs(n)) { l = l.move(section, if (n < 0) -1 else 1) }; onChange(l) } },
                                onDragCancel = { dragging = null; dragDy = 0f },
                            )
                        },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Outlined.DragIndicator, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                val words: @Composable (Modifier) -> Unit = { m ->
                    Column(m.alpha(if (hidden) 0.6f else 1f).padding(vertical = Space.M), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(section.label, style = MaterialTheme.typography.bodyLarge)
                        Text(if (hidden) "Hidden from Home" else section.line(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("home_line_${section.name}"))
                    }
                }
                val controls: @Composable () -> Unit = {
                    // disabled at the ends, not hidden, so the order of the controls stays the same for a screen reader
                    IconButton(onClick = { onChange(layout.move(section, -1)) }, enabled = i > 0, modifier = Modifier.testTag("home_up_${section.name}").semantics { contentDescription = "Move ${section.label} up" }) { Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = null) }
                    IconButton(onClick = { onChange(layout.move(section, 1)) }, enabled = i < layout.order.size - 1, modifier = Modifier.testTag("home_down_${section.name}").semantics { contentDescription = "Move ${section.label} down" }) { Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = null) }
                    Switch(checked = !hidden, onCheckedChange = { onChange(layout.withHidden(section, !it)) }, modifier = Modifier.padding(start = Space.XS).testTag("home_toggle_${section.name}").semantics { contentDescription = "Show ${section.label}" })
                }
                val held = dragging == section
                Column(
                    Modifier.fillMaxWidth().zIndex(if (held) 1f else 0f).graphicsLayer { translationY = if (held) dragDy else 0f; shadowElevation = if (held) 12f else 0f; shape = Radius.M }
                        .standardCard().onSizeChanged { rowHeights[section] = it.height.toFloat() }.padding(end = Space.S).testTag("home_row_${section.name}"),
                ) {
                    if (!stacked) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        handle(); words(Modifier.weight(1f)); controls()
                    } else {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { handle(); words(Modifier.weight(1f)) }
                        Row(Modifier.fillMaxWidth().padding(bottom = Space.S), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) { controls() }
                    }
                }
            }
            LockedRow("Entries by day", "home_locked_entries")
        }
    }
}

/** A row that cannot move or hide: grey, with a lock (the header on top, the entries last). One stop for a screen reader: "Month and Hide amounts, always shown". */
@Composable
private fun LockedRow(label: String, tag: String) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(Radius.M).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = Space.L).testTag(tag)
            .semantics(mergeDescendants = true) { contentDescription = "$label, always shown" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.M),
    ) {
        Icon(Icons.Outlined.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
