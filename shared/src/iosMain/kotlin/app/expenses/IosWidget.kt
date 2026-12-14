package app.expenses

import app.expenses.core.domain.Appearances
import app.expenses.core.domain.BaseCurrency
import app.expenses.core.domain.Money
import app.expenses.core.domain.WidgetAccess
import app.expenses.core.domain.WidgetFeeds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import platform.Foundation.NSUserDefaults
import kotlin.time.Clock

/**
 * Links that open the app from outside it: the Today widget's "+ Add" is `expenses://add`. The Swift host calls [openAdd] from `onOpenURL`; the Add screen
 * opens through [IosRootHost.addRequests] exactly as Android's launcher shortcut does.
 */
object IosLinks {
    internal val addRequests = MutableStateFlow(0)
    val addCount: StateFlow<Int> get() = addRequests
    fun openAdd() { addRequests.value += 1 }

    internal val payRequests = MutableStateFlow<PayCardRequest?>(null)
    val payCount: StateFlow<PayCardRequest?> get() = payRequests

    /** Pay now on a card notice: the Add screen opens as a transfer to card [accountId]. */
    fun payCard(accountId: String) { payRequests.value = PayCardRequest((payRequests.value?.n ?: 0) + 1, accountId) }
}

/**
 * What the iPhone's widgets draw (Swift, WidgetKit, in iosApp/Widget: Today, Quick add and, UI S8, the Lock Screen widgets): today's spending, what the budget leaves for each remaining day, the
 * month, the budget's pace and the quick entries, as the Android widgets show them. A widget cannot open the app's database, so the app writes these few values into the App Group's preferences
 * whenever its data changes and asks the system to redraw ([IosHostServices.reloadWidgets]). What is written is decided by [WidgetFeeds.of] (host-tested in core/domain); this only stores it.
 *
 * Privacy, as on Android: with Hide amounts or the App lock on, nothing but masked text is written (and no pace: a bar's length is a figure); with "Allow widgets" off (UI S8) nothing at all.
 * Where it differs: Android's widget asks the database when it draws; here the real figures sit in the App Group's preferences (inside this app's own protected storage, not shared with other
 * apps) for as long as none of those is on, and the eye on the widget only decides whether they are shown.
 */
internal object IosWidgetData {
    const val GROUP = "group.app.expenses.tracker.ios"

