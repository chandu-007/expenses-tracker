import AppIntents
import SwiftUI
import WidgetKit

/// The Today widget: what was spent today and what the budget leaves for each remaining day, as on Android. The app writes the strings (Kotlin,
/// IosWidgetData) into the App Group's preferences whenever its data changes; a widget cannot open the app's database.
/// 0.20 (board Widgets, "Today · 2 x 2", decision 46): shown, "Today", the figure, "of ₹3,031 a day" and the bar of that share with a budget ("Spent today" and no bar
/// without one), the "+" at the bottom end; masked, it says so and keeps the first quick entry as a button, so it is never an empty card. "Allow widgets" off: nothing
/// from the ledger.
struct TodayEntry: TimelineEntry {
    let date: Date
    let allowed: Bool
    let caption: String
    let spent: String?
    let line: String?
    let permille: Int
    let canToggle: Bool
    let revealed: Bool
    let hiddenBy: String
    let chip: QuickButton?
    let lastText: String?
    let look: WidgetLook

    static func empty(spent: String? = nil) -> TodayEntry {
        TodayEntry(date: Date(), allowed: true, caption: "Spent today", spent: spent, line: nil, permille: -1, canToggle: false, revealed: false, hiddenBy: "", chip: nil, lastText: nil, look: .load(nil))
    }
}

private func load() -> TodayEntry {
    guard let d = UserDefaults(suiteName: widgetGroup), d.string(forKey: "published_at") != nil else { return .empty() }
    let allowed = widgetsAllowed(d)
    let can = allowed && d.bool(forKey: "can_toggle")
    let shown = can && d.bool(forKey: "widget_revealed")
    // Hide amounts or the app lock on: the app wrote only masked text, and both keys hold it.
    let spent = shown ? d.string(forKey: "today_spent") : d.string(forKey: "today_spent_masked")
    let line = shown ? d.string(forKey: "today_line") : nil
    return TodayEntry(
        date: Date(), allowed: allowed, caption: d.string(forKey: "today_caption").flatMap { $0.isEmpty ? nil : $0 } ?? "Spent today", spent: allowed ? spent : nil,
        line: (line?.isEmpty ?? true) ? nil : line, permille: shown ? d.integer(forKey: "today_permille") : -1, canToggle: can, revealed: shown, hiddenBy: d.string(forKey: "hidden_by") ?? "",
        chip: allowed && !shown ? quickButtons(d).first : nil, lastText: allowed ? lastAdded(d) : nil, look: .load(d))
}

/// The eye: flips whether the figures are shown, for every copy of every widget (Today, Quick add and the Lock Screen ones). Nothing while widgets are not allowed.
struct ToggleAmountsIntent: AppIntent {
    static var title: LocalizedStringResource = "Show or hide the amounts"
    func perform() async throws -> some IntentResult {
        guard let d = UserDefaults(suiteName: widgetGroup), widgetsAllowed(d) else { return .result() }
        d.set(!d.bool(forKey: "widget_revealed"), forKey: "widget_revealed")
        WidgetCenter.shared.reloadAllTimelines()
        return .result()
    }
}

struct TodayProvider: TimelineProvider {
    func placeholder(in context: Context) -> TodayEntry { .empty(spent: "₹••••") }
    func getSnapshot(in context: Context, completion: @escaping (TodayEntry) -> Void) { completion(load()) }
    func getTimeline(in context: Context, completion: @escaping (Timeline<TodayEntry>) -> Void) {
        // the app asks for a redraw whenever its data changes; the clock moving on (a new day) is covered by asking again later, and the "Added" line goes by itself
        let entry = load()
        let next = entry.lastText == nil ? Date().addingTimeInterval(30 * 60) : Date().addingTimeInterval(undoWindow + 5)
        completion(Timeline(entries: [entry], policy: .after(next)))
    }
}

struct TodayView: View {
    let entry: TodayEntry

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack {
                Text(entry.caption).font(.footnote).foregroundStyle(.secondary)
                Spacer()
                if entry.canToggle {
                    Button(intent: ToggleAmountsIntent()) { Image(systemName: entry.revealed ? "eye.slash" : "eye").font(.caption) }
                        .buttonStyle(.plain).foregroundStyle(.secondary)
                        .accessibilityLabel(entry.revealed ? "Hide the amounts" : "Show the amounts")
                }
            }
            if !entry.allowed {
                WidgetsOffNote()
            } else {
                Figure(text: entry.spent ?? "Open the app", masked: entry.spent != nil && !entry.revealed)
                if entry.revealed {
                    if let line = entry.line { Text(line).font(.caption).foregroundStyle(.secondary).lineLimit(1) }
                    if entry.line != nil, entry.permille >= 0 { ShareBar(permille: entry.permille, look: entry.look).padding(.top, 8) }
                } else if entry.spent != nil {
                    HiddenLine(text: entry.canToggle ? "Amounts hidden" : hiddenWords(entry.hiddenBy)).padding(.top, 2)
                }
            }
            Spacer(minLength: 0)
            if let last = entry.lastText {
                HStack(spacing: 4) {
                    Text(last).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                    Spacer(minLength: 0)
                    Button(intent: UndoQuickAddIntent()) { Text("Undo").font(.caption2.bold()) }.buttonStyle(.plain)
                }
            } else {
                HStack(spacing: 6) {
                    if let chip = entry.chip { QuickChip(button: chip, showDetail: false) }
                    Spacer(minLength: 0)
                    Link(destination: URL(string: "expenses://add")!) { AddSquare(look: entry.look) }
                }
            }
        }
        .containerBackground(.background, for: .widget)
    }
}

struct TodayWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "ExpensesToday", provider: TodayProvider()) { TodayView(entry: $0) }
            .configurationDisplayName("Spent today")
            .description("What you spent today against what the budget leaves for each day. Amounts stay hidden until you tap the eye, and always while Hide amounts or the app lock is on.")
            .supportedFamilies([.systemSmall])
    }
}

/// The widgets of the extension. The Control Center control needs iOS 18: on iOS 17 the bundle without it is offered (SE-0360: the two branches may differ).
@main
struct ExpensesWidgets: WidgetBundle {
    var body: some Widget {
        if #available(iOSApplicationExtension 18.0, *) {
            return withControl
        } else {
            return withoutControl
        }
    }

    @WidgetBundleBuilder
    private var withoutControl: some Widget {
        TodayWidget()
        QuickAddWidget()
        LockScreenWidget()
    }

    @available(iOSApplicationExtension 18.0, *)
    @WidgetBundleBuilder
    private var withControl: some Widget {
        TodayWidget()
        QuickAddWidget()
        LockScreenWidget()
        AddExpenseControl()
    }
}
