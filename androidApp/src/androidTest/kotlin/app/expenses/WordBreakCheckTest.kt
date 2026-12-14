package app.expenses

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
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
