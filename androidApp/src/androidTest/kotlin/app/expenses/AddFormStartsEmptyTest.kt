package app.expenses

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

/**
 * Add opens empty every time: what was typed in the form before it was saved or left is not carried into the next Add. (Until 0.20 the form, still drawn while it slid away, handed
 * its words back to the keeper after the keeper had forgotten them, so on iPhone the next Add started with the last entry's amount and note and typing was added to them.)
 */
@RunWith(AndroidJUnit4::class)
class AddFormStartsEmptyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun fresh() { runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1") } } }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() } }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String, ms: Long = 10_000) = compose.waitUntil(ms) { has(tag) }
    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    private fun tap(tag: String) { waitFor(tag); runCatching { node(tag).performScrollTo() }; node(tag).performClick() }
    private fun launch() { scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add") }
    private fun typed(tag: String): String { waitFor(tag); return node(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty() }

    /** Typed the way a person does: the field is tapped first, so the keyboard comes up (and goes down again as the form closes). */
    private fun fill(amount: String, note: String) {
        tap("add"); waitFor("amount")
        tap("amount"); node("amount").performTextInput(amount)
        tap("note"); node("note").performTextInput(note)
    }

    @Test
    fun theNextAddStartsEmptyAfterASave() {
        launch()
        fill("899", "iCloud")
        tap("category_chip_Food"); tap("save"); waitFor("add"); compose.waitForIdle()
        tap("add")
        assertEquals("", typed("amount"), "the amount of the entry just saved")
        assertEquals("", typed("note"), "the note of the entry just saved")
    }

    /**
     * The case iPhone hit, made certain here: the form is still sliding away when something makes it draw again (on iPhone the keyboard going down; here the saved entry reaching the
     * screen's state, which changes what the form is given). The clock is held so the slide cannot end before that happens.
     */
    @Test
    fun aFormRedrawnWhileItSlidesAwayDoesNotHandItsWordsToTheNextAdd() {
        launch()
        fill("899", "iCloud")
        tap("category_chip_Food")
        compose.mainClock.autoAdvance = false
        node("save").performClick()
        repeat(2) { compose.mainClock.advanceTimeByFrame() } // Add closes; the slide starts and what was typed is forgotten
        Thread.sleep(1_500) // the save is written and the new state arrives while the slide is held mid-way
        repeat(3) { compose.mainClock.advanceTimeByFrame() } // the sliding form draws again with it
        compose.mainClock.autoAdvance = true
        waitFor("add"); compose.waitForIdle()
        tap("add")
        assertEquals("", typed("amount"), "the amount of the entry just saved")
        assertEquals("", typed("note"), "the note of the entry just saved")
    }

    @Test
    fun theNextAddStartsEmptyAfterLeavingWithBack() {
        launch()
        fill("450", "Auto")
        compose.waitForIdle()
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(10_000) { !has("amount") }; waitFor("add"); compose.waitForIdle()
        tap("add")
        assertEquals("", typed("amount"))
        assertEquals("", typed("note"))
    }
}
