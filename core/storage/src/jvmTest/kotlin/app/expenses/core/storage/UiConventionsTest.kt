package app.expenses.core.storage

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Screens must use the app's own `Text` (it hides amounts in privacy mode), not Material's. An IDE auto-import of `material3.Text` would
 * silently show real amounts, so this fails the build if any screen file imports it.
 */
class UiConventionsTest {
    private val ui = listOf(File("../../shared/src/commonMain/kotlin/app/expenses/ui"), File("shared/src/commonMain/kotlin/app/expenses/ui")).first { it.isDirectory }

    @Test
    fun noScreenImportsMaterialsTextBypassingTheAmountMask() {
        val offenders = ui.walkTopDown().filter { it.extension == "kt" }.filter { f -> f.readLines().any { it.trim() == "import androidx.compose.material3.Text" } }.map { it.name }.toList()
        assertTrue(offenders.isEmpty(), "these import material3.Text and would show amounts in privacy mode: $offenders")
        assertTrue(ui.walkTopDown().count { it.extension == "kt" } > 10, "the screens were found")
    }

    /**
     * The capture checkup ("Check a message" shows an amount), the guided setup and "Bring in earlier spending" (it lists amounts just added) draw every word with the app's own Text, so privacy mode
     * hides those amounts too: none of them names Material's Text, by import or in full.
     */
    @Test
    fun theCheckupSetupAndEarlierSpendingScreensDrawEveryWordWithTheMaskingText() {
        for (name in listOf("CaptureCheckupScreen.kt", "GuidedSetup.kt", "EarlierSpendingScreen.kt")) {
            val file = File(ui, name)
            assertTrue(file.isFile, "$name is in the screens folder")
            val src = file.readText()
            assertTrue(!Regex("""androidx\.compose\.material3\.Text\b""").containsMatchIn(src), "$name names Material's Text, which would show amounts in privacy mode")
            assertTrue(Regex("""(?<![A-Za-z.])Text\(""").containsMatchIn(src), "$name draws its words with Text")
        }
    }