    suspend fun publish(container: AppContainer, lockEnabled: Boolean) {
        val defaults = NSUserDefaults(suiteName = GROUP) ?: return
        container.write { ok ->
            val zone = TimeZone.currentSystemDefault()
            val today = Clock.System.now().toLocalDateTime(zone).date
            val currency = BaseCurrency.current
            val startOfDay = today.atStartOfDayIn(zone).toEpochMilliseconds()
            val spent = ok.store.spendByCategory(currency, from = startOfDay).values.fold(Money.zero(currency)) { a, m -> a + m }
            val status = ok.budgets.status(today, zone, currency)
            val overall = status.progress.firstOrNull { it.categoryId == null }
            val monthStart = today.let { kotlinx.datetime.LocalDate(it.year, it.month, 1) }.atStartOfDayIn(zone).toEpochMilliseconds()
            val month = ok.store.spendByCategory(currency, from = monthStart).values.fold(Money.zero(currency)) { a, m -> a + m }
            // 0.20 (decisions 48, 50): nothing new is read for the figure: a monthly budget is one whose period, already read with the status, runs a month; the accent is one setting
            val period = status.period
            val monthly = period.start.plus(1, kotlinx.datetime.DateTimeUnit.MONTH) == period.endExclusive
            val f = WidgetFeeds.of(
                allowed = WidgetAccess.allowed(ok.templates.setting(WidgetAccess.SETTING)), hide = ok.templates.setting("hide_amounts") == "1", locked = lockEnabled,
                spentToday = spent, month = month, perDay = status.safeToSpend?.perDay, limit = overall?.limit, budgetSpent = overall?.spent ?: Money.zero(currency),
                pace = overall?.let { WidgetFeeds.pace(it.spent, it.limit, status.period, today, status.safeToSpend?.upcoming) }, templates = ok.templates.list(),
                monthStartDay = if (overall != null && monthly) period.start.dayOfMonth else null, accent = Appearances.decode(ok.templates.setting("appearance")).accent,
            )
            defaults.setObject(f.todaySpent, forKey = "today_spent")
            defaults.setObject(f.todaySpentMasked, forKey = "today_spent_masked")
            defaults.setObject(f.monthSpent, forKey = "month_spent")
            defaults.setObject(f.monthSpentMasked, forKey = "month_spent_masked")
            defaults.setObject(f.buttons, forKey = "quick_buttons")
            // the figure of the Quick add and Lock Screen widgets, the Today widget's words, why the figures are hidden, and the app's colours (board Widgets)
            defaults.setObject(f.figureCaption, forKey = "figure_caption")
            defaults.setObject(f.figure, forKey = "figure")
            defaults.setObject(f.figureMasked, forKey = "figure_masked")
            defaults.setBool(f.figureOver, forKey = "figure_over")
            defaults.setBool(f.figureLimited, forKey = "figure_limited")
            defaults.setObject(f.todayCaption, forKey = "today_caption")
            defaults.setObject(f.todayLine, forKey = "today_line")
            defaults.setObject(f.todayLineMasked, forKey = "today_line_masked")
            defaults.setInteger(f.todayPermille.toLong(), forKey = "today_permille")
            defaults.setObject(f.hiddenBy, forKey = "hidden_by")
            defaults.setInteger(f.accentLight.toLong(), forKey = "accent_light")
            defaults.setInteger(f.accentDark.toLong(), forKey = "accent_dark")
            defaults.setInteger(f.onAccentLight.toLong(), forKey = "on_accent_light")
            defaults.setInteger(f.onAccentDark.toLong(), forKey = "on_accent_dark")
            defaults.setInteger(f.overLight.toLong(), forKey = "over_light")
            defaults.setInteger(f.overDark.toLong(), forKey = "over_dark")
            // UI S8: the budget's pace for the bar (empty / -1 without a limit, or while anything hides the figures)
            defaults.setObject(f.paceLevel, forKey = "pace_level")
            defaults.setObject(f.paceSpoken, forKey = "pace_spoken")
            defaults.setInteger(f.paceUsedPermille.toLong(), forKey = "pace_used_permille")
            defaults.setInteger(f.paceTodayPermille.toLong(), forKey = "pace_today_permille")
            defaults.setBool(f.allowed, forKey = "widgets_allowed")
            defaults.setBool(f.canToggle, forKey = "can_toggle")
            defaults.setObject(nowMillis().toString(), forKey = "published_at")
        }
        // the app's own data decided; the system redraws the widget from what was just written
    }
}

/** Test entry for the Swift unit tests: writes what the widget reads now, as the app does when its data changes ([lockEnabled] stands in for the app lock). */
object IosWidgetDebug {
    suspend fun publishNow(host: IosHostServices, lockEnabled: Boolean) = IosWidgetData.publish(IosCore.get(host).container, lockEnabled)

    /** Turns Hide amounts on or off, as its switch in More does. */
    suspend fun setHideAmounts(host: IosHostServices, on: Boolean) { IosCore.get(host).container.write { it.templates.putSetting("hide_amounts", if (on) "1" else "0") } }

    /** UI S8: turns "Allow widgets" on or off, as its switch on the App lock screen does. */
    suspend fun setWidgetsAllowed(host: IosHostServices, on: Boolean) { IosCore.get(host).container.write { it.templates.putSetting(WidgetAccess.SETTING, WidgetAccess.value(on)) } }
}

/**
 * Words handed over by the Share extension ("Share to Expenses" from Messages, Mail or any app). The extension only queues them in the App Group's preferences;
 * the app reads the queue whenever it comes forward and judges each text as a pasted one ([MessageIngest.ingest] with no sender): a bank transaction goes to To review,
 * a bill to Bills, anything else is dropped with only a count kept.
 */
internal object IosSharedTexts {
    private const val KEY = "shared_texts"

    /** Reads and clears the queue. Returns how many texts were taken. */
    suspend fun drain(container: AppContainer): Int {
        val defaults = NSUserDefaults(suiteName = IosWidgetData.GROUP)
        val queued = defaults.stringArrayForKey(KEY)?.filterIsInstance<String>().orEmpty()
        if (queued.isEmpty()) return 0
        // only what was read is taken off: a text the extension queued since then stays for the next time
        val rest = defaults.stringArrayForKey(KEY)?.filterIsInstance<String>().orEmpty().drop(queued.size)
        if (rest.isEmpty()) defaults.removeObjectForKey(KEY) else defaults.setObject(rest, forKey = KEY)
        for (text in queued) MessageIngest.ingest(container, null, text)
        return queued.size
    }
}

