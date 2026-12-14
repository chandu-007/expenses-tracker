import AppIntents
import SwiftUI
import WidgetKit

/// The Quick add widget: this month's spending, "+ Add", and the saved quick entries as one-tap buttons, like Android's widget. A widget cannot reach the app's
/// database, so a tap only queues the entry in the App Group's preferences; the app records it (stamped with the time of the tap) the next time it runs, which
/// the widget says. Undo takes the tap back while it is still queued.
/// 0.20 (board Widgets, "Month and quick add · 4 x 2", decisions 43, 47, 48): one figure ("Left this month" with a monthly limit, "₹2,140 over" in red past it, "Spent this month"
/// without one), the bar with today's tick (no length while hidden), three quick entries ("+ Chai ₹20") and the "+"; hidden or locked, "₹••••", the empty bar and why.
/// "Allow widgets" off: nothing from the ledger, and a tap that was already on the screen is refused.
private let queueKey = "quick_adds"

struct QuickEntryState: TimelineEntry {
    let date: Date
    let allowed: Bool
    let caption: String
    let figure: String?
    let over: Bool
    let limited: Bool
    let canToggle: Bool
    let revealed: Bool
    let hiddenBy: String
    let buttons: [QuickButton]
    let lastText: String?
    let pace: PaceFeed?
    let look: WidgetLook

    static func empty(figure: String? = nil) -> QuickEntryState {
        QuickEntryState(date: Date(), allowed: true, caption: "Spent this month", figure: figure, over: false, limited: false, canToggle: false, revealed: false, hiddenBy: "", buttons: [], lastText: nil, pace: nil, look: .load(nil))
    }
}

private func loadQuick() -> QuickEntryState {
    guard let d = UserDefaults(suiteName: widgetGroup), d.string(forKey: "published_at") != nil else { return .empty() }
    let allowed = widgetsAllowed(d)
    let can = allowed && d.bool(forKey: "can_toggle")
    let shown = can && d.bool(forKey: "widget_revealed")
    return QuickEntryState(
        date: Date(), allowed: allowed, caption: d.string(forKey: "figure_caption").flatMap { $0.isEmpty ? nil : $0 } ?? "Spent this month",
        figure: !allowed ? nil : shown ? d.string(forKey: "figure") : d.string(forKey: "figure_masked"), over: shown && d.bool(forKey: "figure_over"), limited: allowed && d.bool(forKey: "figure_limited"),
        canToggle: can, revealed: shown, hiddenBy: d.string(forKey: "hidden_by") ?? "",
        buttons: allowed ? quickButtons(d) : [], lastText: allowed ? lastAdded(d) : nil, pace: shown ? PaceFeed.load(d) : nil, look: .load(d))
}

/// A tap on a quick entry: queued with the time of the tap, and remembered for Undo. Refused while widgets are not allowed.
struct QuickAddIntent: AppIntent {
    static var title: LocalizedStringResource = "Add a quick entry"
    @Parameter(title: "Entry") var templateId: String
    @Parameter(title: "Name") var label: String

    init() {}
    init(templateId: String, label: String) { self.templateId = templateId; self.label = label }

    func perform() async throws -> some IntentResult {
        guard let d = UserDefaults(suiteName: widgetGroup), widgetsAllowed(d) else { return .result() }
        let at = Int64(Date().timeIntervalSince1970 * 1000)
        var queue = d.stringArray(forKey: queueKey) ?? []
        let uuid = UUID().uuidString
        queue.append("\(uuid)\t\(templateId)\t\(at)")
        d.set(Array(queue.suffix(50)), forKey: queueKey)
        d.set("\(uuid)\t\(label)\t\(at)", forKey: lastAddedKey)
        WidgetCenter.shared.reloadAllTimelines()
        return .result()
    }
}

