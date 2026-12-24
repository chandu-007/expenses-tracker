package app.expenses

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.expenses.core.domain.Notice
import app.expenses.core.domain.NoticeKind
import app.expenses.core.domain.NoticePrivacy

/**
 * Shows the notices the check decided on. Two channels, one per kind of notice the user can switch off; the app sends nothing else
 * and never sends promotions. A notice is reported as shown only if the system will actually display it, so one that was blocked
 * (permission or channel off) is offered again later instead of being lost.
 */
object Notifier {
    const val CHANNEL_RECAP = "recap"
    const val CHANNEL_BILLS = "bills"
    const val CHANNEL_BUDGETS = "budgets"

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_BILLS, "Bill reminders", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "A repeating expense, a card bill or money lent or borrowed that is due" })
        manager.createNotificationChannel(NotificationChannel(CHANNEL_RECAP, "Weekly recap", NotificationManager.IMPORTANCE_LOW).apply { description = "A short summary of last week's spending" })
        manager.createNotificationChannel(NotificationChannel(CHANNEL_BUDGETS, "Budget alerts", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "A budget that is near or over its limit" })
    }

    /** Whether the system will show our notifications at all (Android 13+ asks for permission; older versions only have the switch in settings). */
    fun canShow(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    internal fun channelOf(kind: NoticeKind) = when (kind) {
        NoticeKind.BILL_DUE, NoticeKind.CARD_DUE, NoticeKind.BILL_FOUND, NoticeKind.BILL_TRACKED, NoticeKind.CARD_STATEMENT, NoticeKind.CARD_LIMIT, NoticeKind.CARD_CLEARED, NoticeKind.LOAN_DUE -> CHANNEL_BILLS
        NoticeKind.BUDGET_NEAR, NoticeKind.BUDGET_OVER, NoticeKind.BUDGET_PACE, NoticeKind.BUDGET_WRAPUP -> CHANNEL_BUDGETS
        NoticeKind.WEEKLY_RECAP -> CHANNEL_RECAP
    }

    /**
     * The buttons a notice carries: a tracked bill can be marked paid or reminded about again in three hours without opening the app; a card notice
     * has Pay now, which opens the add form as a transfer to that card with what is left to pay.
     */
    private fun addButtons(context: Context, builder: NotificationCompat.Builder, n: Notice) {
        val ref = n.ref ?: return
        val id = n.key.hashCode()
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        when (n.kind) {
            NoticeKind.BILL_TRACKED -> {
                val paid = Intent(context, NoticeActionReceiver::class.java).setAction(NoticeActionReceiver.ACTION_MARK_PAID).putExtra(NoticeActionReceiver.EXTRA_REF, ref).putExtra(NoticeActionReceiver.EXTRA_NOTIFICATION_ID, id)
                fun snooze(mode: app.expenses.core.domain.SnoozeMode) = Intent(context, NoticeActionReceiver::class.java).setAction(NoticeActionReceiver.ACTION_SNOOZE).putExtra(NoticeActionReceiver.EXTRA_REF, ref)
                    .putExtra(NoticeActionReceiver.EXTRA_TITLE, n.title).putExtra(NoticeActionReceiver.EXTRA_TEXT, n.text).putExtra(NoticeActionReceiver.EXTRA_KIND, n.kind.name).putExtra(NoticeActionReceiver.EXTRA_NOTIFICATION_ID, id)
                    .putExtra(NoticeActionReceiver.EXTRA_MODE, mode.name)
                val now = java.time.LocalTime.now()
                val later = app.expenses.core.domain.Snooze.laterMode(now.hour * 60 + now.minute)
                builder.addAction(0, "Mark paid", PendingIntent.getBroadcast(context, id * 4 + 1, paid, flags))
                builder.addAction(0, app.expenses.core.domain.Snooze.label(later), PendingIntent.getBroadcast(context, id * 4 + 2, snooze(later), flags))
                builder.addAction(0, app.expenses.core.domain.Snooze.label(app.expenses.core.domain.SnoozeMode.TOMORROW), PendingIntent.getBroadcast(context, id * 4 + 3, snooze(app.expenses.core.domain.SnoozeMode.TOMORROW), flags))
            }
            NoticeKind.CARD_DUE, NoticeKind.CARD_STATEMENT, NoticeKind.CARD_LIMIT -> {
                val pay = Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_PAY_CARD).putExtra(MainActivity.EXTRA_CARD_ID, ref).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                builder.addAction(0, "Pay now", PendingIntent.getActivity(context, id * 4 + 4, pay, flags))
            }
            else -> {}
        }
    }

    /** Whether the app's own lock is on: a notice then carries no amount, as with Hide amounts (see NoticePrivacy). */
    fun appLockOn(context: Context): Boolean = (context.applicationContext as? ExpensesApp)?.lock?.settings?.value?.enabled == true

    /**
     * What the lock screen shows for [n] when the phone hides sensitive content: our own title and the line "Open the app to see it", so the wording is the same on every Android version and for every
     * kind that can carry an amount, not only for bills. Null for a kind with no figure.
     */
    private fun publicVersion(context: Context, channel: String, n: Notice): android.app.Notification? {
        val title = NoticePrivacy.publicTitle(n.kind) ?: return null
        return NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setContentText(NoticePrivacy.PUBLIC_TEXT).build()
    }

    /** A reminder of money lent or borrowed opens its person's page (release 0.21). */
    private fun openPerson(context: Context, n: Notice): PendingIntent = PendingIntent.getActivity(
        context, n.key.hashCode() * 4 + 5,
        Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_PERSON).putExtra(MainActivity.EXTRA_PERSON_ID, n.ref).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Shows each notice that can be shown and returns those that were. */
    fun show(context: Context, notices: List<Notice>): List<Notice> {
        if (notices.isEmpty() || !canShow(context)) return emptyList()
        createChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val openBills = PendingIntent.getActivity(context, 1, Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_BILLS).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return notices.filter { n ->
            val channel = channelOf(n.kind)
            if (manager.getNotificationChannel(channel)?.importance == NotificationManager.IMPORTANCE_NONE) return@filter false // the user turned this channel off in system settings
            val isBill = n.kind == NoticeKind.BILL_FOUND || n.kind == NoticeKind.BILL_TRACKED
            val builder = NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_notification).setContentTitle(n.title).setContentText(n.text)
                .setContentIntent(if (isBill) openBills else if (n.kind == NoticeKind.LOAN_DUE && n.ref != null) openPerson(context, n) else open).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_REMINDER)
            // every notice that can carry an amount is private on a lock screen that hides sensitive content, with a public version in our own words
            publicVersion(context, channel, n)?.let { builder.setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(it) }
            addButtons(context, builder, n)
            val notification = builder.build()
            @Suppress("MissingPermission") // checked in canShow
            NotificationManagerCompat.from(context).notify(n.key.hashCode(), notification)
            true
        }
    }
}
