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
| 7 | **App lock** (`LockScreens.kt`) | Lock screen: one icon, "Expenses is locked", Unlock, "Use phone PIN instead"; widgets show no figures while locked. |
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