/// Takes the last tap back, but only while the app has not yet recorded it.
struct UndoQuickAddIntent: AppIntent {
    static var title: LocalizedStringResource = "Undo the last quick entry"
    func perform() async throws -> some IntentResult {
        guard let d = UserDefaults(suiteName: widgetGroup), let l = d.string(forKey: lastAddedKey) else { return .result() }
        let p = l.components(separatedBy: "\t")
        if p.count >= 3 {
            var queue = d.stringArray(forKey: queueKey) ?? []
            // the queued string starts with this tap's uuid (p[0]) and ends with its time (p[2])
            if let i = queue.lastIndex(where: { $0.hasPrefix(p[0] + "\t") && $0.hasSuffix("\t" + p[2]) }) { queue.remove(at: i) }
            if queue.isEmpty { d.removeObject(forKey: queueKey) } else { d.set(queue, forKey: queueKey) }
        }
        d.removeObject(forKey: lastAddedKey)
        WidgetCenter.shared.reloadAllTimelines()
        return .result()
    }
}

struct QuickProvider: TimelineProvider {
    func placeholder(in context: Context) -> QuickEntryState { .empty(figure: "₹••••") }
    func getSnapshot(in context: Context, completion: @escaping (QuickEntryState) -> Void) { completion(loadQuick()) }
    func getTimeline(in context: Context, completion: @escaping (Timeline<QuickEntryState>) -> Void) {
        let entry = loadQuick()
        // the "Added · Undo" line goes away by itself once its two minutes are over
        let next = entry.lastText == nil ? Date().addingTimeInterval(30 * 60) : Date().addingTimeInterval(undoWindow + 5)
        completion(Timeline(entries: [entry], policy: .after(next)))
    }
}

struct QuickAddView: View {
    let entry: QuickEntryState

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(entry.caption).font(.footnote).foregroundStyle(.secondary).lineLimit(1)
                    if entry.allowed {
                        Figure(text: entry.figure ?? "Open the app", masked: entry.figure != nil && !entry.revealed, font: .system(size: 30, weight: .semibold, design: .rounded), color: entry.over ? entry.look.over : nil)
                    } else {
                        Text("Widgets are off").font(.headline)
                    }
                }
                Spacer()
                if entry.canToggle {
                    Button(intent: ToggleAmountsIntent()) { Image(systemName: entry.revealed ? "eye.slash" : "eye").font(.footnote).frame(width: 44, height: 44) }
                        .buttonStyle(.plain).foregroundStyle(.secondary)
                        .accessibilityLabel(entry.revealed ? "Hide the amounts" : "Show the amounts")
                }
                Link(destination: URL(string: "expenses://add")!) { AddSquare(look: entry.look, size: 48) }
            }
            // the bar of a monthly limit: with no length while the figures are hidden (REDESIGN rule 6)
            if entry.limited { PaceBar(pace: entry.pace, look: entry.look) }
            if entry.allowed && !entry.revealed && entry.figure != nil {
                HiddenLine(text: entry.canToggle ? "Amounts hidden" : hiddenWords(entry.hiddenBy))
            }
            if let last = entry.lastText {
                HStack {
                    Text(last + ". Counts when you open Expenses.").font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                    Spacer()
                    Button(intent: UndoQuickAddIntent()) { Text("Undo").font(.caption2.bold()) }.buttonStyle(.plain)
                }
            }
            if !entry.allowed {
                Text("Turn them on in Expenses: More, App lock.").font(.caption2).foregroundStyle(.secondary)
            } else if entry.buttons.isEmpty {
                Text("Save a quick entry in Expenses (add an expense and tick Save as a quick entry) and it shows here.").font(.caption2).foregroundStyle(.secondary)
            } else {
                HStack(spacing: 8) {
                    ForEach(entry.buttons.prefix(3)) { b in QuickChip(button: b, showDetail: entry.revealed) }
                }
            }
            Spacer(minLength: 0)
        }
        .containerBackground(.background, for: .widget)
    }
}

struct QuickAddWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "ExpensesQuickAdd", provider: QuickProvider()) { QuickAddView(entry: $0) }
            .configurationDisplayName("Quick add")
            .description("One-tap buttons for your saved quick entries, and what is left of this month's budget (or what you spent). A tapped entry is recorded the next time Expenses runs. Amounts stay hidden until you tap the eye, and always while Hide amounts or the app lock is on.")
            .supportedFamilies([.systemMedium])
    }
}