/** Test entry: queues a text the way the Share extension does, and drains it the way the app does. */
object IosSharedTextsDebug {
    fun queue(text: String) {
        val defaults = NSUserDefaults(suiteName = IosWidgetData.GROUP)
        defaults.setObject((defaults.stringArrayForKey("shared_texts").orEmpty() + text), forKey = "shared_texts")
    }

    suspend fun drain(host: IosHostServices): Int = IosSharedTexts.drain(IosCore.get(host).container)
}

/**
 * Taps on the Quick add widget's buttons. The widget (Swift, apart from the app, with no way into its database) queues "uuid<TAB>templateId<TAB>millis" in the App Group's
 * preferences; the app records each one as the saved quick entry's expense, stamped with the time of the tap, the next time it runs (it comes forward, or iOS
 * lets it refresh in the background). So a tapped entry reaches the ledger and the totals only then, which the widget says; Undo works while the tap is still queued.
 */
internal object IosQuickAdds {
    private const val KEY = "quick_adds"

    /**
     * Records the queued taps, then takes off exactly the strings it read (the widget's Undo may have removed others meanwhile, so a prefix is not assumed). A tap is
     * "uuid<TAB>templateId<TAB>millis"; its entry's id is derived from the uuid, so a tap that is read twice (a crash between recording and clearing, or two runs
     * that overlap) is recorded once, and one the person deleted is not brought back. All of it is inside the write lock, so two runs in this process take turns.
     * Returns how many entries were recorded.
     */
    suspend fun drain(container: AppContainer): Int = container.write { ok ->
        val defaults = NSUserDefaults(suiteName = IosWidgetData.GROUP)
        val queued = defaults.stringArrayForKey(KEY)?.filterIsInstance<String>().orEmpty()
        if (queued.isEmpty()) return@write 0
        var recorded = 0
        for (tap in queued) {
            val parts = tap.split('\t')
            if (parts.size < 3) continue
            val id = "qa:" + parts[0]
            if (ok.db.schemaQueries.entryById(id).executeAsOneOrNull() != null) continue // recorded already (even if since deleted)
            val at = parts[2].toLongOrNull() ?: nowMillis()
            if (EntryActions(ok).quickAdd(parts[1], occurredAt = at.coerceAtMost(nowMillis()), id = id) != null) recorded++
        }
        val remaining = defaults.stringArrayForKey(KEY)?.filterIsInstance<String>().orEmpty().toMutableList()
        for (tap in queued) remaining.remove(tap)
        if (remaining.isEmpty()) defaults.removeObjectForKey(KEY) else defaults.setObject(remaining, forKey = KEY)
        defaults.removeObjectForKey("last_added") // the taps are in the ledger now: the widget's Undo no longer applies
        if (recorded > 0) MessageIngest.changes.value += 1 // an open Home shows them at once
        recorded
    } ?: 0
}

/** Test entry: a tap queued the way the widget queues it, and the app taking it. */
object IosQuickAddsDebug {
    suspend fun saveTemplate(host: IosHostServices, id: String, name: String, rupees: Long) {
        IosCore.get(host).container.write { ok ->
            // the simulator keeps the test app's data between runs and the widget shows only the first 6 buttons: the entries earlier runs left behind would push this one out of the list
            ok.templates.list().filter { it.id.startsWith("quick-") && it.id != id }.forEach { ok.templates.delete(it.id) }
            ok.templates.save(app.expenses.core.domain.Template(id, name, Money(rupees * 100, BaseCurrency.current), app.expenses.core.domain.ledger.CategoryId("Food"), app.expenses.core.domain.ledger.AccountId("cash"), null))
        }
    }

    /** Queues a tap as the widget does; [uuid] identifies it. */
    fun tap(uuid: String, id: String, at: Long) {
        val defaults = NSUserDefaults(suiteName = IosWidgetData.GROUP)
        defaults.setObject((defaults.stringArrayForKey("quick_adds").orEmpty() + "$uuid\t$id\t$at"), forKey = "quick_adds")
    }

    suspend fun drain(host: IosHostServices): Int = IosQuickAdds.drain(IosCore.get(host).container)

    /** What the widget would be given: the buttons ("id<TAB>name<TAB>amount") as the app wrote them. */
    suspend fun buttons(host: IosHostServices): List<String> {
        IosWidgetData.publish(IosCore.get(host).container, lockEnabled = false)
        return NSUserDefaults(suiteName = IosWidgetData.GROUP).stringArrayForKey("quick_buttons").orEmpty().filterIsInstance<String>()
    }
}
