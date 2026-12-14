import SwiftUI
import WidgetKit

/// UI S8 (backlog N-10): the Lock Screen widgets (also on the Always-On display and in StandBy where iOS puts them): round, rectangular and the one line above the clock.
/// 0.20 (board Widgets, decision 49): the round one is the Add control ("+" over "Add"), the rectangular one the one-line figure ("Left this month ₹25,695"), the inline one unchanged.
///
/// Privacy, in three layers:
/// 1. What the app writes (`WidgetFeeds.of`): nothing at all while "Allow widgets" is off; only masked text and no pace while Hide amounts or the App lock is on.
/// 2. The same eye as the Home Screen widgets (`widget_revealed`, off until the person taps it): masked, these widgets show no figure, no bar and no quick entry, only
///    "Expenses" and Add, so nothing personal is on the Lock Screen by default.
/// 3. Every figure, bar and per-day line is `.privacySensitive()`: iOS redacts it while the iPhone is locked, so even a shown figure appears only after Face ID or the passcode.
///    (Whether a placed widget is redacted depends on the person's settings; it must be checked on a device: the simulator does not show the locked state reliably.)
/// The Lock Screen draws in one tint (`vibrant`): no colour is used here.
struct LockEntry: TimelineEntry {
    let date: Date
    let allowed: Bool
    let shown: Bool
    let canToggle: Bool
    let today: String?
    let caption: String
    let figure: String?
}

private func loadLock() -> LockEntry {
    guard let d = UserDefaults(suiteName: widgetGroup), d.string(forKey: "published_at") != nil else {
        return LockEntry(date: Date(), allowed: true, shown: false, canToggle: false, today: nil, caption: "", figure: nil)
    }
    let allowed = widgetsAllowed(d)
    let can = allowed && d.bool(forKey: "can_toggle")
    let shown = can && d.bool(forKey: "widget_revealed")
    return LockEntry(
        date: Date(), allowed: allowed, shown: shown, canToggle: can, today: shown ? d.string(forKey: "today_spent") : nil,
        caption: d.string(forKey: "figure_caption") ?? "", figure: shown ? d.string(forKey: "figure") : nil)
}

struct LockProvider: TimelineProvider {
    func placeholder(in context: Context) -> LockEntry { LockEntry(date: Date(), allowed: true, shown: false, canToggle: false, today: nil, caption: "", figure: nil) }
    func getSnapshot(in context: Context, completion: @escaping (LockEntry) -> Void) { completion(loadLock()) }
    func getTimeline(in context: Context, completion: @escaping (Timeline<LockEntry>) -> Void) {
        // the app asks for a redraw whenever its data changes; a new day is covered by asking again later
        completion(Timeline(entries: [loadLock()], policy: .after(Date().addingTimeInterval(30 * 60))))
    }
}

struct LockView: View {
    let entry: LockEntry
    @Environment(\.widgetFamily) private var family

    var body: some View {
        content.widgetURL(URL(string: "expenses://add"))
    }

    @ViewBuilder
    private var content: some View {
        switch family {
        case .accessoryCircular: circular
        case .accessoryInline: inline
        default: rectangular
        }
    }

    /// The round Add control (board Widgets): "+" over "Add" on the system's round background; the whole widget opens a new expense, whatever hides the figures.
    private var circular: some View {
        ZStack {
            AccessoryWidgetBackground()
            VStack(spacing: 0) {
                Image(systemName: "plus").font(.title3.weight(.semibold))
                Text("Add").font(.caption2.weight(.semibold))
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Add an expense")
        .containerBackground(for: .widget) { Color.clear }
    }

    /// One line above the clock: "₹1,240.00 today", or "Add expense".
    @ViewBuilder
    private var inline: some View {
        if entry.shown, let today = entry.today {
            Text("\(today) today").privacySensitive()
                .containerBackground(for: .widget) { Color.clear }
        } else {
            Label("Add expense", systemImage: "plus")
                .containerBackground(for: .widget) { Color.clear }
        }
    }

    /// The one-line figure (board Widgets): "Left this month" over "₹25,695" (or "Spent this month"), hidden while the iPhone is locked; masked: the app's name, Add, and the eye when the
    /// figures may be shown.
    @ViewBuilder
    private var rectangular: some View {
        VStack(alignment: .leading, spacing: 2) {
            if entry.shown, let figure = entry.figure, !figure.isEmpty {
                Text(entry.caption).font(.caption2.weight(.semibold)).foregroundStyle(.secondary).lineLimit(1)
                Text(figure).font(.title3.bold()).lineLimit(1).minimumScaleFactor(0.6).widgetAccentable().privacySensitive()
            } else {
                HStack {
                    Label("Expenses", systemImage: "plus.circle").font(.headline)
                    Spacer(minLength: 0)
                    if entry.canToggle {
                        Button(intent: ToggleAmountsIntent()) { Image(systemName: "eye") }.buttonStyle(.plain).accessibilityLabel("Show the amounts")
                    }
                }
                Text(entry.allowed ? "Tap to add an expense" : "Widgets are off in Expenses").font(.caption2).foregroundStyle(.secondary).lineLimit(2)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .containerBackground(for: .widget) { Color.clear }
    }
}

struct LockScreenWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "ExpensesLockScreen", provider: LockProvider()) { LockView(entry: $0) }
            .configurationDisplayName("Expenses")
            .description("Add an expense from the Lock Screen. What is left of this month's budget (or what you spent) appears only after you tap the eye on an Expenses widget, never while Hide amounts or the app lock is on, and is hidden while the iPhone is locked.")
            .supportedFamilies([.accessoryCircular, .accessoryRectangular, .accessoryInline])
    }
}
