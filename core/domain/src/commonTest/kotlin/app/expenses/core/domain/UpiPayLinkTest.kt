package app.expenses.core.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class UpiPayLinkTest {
    @Test
    fun aPersonToPersonLinkHasOnlyThePayeeTheAmountInRupeesAndANote() {
        assertEquals(
            "upi://pay?pa=priya%40okaxis&pn=Priya%20Sharma&am=850.00&cu=INR&tn=Paying%20back",
            UpiPayLink.link(UpiPayLink.ANDROID_PREFIX, "priya@okaxis", "Priya Sharma", 85_000, "Paying back"),
        )
    }

    @Test
    fun paiseAreTwoDecimals() {
        assertEquals("am=1.00", UpiPayLink.query("a@b", "", 100, "").split('&').first { it.startsWith("am=") })
        assertEquals("am=0.05", UpiPayLink.query("a@b", "", 5, "").split('&').first { it.startsWith("am=") })
        assertEquals("am=1234.50", UpiPayLink.query("a@b", "", 123_450, "").split('&').first { it.startsWith("am=") })
        assertFailsWith<IllegalArgumentException> { UpiPayLink.query("a@b", "", 0, "") }
    }

    @Test
    fun namesWithSpacesAmpersandsAndOtherScriptsCannotBreakTheLink() {
        val q = UpiPayLink.query("ravi.k@ybl", "Ravi & Sons =1", 65_000, "चाय + समोसा")
        assertEquals("pa=ravi.k%40ybl&pn=Ravi%20%26%20Sons%20%3D1&am=650.00&cu=INR&tn=%E0%A4%9A%E0%A4%BE%E0%A4%AF%20%2B%20%E0%A4%B8%E0%A4%AE%E0%A5%8B%E0%A4%B8%E0%A4%BE", q)
        assertEquals(5, q.split('&').size, "an & in a name stays inside its field")
        assertFalse(q.contains(' ') || q.contains('+'))
    }

    @Test
    fun neverAMerchantField() {
        val keys = UpiPayLink.query("a@b", "A", 100, "x").split('&').map { it.substringBefore('=') }
        assertEquals(listOf("pa", "pn", "am", "cu", "tn"), keys)
    }
}
