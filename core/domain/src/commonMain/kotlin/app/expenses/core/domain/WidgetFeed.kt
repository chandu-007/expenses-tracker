package app.expenses.core.domain

import kotlinx.datetime.LocalDate

/**
 * Where the overall limit stands, as the widgets draw it (UI S8, backlog U-23): the [word] beside the bar ("A little ahead"), the [level] that colours it, and [todayPermille], how far through the
 * period today is (0 to 1000), the marker on the bar. The bar's fill itself is [WidgetBudget.permille]. Every part of it follows from the figures, so it exists only where the figures may be shown.
 */
data class WidgetPace(val level: PaceLevel, val word: String, val todayPermille: Int)

/**
 * The "Allow widgets" switch (UI S8, GLOBAL I31). On (the default): the widgets, the iPhone's Lock Screen widgets and Android's launcher shortcuts work as they always did. Off: none of them shows
 * anything from the ledger (no figure, no quick entry, no name), the eye is gone, a quick-entry tap that was already on the screen is refused, and only Add (which opens the app, behind its lock) stays.
 */
object WidgetAccess {
    const val SETTING = "widgets_allowed"

    /** Off only when the person turned it off: a missing setting (every install before UI S8) is on, so an update changes nothing on a placed widget. */
    fun allowed(value: String?): Boolean = value != "0"

    fun value(allowed: Boolean): String = if (allowed) "1" else "0"
}

/** One quick entry as a launcher shortcut: [short] for the icon's label (10 characters at most, as Android asks), [long] for the long-press list (25 at most). */
data class ShortcutLabel(val templateId: String, val short: String, val long: String)

/** Android's dynamic launcher shortcuts for the saved quick entries (UI S8, backlog N-20): long-press the app's icon, tap "Add Chai ₹20", and it is recorded. */
object QuickShortcuts {
    /** Launchers show four or five shortcuts in all; the static "Add expense" is one of them. */
    const val MAX = 3
    const val SHORT_MAX = 10
    const val LONG_MAX = 25

    /**
     * The shortcuts to offer: the first [MAX] quick entries that have an amount, in the order the app lists them. None while widgets are not allowed. The amount is left out while Hide amounts or
     * the App lock is on (anyone holding the unlocked phone can long-press the icon). An amount is never cut: when the words do not fit, the name is shortened instead.
     */
    fun labels(templates: List<Template>, allowed: Boolean, hide: Boolean, locked: Boolean): List<ShortcutLabel> {
        if (!allowed) return emptyList()
        return templates.filter { it.amount != null }.take(MAX).map { t ->
            val name = t.name.trim()
            val amount = if (hide || locked) null else t.amount!!.formatted().removeSuffix(".00")
            ShortcutLabel(t.id, cut(name, SHORT_MAX), long(name, amount))
        }
    }

    private fun cut(s: String, max: Int): String = if (s.length <= max) s else s.take(max - 1).trimEnd() + "…"

    private fun long(name: String, amount: String?): String {
        if (amount == null) return if ("Add $name".length <= LONG_MAX) "Add $name" else cut(name, LONG_MAX)
        for (s in listOf("Add $name $amount", "$name $amount")) if (s.length <= LONG_MAX) return s
        val room = LONG_MAX - amount.length - 1
        return if (room >= 2) cut(name, room) + " " + amount else cut(name, LONG_MAX)
    }
}

/**
 * Everything the widgets of the iPhone are given (UI S8; 0.20, board Widgets): written by the app into the App Group's preferences, because a widget cannot open the database. Strings are empty where
 * there is nothing to show. Privacy, decided here and nowhere else: while widgets are not [allowed] nothing at all from the ledger is given (no figure, no quick entry, not even whether there is a
 * budget); while Hide amounts or the App lock is on ([canToggle] false) every "real" field holds the masked text and the bars are empty (a bar's length is a figure too); otherwise the real figures
 * are given and the widget's eye decides whether they are drawn.
 */
data class WidgetFeed(
    val allowed: Boolean,
    val canToggle: Boolean,
    /** Spent today, "₹1,240" (whole units). */
    val todaySpent: String,
    val todaySpentMasked: String,
    /** Spent this calendar month. */
    val monthSpent: String,
    val monthSpentMasked: String,
    /** The [PaceLevel]'s name (OVER draws the bar red); empty without a limit. */
    val paceLevel: String,
    /** Share of the limit spent, 0 to 1000; -1 without a limit. */
    val paceUsedPermille: Int,
    /** How far through the period today is, 0 to 1000; -1 without a limit. */
    val paceTodayPermille: Int,
    /** The exact words a screen reader says for the bar, with the pace word; empty without a limit. */
    val paceSpoken: String,
    /** The quick entries, "id<TAB>name<TAB>amount", at most six; the amount masked while Hide amounts or the App lock is on. */
    val buttons: List<String>,
    /** 0.20 (decision 50): the figure of [WidgetSummary.figure]: "Left this month" / "Over budget" / "Spent this month" (a masked figure's caption never says over), the figure, masked. */
    val figureCaption: String = "",
    val figure: String = "",
    val figureMasked: String = "",
    /** The figure is past the monthly limit: red. */
    val figureOver: Boolean = false,
    /** There is a monthly limit: the bar belongs under the figure (empty while masked). */
    val figureLimited: Boolean = false,
    /** Decision 46: "Today" with a budget's a-day figure, else "Spent today". */
    val todayCaption: String = "",
    /** "of ₹3,031 a day", empty without a budget; masked. */
    val todayLine: String = "",
    val todayLineMasked: String = "",
    /** The share of today's figure spent, 0 to 1000; -1 without a budget or while masked. */
    val todayPermille: Int = -1,
    /** Why the figures are masked whatever the eye says: "APP_LOCK", "HIDE_AMOUNTS", or empty. */
    val hiddenBy: String = "",
    /** Decision 48: the accent chosen in the app (Appearance), the text on it and the red of over, 0xRRGGBB for light and dark, so the widgets draw the app's colours. */
    val accentLight: Int = 0,
    val accentDark: Int = 0,
    val onAccentLight: Int = 0,
    val onAccentDark: Int = 0,
    val overLight: Int = 0,
    val overDark: Int = 0,
)

