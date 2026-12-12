package app.expenses.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.MultiContentMeasurePolicy
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The text size (the phone's font scale, 1.0 = normal) from which Home draws its cut-down layout: no graph, no small lines, buttons under the words, accounts in one row. */
const val LARGE_TEXT_SCALE = 1.5f

/** True at [LARGE_TEXT_SCALE] and above. Follows the phone's setting (Android's font size, iPhone's text size). */
@Composable
fun isLargeText(): Boolean = LocalDensity.current.fontScale >= LARGE_TEXT_SCALE - 0.001f

/**
 * [content] with the text scale held at [max] at most (the layout dimensions are untouched). For the places where growing with the text only breaks the page: the big figure of the month card
 * (it stops growing at 150%: 54 sp of a 36 sp figure) and the labels of the bottom bar (130%).
 */
@Composable
fun CappedFontScale(max: Float, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, minOf(d.fontScale, max)), content = content)
}

/**
 * [main] with [trailing] at its end, centred on it (an amount, a state, a chip, a row's controls). Text wraps only between words: when [main]'s longest word would not fit beside [trailing],
 * when [main] would get less than [minMain], or when [below] is set, [trailing] goes under [main] ([belowGap] apart; at the start, or at the end with [belowAtEnd]) and [main] takes the whole
 * width. It can sit inside another one: its narrowest is the wider of [main]'s longest word and [trailing].
 */
@Composable
fun TrailingOrBelow(
    modifier: Modifier = Modifier,
    gap: Dp = 8.dp,
    minMain: Dp = 0.dp,
    below: Boolean = false,
    belowGap: Dp = 2.dp,
    belowAtEnd: Boolean = false,
    main: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
) {
    Layout(contents = listOf(main, trailing), modifier = modifier, measurePolicy = TrailingOrBelowPolicy(gap, minMain, below, belowGap, belowAtEnd))
}

private class TrailingOrBelowPolicy(val gap: Dp, val minMain: Dp, val below: Boolean, val belowGap: Dp, val belowAtEnd: Boolean) : MultiContentMeasurePolicy {
    /** The width [main] gets beside [trailing] in [w], or null when [trailing] goes under it. */
    private fun Density.beside(m: IntrinsicMeasurable, t: IntrinsicMeasurable, w: Int): Int? {
        val beside = w - t.maxIntrinsicWidth(Constraints.Infinity) - gap.roundToPx()
        return if (below || beside < minMain.roundToPx() || m.minIntrinsicWidth(Constraints.Infinity) > beside) null else beside
    }

    override fun MeasureScope.measure(measurables: List<List<Measurable>>, constraints: Constraints): MeasureResult {
        val m = measurables[0].first(); val t = measurables[1].first()
        val w = constraints.maxWidth
        val beside = beside(m, t, w)
        return if (beside == null) {
            val mp = m.measure(Constraints(maxWidth = w)); val tp = t.measure(Constraints(maxWidth = w))
            val h = maxOf(mp.height + belowGap.roundToPx() + tp.height, constraints.minHeight)
            layout(w, h) { mp.place(0, 0); tp.place(if (belowAtEnd) w - tp.width else 0, mp.height + belowGap.roundToPx()) }
        } else {
            val tp = t.measure(Constraints(maxWidth = w)); val mp = m.measure(Constraints(maxWidth = beside))
            val h = maxOf(mp.height, tp.height, constraints.minHeight)
            layout(w, h) { mp.place(0, (h - mp.height) / 2); tp.place(w - tp.width, (h - tp.height) / 2) }
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<List<IntrinsicMeasurable>>, height: Int): Int =
        maxOf(measurables[0].first().minIntrinsicWidth(height), measurables[1].first().maxIntrinsicWidth(height))

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<List<IntrinsicMeasurable>>, height: Int): Int =
        measurables[0].first().maxIntrinsicWidth(height) + gap.roundToPx() + measurables[1].first().maxIntrinsicWidth(height)

    private fun IntrinsicMeasureScope.height(measurables: List<List<IntrinsicMeasurable>>, width: Int, min: Boolean): Int {
        val m = measurables[0].first(); val t = measurables[1].first()
        fun IntrinsicMeasurable.h(w: Int) = if (min) minIntrinsicHeight(w) else maxIntrinsicHeight(w)
        val beside = beside(m, t, width)
        return if (beside == null) m.h(width) + belowGap.roundToPx() + t.h(width) else maxOf(m.h(beside), t.h(width))
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<List<IntrinsicMeasurable>>, width: Int): Int = height(measurables, width, min = true)

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<List<IntrinsicMeasurable>>, width: Int): Int = height(measurables, width, min = false)
}
