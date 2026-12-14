import XCTest
import Shared
@testable import Expenses

/// What the app hands the Today widget (the widget itself, SwiftUI in iosApp/Widget, only draws it). Read back from the App Group's preferences.
final class WidgetDataTests: XCTestCase {
    private let host = CryptoServices()
    private var defaults: UserDefaults { UserDefaults(suiteName: "group.app.expenses.tracker.ios")! }

    override func tearDown() async throws {
        try await IosWidgetDebug.shared.setHideAmounts(host: host, on: false)
        try await IosWidgetDebug.shared.setWidgetsAllowed(host: host, on: true)
    }

    func testTodaysSpendingIsWrittenInFullOnlyWhileAmountsAreNotHiddenAndTheLockIsOff() async throws {
        _ = try await IosCapture.shared.addExpense(host: host, amountText: "250", note: "widget test", categoryName: nil)
        try await IosWidgetDebug.shared.setHideAmounts(host: host, on: false)
        try await IosWidgetDebug.shared.publishNow(host: host, lockEnabled: false)
        XCTAssertEqual(defaults.bool(forKey: "can_toggle"), true)
        // the simulator keeps earlier runs' entries: today's figure is at least this 250, in whole rupees since 0.20
        XCTAssertTrue(defaults.string(forKey: "today_spent")!.contains(where: { $0.isNumber }) && !defaults.string(forKey: "today_spent")!.contains("."), defaults.string(forKey: "today_spent") ?? "nil")
        XCTAssertFalse(defaults.string(forKey: "today_spent_masked")!.contains(where: { $0.isNumber }), "the masked text has no digit")

        // with the app lock on, or Hide amounts on, no figure is written at all: only the masked text, under both keys
        try await IosWidgetDebug.shared.publishNow(host: host, lockEnabled: true)
        XCTAssertEqual(defaults.bool(forKey: "can_toggle"), false)
        XCTAssertFalse(defaults.string(forKey: "today_spent")!.contains(where: { $0.isNumber }))
        try await IosWidgetDebug.shared.setHideAmounts(host: host, on: true)
        try await IosWidgetDebug.shared.publishNow(host: host, lockEnabled: false)
        XCTAssertEqual(defaults.bool(forKey: "can_toggle"), false)
        XCTAssertFalse(defaults.string(forKey: "today_spent")!.contains(where: { $0.isNumber }))
    }

    /// UI S8: "Allow widgets" off writes nothing from the ledger at all (no figure, masked or not, and no quick entry); the App lock leaves the pace out (a bar's length is a figure).
    func testAllowWidgetsOffWritesNothingAndTheLockWritesNoPace() async throws {
        _ = try await IosCapture.shared.addExpense(host: host, amountText: "250", note: "widget test", categoryName: nil)
        try await IosWidgetDebug.shared.setWidgetsAllowed(host: host, on: false)
        try await IosWidgetDebug.shared.publishNow(host: host, lockEnabled: false)
        XCTAssertEqual(defaults.object(forKey: "widgets_allowed") as? Bool, false)
        XCTAssertEqual(defaults.bool(forKey: "can_toggle"), false)
        for key in ["today_spent", "today_spent_masked", "today_line", "month_spent", "month_spent_masked", "figure", "figure_masked", "figure_caption", "today_caption", "pace_level", "pace_spoken"] {
            XCTAssertEqual(defaults.string(forKey: key), "", key)
        }
        XCTAssertEqual(defaults.stringArray(forKey: "quick_buttons") ?? [], [])
        XCTAssertEqual(defaults.integer(forKey: "pace_used_permille"), -1)
        XCTAssertEqual(defaults.bool(forKey: "figure_limited"), false, "not even whether there is a budget")

        try await IosWidgetDebug.shared.setWidgetsAllowed(host: host, on: true)
        try await IosWidgetDebug.shared.publishNow(host: host, lockEnabled: true)
        XCTAssertEqual(defaults.object(forKey: "widgets_allowed") as? Bool, true)
        XCTAssertEqual(defaults.integer(forKey: "pace_used_permille"), -1, "no pace while the lock is on")
        XCTAssertEqual(defaults.string(forKey: "pace_level"), "")
        XCTAssertFalse(defaults.string(forKey: "month_spent")!.contains(where: { $0.isNumber }))
        XCTAssertFalse(defaults.string(forKey: "figure")!.contains(where: { $0.isNumber }))
        XCTAssertEqual(defaults.string(forKey: "hidden_by"), "APP_LOCK", "the widget says the app is locked")
    }

    /// 0.20 (decisions 48, 50): the app writes its accent, the text colour on it and the red of over for the widgets to draw with, and the figure with its caption (no new read: the budget's
    /// period is the status's own). Without a budget the figure is what was spent this month.
    func testTheAppWritesItsColoursAndTheFigureWithItsCaption() async throws {
        _ = try await IosCapture.shared.addExpense(host: host, amountText: "250", note: "widget test", categoryName: nil)
        try await IosWidgetDebug.shared.publishNow(host: host, lockEnabled: false)
        for key in ["accent_light", "accent_dark", "on_accent_light", "on_accent_dark", "over_light", "over_dark"] { XCTAssertNotNil(defaults.object(forKey: key), key) }
        XCTAssertNotEqual(defaults.integer(forKey: "accent_light"), 0x6650A3, "not the old violet")
        XCTAssertEqual(defaults.integer(forKey: "over_light"), 0xB42318, "the over token")
        let caption = defaults.string(forKey: "figure_caption") ?? ""
        XCTAssertTrue(["Spent this month", "Left this month", "Left this cycle", "Over budget"].contains(caption), caption)
        XCTAssertTrue(defaults.string(forKey: "figure")!.contains(where: { $0.isNumber }), defaults.string(forKey: "figure") ?? "nil")
        XCTAssertFalse(defaults.string(forKey: "figure_masked")!.contains(where: { $0.isNumber }))
        XCTAssertTrue(["Today", "Spent today"].contains(defaults.string(forKey: "today_caption") ?? ""))
    }
}
