package app.expenses

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.NotificationPrefs
import app.expenses.core.domain.NudgePause
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.PersonId
import app.expenses.core.domain.ledger.Settlement
import app.expenses.core.domain.ledger.SettlementDirection
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Slice 184 (release 0.21, plan decisions 6 and 7): a due day set on a person brings one notice on that day, in the Bill reminders channel; not again; not with its switch off;
 * still while suggestions are paused; without the amount under Hide amounts; a tap opens that person's page. The switch sits under Bills in Notifications.
 */
@RunWith(AndroidJUnit4::class)
class UiS184LoanReminderTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private val inr = Currency.INR
    private var scenario: ActivityScenario<MainActivity>? = null
    private val todayDay = java.time.LocalDate.now().toEpochDay()

    @Before fun fresh() {
        if (android.os.Build.VERSION.SDK_INT >= 33) InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        androidx.work.WorkManager.getInstance(context).cancelAllWork().result.get()
        runBlocking { container.startFresh(); container.write { it.templates.putSetting("welcome_dismissed", "1"); it.templates.putSetting("first_week_dismissed", "1"); it.notifications.setPrefs(NotificationPrefs(quietEnabled = false, billHour = 0)) } }
        manager.cancelAll()
    }
    @After fun cleanUp() { compose.waitForIdle(); scenario?.close(); runBlocking { container.startFresh() }; manager.cancelAll() }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { has(tag) }
    private fun check() = runBlocking { NotificationWork.checkNow(context, container) }
    private fun shown(): List<android.service.notification.StatusBarNotification> {
        val deadline = System.currentTimeMillis() + 10_000
        while (manager.activeNotifications.isEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(100)
        return manager.activeNotifications.toList()
    }
    private fun priyaOwesDueToday(): String = runBlocking { container.write { ok ->
        val p = ok.people.create("Priya")
        ok.store.save(Settlement(EntryId("l1"), System.currentTimeMillis() - 3_600_000, PersonId(p.id), AccountId("cash"), Money(65_000, inr), SettlementDirection.PAID_TO_PERSON))
        ok.people.setDueDay(p.id, todayDay)
        p.id
    } }!!

    @Test
    fun theDueDayBringsOneNoticeInTheBillsChannelThatOpensThePersonsPage() {
        priyaOwesDueToday()
        // paused suggestions do not hold it back: the person set this date
        runBlocking { container.write { it.templates.putSetting(NudgePause.SETTING, NudgePause.FOREVER.toString()) } }
        assertEquals(1, check())
        val n = shown().single()
        assertEquals(Notifier.CHANNEL_BILLS, n.notification.channelId)
        assertEquals("Priya is due to pay you back today", n.notification.extras.getCharSequence("android.title")?.toString())
        assertEquals("₹650.00 · Open Priya's page", n.notification.extras.getCharSequence("android.text")?.toString())
        assertEquals(0, check(), "once")
        // the app is open (Android 14 keeps a test from starting an activity from the background): the tap reaches it as a new intent and opens Priya's page
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add")
        n.notification.contentIntent.send()
        compose.waitUntil(15_000) { has("loan_detail") }
        compose.waitUntil(10_000) { compose.onAllNodes(androidx.compose.ui.test.hasText("Priya owes you", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun itsSwitchAndHideAmountsAreHonoured() {
        priyaOwesDueToday()
        runBlocking { container.write { it.notifications.setPrefs(it.notifications.prefs().copy(loans = false)) } }
        assertEquals(0, check(), "switched off")
        runBlocking { container.write { it.notifications.setPrefs(it.notifications.prefs().copy(loans = true)); it.templates.putSetting("hide_amounts", "1") } }
        assertEquals(1, check(), "nothing was lost while it was off")
        assertEquals("Open Priya's page", shown().single().notification.extras.getCharSequence("android.text")?.toString())
    }

    @Test
    fun theSwitchSitsUnderBillsAndIsGreyedWhileBillsAreOff() {
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add")
        compose.openMore(); waitFor("open_notifications"); compose.onNodeWithTag("open_notifications", useUnmergedTree = true).performScrollTo().performClick()
        waitFor("notif_loans"); compose.onNodeWithTag("notif_loans", useUnmergedTree = true).performScrollTo()
        assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasText("On the due day, from 12 am"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithTag("notif_loans", useUnmergedTree = true).performClick()
        compose.waitUntil(10_000) { runBlocking { container.write { !it.notifications.prefs().loans } }!! }
        runBlocking { container.write { it.notifications.setPrefs(it.notifications.prefs().copy(bills = false)) } }
        scenario?.close(); scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java)); waitFor("add")
        compose.openMore(); waitFor("open_notifications"); compose.onNodeWithTag("open_notifications", useUnmergedTree = true).performScrollTo().performClick()
        waitFor("notif_loans"); compose.onNodeWithTag("notif_loans", useUnmergedTree = true).performScrollTo().assertIsNotEnabled()
    }
}
