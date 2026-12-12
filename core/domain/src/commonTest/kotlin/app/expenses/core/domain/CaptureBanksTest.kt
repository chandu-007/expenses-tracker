package app.expenses.core.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class CaptureBanksTest {
    private fun link(issuer: String, digits: String?, id: String, name: String, card: Boolean = false) = CaptureBanks.Link(issuer, digits, id, name, card)

    @Test
    fun everyBankThePersonUsesIsARowFromTheSetupTheLogTheirAccountsAndWaitingTexts() {
        val rows = CaptureBanks.rows(
            chosen = listOf("HDFC Bank"), lastSeenDay = mapOf("ICICI Bank" to 100L),
            links = listOf(link("SBI", "1234", "sbi", "SBI Savings")), waiting = mapOf("Axis Bank" to 1, "Kotak" to 0), today = 100L,
        )
        assertEquals(setOf("HDFC Bank", "ICICI Bank", "SBI", "Axis Bank"), rows.map { it.issuer }.toSet(), "a bank with nothing waiting and nothing else is not a row")
    }

    @Test
    fun aBankWithATextWaitingForAnAccountSaysChooseAccountAndComesFirst() {
        val rows = CaptureBanks.rows(listOf("HDFC Bank", "Axis Bank"), mapOf("HDFC Bank" to 100L, "Axis Bank" to 100L), emptyList(), mapOf("Axis Bank" to 2), today = 100L)
        assertEquals(listOf("Axis Bank", "HDFC Bank"), rows.map { it.issuer })
        assertEquals(CaptureBanks.State.CHOOSE_ACCOUNT, rows[0].state); assertEquals("Choose account", rows[0].stateText)
        assertEquals("Seen today", rows[1].stateText)
    }

    @Test
    fun theStateSaysWhenTheBanksLastTextArrivedByLocalDay() {
        val rows = CaptureBanks.rows(listOf("A Bank", "B Bank", "C Bank", "D Bank"), mapOf("A Bank" to 100L, "B Bank" to 99L, "C Bank" to 93L), emptyList(), emptyMap(), today = 100L)
        assertEquals(listOf("Seen today", "Seen yesterday", "Seen 7 days ago", "Not seen in 90 days"), rows.map { it.stateText }, "newest first, never seen last")
        assertEquals(CaptureBanks.State.NOT_SEEN, rows.last().state)
    }

    @Test
    fun theLineNamesTheAccountsTheTextsGoToWithTheirDigits() {
        assertEquals("No account linked yet", CaptureBanks.line(emptyList()))
        assertEquals("Account ··4417 → Bank", CaptureBanks.line(listOf(link("HDFC Bank", "4417", "bank", "Bank"))))
        assertEquals("Card ··9012 → ICICI Amazon Pay", CaptureBanks.line(listOf(link("ICICI Bank", "9012", "icici", "ICICI Amazon Pay", card = true))))
        assertEquals("Account ··4417 → Bank · Account → HDFC Salary", CaptureBanks.line(listOf(link("HDFC Bank", null, "sal", "HDFC Salary"), link("HDFC Bank", "4417", "bank", "Bank"))), "digits first")
        assertEquals(
            "Account ··1111 → A · Account ··2222 → B · 1 more",
            CaptureBanks.line(listOf(link("X", "1111", "a", "A"), link("X", "2222", "b", "B"), link("X", "3333", "c", "C"))),
        )
    }

    @Test
    fun oneAccountReachedTwiceIsOneLink() {
        val rows = CaptureBanks.rows(emptyList(), emptyMap(), listOf(link("HDFC Bank", "4417", "bank", "Bank"), link("HDFC Bank", "4417", "bank", "Bank")), emptyMap(), 0L)
        assertEquals("Account ··4417 → Bank", rows.single().line)
    }

    @Test
    fun theMarkIsTheFirstTwoLettersOfTheBanksFirstWord() {
        assertEquals("HD", CaptureBanks.mark("HDFC Bank")); assertEquals("SB", CaptureBanks.mark("SBI")); assertEquals("ID", CaptureBanks.mark("IDFC FIRST"))
    }
}
