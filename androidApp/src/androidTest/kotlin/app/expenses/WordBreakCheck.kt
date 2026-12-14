package app.expenses

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.platform.app.InstrumentationRegistry

/*
 * The word-break check of 0.20 (Slice 164, decision 41, rule 2): text wraps only between words. In 0.19 every mid-word break ("le ft", "Barbequ e", "Bangalo re", "Amazo n Pay", a weekday cut to "TU")
 * was found by eye at integration; this makes it a test failure. A slice's layout test calls [assertNoWordBroken] on each screen it changes at 360 dp and 200% text ([largeTextAt360]); Slice 180 calls it on
 * every screen.
 *
 * It walks every text on screen that has a layout (the unmerged tree: the `GetTextLayoutResult` action of each `Text`) and fails when a line ends where the text has no break: the last character of the
 * line and the first of the next are both not white space, and the line does not end after a hyphen or a slash. A text drawn under `clearAndSetSemantics` has no action and is not seen (a figure in
 * `MoneyText` is drawn on one line by its own rule). A line cut by an ellipsis is not a break.
 */

/** Where [text] laid out with these line ends breaks inside a word: each as "befo|re" around the break. Pure, so the rule is the same on every API. */
fun wordBreaks(text: String, lineEnds: List<Int>): List<String> {
    val out = ArrayList<String>()
    for (end in lineEnds) {
        if (end <= 0 || end >= text.length) continue
        val before = text[end - 1]; val after = text[end]
        if (before.isWhitespace() || after.isWhitespace() || before in BREAKABLE_AFTER) continue
        out += text.substring(maxOf(0, end - 8), end) + "|" + text.substring(end, minOf(text.length, end + 8))
    }
    return out
}

/** A line may end after these without a space (the platform's line breaker does so in "Bank/UPI" and "co-op"). */
private val BREAKABLE_AFTER = setOf('-', '\u2010', '\u2013', '\u2014', '/', '\u00AD')

private fun SemanticsNode.layout(): TextLayoutResult? {
    val action = config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: return null
    val results = ArrayList<TextLayoutResult>()
    return if (action(results)) results.firstOrNull() else null
}

/** Every mid-word break on screen now, each named by the text it is in and its test tag (or the tag of the nearest tagged parent). */
fun ComposeTestRule.wordBreaksOnScreen(): List<String> {
    waitForIdle()
    val nodes = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes(atLeastOneRootRequired = false)
    val found = ArrayList<String>()
    for (n in nodes) {
        val r = n.layout() ?: continue
        if (r.lineCount < 2) continue
        val text = r.layoutInput.text.text
        val ends = (0 until r.lineCount - 1).filter { !r.isLineEllipsized(it) }.map { r.getLineEnd(it, visibleEnd = false) }
        val bad = wordBreaks(text, ends)
        if (bad.isEmpty()) continue
        var p: SemanticsNode? = n; var tag: String? = null
        while (p != null && tag == null) { tag = p.config.getOrNull(SemanticsProperties.TestTag); p = p.parent }
        found += "\"${text.take(60)}\" (${tag ?: "no tag"}): ${bad.joinToString()}"
    }
    return found
}

/** Fails, naming each text, when any line on screen ends inside a word; [where] names the screen and state in the message. */
fun ComposeTestRule.assertNoWordBroken(where: String) {
    val found = wordBreaksOnScreen()
    if (found.isNotEmpty()) throw AssertionError("a line ends inside a word on $where:\n" + found.joinToString("\n"))
}

private fun shell(cmd: String) {
    val ua = InstrumentationRegistry.getInstrumentation().uiAutomation
    android.os.ParcelFileDescriptor.AutoCloseInputStream(ua.executeShellCommand(cmd)).use { it.readBytes() }
    Thread.sleep(if (cmd.startsWith("wm ")) 1_500 else 2_000)
}

/**
 * Runs [block] with the text at 200% and the window 360 dp wide (density 480 on the 1080 px emulators of `tools/emulator_setup.sh`, as `UiS0LayoutTest`), and puts both back after it, also when it fails.
 * Launch the activity inside [block], after the change.
 */
fun largeTextAt360(block: () -> Unit) {
    shell("settings put system font_scale 2.0"); shell("wm density 480")
    try { block() } finally { shell("settings put system font_scale 1.0"); shell("wm size reset"); shell("wm density reset"); SystemDialogs.dismissAppErrorDialog() }
}
