package app.expenses

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.material.icons.outlined.Add
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The word-break check of Slice 164 ([assertNoWordBroken]) finds a word cut across two lines and lets words that wrap between them pass. */
@RunWith(AndroidJUnit4::class)
class WordBreakCheckTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun theRuleBreaksOnlyBetweenWords() {
        assertEquals(listOf("Bangalo|re"), wordBreaks("Bangalore", listOf(7)))
        assertEquals(emptyList(), wordBreaks("Money left this month", listOf(11, 16)))
        assertEquals(emptyList(), wordBreaks("Bank/UPI co-op", listOf(5, 12)), "after a slash or a hyphen")
        assertEquals(listOf("₹1,82,|828"), wordBreaks("₹1,82,828", listOf(6)), "a figure is a word")
    }

    /** `ListRow` at 360 dp and 200% text: no word broken, and the amount goes under the words rather than leaving them a word a line (Slice 164 fix). */
    @Test
    fun aListRowAt360dpAnd200PercentBreaksNoWordAndPutsTheAmountUnderTheWords() {
        compose.setContent {
            val d = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, 2f)) {
                MaterialTheme {
                    Column(Modifier.width(360.dp)) {
                        app.expenses.ui.ListRow("Cash", "In your wallet", "row", onClick = {}, amount = "₹1,80,184.00", amountTag = "amt", lineTag = "line", leading = { app.expenses.ui.ListIconTile(androidx.compose.material.icons.Icons.Outlined.Add) })
                    }
                }
            }
        }
        compose.assertNoWordBroken("ListRow at 360 dp, 200%")
        val line = compose.onNodeWithTag("line", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val amt = compose.onNodeWithTag("amt", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(amt.top >= line.bottom - 1f, "the amount is under the words: line $line, amount $amt")
    }

    @Test
    fun aWordTooWideForItsBoxFailsAndASentenceThatWrapsPasses() {
        compose.setContent {
            MaterialTheme {
                Column {
                    Text("Barbeque Nation", Modifier.width(40.dp).testTag("narrow"))
                    Text("Money left this month and the days to go", Modifier.width(140.dp).testTag("wraps"))
                }
            }
        }
        val found = compose.wordBreaksOnScreen()
        assertTrue(found.isNotEmpty() && found.all { "(narrow)" in it }, "only the narrow text is reported: $found")
        val failed = runCatching { compose.assertNoWordBroken("the test box") }.exceptionOrNull()
        assertTrue(failed is AssertionError && "Barbeque" in failed.message.orEmpty(), "the check fails naming the text: $failed")
    }
}
