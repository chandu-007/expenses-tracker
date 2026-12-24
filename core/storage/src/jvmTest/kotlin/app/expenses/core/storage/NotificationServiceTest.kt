package app.expenses.core.storage

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.expenses.core.domain.BudgetState
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.NoticeKind
import app.expenses.core.domain.NotificationPrefs
import app.expenses.core.domain.RecurringItem
import app.expenses.core.domain.RepeatUnit
import app.expenses.core.domain.Schedule
import app.expenses.core.domain.ledger.Account
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.AccountType
import app.expenses.core.domain.ledger.CategoryId
import app.expenses.core.domain.ledger.CategorySplit
import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.Expense
import app.expenses.core.domain.sync.HlcClock
import app.expenses.core.storage.db.ExpensesDb
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NotificationServiceTest {
    private val inr = Currency.INR
    private fun m(v: Long) = Money(v, inr)
    private val zone = TimeZone.of("Asia/Kolkata")
    private val today = LocalDate(2026, 10, 7)
    private val db = ExpensesDb(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { ExpensesDb.Schema.create(it) })
    private val clock = HlcClock("n1")
    private val categories = CategoryStore(db, clock) { 1L } // seeds the default categories
    private val ledger = LedgerStore(db, clock, { 1L })
    private val recurring = RecurringStore(db, clock, { 1L }, ledger)
    private val budgets = BudgetStore(db, clock, { 1L }, ledger, recurring)
    private val service = NotificationService(db, recurring, budgets, CardStore(db, clock) { 1L }, ReportStore(db, ledger))
    private val bank = Account(AccountId("bank"), "Bank", AccountType.BANK, inr)
    private val noon = 12 * 60

    init {
        ledger.saveAccount(bank)
        service.setPrefs(NotificationPrefs(quietEnabled = false))
    }

    private fun spend(id: String, rupees: Long, category: String) =
        ledger.save(Expense(EntryId(id), today.atStartOfDayIn(zone).toEpochMilliseconds() + 3_600_000, bank.id, m(rupees * 100), listOf(CategorySplit(CategoryId(category), m(rupees * 100)))))

    private fun bill(id: String, auto: Boolean = false) =
        recurring.save(RecurringItem(id, id, m(10_000), CategoryId("Bills"), bank.id, null, Schedule(RepeatUnit.MONTH, 1, today), auto))

    @Test
    fun preferencesRoundTripAndDamagedValuesFallBackToDefaults() {
        assertEquals(NotificationPrefs(quietEnabled = false), service.prefs())
        val p = NotificationPrefs(bills = false, budgets = true, quietEnabled = true, quietStartMinute = 23 * 60 + 30, quietEndMinute = 6 * 60 + 15, billHour = 18)
        service.setPrefs(p)
        assertEquals(p, service.prefs())
        db.schemaQueries.putSetting("notif_quiet_start", "99999")
        assertEquals(NotificationPrefs(), service.prefs(), "an out-of-range value is not trusted")
    }

    @Test
    fun aBillDueTodayIsNotifiedOnceOnceRecordedAsShown() {
        bill("rent")
        val first = service.check(today, noon, zone).notices.single()
        assertEquals(NoticeKind.BILL_DUE, first.kind)
        assertEquals(1, service.check(today, noon, zone).notices.size, "not shown yet, so it is offered again")
        service.markShown(listOf(first))
        assertTrue(service.check(today, noon, zone).notices.isEmpty())
    }

    @Test
    fun aRepeatingIncomeOrTransferRemindsToConfirmItInNeutralWordsNotAsABill() {
        ledger.saveAccount(app.expenses.core.domain.ledger.Account(AccountId("sav"), "Savings", app.expenses.core.domain.ledger.AccountType.BANK, inr))
        recurring.save(RecurringItem("pay", "Salary", m(5_000_000), CategoryId("Other"), bank.id, null, Schedule(RepeatUnit.MONTH, 1, today), kind = app.expenses.core.domain.RecurringKind.INCOME))
        recurring.save(RecurringItem("sip", "SIP", m(1_000_000), null, bank.id, null, Schedule(RepeatUnit.MONTH, 1, today), kind = app.expenses.core.domain.RecurringKind.TRANSFER, toAccount = AccountId("sav")))
        val notices = service.check(today, noon, zone).notices.sortedBy { it.title }
        assertEquals(setOf("Salary due today", "SIP due today"), notices.map { it.title }.toSet())
        assertTrue(notices.all { "bill" !in it.title.lowercase() && "bill" !in it.text.lowercase() && "post or skip" in it.text }, "$notices")
    }

    @Test
    fun budgetAlertsFollowSpendingAndOnlyFireOncePerLevel() {
        budgets.setLimit(null, m(100_000))
        spend("a", 700, "Food")
        assertTrue(service.check(today, noon, zone).notices.isEmpty(), "70% a week in is fine: rent and EMIs land early, so no pace verdict before a third of the month")
        // the same 70% well into the month is running ahead of it: a pace note, once, and nothing else
        val later = LocalDate(2026, 10, 15)
        val pace = service.check(later, noon, zone).notices.single()
        assertEquals(NoticeKind.BUDGET_PACE, pace.kind)
        service.markShown(listOf(pace))
        assertTrue(service.check(later, noon, zone).notices.isEmpty(), "said once")
        spend("b", 150, "Food")
        val near = service.check(today, noon, zone).notices.single()
        assertEquals(NoticeKind.BUDGET_NEAR, near.kind)
        assertTrue(near.text.contains("left of"))
        service.markShown(listOf(near))
        spend("c", 200, "Food")
        val over = service.check(today, noon, zone).notices.single()
        assertEquals(NoticeKind.BUDGET_OVER, over.kind)
        assertTrue(over.text.contains("over"))
        service.markShown(listOf(over))
        assertTrue(service.check(today, noon, zone).notices.isEmpty())
    }

    @Test
    fun aCategoryBudgetIsNamedAfterItsCategory() {
        budgets.setLimit("Food", m(100_000))
        spend("a", 900, "Food")
        assertEquals("Food is near its limit", service.check(today, noon, zone).notices.single().title)
    }

    @Test
    fun checkingPostsAutoItemsInTheBackgroundAndDoesNotAlsoRemindAboutThem() {
        bill("netflix", auto = true)
        bill("rent", auto = false)
        val r = service.check(today, noon, zone)
        assertEquals(listOf("netflix"), r.autoPosted.map { it.item.id })
        assertEquals(listOf("rent due today"), r.notices.map { it.title })
        assertEquals(m(10_000), ledger.spendByCategory(inr).getValue(CategoryId("Bills")))
        assertTrue(service.check(today, noon, zone).autoPosted.isEmpty(), "a second check posts nothing more")
    }

    @Test
    fun quietHoursHoldNoticesBackWithoutLosingThem() {
        service.setPrefs(NotificationPrefs())
        bill("rent")
        assertTrue(service.check(today, 23 * 60, zone).notices.isEmpty())
        assertEquals(1, service.check(today, 9 * 60, zone).notices.size, "still there in the morning")
    }

    @Test
    fun onlyTheMostRecentEventsAreRemembered() {
        val many = (1..NotificationService.MAX_REMEMBERED + 50).map { app.expenses.core.domain.Notice("k$it", NoticeKind.BILL_DUE, "t", "x") }
        service.markShown(many)
        val stored = db.schemaQueries.settingValue("notif_sent").executeAsOne().split('\n')
        assertEquals(NotificationService.MAX_REMEMBERED, stored.size)
        assertEquals("k${NotificationService.MAX_REMEMBERED + 50}", stored.last())
    }

    // ---- bills found in messages ----

    private val billStore = BillStore(db)
    private val withBills = NotificationService(db, recurring, budgets, CardStore(db, clock) { 1L }, ReportStore(db, ledger), billStore)
    private fun found(id: String, due: String? = "2026-10-25") = Bill(id, "SMS", "AX-HDFCBK-S", "HDFC Bank", "CREDIT_CARD", "HDFC Bank credit card", 1_234_500, 61_700, "INR", due, "0862", null, false, 1_000, "text", BillStatus.FOUND, null, null, "k$id")

    @Test
    fun aFoundBillIsToldAboutWithItsAmountAndDateAndNotAgainOnceShown() {
        billStore.add(found("b1"))
        val first = withBills.check(today, noon, zone).notices.single { it.kind == app.expenses.core.domain.NoticeKind.BILL_FOUND }
        assertEquals("Bill found: HDFC Bank credit card", first.title); assertEquals("₹12,345.00 · due 25 Oct · Tap to add it", first.text)
        withBills.markShown(listOf(first))
        assertTrue(withBills.check(today, noon, zone).notices.none { it.kind == app.expenses.core.domain.NoticeKind.BILL_FOUND })
    }

    @Test
    fun hideAmountsKeepsTheFigureOutOfTheNotification() {
        billStore.add(found("b1"))
        db.schemaQueries.putSetting("hide_amounts", "1")
        val n = withBills.check(today, noon, zone).notices.single { it.kind == app.expenses.core.domain.NoticeKind.BILL_FOUND }
        assertEquals("due 25 Oct · Tap to add it", n.text)
    }

    @Test
    fun pauseNudgesHoldsBackASuggestionButNeverADueBillAndTheSuggestionComesBackWhenItEnds() {
        bill("rent")
        billStore.add(found("b1"))
        val pausedUntil = today.atStartOfDayIn(zone).toEpochMilliseconds() + 7 * 86_400_000L
        db.schemaQueries.putSetting(app.expenses.core.domain.NudgePause.SETTING, pausedUntil.toString())
        val paused = withBills.check(today, noon, zone).notices.map { it.kind }
        assertTrue(NoticeKind.BILL_DUE in paused, "a bill due today is a commitment: $paused")
        assertTrue(NoticeKind.BILL_FOUND !in paused, "a bill found in a message is only a suggestion: $paused")
        db.schemaQueries.putSetting(app.expenses.core.domain.NudgePause.SETTING, "0")
        assertTrue(withBills.check(today, noon, zone).notices.any { it.kind == NoticeKind.BILL_FOUND }, "nothing held back was recorded as sent")
        db.schemaQueries.putSetting(app.expenses.core.domain.NudgePause.SETTING, pausedUntil.toString())
        assertTrue(withBills.check(LocalDate(2026, 10, 15), noon, zone).notices.any { it.kind == NoticeKind.BILL_FOUND }, "after the pause is over")
    }

    // ---- F-01: no amount in any notice with Hide amounts or the App lock on ----

    private val digitOrRupee = Regex("[0-9₹]")

    /** A bill due today, a budget over its limit, a card due, a bill found in a message and a tracked bill: the kinds that carry figures, all in one check. */
    private fun seedEveryAmountKind(): LocalDate {
        bill("rent")
        budgets.setLimit(null, m(100_000)); spend("overspend", 1_200, "Food") // not "big": the card's own spending below has that id
        val day = cardWithStatementDue()
        // the tracked bill is not a credit-card bill: one that is would take the place of the card's own reminder
        billStore.add(found("f", due = "2026-10-25")); billStore.add(found("t", due = "2026-10-11").copy(kind = "UTILITY")); billStore.track("t")
        return day
    }

    private fun assertNoAmounts(notices: List<app.expenses.core.domain.Notice>, what: String) {
        assertTrue(notices.isNotEmpty(), what)
        for (n in notices) {
            // the date of a bill found in a message ("due 25 Oct") is the one digit that may remain: it is not an amount
            val text = n.text.replace(Regex("due \\d{1,2} [A-Z][a-z]{2}"), "")
            assertTrue(!digitOrRupee.containsMatchIn(text), "$what: ${n.kind} '${n.text}'")
            assertTrue("₹" !in n.title, "$what: ${n.kind} title '${n.title}'")
        }
    }

    @Test
    fun withNothingHiddenTheNoticesCarryTheirAmountsAsBefore() {
        val day = seedEveryAmountKind()
        val kinds = withBills.check(day, noon, zone).notices
        assertTrue(kinds.any { it.kind == NoticeKind.BILL_DUE && "₹" in it.text }, "$kinds")
        assertTrue(kinds.any { it.kind == NoticeKind.CARD_DUE && "₹" in it.text }, "$kinds")
        assertTrue(kinds.any { it.kind == NoticeKind.BUDGET_OVER && "₹" in it.text }, "$kinds")
        assertTrue(kinds.any { it.kind == NoticeKind.BILL_FOUND && "₹" in it.text }, "$kinds")
    }

    @Test
    fun hideAmountsLeavesTheAmountOutOfEveryKindOfNoticeAndKeepsTheirKeys() {
        val day = seedEveryAmountKind()
        val plain = withBills.check(day, noon, zone).notices
        db.schemaQueries.putSetting("hide_amounts", "1")
        val hidden = withBills.check(day, noon, zone).notices
        assertNoAmounts(hidden, "Hide amounts on")
        assertEquals(plain.map { it.key }, hidden.map { it.key }, "the same notices, so what is recorded as shown does not depend on the setting")
        assertEquals(plain.map { it.kind }, hidden.map { it.kind })
        assertTrue(hidden.map { it.kind }.containsAll(listOf(NoticeKind.BILL_DUE, NoticeKind.BUDGET_OVER, NoticeKind.CARD_DUE, NoticeKind.BILL_FOUND, NoticeKind.BILL_TRACKED)), "$hidden")
    }

    @Test
    fun theAppLockDoesTheSameWithHideAmountsOffAndLeavesTheSettingAlone() {
        val day = seedEveryAmountKind()
        val locked = withBills.check(day, noon, zone, hideText = true).notices
        assertNoAmounts(locked, "App lock on")
        assertEquals(null, db.schemaQueries.settingValue("hide_amounts").executeAsOneOrNull(), "the lock does not turn Hide amounts on")
        assertTrue(withBills.check(day, noon, zone).notices.any { "₹" in it.text }, "and with the lock off the figures are back")
    }

    @Test
    fun theNoticesPlannedAheadForTheIPhoneAreMaskedTheSameWay() {
        seedEveryAmountKind()
        val planned = withBills.plannedFor(LocalDate(2026, 10, 11), noon, zone, hideText = true)
        assertNoAmounts(planned, "planned ahead, lock on")
        assertTrue(withBills.plannedFor(LocalDate(2026, 10, 11), noon, zone).any { "₹" in it.text }, "and with nothing hidden they have them")
    }

    @Test
    fun aTrackedBillRemindsFromThreeDaysBeforeItsDateAndAFoundOneDoesNot() {
        billStore.add(found("t", due = "2026-10-09")); billStore.track("t")
        billStore.add(found("f", due = "2026-10-09"))
        val kinds = withBills.check(today, noon, zone).notices.map { it.kind }
        assertEquals(1, kinds.count { it == app.expenses.core.domain.NoticeKind.BILL_TRACKED }, "only the tracked one reminds")
        assertEquals(1, kinds.count { it == app.expenses.core.domain.NoticeKind.BILL_FOUND })
        billStore.add(found("undated", due = null)); billStore.track("undated")
        assertEquals(1, withBills.check(today, noon, zone).notices.count { it.kind == app.expenses.core.domain.NoticeKind.BILL_TRACKED }, "a tracked bill with no date has nothing to remind about")
    }

    @Test
    fun noMoreThanFiveFoundBillsAreToldAboutAtOnce() {
        repeat(8) { billStore.add(found("b$it").copy(dedupeKey = "k$it", dueDate = "2026-10-2${it}")) }
        assertEquals(5, withBills.check(today, noon, zone).notices.count { it.kind == app.expenses.core.domain.NoticeKind.BILL_FOUND })
    }

    private fun cardWithStatementDue(): LocalDate {
        ledger.saveAccount(Account(AccountId("card"), "Amex", AccountType.CREDIT_CARD, inr))
        CardStore(db, clock) { 1L }.save(app.expenses.core.domain.CardTerms("card", 25, 12))
        ledger.save(Expense(EntryId("big"), LocalDate(2026, 9, 1).atStartOfDayIn(zone).toEpochMilliseconds(), AccountId("card"), m(500_000)))
        return LocalDate(2026, 10, 10) // statement cut 25 Sep, due 12 Oct, reminders from 9 Oct
    }

    @Test
    fun aCardWhoseStatementIsATrackedBillIsRemindedOnceByTheBillNotAlsoByItsBillingDates() {
        val day = cardWithStatementDue()
        assertTrue(withBills.check(day, noon, zone).notices.any { it.kind == app.expenses.core.domain.NoticeKind.CARD_DUE }, "with no bill, the card reminds by itself")
        billStore.add(found("b1", due = "2026-10-12")); billStore.track("b1")
        val kinds = withBills.check(day, noon, zone).notices.map { it.kind }
        assertTrue(app.expenses.core.domain.NoticeKind.BILL_TRACKED in kinds); assertTrue(app.expenses.core.domain.NoticeKind.CARD_DUE !in kinds, "$kinds")
    }

    @Test
    fun aTrackedBillForAnotherDueDateDoesNotSilenceTheCard() {
        val day = cardWithStatementDue()
        billStore.add(found("b1", due = "2026-10-25")); billStore.track("b1")
        assertTrue(withBills.check(day, noon, zone).notices.any { it.kind == app.expenses.core.domain.NoticeKind.CARD_DUE })
    }

    private fun secondCardDueTheSameDay() {
        ledger.saveAccount(Account(AccountId("card2"), "Visa", AccountType.CREDIT_CARD, inr))
        CardStore(db, clock) { 1L }.save(app.expenses.core.domain.CardTerms("card2", 25, 12))
        ledger.save(Expense(EntryId("big2"), LocalDate(2026, 9, 2).atStartOfDayIn(zone).toEpochMilliseconds(), AccountId("card2"), m(300_000)))
    }

    private fun dueCards(day: LocalDate) = withBills.check(day, noon, zone).notices.filter { it.kind == app.expenses.core.domain.NoticeKind.CARD_DUE }.map { it.title }

    @Test
    fun withTwoCardsDueTogetherAndNoWayToTellWhichTheBillIsForBothStillGetTheirOwnReminder() {
        val day = cardWithStatementDue(); secondCardDueTheSameDay()
        billStore.add(found("b1", due = "2026-10-12")); billStore.track("b1")
        assertEquals(2, dueCards(day).size, "a repeated reminder is cheaper than a missing one")
    }

    @Test
    fun whenTheBillsCardIsKnownOnlyThatCardIsSilencedAndTheOtherStillReminds() {
        val day = cardWithStatementDue(); secondCardDueTheSameDay()
        billStore.add(found("b1", due = "2026-10-12")); billStore.track("b1")
        db.schemaQueries.putSetting(CaptureAccounts.key("HDFC Bank", "0862"), "card")
        val left = dueCards(day)
        assertEquals(1, left.size); assertTrue(left.single().contains("Visa"), left.toString())
    }

    @Test
    fun theLastFourDigitsOnTheBillPickTheCardAccountEvenWhenNothingWasRememberedAndTheOtherCardStillReminds() {
        val day = cardWithStatementDue(); secondCardDueTheSameDay()
        billStore.add(found("b1", due = "2026-10-12")); billStore.track("b1") // the bill says the card ends 0862
        db.schemaQueries.upsertAccountLook("card2", "VISA", null, "0862")
        val left = dueCards(day)
        assertEquals(1, left.size); assertTrue(left.single().contains("Amex"), "the Visa carries 0862, so only the Visa is covered: $left")
    }

    @Test
    fun digitsThatBelongToNoAccountFallBackToTheEarlierRules() {
        val day = cardWithStatementDue(); secondCardDueTheSameDay()
        billStore.add(found("b1", due = "2026-10-12")); billStore.track("b1")
        db.schemaQueries.upsertAccountLook("card2", "VISA", null, "1111")
        assertEquals(2, dueCards(day).size, "no account has 0862 and none was remembered: both cards still remind")
    }

    @Test
    fun rentPostedByARepeatingItemIsPlannedAndDoesNotMakeSpendingLookAheadOfTheMonth() {
        budgets.setLimit(null, m(100_000))
        val day = LocalDate(2026, 10, 15)
        // 70% of the limit by the middle of the month: ahead of it when it is ordinary spending ...
        spend("a", 700, "Food")
        // (the helper spends on 7 Oct; check on the 15th)
        assertEquals(NoticeKind.BUDGET_PACE, service.check(day, noon, zone).notices.single().kind)
    }

    @Test
    fun theSame70PercentFromARepeatingRentIsNotAPaceNotice() {
        budgets.setLimit(null, m(100_000))
        recurring.save(RecurringItem("rent", "Rent", m(70_000), CategoryId("Bills"), bank.id, null, Schedule(RepeatUnit.MONTH, 1, LocalDate(2026, 10, 7)), false))
        recurring.post("rent", LocalDate(2026, 10, 7), zone)
        assertTrue(service.check(LocalDate(2026, 10, 15), noon, zone).notices.none { it.kind == NoticeKind.BUDGET_PACE }, "rent is planned")
        spend("b", 300, "Food") // 30% unplanned: still not ahead of the month
        assertTrue(service.check(LocalDate(2026, 10, 15), noon, zone).notices.none { it.kind == NoticeKind.BUDGET_PACE })
    }

    // ---- budget rollover ----

    private fun spendOn(id: String, date: LocalDate, rupees: Long, category: String) =
        ledger.save(Expense(EntryId(id), date.atStartOfDayIn(zone).toEpochMilliseconds() + 3_600_000, bank.id, m(rupees * 100), listOf(CategorySplit(CategoryId(category), m(rupees * 100)))))

    @Test
    fun rolloverAddsWhatWasLeftLastPeriodToEachLimitOnlyOnceAndNeverWhatWasOverspent() {
        budgets.setLimit(null, m(100_000)); budgets.setLimit("Food", m(50_000))
        spendOn("aug", LocalDate(2026, 8, 10), 100, "Food")  // August: not carried twice
        spendOn("sep1", LocalDate(2026, 9, 10), 600, "Food") // September: 400 left overall, 0 left on Food (500 limit, 600 spent)
        val off = budgets.status(today, zone, inr)
        assertTrue(off.carried.isEmpty() && off.progress.first { it.categoryId == null }.limit == m(100_000), "off by default")
        budgets.setRollover(true)
        val on = budgets.status(today, zone, inr)
        assertEquals(m(40_000), on.carried[null]); assertEquals(m(140_000), on.progress.first { it.categoryId == null }.limit, "1,000 and the 400 left in September, not August's 900 too")
        assertEquals(null, on.carried["Food"], "Food was overspent last time: nothing is carried, and nothing is taken off")
        assertEquals(m(50_000), on.progress.first { it.categoryId == "Food" }.limit)
        spendOn("oct", today, 1_300, "Food")
        assertTrue(budgets.status(today, zone, inr).progress.first { it.categoryId == null }.state != BudgetState.OVER, "1,300 is under the 1,400 it now has")
        budgets.setRollover(false)
        assertEquals(BudgetState.OVER, budgets.status(today, zone, inr).progress.first { it.categoryId == null }.state, "and over the plain 1,000")
    }

    // ---- release 0.21: money lent or borrowed ----
    @Test
    fun aDueDayOnAPersonWithABalanceIsRemindedWithTheAmountOrWithoutItUnderHideAmounts() {
        val people = PeopleStore(db)
        val priya = people.create("Priya"); val ravi = people.create("Ravi"); val asha = people.create("Asha")
        fun settle(id: String, p: Person, minor: Long, gave: Boolean) = ledger.save(app.expenses.core.domain.ledger.Settlement(EntryId(id), 1_000, app.expenses.core.domain.ledger.PersonId(p.id), bank.id, m(minor),
            if (gave) app.expenses.core.domain.ledger.SettlementDirection.PAID_TO_PERSON else app.expenses.core.domain.ledger.SettlementDirection.RECEIVED_FROM_PERSON))
        settle("l1", priya, 65_000, true); settle("l2", ravi, 20_000, false); settle("l3", asha, 1_000, true)
        val day = today.toEpochDays().toLong()
        people.setDueDay(priya.id, day); people.setDueDay(ravi.id, day); people.setDueDay(asha.id, day + 1)
        val n = service.check(today, noon, zone).notices.filter { it.kind == app.expenses.core.domain.NoticeKind.LOAN_DUE }
        assertEquals(listOf("Pay Ravi back today" to "₹200.00 · Open Ravi's page", "Priya is due to pay you back today" to "₹650.00 · Open Priya's page"), n.map { it.title to it.text }.sortedBy { it.first })
        assertEquals(setOf(priya.id, ravi.id), n.mapNotNull { it.ref }.toSet())
        db.schemaQueries.putSetting("hide_amounts", "1")
        assertEquals(listOf("Open Priya's page", "Open Ravi's page"), service.check(today, noon, zone).notices.filter { it.kind == app.expenses.core.domain.NoticeKind.LOAN_DUE }.map { it.text }.sorted())
        db.schemaQueries.putSetting("hide_amounts", "0")
        // the iPhone hands the phone tomorrow's one ahead of time
        assertEquals(listOf("Asha is due to pay you back today"), service.plannedFor(LocalDate.fromEpochDays(today.toEpochDays() + 1), noon, zone).filter { it.kind == app.expenses.core.domain.NoticeKind.LOAN_DUE }.map { it.title })
        // the switch is kept and honoured
        service.setPrefs(service.prefs().copy(loans = false))
        assertEquals(false, service.prefs().loans)
        assertTrue(service.check(today, noon, zone).notices.none { it.kind == app.expenses.core.domain.NoticeKind.LOAN_DUE })
    }
}
