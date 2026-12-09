package app.expenses

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode

/** Shows the More page. The More button toggles, and the page stays open under a screen opened from it, so this taps only when the page is not already showing. */
fun ComposeTestRule.openMore() {
    fun has(tag: String) = onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    waitUntil(10_000) { has("more_menu") || has("more_page") }
    if (!has("more_page")) onNodeWithTag("more_menu", useUnmergedTree = true).performClick()
    waitUntil(10_000) { has("more_page") }
}

/** Leaves the More page for Home (the More button again), if it is showing. */
fun ComposeTestRule.closeMore() {
    fun has(tag: String) = onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    if (has("more_page")) onNodeWithTag("more_menu", useUnmergedTree = true).performClick()
    waitUntil(10_000) { !has("more_page") }
}

private fun ComposeTestRule.hasTag(tag: String) = onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

/**
 * Opens the editor of an entry from its row on Home. Tapping an entry shows its detail first (UI S2) and Edit opens the form; a read-only entry and a refund have no detail and show their own screen.
 * Waits until the form, the read-only reason or the refund's form is showing.
 */
fun ComposeTestRule.openEntryEditor(rowTag: String) {
    // the page is one lazy list: a row below the fold (the header, the card and the links are above the entries) is not composed until the list is scrolled to it
    waitUntil(10_000) { if (!hasTag(rowTag) && hasTag("list")) runCatching { onNodeWithTag("list", useUnmergedTree = true).performScrollToNode(hasTestTag(rowTag)) }; hasTag(rowTag) }
    runCatching { onNodeWithTag(rowTag, useUnmergedTree = true).performScrollTo() }
    onNodeWithTag(rowTag, useUnmergedTree = true).performClick()
    waitUntil(15_000) { hasTag("detail_edit") || hasTag("amount") || hasTag("read_only_reason") }
    if (hasTag("detail_edit")) {
        onNodeWithTag("detail_edit", useUnmergedTree = true).performClick()
        waitUntil(15_000) { hasTag("amount") }
    }
}

/** Opens the entry's detail from its row (no Edit). */
fun ComposeTestRule.openEntryDetail(rowTag: String) {
    waitUntil(10_000) { hasTag(rowTag) }
    runCatching { onNodeWithTag(rowTag, useUnmergedTree = true).performScrollTo() }
    onNodeWithTag(rowTag, useUnmergedTree = true).performClick()
    waitUntil(15_000) { hasTag("detail_edit") }
}

/** Opens the form's "More" options (split, another currency, friends, expect back, tags, receipts, quick entry) unless they are open already. */
fun ComposeTestRule.openFormMore() {
    waitUntil(10_000) { hasTag("form_more") }
    if (!hasTag("form_more_panel")) {
        runCatching { onNodeWithTag("form_more", useUnmergedTree = true).performScrollTo() }
        onNodeWithTag("form_more", useUnmergedTree = true).performClick()
    }
    waitUntil(10_000) { hasTag("form_more_panel") }
}

/** Closes the Details sheet (Done) if it is open: while it is up it covers the form's lower part, so Save, the tiles and the chips are tapped after this. */
fun ComposeTestRule.closeFormMore() {
    if (hasTag("form_more_panel")) onNodeWithTag("details_done", useUnmergedTree = true).performClick()
    waitUntil(10_000) { !hasTag("form_more_panel") }
}

/** D2: records a loan from the Details sheet: "I gave" or "I got" turns the entry into a loan (the old Loan tab) and closes the sheet, leaving who it was with to be chosen under the amount. */
fun ComposeTestRule.chooseLoan(gave: Boolean) {
    openFormMore()
    onNodeWithTag(if (gave) "loan_gave" else "loan_got", useUnmergedTree = true).performScrollTo().performClick()
    waitUntil(10_000) { !hasTag("form_more_panel") }
}

/** Chooses a category in the form: its tile when it is one of the tiles, else through "More". */
fun ComposeTestRule.pickCategory(id: String) {
    if (!hasTag("category_chip_$id")) {
        runCatching { onNodeWithTag("more_categories", useUnmergedTree = true).performScrollTo() }
        onNodeWithTag("more_categories", useUnmergedTree = true).performClick()
        waitUntil(10_000) { hasTag("category_option_$id") }
        onNodeWithTag("category_option_$id", useUnmergedTree = true).performClick()
        waitUntil(10_000) { !hasTag("category_option_$id") }
    } else {
        runCatching { onNodeWithTag("category_chip_$id", useUnmergedTree = true).performScrollTo() }
        onNodeWithTag("category_chip_$id", useUnmergedTree = true).performClick()
    }
}

/** After the view model was told to open an entry (not a tap on its row): shows the form, whether the detail came first (UI S2) or the entry has none (a read-only one, a refund). */
fun ComposeTestRule.continueToForm() {
    waitUntil(15_000) { hasTag("detail_edit") || hasTag("amount") || hasTag("read_only_reason") }
    if (hasTag("detail_edit")) {
        onNodeWithTag("detail_edit", useUnmergedTree = true).performClick()
        waitUntil(15_000) { hasTag("amount") }
    }
}

