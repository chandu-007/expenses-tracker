import SwiftUI
import UIKit
import WidgetKit

/// UI S8: what the iPhone's widgets share. The app (Kotlin, `IosWidgetData` with `WidgetFeeds.of`) writes every value into the App Group's preferences;
/// the widgets only read and draw. Deployment target iOS 17.0: everything here is iOS 16 or earlier unless marked.
let widgetGroup = "group.app.expenses.tracker.ios"
let lastAddedKey = "last_added"
/// How long a widget tap can be taken back (it is only queued until the app runs).
let undoWindow: TimeInterval = 120

/// "Allow widgets" (the app's App lock screen). An app that has not run since the update has not written it yet: that counts as allowed, as in the app.
func widgetsAllowed(_ d: UserDefaults) -> Bool { (d.object(forKey: "widgets_allowed") as? Bool) ?? true }

struct QuickButton: Identifiable {
    let id: String
    let label: String
    let detail: String
}

/// The saved quick entries as the app wrote them ("id<TAB>name<TAB>amount", the amount already masked when anything hides the figures).
func quickButtons(_ d: UserDefaults) -> [QuickButton] {
    (d.stringArray(forKey: "quick_buttons") ?? []).compactMap { line -> QuickButton? in
        let p = line.components(separatedBy: "\t")
        return p.count >= 3 ? QuickButton(id: p[0], label: p[1], detail: p[2]) : nil
    }
}

/// "Added Chai" while the last widget tap can still be taken back, else nil.
func lastAdded(_ d: UserDefaults) -> String? {
    guard let l = d.string(forKey: lastAddedKey) else { return nil }
    let p = l.components(separatedBy: "\t")
    guard p.count >= 3, let at = TimeInterval(p[2]), Date().timeIntervalSince1970 - at / 1000 < undoWindow else { return nil }
    return "Added " + p[1]
}

/// The overall budget's bar as the app wrote it. Nil without a limit, or while Hide amounts or the App lock is on (the app then writes none).
struct PaceFeed {
    /// Share of the limit spent, 0 to 1000.
    let used: Int
    /// How far through the period today is, 0 to 1000: the marker.
    let today: Int
    /// ON_PACE, A_LITTLE_AHEAD, AHEAD, OVER or EARLY: OVER draws the bar red.
    let level: String
    /// The exact amounts and the pace word, for VoiceOver.
    let spoken: String

    static func load(_ d: UserDefaults) -> PaceFeed? {
        guard d.object(forKey: "pace_used_permille") != nil, d.object(forKey: "pace_today_permille") != nil else { return nil }
        let used = d.integer(forKey: "pace_used_permille")
        let today = d.integer(forKey: "pace_today_permille")
        guard used >= 0, today >= 0 else { return nil }
        return PaceFeed(used: min(used, 1000), today: min(today, 1000), level: d.string(forKey: "pace_level") ?? "", spoken: d.string(forKey: "pace_spoken") ?? "")
    }
}

/// A colour for light and dark (UIColor's dynamic provider, iOS 13).
private func adaptive(light: UIColor, dark: UIColor) -> Color {
    Color(UIColor { $0.userInterfaceStyle == .dark ? dark : light })
}

private func rgb(_ hex: Int) -> UIColor {
    UIColor(red: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255, blue: CGFloat(hex & 0xFF) / 255, alpha: 1)
}

/// 0.20 (decision 48): the colours the app wrote into the App Group with its figures: the accent chosen in Appearance, the text on it and the red of "over", for light and dark. Before the app has
/// published once the widget has no figure to colour; the "+" then takes the system's tint.
struct WidgetLook {
    let accent: Color
    let onAccent: Color
    let over: Color

    static func load(_ d: UserDefaults?) -> WidgetLook {
        func token(_ key: String, _ fallback: Color) -> Color {
            guard let d = d, d.object(forKey: key + "_light") != nil, d.object(forKey: key + "_dark") != nil else { return fallback }
            return adaptive(light: rgb(d.integer(forKey: key + "_light")), dark: rgb(d.integer(forKey: key + "_dark")))
        }
        return WidgetLook(accent: token("accent", .accentColor), onAccent: token("on_accent", .white), over: token("over", .red))
    }
}

/// The bar under a figure (board Widgets): the share of the limit spent in the app's accent (red past the limit), with a 2 pt marker where today is in the period. Nil [pace] (the figures hidden):
/// the track alone, no length. VoiceOver reads the exact amounts ([PaceFeed.spoken]) once.
struct PaceBar: View {
    let pace: PaceFeed?
    let look: WidgetLook
    var height: CGFloat = 8
    @Environment(\.widgetRenderingMode) private var mode

