# Redesign: calm and clear (design spec for releases 0.17 to 0.20)

The target look for every screen of the app. Design only: nothing in the code was changed when this was written (25 Nov 2026, against `main` at 0b3e357c).

## Where the designs are

| What | Where | Use it for |
|---|---|---|
| This spec | `docs/REDESIGN.md` | What changes on each screen, what to keep, the order of work |
| Screen sources (37 boards) | `docs/redesign/screens/*.dc.html` | Exact values: every colour, size, radius, gap and string is in the inline `style="…"` and the text. Data for a board (rows, amounts) is in the `renderVals()` script at the bottom of each file. |
| Board index | `docs/redesign/screens/canvas.json` | Board titles, which canvas page each belongs to, board size |
| Pictures of every board | `../expenses_builds/redesign_final/png/01_Main.png` … `37_System.png` (outside the repository, like the other design shots) | What it should look like |
| All boards in one file | `../expenses_builds/redesign_final/Expenses_redesign.pdf` | Overview |

Board file → screen: `Main` Home, `Add` Add form, `Entry` Entry detail, `Review` To review, `Activity` Search tab, `Filters` Search filters, `Reports`, `Budget`, `More`, `Appearance`, `Notifications`, `Privacy` (Privacy + Verify merged), `Data` Your data, `HomeLayout` Customise home, `Locked` App lock, `CaptureSettings` Capture from texts, `Setup` Guided setup, `Checkup` Why isn't capture working?, `Bills`, `Categorise` Fill in missing categories, `Accounts`, `Categories`, `Recurring` Repeating, `Subscriptions`, `Calendar`, `Goals`, `Trip` Trip summary, `Loans` Lent and borrowed, `Earlier` Bring in earlier spending, `Transfers` Transfer candidates, `Welcome` First run, `LargeText` Home at 360 dp and 200% text, `HomeDark`, `HomeHidden`, `HomeOver` (over budget), `Widgets`, `System` Tokens and components. `HomeDark`, `HomeHidden` and `HomeOver` draw `Main` with a prop (`dark`, `hide`, `state="over"`).

The boards are web mock-ups (px ≈ dp). Build them in Compose with the app's own components, tokens and tags; do not copy the HTML structure.

## Decisions (taken 25 Nov 2026)

| # | Question | Decision |
|---|---|---|
| D1 | Sign on expenses | Expenses unsigned (₹1,240); income `+₹` in the accent; the existing "Show spending in red" switch adds the minus sign and red. Adopted on the designer's recommendation (owner: no preference). |
| D2 | Loan on the Add form | Removed from the type switch (Expense, Income, Transfer stay). "I gave / I got" moves into the Details sheet. Adopted on recommendation. |
| D3 | Privacy and Verify | Merged into one screen, "Privacy". Both More rows become one ("Privacy and verify it yourself"). Adopted on recommendation. |
| D4 | First run | The ₹0 month card and "Set a budget" are no longer drawn above Welcome (answers question 12 of `docs/HOME_OPTIONS.md`). Adopted on recommendation. |
| D5 | Fonts | Bundle Inter (400, 500, 600, 700) and Space Grotesk (500, 600, 700), SIL Open Font License, in shared resources for Android and iPhone. Owner: yes. |
| D6 | Bottom bar | Home · Activity · Add · Reports · More. Only the label of the Search tab changes; keys, tags and the two-pane behaviour stay. |

## 1. Rules that hold everywhere

1. **One accent, two signal colours.** Accent teal `#0E6B5C` (dark theme `#4CC2A6`); amber `#A34A06` (dark `#F2A65A`) for "watch" and bills due; red `#B42318` (dark `#F28B82`) only for over a limit. Ground `#F5F5F2`, surface `#FFFFFF`, ink `#17191B`, muted text `#5C6166`; dark ground `#0F1112`, surface `#181B1D`. No gradients, no multi-colour section tiles. The "From your wallpaper" accent stays as a choice in Appearance; teal is the default.
2. **Type.** Inter for text; Space Grotesk only for headline figures and screen titles. Headline figures stop growing at 54 sp at large text (the Slice 112 rule).
3. **Money.** Whole rupees with lakh grouping on headline figures and tiles (₹1,82,828); exact amounts where they already show paise (rows, day totals, entry, Search, edit fields), as `WholeAmounts` does today. Signs per D1.
4. **Targets and text.** 48 dp minimum touch target (44 pt on iPhone). At 150% text and up: rows put the amount under the title, nudge buttons go under the words, the account tiles become one "Accounts" row, the bottom bar shows a label only on the selected tab (board `LargeText`). Nothing clipped at 360 dp and 200%.
5. **Copy.** One short line per idea. Explanations sit behind a "How?" link or the screen's footer, not in cards.
6. **Hide amounts.** Every figure becomes `₹••••` and every bar loses its length (board `HomeHidden`, widgets too), as decided in Slice 112.
7. **Statuses.** Every budget-like bar uses the same three states and words: *On pace* / *Well under* (accent), *A little ahead* (amber), *Over by ₹X* (red). The tick on a bar always means "today".
8. **Shapes.** Keep `Tokens.kt` (`Space`, `Radius`, `Elevation`, `Sheet`); the boards use radius 12 (tiles), 14 (inputs, keys), 16–20 (rows, cards), 24 (hero cards), pill for chips. Map them onto the existing radius steps rather than adding new ones.

## 2. Daily loop

| # | Place (code) | Final design | Keep |
|---|---|---|---|
| 1 | **Home** (`Screens.kt` EntryListScreen, `HomeMoney`, `NudgeCard`, `TripCards`, `HomeAccounts`) | One white hero card: *Left to spend*, pace bar with today's tick, "▼ ₹492 less than October by today", the two labelled a-day figures side by side (budget / balances). Trip line with a bar. ONE nudge card in amber with Open and ×; "Also waiting: To review (2) · No category (4)" as links with counts. Three account tiles; the capture heartbeat line; quick-entry chips; entries by day with day totals. No graph. | Nudge order and snooze (`HomeNudges`), Customise-home order, tags `home_top`, `month_spend`, `budget_summary`, `home_trip_card`, `add`, `balance_chip_*`. |
| 2 | **Add** (`EntryForm.kt`, `SmartEntryField`) | Type switch (Expense, Income, Transfer), amount with live sum ("450 + 120" above "₹570"), one note field that is also the smart line, all 8 categories in a 4×2 grid (no sideways scroll), one chip row: account, date, trip, **Details** (tags, split, receipt, other currency, expect it back, I gave / I got), keypad with ⌫ and operators, a save button that names what it saves ("Add ₹570 · Food"). | Amount focus at once; keypad maths; quick-entry saving; tag `add` and the form's tags. |
| 3 | **Entry detail** (`EntryDetail.kt`) | Big figure; every field a row you tap to change (no Edit mode); a line with this merchant's total for the year; Split, Refund, Duplicate, Edit history as a quiet list; Delete alone at the bottom in red. | Receipts and files, history, refund. |
| 4 | **To review** (`CaptureScreens.kt`, `ReviewParts`) | Headline "2 entries to check · ₹1,439 out"; one compact card per text with category and account chips and a one-line reason ("Matched 14 earlier Zomato entries"); Skip / Add; sticky "Add all 2 · ₹1,439"; an "All caught up" end state. | Swipe right/left, same-shop and same-payment prompts, undo until you leave. |
| 5 | **Activity** (`SearchScreen.kt`) | Search field and Filters button with a count badge, quick chips (month, account, kind, trip), an out / in / count summary line, entries by day with totals. Saved and recent searches when the field is focused. | Two-pane on folds, bulk select (`Bulk.kt`). |
| 6 | **Filters** (`SearchFilters.kt`) | One sheet: Dates, Kind, Account, Category, Tag as chip rows, Amount from/to, "Save this search", a button that says how many entries it will show. | Press-and-hold to remove a filter chip. |
| 7 | **Reports** (`ReportsScreen.kt`, `ReportCharts.kt`) | Month stepper with "so far · day 23 of 30"; summary card (Spent, the vs-last-month chip, Income, Saved %); 6-month bars you can tap (the open month dashed); *Where it went* as one 100% bar plus a list, with Category / Merchant / Account / Tag as one switch. No back arrow on a tab. | Slice 128 rules (partial month out of the average, spoken amounts, 200% rows). |
| 8 | **Budget** (`BudgetScreen.kt`) | Back arrow; hero with left / spent / pace tick; two tiles (a-day, held for bills); category limits sorted by attention with status chips; "19 categories have no limit · Set a limit". | Period settings and carry-over under the pencil. |

## 3. More and settings