    /** UI S1: a screen takes its corner from the four steps in `Tokens.kt` (8, 14, 20, 28) or the pill; it never draws a radius of its own again (the app had 14). */
    @Test
    fun noScreenDrawsACornerRadiusOfItsOwn() {
        val literal = Regex("""RoundedCornerShape\(\s*[0-9.]+\.dp\s*\)""")
        val offenders = ui.walkTopDown().filter { it.extension == "kt" && it.name != "Tokens.kt" }.filter { literal.containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertTrue(offenders.isEmpty(), "these draw a RoundedCornerShape(N.dp) of their own; use Radius.XS / S / M / L from Tokens.kt: $offenders")
    }

    /**
     * Redesign P1 (Slice 129): a screen takes its colours from the theme roles (`MaterialTheme.colorScheme`), the signal colours (`Signal.watch`, `Signal.over`, ...) or `rgbColor(...)` for a number from the
     * core; it never writes `Color(0x...)` of its own. `Tokens.kt` is the one file that may.
     */
    @Test
    fun noScreenWritesAColourLiteralOfItsOwn() {
        val literal = Regex("""(?<![A-Za-z])Color\(\s*0x""")
        val offenders = ui.walkTopDown().filter { it.extension == "kt" && it.name != "Tokens.kt" }.filter { literal.containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertTrue(offenders.isEmpty(), "these write a Color(0x...) of their own; use a theme role, Signal.* or rgbColor() (Tokens.kt): $offenders")
    }

    /** UI S1: one header. Screens call `ScreenHeader`; `TopAppBar` is Material's inside it, in the Add form (redone in S2) and in the Search selection bar. */
    @Test
    fun everyScreenOpensWithTheOneHeader() {
        val allowedToNameTopAppBar = setOf("AreaBar.kt", "EntryForm.kt", "SearchScreen.kt")
        val files = ui.walkTopDown().filter { it.extension == "kt" }.toList()
        val old = files.filter { Regex("""\bAreaTopBar\b""").containsMatchIn(it.readText()) }.map { it.name }
        assertTrue(old.isEmpty(), "AreaTopBar is gone, use ScreenHeader: $old")
        val own = files.filter { it.name !in allowedToNameTopAppBar && Regex("""(?<![A-Za-z])TopAppBar\(""").containsMatchIn(it.readText()) }.map { it.name }
        assertTrue(own.isEmpty(), "these build their own TopAppBar instead of ScreenHeader: $own")
        assertTrue(files.count { Regex("""\bScreenHeader\(""").containsMatchIn(it.readText()) } >= 30, "the screens use ScreenHeader")
    }

    /**
     * 0.20 rule 3 (Slice 164): a `testTag` written after `clearAndSetSemantics` in the same modifier chain is cleared with the rest of the node's own semantics, so a test never finds it (Slices 157, 158,
     * 159 and 162 each lost a tag that way and found out only on a device). Put the tag first: `Modifier.testTag("x").clearAndSetSemantics { ... }`.
     */
    @Test
    fun noTestTagIsWrittenAfterClearAndSetSemantics() {
        val offenders = ui.walkTopDown().filter { it.extension == "kt" }.flatMap { f -> tagsAfterClearAndSet(f.readText()).map { "${f.name}:$it" } }.toList()
        assertTrue(offenders.isEmpty(), "these write testTag after clearAndSetSemantics, which clears it; tag first: $offenders")
        assertTrue(tagsAfterClearAndSet("Modifier.clearAndSetSemantics { heading() }.padding(4.dp).testTag(\"x\")") == listOf(1), "the rule sees a tag later in the chain")
        assertTrue(tagsAfterClearAndSet("Modifier.testTag(\"x\").clearAndSetSemantics { heading() }.padding(4.dp)\nText(\"a\", Modifier.testTag(\"y\"))").isEmpty(), "a tag before it, or in the next call, is fine")
    }

    /** The lines of [src] whose `clearAndSetSemantics` is followed, in the same chain of calls, by a `testTag` (also one inside a `.then(...)`). */
    private fun tagsAfterClearAndSet(src: String): List<Int> {
        val out = ArrayList<Int>()
        var from = 0
        while (true) {
            val at = src.indexOf("clearAndSetSemantics", from).takeIf { it >= 0 } ?: break
            from = at + 1
            if (src.lastIndexOf("import ", at).let { it >= 0 && src.indexOf('\n', it) > at }) continue
            var i = at + "clearAndSetSemantics".length
            i = skipGroup(src, skipSpace(src, i), '(', ')')
            i = skipGroup(src, skipSpace(src, i), '{', '}')
            // the rest of the chain: .call(...) {...} .call ...
            while (true) {
                val dot = skipSpace(src, i)
                if (dot >= src.length || src[dot] != '.') break
                var j = dot + 1
                while (j < src.length && (src[j].isLetterOrDigit() || src[j] == '_')) j++
                j = skipGroup(src, skipSpace(src, j), '(', ')')
                j = skipGroup(src, skipSpace(src, j), '{', '}')
                if ("testTag" in src.substring(dot, j)) { out += src.substring(0, at).count { it == '\n' } + 1; break }
                i = j
            }
        }
        return out
    }

    private fun skipSpace(s: String, from: Int): Int { var i = from; while (i < s.length && s[i].isWhitespace()) i++; return i }

    /** The index after the balanced group starting at [from] when [from] is [open]; else [from]. */
    private fun skipGroup(s: String, from: Int, open: Char, close: Char): Int {
        if (from >= s.length || s[from] != open) return from
        var depth = 0; var i = from
        while (i < s.length) { if (s[i] == open) depth++ else if (s[i] == close) { depth--; if (depth == 0) return i + 1 }; i++ }
        return i
    }
}
