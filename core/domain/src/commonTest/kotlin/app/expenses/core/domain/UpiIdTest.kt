package app.expenses.core.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UpiIdTest {
    @Test
    fun aUpiIdIsTrimmedAndLowerCased() {
        assertEquals("priya.s@okaxis", UpiId.normalize("  Priya.S@OKAXIS "))
        assertEquals("9876543210@ybl", UpiId.normalize("9876543210@ybl"))
        assertEquals("a_b-c@paytm", UpiId.normalize("a_b-c@paytm"))
    }

    @Test
    fun whatIsNotAUpiIdIsRefused() {
        for (bad in listOf("", "priya", "@okaxis", "priya@", "p@okaxis", "priya@@okaxis", "priya@ok axis", "priya@1bank", "pri ya@okaxis", "priya@ok.axis", "priya@" + "a".repeat(40), "x".repeat(70) + "@ybl", "priya@okaxis.com"))
            assertNull(UpiId.normalize(bad), bad)
    }
}