| # | Place (code) | Final design |
|---|---|---|
| 1 | **More** (`MoreMenu.kt`, sections built in `Screens.kt` around lines 345–393) | Search box, two waiting cards with big counts, the backup reminder as one slim row, then six short groups with one neutral icon style: *Plan and track* (Budget, Bills, Repeating, Subscriptions, Goals, Travel mode, Calendar, Lent and borrowed), *Your ledger* (Accounts, Categories, Earlier spending, Transfer candidates), *Capture* (Capture from texts, Why isn't capture working?, Notifications), *Make it yours* (Appearance, Customise home, Currency), *Privacy and data* (Hide amounts switch, App lock, Privacy and verify it yourself, Your data), *Help* (Tour, Feedback). "Set up reading bank texts" moves inside Capture from texts; "Fill in missing categories" is reached from its waiting card. Keep every row tag. |
| 2 | **Appearance** (`AppearanceScreen.kt`) | Live preview card on top; Theme, List spacing and Motion as segmented switches with a one-line hint; accent swatches (Teal default, Indigo, Plum, Ochre, From wallpaper); True black, Haptics and Spending in red as switches; "Show tips again". |
| 3 | **Notifications** (`NotificationSettingsScreen.kt`) | "Pause suggestions" first, with A week / A month / Until I turn it back on, and the line that bills, card dues and budget alerts still come through; then one list of switches with the timing under each; test notification at the bottom. Keep `pause_nudges_*` and `milestones_switch`. |
| 4 | **Privacy** (`HealthScreens.kt` PrivacyScreen + `VerifyScreen.kt`, D3) | "Nothing leaves this phone."; *Asks for, and why* (with on/off); *Never asks for* as a grid of ticks; the airplane-mode test as 3 steps; the OTP warning in amber. The permission list stays read from the installed app. |
| 5 | **Your data** (`DataScreen.kt`) | Backup status card with a Due / Safe chip, Back up now, weekly backup switch; *Open in a spreadsheet* (Excel, CSV, FY summary); *Bring back* (Restore, Test, Import). |
| 6 | **Customise home** (`HomeLayoutScreen.kt`, `HomeSection`) | The 4 movable blocks between two locked rows (Month summary on top, Entries last), each with a drag handle, ▲/▼ buttons (TalkBack, switch access) and a show switch; Reset. |
| 7 | **App lock** (`LockScreens.kt`) | Lock screen: one icon, "RupeeLog is locked", Unlock, "Use phone PIN instead"; widgets show no figures while locked. |
| 8 | **Currency**, **Guide / tour** | Same layout and flow, new styles. |

## 4. Capture and bills

| # | Place (code) | Final design |
|---|---|---|
| 1 | **Capture from texts** (`CaptureScreens.kt`, `TrustedSendersEditor`, `SkippedSenders`, `LearnedPayees`) | Main switch with live status; three counters (found, to review, skipped); the promise line; *Your banks* with the account each maps to and a "Choose account" warning; links to skipped senders, learned payees, check-up and setup. |
| 2 | **Guided setup** (`GuidedSetup.kt`) | 4 steps with a segmented progress bar: permission (4 ticked promises), banks (chips), digits matched to accounts, an all-set check list. Back / Skip this step always visible. |
| 3 | **Check-up** (`CaptureCheckupScreen.kt`) | Headline with the number of problems; each check a row with ✓ or ! and, for a problem, one fix button; *Test a text that was missed* with the parsed result. |
| 4 | **Bills** (`BillsScreen.kt`, `BillItemsUi`) | Total left this week; due bills with a date block and a tick to mark paid (tap again to undo); card statement card with total, minimum, limit used, Record a payment; bills found in texts with Skip / Track it; a link to what was paid. |
| 5 | **Fill in missing categories** (`CategoriseScreen.kt`) | One expense at a time ("1 of 4"), suggested category first, "Also file 2 earlier Decathlon expenses", Skip, a done state. |
| 6 | **iPhone Shortcuts capture** (`ShortcutsCaptureScreen.kt`) | Same step pattern as Guided setup. No board: use the same components. |

## 5. Money tools

| # | Place (code) | Final design |
|---|---|---|
| 1 | **Accounts** (`AccountsScreen.kt`, `AccountTiles`, `FixBalance`) | Net worth with held / owed; Bank and cash list; a card row with limit bar and due date; "A balance looks wrong?" (Fix balance); Archived collapsed. |
| 2 | **Categories** (`CategoriesScreen.kt`, `SuggestedCategoriesScreen`) | Expenses / Income switch with counts; each row with its icon, colour, what is inside and this month's total; ideas row; edit, nest and merge behind a tap. |
| 3 | **Repeating** (`RecurringScreen.kt`) | Monthly total and its share of the budget; *Waiting for you* card (post or skip); *Coming up* with next date and amount; *Put yearly bills aside* as one sentence. |
| 4 | **Subscriptions** (`SubscriptionsScreen.kt`) | Yearly total; each subscription with next charge, yearly cost and a bell for a reminder. |
| 5 | **Calendar** (`CalendarScreen.kt`) | Month grid shaded by spending, a ring for no-spend days, an amber dot for bills due, a legend, a day panel. |
| 6 | **Savings goals** (`GoalsScreen.kt`) | One card per goal: saved of target, bar, "₹12,000 a month reaches it in 4 months", Put in / Take out. |
| 7 | **Trip** (`TripSummaryScreen.kt`, `TripsScreen.kt`) | Spent of budget with status and a-day for the days left; day-by-day bars against the daily budget; where it went; tag switch; all trip entries; End the trip today. |
| 8 | **Lent and borrowed** (`LoansScreen.kt`) | Net "you get back"; people with who owes whom; I gave / I got; waiting-to-get-back cards with Got it back / Not expecting it. |
| 9 | **Earlier spending** (`EarlierSpendingScreen.kt`, `ImportScreen.kt`) | Three numbered cards in order (statement, what it missed, balances) and the "never reads old texts" note. Import preview keeps its checks, restyled. |
| 10 | **Transfer candidates** (`TransferCandidatesScreen.kt`) | The total that may be counted as spending wrongly, then one card each with *Real spending* / the right action (Move to Cash, Mark card payment, Mark as transfer). |

## 6. First run and states

| # | Place | Final design |
|---|---|---|
| 1 | **First run** (`FirstRun.kt`, `ExampleMonth`) | One promise headline, a dimmed "Example" card (never stored), Add my first expense, I have old data, Show me around, privacy line. D4 applies. |
| 2 | **Dark** | Same layout, dark tokens; no gradient hero. |
| 3 | **Hidden amounts** | Every figure `₹••••`, bars empty, quick chips keep their names only. |
| 4 | **Over budget** | Hero turns red: "₹2,140 over", "Over by ₹2,140" chip, a full red bar, a line that new spending is all over the limit. |
| 5 | **360 dp, 200% text** | Section 1, rule 4. |
| 6 | **Empty states** (`EmptyStates.kt`) | One line, one action, no illustration (e.g. Bills: "No bills yet · Set up reading texts"). |
| 7 | **Widgets** (`androidApp/.../widget`, `iosApp/Widget`) | 4×2: left this month, pace bar, three quick-add chips, Add. 2×2: spent today against today's share. Locked or hidden: no figures and no bar. iPhone Lock Screen: round Add control and a one-line figure. |

## 7. Made-up figures in the boards (not product data)

Fun limit ₹9,000 and the over-budget figures; "4 visits · ₹4,860"; quick entries Lunch ₹150 and Auto ₹60; the three bill names (they add up to the demo ledger's ₹3,666), Tata Play, the card minimum and limit; repeating, subscriptions, goals, people, transfer candidates; calendar daily totals (add up to ₹49,305); trip day split (adds up to ₹12,400). They show states; build from real data.

## 8. Releases and work packages

Estimate: 55 to 78 engineer-days including tests; about 3 to 4 weeks at the pace of Slices 107 to 128.

| Release | Packages | Engineer-days |
|---|---|---|
| 0.17 | P1 Foundation (colours light and dark, fonts D5, status chip, nudge, row and tile components, the 40 hard-coded `Color(0x…)` in `ui/`) · P2 Search tab label (D6) · P3 Home (incl. D4) · P4 Add form (incl. D2) | 13–19 |
| 0.18 | P5 Entry detail · P6 To review · P7 Activity and Filters · P8 Reports restyle · P9 Budget · P10 More regroup and Privacy merge (D3) | 13–18 |
| 0.19 | P11 Appearance, Notifications, Your data, Customise home, App lock · P12 Capture settings, setup, check-up · P13 Bills, Fill in missing categories | 11–14 |
| 0.20 | P14 Money tools (10 screens) · P15 first run, empty, hidden, over, 200%, dark · P16 widgets (Android, iPhone Swift) · P17 iPhone checks · P18 release pictures and gate | 18–27 |

P1 first: every later package uses its tokens and components. P4 (Add) is the riskiest change (about 100 test files use the `add` tag).

**Status (2026-11-29).** 0.17 is built, gated and ready to upload: P1 to P4 are done (Slices 129 to 136), released as Android 0.17.0 (47) and iPhone 0.17.0 (44) from `redesign-0.17` commit `fffb3ae`, with the gate in `docs/PHASE2_PROGRESS.md` ("Release 0.17.0 integration"). Open before 0.18: the Reports and Search scroll cost on the frame logger (more frames over 100 ms than 0.16.1 on the emulator, no phone baseline), the Add chip row on phones shorter than about 890 dp, and TalkBack for the redesigned screens. 0.18 starts with P5 (entry detail).

**Status update (2026-11-30).** 0.17.0 was reworked before upload: the Add form now adapts to short windows (a test at 393 x 851, 360 x 780, 412 x 915 and 391 x 891 asserts that the note, the grid and the chip row sit above the keypad) and the "Reports and Search scroll cost" open item is closed (8-run frame A/B against 0.16.1: equal). Still open: TalkBack for the redesigned screens, a phone baseline for the frame figures, and the fonts' ~10-20% median-frame cost on the emulator. See `docs/PHASE2_PROGRESS.md`, "Release 0.17.0, second pass".

**Status update (2026-12-12).** 0.18 is done: P5 to P10 (Slices 137 to 150) are built and gated, released as Android 0.18.0 (48) and iPhone 0.18.0 (45) from `a33b4c1`, and `redesign-0.18` is merged to `main` at `06be3aa` (the commits after `a33b4c1` are records and `tools/release_smoke.py` only). The AAB `Expenses-0.18.0-play-sms-code48.aab` is built and checked (version 48, owner key, 17 permissions, no INTERNET) but not yet uploaded. The iPhone signing was renewed on 2026-12-12 (Xcode signed in, `tools/ios_refresh.sh --force-new-profile` run from `main` `06be3aa`; the old profiles backed up in `~/.expenses_profile_backup/merge018_20261212202542/`): 0.18.0 (45) is installed over the existing app, the owner opened it and confirmed the data is there, and the new expiry is 2026-12-19 15:05 UTC (20:35 IST). Gate: `docs/PHASE2_PROGRESS.md`, "Release 0.18.0 gate" and "Gaps closed on `caac704`": `./gradlew check` 1,871 host tests with 0 failures, both full device suites pass after classification (API 34 1,190 of 1,194, API 26 1,189 of 1,190, every failure passing alone on the tip and on `main`), timing, Search and frame A/B equal within the host's noise, upgrades from 0.17.0 and 0.10.6 and four restores pass. Still open: TalkBack on the redesigned screens (labels are asserted by tests, never listened to); a phone baseline for the timing and frame figures (every figure is from a loaded emulator host; no real Android phone ran 0.18); and 5 iPhone simulator UI tests (`BillPhotoUITests` ×2, `testAnAddedTextShowsWhereItCameFrom`, `testAddingAnExpenseShowsTheRowAndTheMonthTotal`, `testSimilarEntriesAreOfferedAndReviewedOneByOne`) that fail on `main` before 0.18 as well (17 of 22 pass). 0.19 starts with Slice 151.

### 0.18 plan (approved by the owner, 2026-12-06)

Branch `redesign-0.18` from `main` (`aa99824`). One slice at a time; after each slice: pictures in `../expenses_builds/redesign_build/<slice>/`, a `docs/PHASE2_PROGRESS.md` entry, stop for review. Surveys: P5 to P7 `local://p018-survey-a.md`, P8 to P10 `../expenses_builds/redesign_build/p018_survey_b.md`.

**Decisions (owner approved every recommendation of both surveys).**

| # | Decision |
|---|---|
| 1 | Entry: tapping the big amount or the date line opens the full form (`detail_edit` lives on that tap target). |
| 2 | "Split with someone" opens the form with the Details sheet at "Split with friends". |
| 3 | "This year" is the calendar year. |
| 4 | Activity opens on this month's list only if the Search A/B shows no noticeable cost; otherwise the start page stays. |
| 5 | "This month" is the calendar month; "This period" stays under Dates. |
| 6 | Keep the "Save this search" button and its name dialog. |
| 7 | Filters footer drops Reset (as the board); its test moves to Clear all. |
| 8 | Reports keeps the budget line. |
| 9 | Reports comparison wording is "₹X less than October by today", as on Home. |
| 10 | A bar tap selects the month, with a "See entries" link. |
| 11 | The "Bills took…" sentence leaves the screen; screen readers keep it on the stacked bar. |
| 12 | Budget tile reads "₹1,448 held for 2 bills due"; the full sentence stays for screen readers. |
| 13 | More always shows the To review and No category cards ("0 · All caught up"); Bills becomes a row "3 due this week". |
| 14 | The backup row gets a small × that snoozes like Later. |
| 15 | More subtitles come only from data already loaded. |
| 16 | Privacy: "Free to use" is folded into the intro line. |
| 17 | Privacy uses the board's OTP wording. |
| 18 | "Never asks for" is read only from the installed app; iPhone keeps the App Privacy Report text and never claims Camera. |

**Amendments.** Slice 142: the out and in totals, the count and the per-day totals come from ONE aggregate query (SUM out, SUM in, COUNT, per-day sums) over the same filter; the list stays capped or paged; speed-tested on the 100,000-entry ledger. Slice 149 runs the Home timing A/B and the Home to More frame rows, keeps `HomeNudges.moreNotice` (the signing notice outranks the backup one) and updates `docs/HOME_NUDGES.md:33`.

**Slices.**

| Slice | Scope | API 26 run |
|---|---|---|
| 137 | Entry detail layout (header with ⋯ menu, facts card, quiet list, Delete alone; rows still open the form) | yes (menu, dialog) |
| 138 | Entry: change in place (category, account, tags, note, receipt) | yes |
| 139 | Entry: merchant year total and "See all" | no |
| 140 | To review frame: headline, sticky "Add all N · ₹X", "All caught up" | yes |
| 141 | To review card: chips, one-line reason, other states restyled | yes |
| 142 | Activity page: title, chips, summary line, day totals from one aggregate query, month default per decision 4 | yes |
| 143 | Filters sheet: chip rows, Transfers and Refunds, "Show N entries" | yes |
| 144 | Saved and recent searches on focus, fold state, A/B | yes |
| 145 | Reports chrome and summary | no |
| 146 | Reports bars | no |
| 147 | Reports "Where it went" (stacked bar) | no |
| 148 | Budget | no |
| 149 | More regroup (with the Home A/B) | yes |
| 150 | Privacy merge (D3) | no |

### 0.19 plan (approved by the owner 2026-12-13)

Branch `redesign-0.19` from `main` (`06be3aa`). One slice at a time; after each slice: pictures in `../expenses_builds/redesign_build/<slice>/`, a `docs/PHASE2_PROGRESS.md` entry, stop for review. Survey: `../expenses_builds/redesign_build/p019_survey.md`.

**Decisions (approved by the owner 2026-12-13: every recommendation as written).**

| # | Question | Recommendation |
|---|---|---|
| 1 | Segmented controls on the settings pages: keep `SegmentedChoice`'s look or restyle it to the board's white thumb? | Keep it; no change to `SegmentedChoice`, `FilterChip`, `ScreenHeader`, `PickChip` or fonts in 0.19 (they move Add, Home and Reports). A global restyle, if wanted, is its own slice in 0.20 P15. |
| 2 | Long explanations (Details blocks, page summaries) | One line per row; the long words behind a "How?" link (dialog), tags kept on the dialog's text. |
| 3 | Appearance: "Simplify for this phone" is not on the board | Keep it, as a fourth segmented control under Motion with its line. |
| 4 | Appearance: Motion "Slow" is not on the board | Keep four choices in the board's order: Relaxed, Quick, Slow, Off. |
| 5 | Appearance words and the wallpaper swatch | Theme "System / Light / Dark" with "Follows your phone."; the wallpaper swatch stays the real colour with the palette mark, only where the phone has one (no gradient). |
| 6 | Appearance preview under Hide amounts | Masked like every figure. |
| 7 | Notifications: 14 controls, the board has 7 rows | Keep every setting. The rows are the switches with the timing under each, built from the settings; a tap on the timing opens a "When" sheet with today's controls and tags. Month-end note and Quiet hours stay as rows. |
| 8 | "Credit card due dates" has no setting of its own | No new setting: the bills row says "and card due dates"; Card statements and Near the credit limit stay two rows. |
| 9 | "A bill found in a text" has no setting | An information row with no switch ("A suggestion · paused with suggestions"); a real switch only if the owner wants one (a new setting carried by backups). |
| 10 | Occasional milestones under "Send me" | Its own small group "On Home" under the list: "A calm note on Home, never a notification". |
| 11 | "Pause nudges" wording | The board's: "Pause suggestions", "A week / A month / Until I turn it back on", "Bills that are due, card due dates and budget alerts always come through." Tags unchanged; `docs/HOME_NUDGES.md` updated in the same slice. The recap line says what the code does (early in the week), not "Sunday evening". |
| 12 | Your data: "Back up now" | Opens a sheet: Include photos and files, the optional passphrase (twice), Save to a file, Send to…; every tag kept. A small full page instead if the sheet's keyboard misbehaves on API 26. |
| 13 | Your data: "Back up every week" | The switch is Off / Every week of the automatic copies; the first time it asks for the folder; a link "Folder, how often, passphrase ›" opens today's controls (tags kept); the line says what is true ("protected" only when it is). |
| 14 | Your data: Financial year summary as one row | The row opens a two-choice dialog (this year / last year) carrying `export_fy_this` / `export_fy_last`. |
| 15 | Your data: when is the chip "Due"? | The same rule as More's backup row (`BackupNudge`); Due amber, Safe accent. |
| 16 | Customise home: the board locks "Month summary" on top, but since 0.17 the month card is the Budget block and moves with it | Keep Home as it is (no Home change in 0.19): the locked top row is the header (the month and the eye), the Budget block's line names the month card, the intro drops "the month summary always stays on top". |
| 17 | Customise home: the Bills block's line ("Due this week, as the one card on top") describes the Bills nudge | Say what the block is: "Repeating expenses due today, with Post and Skip". |
| 18 | Customise home: Reset | Add it (header text button, new tag `home_layout_reset`), with an Undo bar. |
| 19 | Lock screen: "Use phone PIN instead" | No separate link: the system prompt already offers the PIN (Android) or the passcode (iPhone), and Android 8 to 10 cannot ask for the PIN alone. The line says "Fingerprint, face or phone PIN". |
| 20 | Lock screen: a failed unlock | The board's words ("Didn't match", "Try again"), in ink, not red; a lockout keeps the system's message under `lock_message`. |
| 21 | Capture from texts: payment-app alerts and bank emails are not on the board | One card "Also read" under Your banks with the two switch rows; the Play build (no SMS) keeps "Capture from payment apps" and puts the payment-app switch in the main card. |
| 22 | Capture from texts: "Your banks" with the account each maps to | Built on the page's open from what is stored (banks picked in setup and senders in the 90-day capture log; remembered bank+digits choices; accounts that name the bank; pending To review items with no account → amber "Choose account", opening To review). No new stored data. "Add a bank" opens the setup's bank picker. |
| 23 | Capture from texts: Category rules and "How capture is doing" | "What the app has learned" opens Category rules (`open_rules`); a fifth link "How capture is doing · Last 30 days" (`open_health`) stays. |
| 24 | Capture from texts: "Senders we skipped" | Unfolds under its row, as today's fold (no new screen, no sheet with a keyboard; tags kept). |
| 25 | Setup step 3: per bank (board) or per account (code)? | Per account, drawn as the board's rows (name, "··", the digits, Save); title "Add the last digits of each account". |
| 26 | Setup step 4: "A test text was found and parsed" | Only what is known: "A bank text reached the app <when>" from the capture log, else no such line; "Check that everything works" opens the check-up. |
| 27 | Setup: pinned bottom bar | Pinned as the board, above the keyboard, the focused field kept in view; checked on API 26 at step 3 and at 200%. Step 1's primary is "Turn on and give access" (`setup_allow_texts`) until capture is on, then "Next" (`setup_next`); Back disabled on step 1; "Skip this step" always shown. |
| 28 | Check-up: header | "Capture check-up"; More, the heartbeat chip and the setup keep "Why isn't capture working?". |
| 29 | Check-up: three levels in code, two on the board | Keep three: ✓ accent, ! amber (not red), i neutral; one filled fix button per row, a second action as a text button; the level word stays for screen readers. |
| 30 | Check-up: the Sender field is not on the board | Folded under "Add the sender (optional)" in the test card; tag kept. |
| 31 | iPhone Shortcuts capture (no board) | The iPhone Capture page takes Capture from texts' layout (status card without a switch, counters, Your banks, links); the how-to becomes a three-step stepper with the setup's parts (Add the shortcut, Create the automation, Test), also opened by the setup's "See the steps"; emails, privacy and limits behind "How?"; every `shortcuts_*` tag kept. |
| 32 | Bills: a tick marks paid in one tap | One tap records the payment with the bill's amount and its account when both are known (the dialog's defaults), "Paid · added to your expenses" with Undo; tap again = Not paid after all. No amount, no account, a card statement or a varying repeating item opens today's dialog. New tag `bill_tick_<id>`; `bill_pay_<id>` stays on the dialog route. |
| 33 | Bills: overdue in red today | Amber with the word "overdue" (rule 1: red only over a limit); the "Show spending in red" line loses "overdue". |
| 34 | Bills: bills due after this week are not on the board | A "Later" section under "Due this week"; `bills_coming_title` stays on the first schedule heading. |
| 35 | Bills: "+" in the header | None (there is no manual bill; Repeating has its own Add). |
| 36 | Bills: Remove, Set the due date, Show message, Skip a repeating item | A ⋯ menu per row, tags on its items; found bills keep Skip and "Track it" (`bill_add_*`) visible. |
| 37 | Bills: the Paid list | "Paid this month: Rent, Netflix, Gas · See all" (`bills_paid_title`); See all unfolds the paid list with Not paid after all (`bill_unpay_*`). |
| 38 | Fill in missing categories: "Also file N earlier X expenses" | Built: on by default, counted from this pass (same payee, no query), filed in one transaction, one Undo takes all back, the bar says how many; no checkbox for a person (the app learns from every choice already). |
| 39 | Fill in missing categories: six tiles, no "More" | 2×3 tiles, the suggestion first ("Suggested", or "Guess" when not sure), and "All categories ›" (`categorise_more`) to the tile picker. |
| 40 | Fill in missing categories: header | "No category" with "1 of 4" at the right (`categorise_left` there); the bar goes. |
| 41 | Fill in missing categories: done state | "Every expense has a category · Reports and budgets now add up." when nothing was skipped; else "Filed N · Left M as they were". |

**Amendments.**
- Built in parallel by three workers on branches redesign-0.19-a/-b/-c (owner's choice, 2026-12-13); one integration pass runs every slice's checks on the merged tip; the owner reviews all slices' pictures together.
- No shared component of Add, Home, Reports or Activity changes in 0.19 (decision 1). The settings parts (a card of rows, a switch/chevron row, a group label) are new and settings-only, made in Slice 151; `SwitchRow` (Notifications and Moments only) is restyled in place.
- No Home change (decision 16). Slices 161 and 162 add write paths that end in Home's refresh: each runs the Home timing classes A/B (`PerformanceBudgetTest`, `RefreshBudgetTest`, `RefreshBudgetUncategorisedTest`, `HomeListTest`, API 26, cold boot, base/new alternated, the same test APK against both apps). Slice 162 also times a batch of 50 on the debug seed.
- Slice 156 adds reads on the Capture page's own open only (capture log, a settings prefix, pending To review items, the learned count); it times that open on the debug seed (`seed_rows 100000`) before and after. Nothing is read on Home open.
- Red becomes amber where it is not "over a limit" on the screens of this release (check-up problems, notifications off, lock failure, capture permission missing, overdue bills), each in its slice.
- Slice 152 updates `docs/HOME_NUDGES.md` (Pause suggestions wording). Slice 159 is the one slice that needs the iPhone simulator suite (`tools/ios_build.sh test`, baseline 17 of 22); the phone's signing expires 2026-12-15 08:50 IST, so the owner signs in to Xcode before Slice 159 or the phone check waits for the gate.

**Slices.**

| Slice | Scope | API 26 run | Est. days |
|---|---|---|---|
| 151 | Settings parts (card of rows, switch/chevron row, group label; settings-only) + Appearance (preview, three segmented controls with hints, Simplify, swatches, the switch card, Show tips again) | no | 1.0 |
| 152 | Notifications (Pause suggestions card, "Send me" rows with timings, the "When" sheet, Month-end note, Quiet hours, On Home, test button) | yes (sheet, permission path) | 1.0 |
| 153 | Your data (backup card with Due/Safe, Back up now sheet, weekly switch + automatic-copy controls, spreadsheet and bring-back rows, FY dialog) | yes (sheet keyboard, passphrase and restore dialogs) | 1.5 |
| 154 | Customise home (locked rows, block cards with handle, ▲/▼ and switch, Reset with Undo; Home unchanged) | no | 0.5 |
| 155 | App lock: the lock screen and the App lock settings page | yes (BiometricPrompt and device credential on API 26) | 0.75 |
| 156 | Capture from texts, Android (main card with status and counters, Your banks, Also read, links, skipped fold) | yes (disclosure dialog, sender editor keyboard) | 1.5 |
| 157 | Guided setup (header and segment bars, promise card, bank pills, digits rows, all-set list, pinned bar) | yes (keyboard under the pinned bar, disclosure) | 1.0 |
| 158 | Check-up (headline, one card of ✓/!/i rows with one fix, the test card, sender fold) | yes (paste box keyboard) | 0.75 |
| 159 | iPhone Capture page and the Shortcuts stepper (decision 31) | no (shared code; iPhone simulator suite instead) | 1.0 |
| 160 | Bills layout (headline, Due this week with date blocks, Later, Card statements card, Found in your texts, Paid this month, ⋯ menus); the tick still opens the dialog | yes (dialogs, menu) | 1.25 |
| 161 | Bills one-tap tick with Undo (decision 32) | yes | 0.75 |
| 162 | Fill in missing categories (header, centred card, 2×3 tiles, All categories, Also file N, done state) | yes (category picker) | 1.0 |

Slices: about 12 engineer-days; with the 0.19.0 gate (1.5 to 2) about 13.5 to 14 (REDESIGN's estimate for 0.19 was 11 to 14).

**Rules for every slice (lessons from 0.18).**
1. **A shared part changed → its callers' layout classes run in that slice.** The Add chip row wrapped because Slice 141 gave the shared account chip an icon, and the Add sum moved because Slice 139 changed the hero font; both were caught only at the gate. Whenever a slice touches anything used outside its screen (chips, `PickChip`, `CategoryPickerDialog`, `AccountChoiceDialog`, `SegmentedChoice`, `ScreenHeader`, fonts, `NumberStyle`, `Text`), grep every caller and run `UiS135AddLayoutTest`, `UiS0LayoutTest` and the callers' classes on both APIs before the slice is called done.
2. **Replace a component → move all its tests in the same slice.** Slice 141 replaced the category list with tiles and left `SuggestedCategoriesUiTest` reading the old list; the iPhone tests (`CaptureUITests` "1 to review", Select all) were moved only at the gate. The slice's class list is a fresh grep, over `androidApp/src/androidTest` and `iosApp/UITests`, of the tags, the visible words and the composable's name it changes, not a list from memory; a test that reads a word the slice changes is moved, not left to fail at the gate.
3. **The frame driver is identical in base and new.** In the 0.18 gate 0.18's `FrameLogDriveTest` put 30 texts in To review and chose All time, so its "Home to entry" was not the base's. A new or changed driver row is committed first, on its own, and compiled into both builds; a slice never compares runs whose driver differs. The same for `tools/search_ab.py` taps and `OpenCpuDriveTest`.
4. **Timing on this host: alternate, record the load, read minima.** Cold boot per run, base/new alternated, the same test APK against both apps for the timing classes, the load at each start written down; differences under about 20% are noise; CPU compared by min and p10 (`OpenCpuDriveTest`). Never change a layout for a saving that cannot be measured (Slice 141 follow-up 2 was reverted).
5. **`./gradlew check` before any device run.** `UiConventionsTest` caught Material's `Text` bypassing Hide amounts in Slice 149 and a private corner radius in Slice 147; it is the cheapest gate. Every new figure uses the app's `Text`, every corner a `Radius` step.
6. **Hide amounts and 200% in the pictures, read before the slice is shown.** 16 configs as before; the author reads at least light 393 100%, light 360 200%, dark 393 Hide; pictures are taken after dialogs finish animating (Slice 138's faded dialog), with `hide_error_dialogs` on.
7. **Navigation or wording changes update the tools in the same slice.** `release_smoke.py` broke at the gate because Activity lost its back arrow (Slice 142). A slice that renames a header, removes a back arrow or moves a control updates `tools/release_smoke.py`, `FrameLogDriveTest` steps and `MoreTestSupport.kt` helpers with it.
8. **No date-dependent test.** `HomeOptionBUiTest` and `TripModeUiTest` failed on certain days of the month; new tests seed relative to the 1st of the month and to today, and Bills tests seed due dates relative to today (Due this week vs Later).
9. **iPhone each slice.** iOS unit (`tools/ios_build.sh unit`) on every slice; `ExpensesUITests.testEveryMoreScreenOpens` on every slice that changes a More place (it keeps a screenshot of each page); the full simulator suite in Slice 159 and at the gate, against the baseline of 17 of 22.
10. **The gate runs the full suites on the exact artifact commit.** In 0.18 the full suites ran on `2d44bcf` and the artifacts came from `a33b4c1`; the gap was closed afterwards. For 0.19: fix, then one tip, then every gate row on that tip.

**Status update (2026-12-15; approved by the owner 2026-12-15).** 0.19 is done: P11 to P13 (Slices 151 to 162) and Slice 163 (To review's rebuild and the bank-reference index) are built and gated, released as Android 0.19.0 (49) and iPhone 0.19.0 (46) from `116c92d` (every gate row ran on that commit; "Release 0.19.0 gate" in `docs/PHASE2_PROGRESS.md`), and `redesign-0.19` is merged to `main` at `1ab3fa0`. The AAB `Expenses-0.19.0-play-sms-code49.aab` is built and checked (version 49, owner key, 17 permissions, no INTERNET) but not yet uploaded. 0.19.0 (46) is installed on the iPhone over the existing app, and the owner opened it and confirmed the data is there; the signing runs to 21 Dec 2026 22:52 IST. Gate: `./gradlew check` 1,887 host tests with 0 failures; full device suites pass after classification (API 34 1,206 of 1,207, API 26 1,201 of 1,203, each failure passing alone on the tip and older than 0.19); upgrades from 0.18.0 and 0.10.6 and four restores pass; timing, Search and frame A/B equal within the host's noise. Still open: TalkBack on the redesigned screens (labels are asserted by tests, never listened to); a phone baseline for the timing and frame figures (no real Android phone ran 0.19); and 5 iPhone simulator UI tests (`BillPhotoUITests` ×2, `testAnAddedTextShowsWhereItCameFrom`, `testAddingAnExpenseShowsTheRowAndTheMonthTotal`, `testSimilarEntriesAreOfferedAndReviewedOneByOne`) that have failed since before 0.18 (17 of 22 pass). 0.20 starts with Slice 164.

### 0.20 plan (approved by the owner 2026-12-15)

Branch `redesign-0.20` from `main` (`1ab3fa0`). Slice 164 is built on `redesign-0.20` first; then three workers build in parallel on `redesign-0.20-a`, `-b`, `-c`, each branched from the tip after 164. One integration pass merges them one commit per slice in slice order, runs every slice's checks on the merged tip and takes the pictures; the owner reviews all slices' pictures together; then Slice 180 (the states sweep) and the gate run on `redesign-0.20`. Survey: `../expenses_builds/redesign_build/p020_survey.md` (code, tags, tests, data and risks per screen).

**Decisions (each with the recommendation; the survey has the options).**

| # | Question | Recommendation |
|---|---|---|
| 1 | Parts for the money tools | One new file `ui/ListParts.kt` in Slice 164 (group label that keeps its text, card of rows with icon tile and a trailing amount through `TrailingOrBelow`, hero figure block, a pair of 48 dp buttons, `EmptyLine`); `SettingsParts.kt` unchanged and settings-only. |
| 2 | Global `SegmentedChoice` restyle (deferred by 0.19 decision 1) | Not in 0.20 (it moves Add, Home and Reports); Categories' private switch takes the board's white thumb. |
| 3 | "+" in the header instead of a floating button | Yes: a 48 dp header button with the old words as its label and the FAB's tag (`add_account`, `new_category`, `new_recurring`, `goal_new`, `trip_new`). |
| 4 | Pages and dialogs with no board (editors, Trips list, person page, import preview) | Restyled with the parts; flows and tags unchanged; red → amber where nothing is over a limit. |
| 5 | Accounts: wallet stack vs the board's grouped list | The board's list (Bank and cash, Credit cards, Loans and others); `WalletStack` deleted and its tests moved to the rows; Home's `AccountTile` untouched. |
| 6 | "A balance looks wrong? … the gap becomes one entry" (Fix balance moves the opening balance, no entry) | Say what it does ("…the starting balance moves to match"); the row opens an account chooser, then Fix balance. |
| 7 | Safe to spend on Accounts (not on the board) | Keep as one row under the header line (`safe_to_spend_line`). |
| 8 | Accounts header | "Net worth across N accounts", "₹X held · ₹Y owed on cards" ("cards and loans" when a loan owes); "Archived · N" folded. |
| 9 | Categories: "what is inside" | A parent: its children and "N inside"; else the top three payees of 90 days from ONE grouped query on the page's open (worst-of-9 under 200 ms on 100k with a rebuild running), else "N entries". |
| 10 | Categories: reorder controls on every row | A "Reorder" header button turns on today's handle and ▲▼ (tags kept). |
| 11 | Categories: "this month's total" | The loaded period figure; "this month" when the period is the calendar month, else "this period". |
| 12 | Categories: "Ideas … Browse" | One row from the suggested list minus what exists; Browse = `suggested_categories`; expenses only. |
| 13 | Repeating: monthly total and "N% of your budget is spoken for" | Built, pure, host-tested; the share only with a monthly overall limit. |
| 14 | Repeating: "Put yearly bills aside" | The board's sentence with today's switch at its right; the long note behind "How?". |
| 15 | Repeating: overdue in red (`DueCard`, also Home's due block) | The page draws its own "Waiting for you" card; `DueCard` only turns amber (colour only), with Home's classes. |
| 16 | Subscriptions: the bell | Off → makes the repeating reminder (today's "Remind me"); on → a tap opens that repeating item; never deletes one. |
| 17 | Subscriptions: "Not one" and the price note | A ⋯ menu with "Not a subscription" (`subscription_not_*`); price change as an amber line. |
| 18 | Subscriptions footer ("a day before the next charge") | Say what the app does: the bell adds it to Repeating, whose reminders come before the charge. |
| 19 | Calendar: amounts in the cells | Dropped (board); in the cell's spoken words and the day panel; `cal_amount_*` stays on the cell's semantics. |
| 20 | Calendar: shading | Today's relative levels on the board's three tints with the legend; flat under Hide amounts. |
| 21 | Calendar: day panel | The board's panel with "See this day's entries" → Activity on that day; the inline entry rows go (test moved). |
| 22 | Goals: "Put in ₹5,000" and buttons on an account-following goal | "Take out" / "Put in" open today's dialog in that mode; a following goal has no buttons ("Follows <account>"). |
| 23 | Goals: ring → bar + chip | Yes; under Hide amounts the bar is empty and the % stays. |
| 24 | Trip: the board's orange | The accent (as Home's trip line); amber only for "A little ahead", red only over. |
| 25 | Trip hero | "₹12,400 of ₹24,000" (daily × days), rule-7 status chip with today's tick, "₹X a day for the N days left keeps you on budget"; without a budget no chip. |
| 26 | Trip: long notes (summary, outside, capped) | Behind "How?"; "Outside the trip days ₹X · N" a row only when not zero. |
| 27 | Trip: "Tag new expenses" switch and "Edit" | Built (the trip's `enabled`; an overlap refusal shows today's sentence); Edit opens the trip form. |
| 28 | Trip: "Tag N earlier entries" (not on the board) | Kept as a row when N > 0. |
| 29 | Trip: day bars | Board look (dashed daily line, future outlined); still 48 dp buttons with readout and table; empty under Hide amounts. |
| 30 | Lent and borrowed: headline | "You get back ₹X" / "You owe ₹X" / "All settled" from people only; "₹A owed to you · ₹B you owe" under it; waiting money stays its own card. |
| 31 | Lent and borrowed: colours | Ink amounts, muted "owes you" / "you owe"; no red. |
| 32 | Lent and borrowed: after Got it back / Not expecting it | The card goes; the Undo bar says the board's sentence. |
| 33 | Earlier spending: "Add an old expense" | Unfolds today's fast form in card 2 (keeps date, category, account; tags kept). |
| 34 | Earlier spending: titles and folds | Header "Earlier spending", the board's question and line; Details behind "How?". |
| 35 | Transfer candidates: per card vs batch | One card each: "Real spending" + the action ("Move to Cash" / "Mark as transfer"), each with Undo; "Mark all N" kept for a group of 3+; a destination chooser only with 2+ Cash accounts. |
| 36 | Transfer candidates: "Mark card payment" | Not built in 0.20 (no detector; new matching logic not asked for); flagged. |
| 37 | Transfer candidates: header | "Transfers counted as spending"; More keeps "Transfer candidates". |
| 38 | First run: full screen (board) or Home's empty state | Stays Home's items with the bottom bar; the board's look and order. |
| 39 | First run: Skip, backup line, Hide example | Skip as a quiet link (`welcome_skip`); the backup line kept, one short muted line (`welcome_backup`); × on the Example card (`example_hide`). |
| 40 | First run: words and headline size | "I have old data"; the 34 sp headline capped like the figures. |
| 41 | Mid-word breaks | An androidTest check (Slice 164) that fails when a line ends inside a word; each slice runs it on its screens at 360 dp/200%; Slice 180 runs it on every screen. |
| 42 | Empty states | One line and one action (`EmptyLine`); each group converts its own screens; C converts Home, Bills, Reports, To review, Search, the wide pane; `EmptyStates.kt` deleted in 180. |
| 43 | Android widget figure | "Left this month" with a monthly limit ("₹X over" red, full red bar when over); "Spent this month" without one. |
| 44 | Android widget eye (Slice 62) | Kept where offered today; default unchanged. |
| 45 | Five Android widgets vs two on the board | All five kept and restyled (removing one blanks placed widgets); previews redrawn. |
| 46 | 2×2 Today | "of ₹X a day" and the bar only with a budget; else "Spent today", no bar. |
| 47 | Widget lock words | "Amounts hidden while the app is locked" (App lock), "Amounts hidden" (Hide amounts), "Widgets are off". |
| 48 | iPhone widget colours (violet `#6650A3`, red `0xA21F19`) | The app writes its accent to the App Group; widgets use it and the over token; the constants deleted. |
| 49 | iPhone Lock Screen | Circular = the round Add; rectangular = the one-line figure (`privacySensitive`); inline unchanged; the gauge goes. |
| 50 | iPhone widget figures | Decision 43's rule from what `publish` already reads; no new query. |
| 51 | `IosWidgetData.publish` (write lock, after every Home rebuild) | Measure its reads on the 100k seed (JVM, worst-of-9) in 178; over 50 ms → publish only when the figures' stamp changed; else unchanged. |
| 52 | The 5 failing iPhone simulator tests | Diagnosed in Slice 179; product bug fixed or test moved; target 22 of 22. |
| 53 | iPhone signing (expires 21 Dec 22:52 IST) | The owner renews before then from `main` (Xcode sign-in, `tools/ios_refresh.sh --force-new-profile`, profiles backed up), whatever 0.20's progress; 0.20 is installed at the gate. |
| 54 | Versions | Android 50 / "0.20.0", iPhone 0.20.0 (47). |
| 55 | Play pictures | The 19 of 0.19 retaken + Accounts, Trip, Calendar, Welcome and the 4×2 widget on a home screen: 24. |

**Amendments.**
- Built in parallel by three workers (A, B, C) after Slice 164; one integration pass, one commit per slice in slice order; the owner reviews all pictures together (as 0.19).
- Nothing is added to Home open or the entry list. Home is touched by 170 (`DueCard` colour), 175 (Welcome, Example card) and 176 (Home's empty state): ONE Home timing A/B on the merged tip against `main` in the integration pass (`PerformanceBudgetTest`, `RefreshBudgetTest`, `RefreshBudgetUncategorisedTest`, `HomeListTest`, API 26, cold boot with `-wipe-data`, base/new alternated, the same test APK against both apps); again in 180 if it changes a Home file.
- The iPhone widget data (`IosWidgetData.publish`) runs after every Home rebuild on iPhone: no new query there (decision 50/51).
- Slice 166 adds one query on the Categories page's open; Slice 177 times `QuickAddWidget.load` on the 100k seed before and after. Both by the worst of 9, one scenario with To review's rebuild running.
- `docs/TRAVEL_MODE.md` "Screens" is updated in 174; `docs/HOME_NUDGES.md` (Welcome and Example lines) in 175.
- Red becomes amber where it is not "over a limit" on this release's screens (overdue repeating, price up, trip capped, "You owe"), each in its slice; Hide amounts empties the Calendar tint, the trip bars and the goal bar (rule 6 defects of today's code).

**Shared files: who owns them.**

| File | Owner | Rule |
|---|---|---|
| `ui/ListParts.kt`, the word-break check, the `UiConventionsTest` rule, new `FrameLogDriveTest` rows | Slice 164 | Frozen after the fork; a needed change goes through Main as one commit on `redesign-0.20`, and all three groups rebase. |
| `LedgerViewModel.kt` | A: Accounts, Categories, Earlier, Import, Transfers, Goals functions; B: Repeating, Subscriptions, Calendar, Loans, Trip; C: none expected | New logic as pure `core/domain` files with host tests; VM edits only inside one's own screens' functions, new ones appended to one's own block; textual conflicts resolved by the integrator in slice order. |
| `AppRoot.kt` | each group, its own routes only | as above |
| `AccountTiles.kt` | A (165: `WalletStack` removal only) | `AccountTile`, `CompactTileBody` untouched (Home). |
| `RecurringScreen.kt` incl. `DueCard` | B | `DueCard` colour only (Home). |
| `Screens.kt`, `BillsScreen.kt`, `ReportsScreen.kt`, `ReviewParts.kt`, `SearchScreen.kt`, `WidePane.kt`, `EmptyStates.kt`, `FirstRun.kt`, `ExampleMonth.kt` | C (175, 176; `EmptyStates.kt` deleted in 180) | Empty lines and the Welcome only. |
| `androidApp/.../widget/**`, widget `res/xml` and drawables, core `WidgetSummary.kt`/`WidgetFeed.kt`, `iosApp/**`, `shared/src/iosMain/.../IosWidget.kt` | C | |
| `TripCards.kt`, `Components.kt` (`StatusChip`), `CategoryTiles.kt`, `SettingsParts.kt`, `MoreMenu.kt`, `Segmented.kt`, fonts | nobody | A change here is a new decision. |
| `tools/release_smoke.py`, `FrameLogDriveTest`, `MoreTestSupport.kt` | integrator | A group writes the needed change in its entry and may edit only its own helper in `MoreTestSupport.kt`. |
| `docs/PHASE2_PROGRESS.md`, `docs/PERFORMANCE.md`, `docs/REDESIGN.md` §8 | integrator | Builders write `../expenses_builds/redesign_build/p020_entries/<slice>.md`. |

**Slices.**

| Slice | Group | Scope | API 26 run | Home A/B | Est. days |
|---|---|---|---|---|---|
| 164 | — (first, on `redesign-0.20`) | `ListParts.kt`; the word-break check (androidTest helper); `UiConventionsTest` rule: no `testTag` after `clearAndSetSemantics`; `FrameLogDriveTest` rows Accounts open, Calendar month switch, Trip open (committed alone, in both builds); the integration scripts' skeleton | no | no | 1.0 |
| 165 | A | Accounts (header lines, groups, card rows with limit bar and due, "A balance looks wrong?" chooser, Archived fold, header +; `WalletStack` out) | yes (account and card dialogs, Fix balance keyboard) | no | 1.25 |
| 166 | A | Categories (white-thumb switch with counts, rows with tile, what is inside, total; Ideas row; Reorder mode; header +; the one query with its perf test) | yes (name dialog, editor) | no | 1.25 |
| 167 | A | Earlier spending (three numbered cards, fast form in card 2, note) + Import preview restyled | yes (fast form keyboard, date picker, PDF password) | no | 1.25 |
| 168 | A | Transfer candidates (total, one card each, Real spending / action with Undo, Mark all N, chooser) | yes (create-Cash dialog, menu) | no | 1.0 |
| 169 | A | Savings goals (cards with bar and chip, Take out / Put in, header +) | yes (two dialogs with keyboard) | no | 0.5 |
| 170 | B | Repeating (monthly total and share, Waiting for you, Coming up, the yearly sentence with its switch; `DueCard` amber; header +) | yes (amount dialog, editor date picker) | at integration | 1.0 |
| 171 | B | Subscriptions (yearly headline, rows with the bell, ⋯ Not a subscription, amber price line) | yes (menu) | no | 0.5 |
| 172 | B | Calendar (tints, ring, amber dot, legend, day panel, link to Activity; flat under Hide) | no | no | 1.0 |
| 173 | B | Lent and borrowed (headline, people card, I gave / I got, waiting cards; person page restyled) | yes (Got it back keyboard) | no | 1.0 |
| 174 | B | Trip page (hero with status and a-day, day bars with dashed line, Where it went, tag switch, All N entries, End the trip, How?) + Trips list and form restyled; `TRAVEL_MODE.md` | yes (dialogs, form date picker and keyboard) | no | 1.5 |
| 175 | C | First run (Welcome and the Example card as the board; D4 kept; `HOME_NUDGES.md`) | yes (`AaaFirstLaunchTest`, onboarding) | at integration | 0.75 |
| 176 | C | Empty states: `EmptyLine` on Home, Bills, Reports, To review, Search, wide pane | no | at integration | 0.75 |
| 177 | C | Android widgets: all five restyled (figure per decision 43, bar, chips, +, hidden/locked), previews, `load` timed | yes (Glance content tests; a placed widget only on 34) | no | 1.5 |
| 178 | C | iPhone widgets and Lock Screen (accent from the app, Small and Medium restyled, round Add, one-line figure; `publish` timed) | no (iOS unit, simulator gallery) | no | 1.25 |
| 179 | C | iPhone checks (P17): the 5 simulator failures, `testEveryMoreScreenOpens` + Accounts, Travel mode, Earlier spending, Transfer candidates; pictures at 375 pt and a large phone, light/dark, large Dynamic Type | no (full simulator suite) | no | 1.5 |
| — | integrator | Integration pass: merge in slice order, `./gradlew check`, device batches A/B/C on both APIs, the Home A/B, 16-config pictures, iOS unit | both | yes (once) | 1.5 |
| 180 | integrator | States sweep (P15): dark, Hide amounts, over budget and 360 dp/200% on every screen of 0.17–0.20 with the word-break check; HomeDark/HomeHidden/HomeOver/LargeText against the boards; `EmptyStates.kt` deleted; fixes | yes | if Home changes | 1.5 |
| — | integrator | Release 0.20.0 gate (P18): Play pictures (24), release notes, versions, every 0.19 gate row on the artifact commit + upgrade from 0.19.0 with a placed widget, restores from 0.19.0, the iPhone install | both | yes (gate rows) | 2.0 |

Group days: A 5.25, B 5.0, C 5.75 (in parallel); 164 1.0; integration 1.5; 180 1.5; gate 2.0. **Total about 22 engineer-days** (REDESIGN's estimate for 0.20 was 18 to 27); elapsed about 12 working days (164, then the longest group, then integration, 180 and the gate in a row).

**Rules for every slice (lessons from 0.19).**
1. **Each builder checks its own pictures at 360 dp/200% before handing over.** In 0.19 every mid-word break ("le ft", "Barbequ e", "Bangalo re", "Amazo n Pay", a weekday cut to "TU") was found by the integrator. The builder takes and reads at least light 360 200%, light 393 100%, dark 393 Hide amounts for every screen the slice changes, and the slice's layout test runs the word-break check on them; an item at the end of a row uses `TrailingOrBelow`. The integrator retakes the full 16 configs only to confirm.
2. **No word broken, by test.** The check of Slice 164 fails on a line that ends inside a word; it runs in each slice's own layout test (360 dp, 200%) and over every screen in Slice 180.
3. **Tag before `clearAndSetSemantics`.** Four 0.19 slices (157, 158, 159, 162) lost a tag that way and found it only on a device; Slice 164's `UiConventionsTest` rule makes it a host failure.
4. **The integrator's work is chained scripts that each fit one run.** 0.19's integration ran out of its request budget twice (as the 0.13 gate and Slice 113 did). The work is split into numbered scripts outside the repository (`../expenses_builds/redesign_build/integrate020/`: 01 merge in slice order, 02 host check, 03a/b/c device batch per group and API, 04a/b/c pictures per group, 05 Home A/B, 06 iOS; gate g1 to g8), each idempotent, each under about 45 minutes of device time, each writing a `done/<step>` marker and a short summary; a run starts at the first missing marker and does one or two steps, so a cut-off run loses at most one step and the next run needs no re-reading of logs.
5. **Perf tests assert the worst case, not the median.** 0.19's `CaptureOverviewPerfTest` asserted a median and still saw one 26.2 s read, which was a 70 to 91 s rebuild older than 0.19 (Slice 163). Every new or changed perf test asserts the worst of at least 9 runs on the 100,000-entry seed, with one scenario where the write lock is busy (To review's rebuild with 120 texts waiting).
6. **A new read is timed in its own slice.** A slice that adds a read (166's Categories query, 177's widget `load`, 178's `publish`) times it on the 100k seed before it is called done, by rule 5, not at the gate.
7. **Shared code first, then slices in number order.** Slice 156 drew Slice 159's code and had to be split at integration. Everything two groups need is in Slice 164; within a group the slices are built in their order; no slice draws a later slice's code.
8. **Device time is scheduled.** One emulator at a time on this host. Each group runs its device batch in its own slot through the emulator lock, at most one batch (about 45 minutes) per hold, on a cold-booted, wiped AVD, with the order-sensitive classes in their places (`Aaa*` first, `Zz*` last). In 0.19 Slice 156 never ran its classes because the lock was held when its budget ran out, and `AlertsUiTest` failed on an AVD missing the permission `AaaNotifPermissionResumeUiTest` grants.
9. **Known flakes are read against the base.** `TripModeUiTest` (API 34), the `AlertsUiTest` notice pair run alone, `LoansUiTest`'s person chip, `UiS7DeviceTest`'s back gesture, `UiS135AddLayoutTest`'s switch icon on API 26, `UxPolishUiTest`'s rule bar: a failure there counts only if it fails alone on the tip and passes alone on `main`.
10. **Entries, not shared logs.** Builders write `p020_entries/<slice>.md` (built, tests moved old → new, what ran, decided in the owner's absence, not verified); only the integrator writes `PHASE2_PROGRESS.md`, `PERFORMANCE.md` and §8.
11. **iPhone.** iOS unit on every slice; `ExpensesUITests.testEveryMoreScreenOpens` on every slice that changes a More place (from 179 it also opens Accounts, Travel mode, Earlier spending and Transfer candidates); the full simulator suite only in 179 and at the gate, with a whole run budgeted for it (60 to 200 s per UI test on this host). The phone's signing is renewed before 21 Dec 22:52 IST.
12. The rules of the 0.19 plan (lessons from 0.18: callers' layout classes when a shared part changes, tests moved with the component, identical frame driver, alternate-and-minima timing, `./gradlew check` before device runs, Hide/200% pictures, tools updated with navigation changes, no date-dependent test, iPhone each slice, the gate on the exact artifact commit) still hold.

**Status (2026-12-16).** Slices 164 to 179 and two fixes (the `allocate` overflow, Add keeping its last draft on iPhone) are integrated on `redesign-0.20` one commit per slice (`4f5ad8c` … `e76dae3`, records `780f12c`); the integration pass ran (host check, every group's and the core device classes and the full suite on API 34 and 26, the perf tests, the Home, frame and Search A/Bs, pictures of every changed screen in 16 configs, iOS unit and the full simulator suite). Every Android failure is a known flake read against `main`; the iPhone notification check failed 1 of 5 alone on the tip and 0 of 5 on `main` (no 0.20 change there; watched at the gate). See `docs/PHASE2_PROGRESS.md`, "Release 0.20 integration". Next: the owner's review of all slices' pictures, then Slice 180 (it also takes the word breaks the check found on four 0.18 screens) and the gate.

**Owner's decisions (2026-12-16, on the integration's and Slice 180's findings: "go with recommendations").** Kept as they are: a row's amount beside its words at 393 dp/200% while they keep 140 dp (the "crowded rows"); the 4×2 widget hidden by Hide amounts or App lock without quick-add chips; Home's over-budget card as decided in 0.17 (red-washed, "Everything you spend now is over the limit."), not the board's white card and tile; the two cuts with "…" at 360 dp/200% ("Edit lent or borrow…" in the Add form's title, "ICICI Amazo…" in Home's folded Accounts line). Changed: the Today 2×2 widget's bar turns amber (the theme's watch colour, the due card's) when the day's spending is over the day's amount (a fixup of Slice 177); To review card dates stay on one line (in Slice 180). Slice 180 (the states sweep) and the fixups of 174 and 177 were built on `redesign-0.20-180`, which rewrote the history from Slice 174; with the owner's approval `redesign-0.20` was moved to that branch's tip (force-pushed). Next: the 0.20.0 gate on the version-bump commit.

**Status update (2026-12-16).** 0.20 is built and gated: Slices 164 to 180 and two fixes, released as Android 0.20.0 (50) and iPhone 0.20.0 (47) from `9cb1c55` on `redesign-0.20` (every gate row ran on that commit's build; "Release 0.20.0 gate" in `docs/PHASE2_PROGRESS.md`). Gate: `./gradlew check` 3,164 tests, 0 failures; the full device suite 1,256 passed on API 34 and 1,252 on API 26, none failed; iOS unit 44/44 and the simulator suite 22/22; the release smoke 14/14 on API 34 (after `tools/release_smoke.py` was brought to the 0.20 widget and the Details sheet, `2947207`); upgrades from 0.19.0 with a placed widget and from 0.10.6, and restores of backups made by 0.19.0 to 0.10.6, all keep the data. The AAB `Expenses-0.20.0-play-sms-code50.aab` is built and checked (version 50, owner key, 17 permissions, no INTERNET), the IPA built for the phone (signing to 21 Dec 22:52 IST), 24 Play pictures in `play_screens/final/`. Not merged to `main`, not uploaded, not installed on the phone: the owner decides.

**Status update (2026-12-23).** 0.20.0 is in production on Play as versionCode **51** (code 50 had already been used on Play; the only change of the rebuild is the code, "Release 0.20.0 gate (RupeeLog rebuild)" in `docs/PHASE2_PROGRESS.md`). `main` is `32271677`. The redesign (0.17 to 0.20) is finished; 0.21 is the first release of new features after it.

### 0.21 plan (approved by the owner 2026-12-24: every recommendation as written)

Branch `release-0.21` from `main` (`32271677`). Slices 181 to 186 are built **one after another** on that branch (no parallel groups: see decision 15), each stopped for review with its pictures in `../expenses_builds/redesign_build/<slice>/` and an entry in `docs/PHASE2_PROGRESS.md`, then the 0.21.0 gate on the exact artifact commit.

**What 0.21 adds, in plain words.**
1. **Settle up through UPI.** On a person you owe money to, "Pay via UPI" copies their UPI ID and opens the UPI app you pick; you pay there; when you come back the app asks "Did you pay Priya ₹650?" and only a Yes records it. On a person who owes you, "Ask for ₹650" sends a short message through the share sheet. Each person can have a UPI ID. The app never moves money and asks for no permission.
2. **Due dates for money lent or borrowed.** A person's balance can have a "due back by" date. It shows on the person and in the Lent and borrowed list, and a reminder comes on that day through the existing "Bill reminders" notifications, with its own switch.
3. **Split by percent or by shares,** next to "Equally" and "My amounts". The parts always add up to the bill to the paisa (the ledger's `allocate`).

Product context covered: FR-REC-06 (IOUs with due dates and reminders), FR-SPL-01 (percentage and shares; weights per group and item-level splits stay for later), FR-SPL-04 (UPI settlement, recorded as a settlement, matched to the captured UPI text; QR and Venmo/PayPal stay for later).

**Two findings that change the approved scope (please read decision 1 first).**
- **A filled-in `upi://pay` link to a friend's personal UPI ID is refused by UPI apps.** NPCI circular NPCI/UPI/2023-24/OC/76A (12 March 2024, in force from 1 April 2024), row 1: "Payer PSP shall ensure P2P Intent based transactions (Initiation mode '04' and '05') shall be disallowed." A `upi://pay` link opened from another app is exactly that "intent" payment. Developers of bill-splitting apps report the UPI app opening with the payee and amount filled in and the payment then failing after the PIN (for example https://www.dhruvvasisht.com/blog/upi-deep-links-p2p-settlements, 19 Dec 2026; the circular as reproduced at https://taxguru.in/finance/npci-circular-revision-transaction-limits-upi-merchants.html). Merchant checkouts still use such links; payments to people do not. Not tried on a phone here (no device runs in this turn).
- **There is no separate "settle up" for a split today.** A bill shared with friends adds their part to the person's balance (`PeopleStore.balances`: lent and borrowed entries, plus shares of shared bills, minus what friends paid for you), and the one "settle up" is the person page's "Priya paid it back" / "I paid it back" (`loan_settle`). So "settle a split" = the person page, plus (decision 11) a row per person on a shared expense's detail.

**Decisions (approved by the owner 2026-12-24: "go with recommendations").**

| # | Question | Recommendation |
|---|---|---|
| 1 | How "Pay via UPI" opens the UPI app, given the NPCI rule above | **Copy and open.** The Pay sheet shows "Pay Priya ₹650" (₹•••• under Hide amounts), her UPI ID with **Copy**, and the UPI apps on the phone (icon and name); a tap copies the UPI ID and opens that app at its own start screen, as its icon would (Android: the apps that answer `upi:` links, opened with their launch intent; no payment link is handed over). The person pastes the ID, types the amount, pays as they always do; then "Paid?" (decision 9). Not built: the filled-in `upi://pay` link, because compliant apps refuse it for a person. **Owner test before Slice 185's UI is fixed:** pay ₹1 from your own phone to a second UPI ID of your own through a `upi://pay` link (a debug-only button in 185's first commit, removed after) in Google Pay and PhonePe; if both complete, a second button "Open with the amount filled in" is added under the app list with the line "Some UPI apps refuse this for a person"; otherwise not. |
| 2 | "Ask for ₹X" when they owe you: a `upi://pay` link or a plain message | **A plain message through the share sheet**: "Hi Priya, please send ₹650.00 for Dinner (23 Dec) to chandu@okaxis. Thanks!" (the UPI ID only when you have given yours; "for …" only from a shared expense, decision 11). A link would be refused for the same reason as decision 1 when Priya taps it, and most chat apps do not make `upi://` tappable. A QR code to scan from your screen is the one in-person way the rule allows; it needs a QR encoder, and no library may be added: left for a later release (open question Q1). |
| 3 | Where UPI IDs live | A person's UPI ID is a new optional column `person.upi_id`, set on the person page ("UPI ID · Add"). Your own UPI ID is one setting `my_upi_id`, asked in the Ask sheet the first time (optional, editable there; no new settings page). Both checked by one pure rule `UpiId` in `core/domain` (trimmed, lower-cased, `name@handle`, letters, digits, `.`, `-`, `_` before the `@`, a handle of letters and digits after it, at most 100 characters), host-tested. |
| 4 | A due date on each lent or borrowed entry, or on the person's balance | **On the person's balance** (`person.due_day`, a calendar day like a trip's). One date per person says what people mean ("Priya pays me back by 15 Jan") and needs no guess about which part payment paid which loan. It is **removed when the balance with that person reaches zero**, in the same transaction as the entry that settles it (one indexed sum for that one person, only on a write that names a person; timed with the Home A/B in Slice 183), so a later loan never inherits an old date. |
| 5 | Where the due date is set | **On the person page only** ("Due back by" when they owe you, "Pay back by" when you owe them; a date picker; Remove). The Add form and its Details sheet do not change (the `add` tag and about 100 test files: rule P4 of the redesign). |
| 6 | When the reminder comes | Once, on the due day, from the reminder hour of Bill reminders (9 am by default); if the phone could not show it that day (off, permission), at the next check within 7 days, once. No daily "overdue" nag: the list and the person page say "overdue since 2 Jan" in amber, in words. No exact alarm: the hourly WorkManager check on Android (`NotificationWork`), handed to iOS ahead of time like bills (`NotificationService.plannedFor`). |
| 7 | Its switch, channel, quiet hours and Pause suggestions | A new switch **"Money lent or borrowed"** (`notif_loans`, on by default) in the Bills group of Notifications, greyed while the bills switch is off, like Card statements; line "On the due day, from 9 am". Channel: the existing **Bill reminders** (`bills`); no new channel, its description becomes "A repeating expense, a card bill or money lent or borrowed that is due" (name and id unchanged: `IdentifierGuardTest`). Quiet hours hold it like every notice. **Not paused** by Pause suggestions: a date the person set is a commitment, like a due bill (`NudgePause.pausesNotice` false; `docs/HOME_NUDGES.md`'s "Not paused" list gains it). Hide amounts and App lock take the amount out (`NoticePrivacy`); the lock screen shows "Money lent or borrowed is due". A tap opens the person page. |
| 8 | Does a due date feed Home or "Also waiting" | **No, not in 0.21.** A Home nudge needs a read on Home open (rule 5) and a change of the `HomeNudge` order and of `docs/HOME_NUDGES.md`; the reminder and the Lent and borrowed list carry it. More's Lent and borrowed row line is unchanged (0.18 decision 15: More subtitles only from data already loaded). If wanted later: it would join **Bills due** (a commitment with a date), with the Home timing A/B. |
| 9 | "Paid?" after the hand-off | When the app comes back from the UPI app, a sheet asks "Did you pay Priya ₹650?": **Yes, record it** records an "I paid it back" settlement at once (from the account of your last settlement with anyone, else the default account; both shown on the sheet as a chip you can change) with "Recorded · Undo"; **Change amount** opens today's lent-or-borrowed form filled in (part payments); **Not yet** records nothing. The question is kept in memory; if the phone closed the app meanwhile it waits as one row on that person's page ("Paid ₹650 to Priya? Yes · No") for 24 hours, in a local setting that is never in a backup. Nothing is read on Home open for it. |
| 10 | Percent and shares: what is stored, and the rules | **Only the amounts** (`entry_share`, as today): no schema or backup change, and every older app reads such an expense. Re-opening it shows "My amounts" with those amounts (or "Equally" when they are equal). Percent: each friend's percent with up to 2 decimals, your part is the rest and must stay above 0 (today's rule for "My amounts"). Shares: whole numbers 1 to 99 for you and each friend, `−`/`+` buttons of 48 dp and the field. Amounts from `allocate` with you first in the list, so an odd paisa stays with you, as "Equally" does. One rule in `core/domain` (`BillSplit.byPercent`, `BillSplit.byShares`) used by both the Add form and the entry's split dialog; `EntryDraft` gains `splitBy` and `splitWeights` so a restored draft keeps the typed percents. |
| 11 | "From a split's settle-up" | On the detail of an expense shared with friends: one quiet row per person under "Shared with …": "Priya owes ₹350 of this · Ask" (decision 2's message with "for <this expense>") or, for an expense a friend paid, "You owe Arjun ₹400 of this · Pay" (decision 1's sheet; Yes records ₹400 to Arjun). The person page stays the place for the whole balance. |
| 12 | The bank text of a UPI settlement in To review | **Matched, so it is not added twice.** Today `entriesNearDebit`/`entriesNearCredit` look only at expenses, transfers, income and refunds, so the debit text of "I paid Priya back ₹650" arrives as a new expense with no warning. 0.21 adds settlements to both (money paid to a person against a debit, money received against a credit): "Looks like one you already added: Paid Priya on 23 Dec" (the person decides, as for any likely match). |
| 13 | UPI outside India | The Pay and Ask buttons show only when the ledger's base currency is INR. UPI IDs can still be stored. |
| 14 | Backups | **No version change**: a file stays version 1 (2 with files). `people[]` gains `upi` and `dueDay`, left out when absent; `settings` gains `notif_loans` and `my_upi_id`. Older backups restore exactly as before. **A 0.21 backup restored into 0.20 works and is not refused**: 0.20 reads everything it knows and leaves out the UPI IDs, the due dates, your UPI ID and the new switch (it ignores unknown keys, and it restores only the settings on its own list); a split by percent is stored as amounts, which 0.20 reads. Refusing would cost the person every entry for the sake of three optional fields. |
| 15 | Parallel groups | **No.** Only the split work (182) is independent of the rest, it is 1.5 days, and it shares the entry's split dialog with 185's entry rows; a parallel group saves about a day and costs an integration pass of about a day. Sequential slices 181 to 186. |
| 16 | Where the plan lives | In `docs/REDESIGN.md` §8 after 0.20 (the release history is there), and `AGENTS.md`'s "Current work" names 0.21 and this plan (Slice 181). |
| 17 | iPhone: opening a UPI app | iOS cannot list apps by the links they answer. The Pay sheet on iPhone has **Copy UPI ID** and buttons for Google Pay, PhonePe, Paytm and BHIM opened by their own link schemes with nothing in them (`openURL`; a failed open says "That app isn't on this iPhone"). The schemes are **not verified** here: Slice 185 checks each on the owner's iPhone; one that does not open is left out, and with none the iPhone gets Copy only. No `LSApplicationQueriesSchemes` (needed only for `canOpenURL`, which is not used). |
| 18 | Versions | Android versionCode **52** in Slice 181's first commit (`docs/RELEASE_CHECKLIST.md` step 4: the number in the file is the next unused one), versionName **"0.21.0"** and iPhone **0.21.0 (48)** in the gate's version commit. |
| 19 | Play pictures | The 24 of 0.20.0; 19 (Lent and borrowed) retaken with a due date; one new: 25, a person page with "Pay via UPI" and a due date. 25 in all. |

**Android manifest (exactly what is added, and why).** One entry inside the existing `<queries>` of `androidApp/src/main/AndroidManifest.xml`:

```xml
<!-- Settle up: the UPI apps on this phone, so the person can pick one and it opens at its own start screen (this app starts no payment) -->
<intent>
    <action android:name="android.intent.action.VIEW" />
    <data android:scheme="upi" />
</intent>
```

Why: on Android 11 and later an app sees only the other apps it declares. This entry lets `PackageManager.queryIntentActivities` list the apps that answer `upi:` links and `getLaunchIntentForPackage` open the chosen one. It is **not a permission**: it is not in the permission list, not on Privacy's "Asks for" list (read from the installed app), not a Play declaration (that is `QUERY_ALL_PACKAGES`, which is not used). Opening an app or the share sheet needs nothing else. No INTERNET, no new permission, no new library: the gate's manifest comparison expects exactly the version and this `<intent>` to differ, 17 permissions, RECEIVE_SMS in the SMS build, no INTERNET. The Play manifest (`src/play`) inherits it.

**iPhone.** `Info.plist` unchanged (decision 17). The share sheet (`UIActivityViewController`, already used for backups) gets a text item; copying to the pasteboard asks nothing (only reading does).

**Play.** The app still does not provide payments or money transfer: it copies an ID and opens the person's own UPI app, which is the one that pays. **Financial features declaration: unchanged, "My app doesn't provide any financial features"** (Play's list: banking and loans, payments and transfers, purchase agreements, trading, support services; https://support.google.com/googleplay/android-developer/answer/13849271). Lent and borrowed between friends is a record, not lending; due dates do not change that. Data safety: unchanged (nothing collected; UPI IDs stay on the phone). Listing: one line added (below). `docs/PLAY_LISTING.md`'s "Financial features" paragraph gains: "Settle up opens the person's own UPI app; RupeeLog never handles money." The App Store's privacy answers are unchanged.

**Listing and privacy-policy lines (written in the gate; the hosted policy is updated before the upload).**
- Listing, full description, replace "Lent and borrowed money with people; repeating bills." with: "Lent and borrowed money with due dates and a reminder; split a bill equally, by amounts, by percent or by shares; settle up by copying a friend's UPI ID into your own UPI app (RupeeLog never moves money)."
- `docs/PRIVACY_POLICY.md` and `docs/site/privacy.html`: in "What the app stores" add "the people you lend to or share bills with, their UPI IDs and due dates if you add them, and your own UPI ID if you give it"; a new bullet under "Things you can choose": "**Settling up through UPI.** Pay via UPI copies the person's UPI ID and opens the UPI app you choose; the payment happens in that app, and RupeeLog does not see it or send anything. Ask for money opens your phone's share sheet with a message you see first; nothing is sent unless you send it in the app you pick." Effective date moved to the release date. The Android permissions paragraph is unchanged (the `<queries>` entry is not a permission).

**Data and schema.**
- `person` gains `upi_id TEXT` and `due_day INTEGER` (days since 1970-01-01, the phone's calendar day). Added the way every column since 0.10 was: in `Schema.sq`, and in `SchemaUpgrade.ensureLatest` as `ALTER TABLE person ADD COLUMN …` when missing (the app still has no `.sqm` files), `databases/1.db` regenerated (`:core:storage:generateCommonMainExpensesDbSchema`). A 0.20 database gets the two empty columns on its first open; nothing else changes.
- `SchemaFrom0200Test` (host, like `SchemaFrom0180Test`, with a `schema-0.20.0.sql` resource taken from `main`'s schema): a 0.20.0 database with people and lent, borrowed and shared entries opens, gets both columns, keeps every row, and the balances are the same.
- Backups: decision 14; `docs/BACKUP_FORMAT.md`'s `people` and `settings` lines updated in the same slice (`BackupFormatDocTest` reads it). Restore: a person already on the phone keeps its name (as today) and takes the file's UPI ID or due day only where it has none; a UPI ID that fails `UpiId` or a day outside 2000-01-01 to 2099-12-31 is dropped.
- A backup of a 0.20 ledger made by 0.21 is byte for byte the same payload as 0.20's (the new keys are absent when empty: `@EncodeDefault(NEVER)`, as `trips`): a host test, and a gate row.

**Slices.**

| Slice | Scope | API 26 run | Home A/B | Est. days |
|---|---|---|---|---|
| 181 | Foundation: versionCode 52; `person.upi_id`, `person.due_day` (Schema.sq, SchemaUpgrade, 1.db); `PeopleStore` (upi, due, clear-on-zero helper); `UpiId`; backup keys and restore rules; `BACKUP_FORMAT.md`; `SchemaFrom0200Test`; REDESIGN §8 and AGENTS.md. No screen changes. | no | no | 1.0 |
| 182 | Split by percent and by shares: `BillSplit.byPercent`/`byShares` on `allocate`; `EntryDraft.splitBy`/`splitWeights` through `EntryDrafts.build`; Add form Details sheet chips Percent and Shares with their fields and summary; the entry's split dialog the same | yes (sheet and dialog keyboards) | no | 1.5 |
| 183 | Person page: "UPI ID" row and dialog, "Due back by"/"Pay back by" row with date picker and Remove; the list's due line ("due 15 Jan", amber "overdue since 2 Jan"); due cleared when a write brings the balance to zero | yes (date picker, keyboard) | **yes** (the save path) | 1.25 |
| 184 | The due-day reminder: `NoticeKind.LOAN_DUE`, planner, `NotificationService` (check and `plannedFor`), pause/privacy rules, channel description, tap → person page (Android action, iPhone link), `notif_loans` row, iPhone timing note | yes (notification permission before 33) | no | 1.0 |
| 185 | Pay via UPI: platform ports (UPI apps, open one; iPhone schemes per decision 17), the `<queries>` entry, the Pay sheet on the person page and the entry's per-person rows (decision 11), "Paid?" with one-tap record and Undo, the pending row; owner's ₹1 test first (decision 1) | yes (clipboard, sheet) | no (no new read on Home; the record goes through the save path timed in 183) | 1.75 |
| 186 | Ask for ₹X (sheet, your UPI ID, share text through a new `shareText` port on both phones) + To review matching of settlements (decision 12) with its timing | yes (share sheet, keyboard) | no | 1.0 |
| — | Release 0.21.0 gate | both | yes (gate rows) | 2.0 |

Slices: 7.5 engineer-days; with the gate about **9.5**. Elapsed about the same (sequential).

**Tests per slice** (each slice's class list is a fresh grep of the tags, words and composables it changes, over `androidApp/src/androidTest` and `iosApp/UITests`; every slice runs `./gradlew check` first and iOS unit `tools/ios_build.sh unit`).
- **181.** Host: `SchemaUpgradeTest`, new `SchemaFrom0200Test`, `PeopleStoreTest` (+ UPI ID, due day, cleared at zero), new `UpiIdTest`, `BackupStoreTest`, `BackupErasRegressionTest`, `BackupFormatDocTest`, new `PeopleBackupTest` (old file restores; round trip; fill-only-where-none; a 0.20 ledger's payload byte-identical; the 0.20 shape of `BackupPerson` decodes a 0.21 file and drops the new keys). Device: none (no screen).
- **182.** Host: `EntryDraftTest`, new `BillSplitWeightsTest` (every split adds up to the bill; 33.33% × 3; 1-paisa and 2-paisa bills; 0.01%; amounts over ₹3 crore, where `allocate`'s 128-bit path matters; the odd paisa with you; your part 0 refused). Device: `SplitBillUiTest` (new cases for both modes), `UiS138DetailChangeTest`, `UiS2DetailTest`, `UiS135AddLayoutTest` and `UiS0LayoutTest` (the Details sheet is part of Add), the word-break check at 360 dp/200%; both APIs.
- **183.** Host: `PeopleStoreTest` (clear at zero for lent, shared and friend-paid balances). Device: `LoansUiTest`, `UiS173LoansTest`, new `UiS183PersonPageTest` (UPI ID saved and refused; due set, shown in the list, removed; overdue in words; cleared after "paid it back"); dates relative to today (rule 8 of 0.19). iPhone: `testEveryMoreScreenOpens`. Home timing A/B: `PerformanceBudgetTest`, `RefreshBudgetTest`, `RefreshBudgetUncategorisedTest`, `HomeListTest` (API 26, cold boot with `-wipe-data`, base/new alternated, the same test APK against both apps).
- **184.** Host: `NotificationsTest` (domain), `NotificationServiceTest`, `NotificationPlannedForTest`, `NudgePauseTest`, `NoticePrivacyTest`; `NotificationService.check` timed on the 100k seed, worst of 9, before and after. Device: `AlertsUiTest`, `NotificationsTest`, `NoticePrivacyUiTest`, `IdentifierGuardTest` (channels unchanged), new `UiS184LoanReminderTest` (due today → one notice on `bills`, not again; switch off → none; quiet hours → later; paused → still sent; Hide amounts → no amount; tap → person page), with `AaaNotifPermissionResumeUiTest` first in the batch. iPhone: iOS unit (the planned-ahead list includes the due day).
- **185.** Host: new `UpiHandoffTest` (the pending question: kept, expired after 24 h, answered once). Device: new `UiS185UpiPayTest` with a stub activity in the test APK that answers `upi:` links and `Instrumentation.ActivityMonitor` (no new library): the app is listed, a tap copies the UPI ID (read back from the clipboard) and opens it with its launch intent and no `upi://pay` data; back → "Paid?" → Yes records one settlement, Undo removes it; Not yet records nothing; no UPI app → Copy only; base currency not INR → no button; `LoansUiTest`, `UiS173LoansTest`, `UiS138DetailChangeTest`; `tools/check_release_keeps.py` on a release build (the manifest changed). iPhone: `testEveryMoreScreenOpens`; the schemes on the owner's iPhone (decision 17).
- **186.** Device: new `UiS186AskTest` (the message's words with and without your UPI ID, through a share chooser caught by `ActivityMonitor`), `DuplicatesUiTest` and `PairingUiTest` (+ a settlement matched by a debit text and by a credit text), `CaptureOverviewPerfTest` run alone (the rebuild with 121 waiting under its 5 s limit) and the plan of `entriesNearDebit` read with `EXPLAIN` on the 100k seed before and after.

**Tags.** **No existing tag moves, so there is no old → new list.** Every existing tag and visible word stays: `split_mode_0..2`, `split_amount_*`, `split_summary`, `detail_split_mode_0/1`, `detail_split_amount_*`, `loan_row_*`, `loan_state_*` (its words stay "owes you" / "you owe": the due goes on its own line), `loan_balance`, `loan_settle`, `notif_*`. New: `split_mode_3` (Percent), `split_mode_4` (Shares), `split_percent_<name>`, `split_shares_<name>`, `split_shares_me`; `detail_split_mode_3`, `detail_split_mode_4`, `detail_split_percent_<id>`, `detail_split_shares_<id>`, `detail_split_shares_me`; `loan_due_<name>` (list), `loan_upi_row`, `loan_upi_field`, `loan_upi_save`, `loan_due_row`, `loan_due_remove`, `loan_pay_upi`, `loan_ask`, `loan_paid_pending`; `upi_sheet`, `upi_copy`, `upi_app_<n>`, `upi_none`; `paid_sheet`, `paid_yes`, `paid_change`, `paid_not_yet`; `ask_sheet`, `ask_my_upi`, `ask_share`; `detail_settle_<personId>`; `notif_loans`. If a slice has to move a tag after all, it is moved, not deleted, and the slice's entry lists old → new.

**Pictures (16 configs as in 0.20: 393 and 360 dp, light and dark, 100%, 150% and 200% text, Hide amounts on).** Each builder reads at least light 393 100%, light 360 200%, dark 393 Hide amounts before showing the slice. Screens: 182 Add Details with Percent and with Shares, the entry's split dialog in both modes; 183 the Lent and borrowed list with a due and an overdue person, the person page (UPI ID, due row, both directions), the UPI ID dialog, the date picker; 184 Notifications (the new row, on and greyed), the reminder in the shade (Android 34 light and dark, iPhone); 185 the Pay sheet (with apps, with none, iPhone), "Paid?" sheet, the pending row, a shared expense's detail with the per-person rows; 186 the Ask sheet with and without your UPI ID, To review with a matched settlement. Before pictures from `main` (`32271677`).

**Release 0.21.0 gate (the rows of 0.20.0, on the exact artifact commit).**

| Gate | What passes |
|---|---|
| `./gradlew check --rerun-tasks --continue` | exit 0, 0 failures |
| Full device suite, API 34 and API 26 (chunks of 24, cold boot each) | 0 failed; a failure counts only if it fails alone on the tip and passes alone on `main` (0.20 rule 9) |
| iOS unit (`tools/ios_build.sh unit`) and the full simulator suite (`tools/ios_build.sh test`) | all pass (0.20.0: 44 of 44, 22 of 22) |
| Release AAB (`bundlePlaySms`), APK (`assembleRelease`), universal APK | badging `0.21.0` / `52`; owner key; `check_release_keeps.py` exit 0; manifest against 0.20.0 (code 51): only the version and the `upi` `<queries>` intent differ; 17 permissions; RECEIVE_SMS present; no INTERNET |
| Release smoke (`tools/release_smoke.sh --no-build`) | API 34 14 of 14; API 26 7 passed, 7 skipped |
| Upgrade from installed 0.20.0 (code 51) with data and the 4×2 widget placed | backup payload byte for byte the same before and after; the two columns exist; key files and channels (ids and names) unchanged; the widget kept |
| Upgrade from 0.10.6 | payload identical |
| Restores into a fresh 0.21.0: backups of 0.20.0, 0.19.0, 0.18.0, 0.17.0, 0.16.1, 0.10.6 | each restores and backs up again verified |
| **New:** a 0.21.0 backup with UPI IDs, due dates and a percent split restored into 0.20.0 (code 51) | restores; entries, balances and the split's amounts equal; UPI IDs, due dates and the switch absent; no refusal |
| Home timing A/B against `main` (and the frame A/B if Home files changed) | within the 20% rule |
| Play pictures | 25 (decision 19), read |
| Release notes; listing line; privacy policy and `docs/site/privacy.html` | written; the hosted policy published before the upload |
| iPhone Release app and IPA | 0.21.0 (48); `codesign --verify --deep --strict`; installed over the existing app on the owner's phone, data confirmed by the owner |
| Real Android phone (`RELEASE_CHECKLIST` step 6 + this release) | install over 0.20.0, data kept; a due date set and its reminder; Pay via UPI opens your UPI app; "Paid?" records; Ask opens the share sheet |

**Risks and open questions (each with the recommended answer).**

| # | Risk or question | Recommendation |
|---|---|---|
| R1 | The NPCI rule means no app can fill in a payment to a person reliably | Decision 1: copy and open, plus the owner's ₹1 test; the words never promise a filled-in payment. |
| R2 | A UPI app changes its start screen, or none is installed | The UPI ID is always copyable; with no app the sheet says "No UPI app on this phone" and offers Copy only. |
| R3 | The same money counted twice: a settlement recorded by "Paid?" and the bank's debit text added from To review | Decision 12 (match it); the person still decides. |
| R4 | "Paid?" answered Yes when the payment failed | One-tap Undo; the entry is an ordinary settlement anyone can delete; the sheet's line says "Only if the money left your account". |
| R5 | A stale due date on a new loan | Cleared when the balance reaches zero (decision 4), tested for all three kinds of balance (lent, shared, friend-paid). |
| R6 | A due date set for today after the reminder hour | Sent at the next hourly check (Android) or planned at once (iPhone); not "missed". |
| R7 | Android Doze delays the hourly check | Accepted (no exact alarms by rule); the reminder may come later that morning. |
| R8 | Play reviewer reads "UPI" and "Pay" as payment features | Wording "opens your own UPI app; RupeeLog never moves money" in the listing and on the Pay sheet; declaration unchanged (Play section). |
| R9 | Other people's UPI IDs are personal data (DPDP) | Stored only on the phone and in the person's own backups (sealed when a passphrase is set); the privacy policy says so; never in logs, feedback e-mails or notifications. |
| R10 | Five split chips at 360 dp/200% in the Details sheet | They wrap (FlowRow); `UiS135AddLayoutTest` and the word-break check in 182. |
| R11 | iPhone signing: renewed, the profiles now expire 30 Dec 2026 23:46 IST; a dev profile lasts about a week | Renew once more before the 0.21 gate, from `main` (Xcode signed in, `tools/ios_refresh.sh --force-new-profile`, profiles backed up first). |
| Q1 | A QR code for "Ask" (the friend scans your screen) | Later release: needs a QR encoder written in the app (about 2 days with tests; no library allowed). |
| Q2 | Should your part of a split be allowed to be 0 (you paid for friends only)? | Not in 0.21: today's rule for every mode is "more than 0", and changing it touches "My amounts" too. |
| Q3 | Should the split remember "by percent" when re-opened? | No (decision 10): it would need a new column and backup key for little use; the amounts are what count. |
| Q4 | A due date set from the "I gave money" form | Not in 0.21 (decision 5); if wanted, a chip in the Details sheet in a later release with the Add classes. |
| Q5 | Reminders for overdue money after the day | Not in 0.21 (decision 6); the amber "overdue since" line stays until it is paid or the date is removed. |
| Q6 | "Ask" reminders to the friend (the app sending them anything) | Never: the app sends nothing; Ask is the person's own share. |

**Rules for every slice.** The 0.20 plan's twelve rules hold (pictures read by the builder, the word-break check, tags before `clearAndSetSemantics`, perf tests by the worst of 9 on the 100k seed with To review's rebuild busy, a new read timed in its own slice, device time through the emulator lock, known flakes read against `main`, iPhone each slice, the gate on the exact artifact commit). Added for 0.21: **no device action moves money except the owner's own ₹1 test in 185**; the slice that adds a notice kind runs every class that names `NoticeKind`; nothing in 0.21 reads on Home open.