object WidgetFeeds {
    const val MAX_BUTTONS = 6

    /**
     * Where [spent] (in the limit's own period) stands against [limit], [today] being in [period]. [upcoming] is what repeating bills still to come will take (see [PaceMath.level]). Null without a limit.
     */
    fun pace(spent: Money, limit: Money?, period: DatePeriod, today: LocalDate, upcoming: Money?): WidgetPace? {
        if (limit == null || limit.minorUnits <= 0) return null
        val daysIn = PaceMath.daysIn(period, today)
        val level = PaceMath.level(spent.minorUnits, limit.minorUnits, PaceMath.elapsed(period, today), daysIn, period.days, upcoming?.minorUnits ?: 0L)
        val over = spent.minorUnits - limit.minorUnits
        val word = PaceMath.word(level, if (over > 0) Money(over, limit.currency).formatted().removeSuffix(".00") else "")
        return WidgetPace(level, word, (daysIn * 1000L / period.days).toInt().coerceIn(0, 1000))
    }

    /** What a screen reader says for a pace bar: the exact amounts (never the short "₹28K"), the word, and how far through the period today is. */
    fun spoken(spent: Money, limit: Money, pace: WidgetPace?): String {
        val left = limit.minorUnits - spent.minorUnits.coerceAtLeast(0)
        val where = if (left >= 0) "${Money(left, limit.currency).formatted()} left of ${limit.formatted()}" else "${Money(-left, limit.currency).formatted()} over ${limit.formatted()}"
        return if (pace == null) where else "$where. ${pace.word}. Today is ${pace.todayPermille / 10} percent of the way through the period."
    }

    /**
     * The feed. [spentToday] and [month] are spending today and this calendar month; [perDay] what the budget leaves for each remaining day; [limit] and [budgetSpent] the overall limit and what
     * counts against it in its own period; [pace] from [pace]; [templates] the saved quick entries in the app's order; [monthStartDay] the day the budget's month starts on, null when it is not
     * monthly (see [WidgetSummary.figure]); [accent] the one chosen in the app.
     */
    fun of(
        allowed: Boolean, hide: Boolean, locked: Boolean,
        spentToday: Money, month: Money, perDay: Money?, limit: Money?, budgetSpent: Money, pace: WidgetPace?, templates: List<Template>,
        monthStartDay: Int? = null, accent: Accent = Appearances.ACCENTS.first(),
    ): WidgetFeed {
        val colours = WidgetFeed(
            false, false, "", "", "", "", "", -1, -1, "", emptyList(),
            accentLight = Appearances.primaryFor(accent, dark = false), accentDark = Appearances.primaryFor(accent, dark = true),
            onAccentLight = Appearances.onColor(Appearances.primaryFor(accent, dark = false)), onAccentDark = Appearances.onColor(Appearances.primaryFor(accent, dark = true)),
            overLight = Signals.over(false), overDark = Signals.over(true),
        )
        if (!allowed) return colours
        val canToggle = !hide && !locked
        fun real(text: String) = if (canToggle) text else AmountMask.mask(text)
        val budget = WidgetSummary.budget(limit, budgetSpent, pace).takeIf { canToggle }
        val buttons = templates.filter { it.amount != null }.take(MAX_BUTTONS).map { t ->
            val amount = t.amount!!.formatted()
            listOf(t.id, t.name, if (canToggle) amount else AmountMask.mask(amount)).joinToString("\t")
        }
        // masked, the words never say the limit is passed (what counts against it is not given then)
        val figure = WidgetSummary.figure(month, limit, if (canToggle) budgetSpent else Money.zero(month.currency), monthStartDay)
        val today = WidgetSummary.today(spentToday, perDay)
        val todayWhole = spentToday.formatted().wholeAmounts()
        return colours.copy(
            allowed = true, canToggle = canToggle,
            todaySpent = real(todayWhole), todaySpentMasked = AmountMask.mask(todayWhole),
            monthSpent = real(month.formatted().wholeAmounts()), monthSpentMasked = AmountMask.mask(month.formatted().wholeAmounts()),
            paceLevel = budget?.pace?.level?.name.orEmpty(),
            paceUsedPermille = budget?.permille ?: -1, paceTodayPermille = budget?.pace?.todayPermille ?: -1, paceSpoken = budget?.spoken.orEmpty(),
            buttons = buttons,
            figureCaption = figure.caption, figure = real(figure.amount), figureMasked = AmountMask.mask(figure.amount), figureOver = canToggle && figure.over, figureLimited = figure.limited,
            todayCaption = today.caption, todayLine = today.line?.let(::real).orEmpty(), todayLineMasked = today.line?.let(AmountMask::mask).orEmpty(),
            todayPermille = if (canToggle) today.bar?.permille ?: -1 else -1,
            hiddenBy = if (locked) "APP_LOCK" else if (hide) "HIDE_AMOUNTS" else "",
        )
    }
}
