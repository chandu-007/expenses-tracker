package app.expenses.core.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class AskMessageTest {
    @Test
    fun theMessageSaysWhoHowMuchAndWhereOnlyWhenKnown() {
        assertEquals("Hi Priya, please send ₹650.00 to chandu@okaxis. Thanks!", AskMessage.text("Priya", "₹650.00", "chandu@okaxis"))
        assertEquals("Hi Priya, please send ₹650.00. Thanks!", AskMessage.text("Priya", "₹650.00", null))
        assertEquals("Hi Priya, please send ₹650.00. Thanks!", AskMessage.text("Priya", "₹650.00", " "))
        assertEquals("Hi Asha, please send ₹350.00 for Dinner (23 Dec) to chandu@okaxis. Thanks!", AskMessage.text("Asha", "₹350.00", "chandu@okaxis", "Dinner (23 Dec)"))
    }
}
