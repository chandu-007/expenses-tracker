package app.expenses

import android.content.Intent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.Guide
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Slice 175 (board Welcome, decisions 38 to 40): the welcome in the board's order (the promise, the dimmed Example card, the buttons, the privacy line) as an item of Home's list, with Skip as a quiet
 * link under the buttons and the backup line under the privacy line; "I have old data" and "Show me around" side by side while they fit and one above the other at 360 dp and 200% text, where no word
 * is broken and the headline stops at 54 sp.
 */
@RunWith(AndroidJUnit4::class)
class UiS175WelcomeTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    // a fresh install: the welcome and the example are up, the tour has been seen (so no tip or tour gets in the way)
    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting(GuideSettings.SEEN, Guide.VERSION.toString()) } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String, ms: Long = 20_000) = compose.waitUntil(ms) { has(tag) }
    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    /** Where a node is laid out, unclipped (boundsInRoot is cut to the visible part, so two nodes below the fold share one edge). */
    private fun box(tag: String): Rect = node(tag).fetchSemanticsNode().let { n -> Rect(n.positionInRoot, androidx.compose.ui.geometry.Size(n.size.width.toFloat(), n.size.height.toFloat())) }
    private fun launch() { compose.waitForIdle(); scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun dp(px: Float) = px / context.resources.displayMetrics.density

    private fun assertTall(tag: String) = assertTrue(dp(box(tag).height) >= 47.5f, "$tag is ${dp(box(tag).height)} dp high")

    @Test
    fun theBoardsOrderWithTheExampleAboveTheButtonsAndSkipStillOnTheFirstScreen() {
        launch(); waitFor("welcome"); waitFor("example_month")
        assertTrue(compose.onAllNodes(hasText("Know where your money goes."), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodes(hasText("I have old data"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(), "the board's words for the import button")
        val order = listOf("example_month", "welcome_add", "welcome_import", "welcome_skip", "welcome_privacy", "welcome_backup")
        order.zipWithNext().forEach { (a, b) -> assertTrue(box(a).top < box(b).top, "$a is above $b") }
        assertEquals(box("welcome_import").top, box("welcome_tour").top, "I have old data and Show me around side by side")
        assertTrue(box("welcome_import").right <= box("welcome_tour").left, "I have old data first")
        for (t in listOf("welcome_add", "welcome_import", "welcome_tour", "welcome_skip", "example_hide")) assertTall(t)
        node("welcome_skip").assertIsDisplayed()
        // the × is on the card, at its top end
        assertTrue(box("example_hide").top >= box("example_month").top && box("example_hide").right <= box("example_month").right + 1f, "the × is on the Example card")
    }

    @Test
    fun at360dpAnd200PercentNoWordIsBrokenTheButtonsStackAndTheHeadlineStopsAt54sp() = largeTextAt360 {
        launch(); waitFor("welcome"); waitFor("example_month")
        compose.assertNoWordBroken("Welcome, top, 360 dp 200%")
        // the headline grows with the text up to 54 sp and no further
        val headline = compose.onAllNodes(hasText("Know where your money goes."), useUnmergedTree = true).fetchSemanticsNodes().single()
        val r = ArrayList<TextLayoutResult>().also { headline.config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!(it) }.first()
        val sp = r.layoutInput.style.fontSize.value * r.layoutInput.density.fontScale
        assertTrue(sp in 53.5f..54.5f, "the headline is $sp sp at 200% text")
        node("welcome_tour").performScrollTo()
        assertTrue(box("welcome_tour").top < box("welcome_import").top && box("welcome_tour").left == box("welcome_import").left, "the two buttons are one above the other")
        assertTrue(dp(box("welcome_import").width) > 300f, "each takes the whole width")
        for (t in listOf("welcome_add", "welcome_import", "welcome_tour")) assertTall(t)
        node("welcome_backup").performScrollTo(); compose.waitForIdle()
        compose.assertNoWordBroken("Welcome, bottom, 360 dp 200%")
        assertTrue(has("welcome_skip") && has("welcome_privacy"))
    }
}