    var body: some View {
        GeometryReader { g in
            let w = g.size.width
            ZStack(alignment: .leading) {
                Capsule().fill(.quaternary).frame(height: height)
                if let pace = pace {
                    Capsule().fill(barColor(pace)).frame(width: max(height, w * CGFloat(pace.used) / 1000), height: height).widgetAccentable()
                    Rectangle().fill(.primary).frame(width: 2, height: height + 6).offset(x: min(max(0, w * CGFloat(pace.today) / 1000 - 1), max(0, w - 2)))
                }
            }
            .frame(width: w, height: height + 6, alignment: .leading)
        }
        .frame(height: height + 6)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(pace?.spoken ?? ""))
        .accessibilityHidden(pace == nil)
    }

    private func barColor(_ pace: PaceFeed) -> Color {
        guard mode == .fullColor else { return .primary }
        return pace.level == "OVER" ? look.over : look.accent
    }
}

/// The share of today's a-day figure spent (Today widget): the accent, never red (today's share is not a limit).
struct ShareBar: View {
    let permille: Int
    let look: WidgetLook
    @Environment(\.widgetRenderingMode) private var mode

    var body: some View {
        GeometryReader { g in
            ZStack(alignment: .leading) {
                Capsule().fill(.quaternary).frame(height: 6)
                Capsule().fill(mode == .fullColor ? look.accent : Color.primary).frame(width: max(6, g.size.width * CGFloat(min(permille, 1000)) / 1000), height: 6).widgetAccentable()
            }
        }
        .frame(height: 6)
        .accessibilityHidden(true)
    }
}

/// The "+" (board Widgets): the app's accent as a square with rounded corners and the text colour on it in full colour; in the tinted and clear looks a faint square in the system's tint.
struct AddSquare: View {
    let look: WidgetLook
    var size: CGFloat = 44
    @Environment(\.widgetRenderingMode) private var mode

    var body: some View {
        Image(systemName: "plus").font(.system(size: size * 0.42, weight: .semibold))
            .foregroundStyle(mode == .fullColor ? look.onAccent : Color.primary)
            .frame(width: size, height: size)
            .background(RoundedRectangle(cornerRadius: size * 0.32, style: .continuous).fill(mode == .fullColor ? look.accent : Color.primary.opacity(0.18)))
            .widgetAccentable()
            .accessibilityLabel("Add an expense")
    }
}

/// A figure: the amount (accented in the tinted look; red past the limit), or, when it is masked, what VoiceOver should say instead of "rupee bullet bullet".
struct Figure: View {
    let text: String
    let masked: Bool
    var font: Font = .system(size: 28, weight: .semibold, design: .rounded)
    var color: Color? = nil

    var body: some View {
        Text(text).font(font).lineLimit(1).minimumScaleFactor(0.6).foregroundStyle(color ?? .primary).widgetAccentable()
            .accessibilityLabel(masked ? Text("Amount hidden") : Text(text))
    }
}

/// Why the figures are hidden (decision 47), after a lock, in the secondary colour: "Amounts hidden while the app is locked", "Amounts hidden".
struct HiddenLine: View {
    let text: String

    var body: some View {
        Label(text, systemImage: "lock").font(.caption).foregroundStyle(.secondary).lineLimit(2)
    }
}

/// The words of [HiddenLine] for what the app wrote ("hidden_by"); the widget's own eye says "Amounts hidden".
func hiddenWords(_ hiddenBy: String) -> String { hiddenBy == "APP_LOCK" ? "Amounts hidden while the app is locked" : "Amounts hidden" }

/// What every widget shows while "Allow widgets" is off in the app: nothing from the ledger, only where to turn it back on.
struct WidgetsOffNote: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text("Widgets are off").font(.headline)
            Text("Turn them on in Expenses: More, App lock.").font(.caption2).foregroundStyle(.secondary).lineLimit(3)
        }
    }
}

/// One quick entry as a button (board Widgets: "+ Chai ₹20" in a pill): a tap queues it (see `QuickAddIntent`).
struct QuickChip: View {
    let button: QuickButton
    var showDetail = true

    var body: some View {
        Button(intent: QuickAddIntent(templateId: button.id, label: button.label)) {
            HStack(spacing: 4) {
                Text("+ " + button.label).font(.footnote.weight(.semibold)).lineLimit(1)
                if showDetail { Text(button.detail).font(.footnote.weight(.semibold)).lineLimit(1) }
            }
            .padding(.horizontal, 12).padding(.vertical, 9)
            .background(Capsule().fill(.fill.quaternary))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(showDetail && !button.detail.contains("•") ? "Add \(button.label), \(button.detail)" : "Add \(button.label)")
    }
}