/** The account chip says its account in its description ("Paid from Bank. Double tap to choose another account."): asserts the description holds [text]. */
fun androidx.compose.ui.test.SemanticsNodeInteraction.assertDescribes(text: String) {
    val d = fetchSemanticsNode().config.let { c -> if (c.contains(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)) c[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].joinToString(" ") else "" }
    if (!d.contains(text)) throw AssertionError("expected the description to contain '$text' but it is '$d'")
}

/** The amount field: it holds [value], and it is still called "Amount" for a screen reader (the word left the screen when the amount block lost its label line, the board's Add has none). */
fun androidx.compose.ui.test.SemanticsNodeInteraction.assertAmountIs(value: String) {
    val c = fetchSemanticsNode().config
    val typed = if (c.contains(androidx.compose.ui.semantics.SemanticsProperties.EditableText)) c[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text else ""
    val said = if (c.contains(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)) c[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].joinToString(" ") else ""
    if (typed != value) throw AssertionError("expected the amount '$value' but it is '$typed'")
    if (!said.startsWith("Amount")) throw AssertionError("expected the amount field to be called Amount for a screen reader, it says '$said'")
}

/** In To review: scrolls to the card [id], opens its category chip ("Choose a category") and picks [categoryId]; the tiles are a lazy grid, so the tile is scrolled to first. (Before Slice 141 this was Change, then the category chip.) */
fun ComposeTestRule.pickInboxCategory(id: String, categoryId: String) = pickInbox(id, "inbox_category_chip_$id", "category_list", "inbox_category_${id}_$categoryId")

/** In To review: scrolls to the card [id], opens its account chip ("Choose the account") and picks [accountId]. (Before Slice 141 this was Change, then the account chip.) */
fun ComposeTestRule.pickInboxAccount(id: String, accountId: String) = pickInbox(id, "inbox_account_chip_$id", "inbox_account_list_$id", "inbox_account_${id}_$accountId")

private fun ComposeTestRule.pickInbox(cardId: String, chip: String, list: String, item: String) {
    waitUntil(10_000) { hasTag(chip) || run { runCatching { onNodeWithTag("inbox_list", useUnmergedTree = true).performScrollToNode(hasTestTag(chip)) }; hasTag(chip) } }
    // a tap can be lost while the list is still moving after the scroll: tap again every two seconds until the picker is up
    var last = 0L
    waitUntil(20_000) {
        if (hasTag(list)) true else {
            val t = System.nanoTime()
            if (t - last > 2_000_000_000L) { last = t; runCatching { onNodeWithTag("inbox_list", useUnmergedTree = true).performScrollToNode(hasTestTag(chip)) }; runCatching { onNodeWithTag(chip, useUnmergedTree = true).performScrollTo() }; runCatching { onNodeWithTag(chip, useUnmergedTree = true).performClick() } }
            false
        }
    }
    waitUntil(10_000) { hasTag(item) || run { runCatching { onNodeWithTag(list, useUnmergedTree = true).performScrollToNode(hasTestTag(item)) }; hasTag(item) } }
    onNodeWithTag(item, useUnmergedTree = true).performClick()
    waitUntil(10_000) { !hasTag(list) }
}

/** Activity (Slice 142): opens the dates chip ("December ▾") and chooses [item]: `search_month_0` this month, `search_month_1`..`5` the months before, `search_range_THIS_PERIOD`, `search_month_year`, `search_month_all` (All time). */
fun ComposeTestRule.chooseDates(item: String) = chooseInMenu("search_chip_month", item)

/**
 * Activity opens on this calendar month's entries (Slice 142, owner decision 4). A test about the whole ledger (what Search showed before, from the start page) chooses All time first: with nothing
 * else chosen that is the start page again.
 */
fun ComposeTestRule.activityAllTime() = chooseDates("search_month_all")

/** Activity (Slice 142): opens the account chip ("All accounts ▾") and chooses [item]: `search_chip_account_any` or `search_chip_account_<name>`. */
fun ComposeTestRule.chooseSearchAccount(item: String) = chooseInMenu("search_chip_account", item)

private fun ComposeTestRule.chooseInMenu(chip: String, item: String) {
    waitUntil(10_000) { hasTag(chip) }
    // a tap can be lost while the page is still settling: tap again every two seconds until the list is up
    var last = 0L
    waitUntil(15_000) {
        if (hasTag(item)) true else {
            val t = System.nanoTime()
            if (t - last > 2_000_000_000L) { last = t; runCatching { onNodeWithTag(chip, useUnmergedTree = true).performClick() } }
            false
        }
    }
    onNodeWithTag(item, useUnmergedTree = true).performClick()
    waitUntil(10_000) { !hasTag(item) }
}

/** The phone's Back key, pressed as a person would until [tag] is gone (a keyboard that is up takes the first press). Activity is a tab: it has no back arrow (Slice 142). */
fun ComposeTestRule.backUntilGone(tag: String) {
    repeat(4) {
        if (!hasTag(tag)) return
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("input keyevent KEYCODE_BACK").close()
        runCatching { waitUntil(2_500) { !hasTag(tag) } }
    }
    waitUntil(5_000) { !hasTag(tag) }
}
