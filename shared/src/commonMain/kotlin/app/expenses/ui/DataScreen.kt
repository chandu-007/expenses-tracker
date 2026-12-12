package app.expenses.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextAlign
import app.expenses.core.domain.BackupNudge
import app.expenses.core.domain.LastBackup
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import app.expenses.BackupKeys
import app.expenses.core.domain.AttachmentRules
import androidx.compose.foundation.layout.FlowRow
import app.expenses.core.domain.AutoExportFrequency
import app.expenses.AutoExportUi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.expenses.DataUi
import app.expenses.fileCountText
import app.expenses.todayLocal
import app.expenses.nowMillis
import app.expenses.core.domain.BackupStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataScreen(
    state: DataUi,
    onBack: () -> Unit,
    onExportCsv: (String) -> Unit,
    onExportXlsx: (String) -> Unit = {},
    onExportFinancialYear: (uri: String, yearsBack: Int) -> Unit = { _, _ -> },
    autoExport: AutoExportUi? = null,
    onAutoFolder: (String) -> Unit = {},
    onAutoFrequency: (AutoExportFrequency) -> Unit = {},
    onAutoNow: () -> Unit = {},
    onAutoProtect: (passphrase: String?) -> Unit = {},
    onDeleteOldExcel: () -> Unit = {},
    onBackup: (String, String?) -> Unit,
    canShareBackup: Boolean = false,
    onShareBackup: (name: String, passphrase: String?) -> Unit = { _, _ -> },
    onOpenBackup: (String) -> Unit,
    onImportStatement: (String) -> Unit,
    onUnlock: (String) -> Unit,
    onRestore: () -> Unit,
    onCancelRestore: () -> Unit,
    onShown: () -> Unit = {},
    onIncludeFiles: (Boolean) -> Unit = {},
    autoRunning: Boolean = false,
    /** N-23 "Test a backup": a file was chosen to test, its passphrase was typed, the passphrase question was closed. */
    onTestBackup: (String) -> Unit = {},
    onTestUnlock: (String) -> Unit = {},
    onTestCancel: () -> Unit = {},
    /** How many accounts a backup carries (held by the app state), for the card's line. */
    accountCount: Int? = null,
) {
    val platform = LocalPlatform.current
    // how many photos and files a backup would carry is read when the screen opens
    LaunchedEffect(Unit) { onShown() }
    var pass by rememberSaveable { mutableStateOf("") }
    var pass2 by rememberSaveable { mutableStateOf("") }
    var openPass by rememberSaveable { mutableStateOf("") }
    val encrypting = pass.isNotEmpty()
    val passProblem = when {
        !encrypting -> null
        pass.length < platform.backupMinPassphrase -> "At least ${platform.backupMinPassphrase} characters"
        pass != pass2 -> "The two passphrases are different"
        else -> null
    }
    val today = todayLocal()
    val pickers = rememberFilePickers()
    // The passphrase for protected automatic copies is typed into a dialog and kept in memory only while it is open (not in saved state).
    var protectDialog by rememberSaveable { mutableStateOf(false) }
    var protectPass by remember { mutableStateOf("") }
    var protectPass2 by remember { mutableStateOf("") }
    val protectProblem = when {
        protectPass.length < platform.backupMinPassphrase -> "At least ${platform.backupMinPassphrase} characters"
        protectPass != protectPass2 -> "The two passphrases are different"
        else -> null
    }
    fun closeProtectDialog() { protectDialog = false; protectPass = ""; protectPass2 = "" }

    if (protectDialog && autoExport != null) {
        AlertDialog(
            onDismissRequest = ::closeProtectDialog,
            title = { Text(if (autoExport.protectedCopies) "Change the passphrase" else "Protect automatic copies") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("auto_protect_dialog")) {
                    Text(
                        "Each automatic backup is sealed with a key made from this passphrase, so the files in your folder or drive cannot be read without it. " +
                            "To save copies by itself, this phone keeps that key (not the passphrase) in its secure storage: the Keystore on Android, the Keychain on iPhone. " +
                            "So this protects the files in the folder, not your data from someone who holds your unlocked phone. " +
                            "If you forget the passphrase, copies made with it cannot be opened. No Excel file is saved while copies are protected." +
                            if (autoExport.protectedCopies) " Copies already in the folder keep the passphrase they were made with." else "",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = protectPass, onValueChange = { protectPass = it }, label = { Text("Passphrase") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth().testTag("auto_protect_pass"),
                    )
                    OutlinedTextField(
                        value = protectPass2, onValueChange = { protectPass2 = it }, label = { Text("Type it again") }, singleLine = true, isError = protectPass.isNotEmpty() && protectProblem != null,
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        supportingText = { if (protectPass.isNotEmpty()) protectProblem?.let { Text(it) } },
                        modifier = Modifier.fillMaxWidth().testTag("auto_protect_pass2"),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { onAutoProtect(protectPass); closeProtectDialog() }, enabled = protectProblem == null, modifier = Modifier.testTag("auto_protect_confirm")) { Text(if (autoExport.protectedCopies) "Change" else "Protect") }
            },
            dismissButton = { TextButton(onClick = ::closeProtectDialog, modifier = Modifier.testTag("auto_protect_cancel")) { Text("Cancel") } },
        )
    }

    state.pending?.let { p ->
        AlertDialog(
            onDismissRequest = onCancelRestore,
            title = { Text("Restore this backup?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState()).testTag("restore_preview")) {
                    Text("Made ${p.madeAt}. It holds ${p.entriesInFile} entries.")
                    Text("${p.newEntries} entries are new to this phone and will be added" + if (p.otherNewItems > 0) ", along with ${p.otherNewItems} other items (categories, budgets, repeating expenses…)." else ".")
                    Text("${p.alreadyHereEntries} are already here and will be left exactly as they are. Nothing is overwritten" + if (p.replacedRemoved > 0) "." else " or deleted.")
                    if (p.replacedNotRestored > 0) {
                        Text(
                            if (p.replacedNotRestored == 1) "1 entry in this backup was changed to another type later (an expense made a transfer, for example), so it will not be added again."
                            else "${p.replacedNotRestored} entries in this backup were changed to another type later (an expense made a transfer, for example), so they will not be added again.",
                            modifier = Modifier.testTag("restore_replaced"),
                        )
                    }
                    if (p.replacedRemoved > 0) {
                        Text(
                            if (p.replacedRemoved == 1) "1 entry on this phone was changed to another type in this backup, and this phone still has the older copy. The older copy will be taken away, so it is not counted twice."
                            else "${p.replacedRemoved} entries on this phone were changed to another type in this backup, and this phone still has the older copies. The older copies will be taken away, so they are not counted twice.",
                            modifier = Modifier.testTag("restore_removed"),
                        )
                    }
                    if (p.filesInFile > 0) {
                        Text(
                            "It also holds ${fileCountText(p.filesInFile)} (${AttachmentRules.sizeText(p.filesBytes)}): ${if (p.newFiles == 1) "1 is" else "${p.newFiles} are"} not on this phone and will be put back. Each is checked as it is restored; a damaged one is skipped and counted, never stopping the rest.",
                            modifier = Modifier.testTag("restore_files"),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = onRestore, enabled = !state.busy, modifier = Modifier.testTag("restore_confirm")) { Text("Restore") } },
            dismissButton = { TextButton(onClick = onCancelRestore, modifier = Modifier.testTag("restore_cancel")) { Text("Cancel") } },
        )
    }
    if (state.needsPassphrase) {
        AlertDialog(
            onDismissRequest = onCancelRestore,
            title = { Text("Passphrase") },
            text = {
                OutlinedTextField(
                    value = openPass, onValueChange = { openPass = it }, label = { Text("Passphrase") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth().testTag("open_passphrase"),
                )
            },
            confirmButton = { TextButton(onClick = { onUnlock(openPass); openPass = "" }, enabled = openPass.isNotEmpty(), modifier = Modifier.testTag("open_unlock")) { Text("Open") } },
            dismissButton = { TextButton(onClick = onCancelRestore) { Text("Cancel") } },
        )
    }
    if (state.testNeedsPassphrase) {
        // kept in memory only while the question is open, like the restore passphrase
        var testPass by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = onTestCancel,
            title = { Text("Passphrase") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This backup is protected. Type its passphrase to test it. Nothing on this phone changes.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = testPass, onValueChange = { testPass = it }, label = { Text("Passphrase") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth().testTag("test_passphrase"),
                    )
                }
            },
            confirmButton = { TextButton(onClick = { onTestUnlock(testPass); testPass = "" }, enabled = testPass.isNotEmpty(), modifier = Modifier.testTag("test_unlock")) { Text("Test") } },
            dismissButton = { TextButton(onClick = onTestCancel, modifier = Modifier.testTag("test_cancel")) { Text("Cancel") } },
        )
    }

    var sheet by rememberSaveable { mutableStateOf<DataSheet?>(null) }
    var fyDialog by rememberSaveable { mutableStateOf(false) }
    val xlsxType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    // the financial year (April to March) that today is in, and the one before: "Apr 2026 – Mar 2027"
    val fyStart = if (today.monthNumber >= 4) today.year else today.year - 1
    fun fyRange(start: Int) = "Apr $start – Mar ${start + 1}"
    if (fyDialog) {
        // 0.19 decision 14: the one row opens the two years; each choice keeps its tag
        AlertDialog(
            onDismissRequest = { fyDialog = false },
            title = { Text("Financial year summary") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Space.XS), modifier = Modifier.testTag("export_fy_dialog")) {
                    Text("Income, spending, spending by category and by month, April to March: one page for your records or an accountant. A summary, not tax advice.", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { fyDialog = false; pickers.createDocument("expenses-financial-year-this.xlsx", xlsxType) { it?.let { uri -> onExportFinancialYear(uri, 0) } } }, enabled = !state.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("export_fy_this")) { Text("This year · ${fyRange(fyStart)}") }
                    TextButton(onClick = { fyDialog = false; pickers.createDocument("expenses-financial-year-last.xlsx", xlsxType) { it?.let { uri -> onExportFinancialYear(uri, 1) } } }, enabled = !state.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("export_fy_last")) { Text("Last year · ${fyRange(fyStart - 1)}") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { fyDialog = false }, modifier = Modifier.testTag("export_fy_cancel")) { Text("Cancel") } },
        )
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(topBar = { ScreenHeader("Your data", onBack, "data_back") }) { padding ->
            // what a row far down the page did is told at the top: the page goes back up to say it (a result below the fold was never seen)
            val dataScroll = rememberScrollState()
            LaunchedEffect(state.status) { if (state.status != null) dataScroll.animateScrollTo(0) }
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(dataScroll).padding(horizontal = Space.L, vertical = Space.S), verticalArrangement = Arrangement.spacedBy(Space.M)) {
                SigningNotice()
                BackupCard(
                    state, accountCount, autoExport, supportsAuto = platform.supportsAutoExport, autoRunning = autoRunning,
                    onBackUpNow = { sheet = DataSheet.BACKUP }, onAutoSettings = { sheet = DataSheet.AUTO },
                    onWeekly = { on ->
                        // 0.19 decision 13: the switch is Off or Every week of the automatic copies; the first time it asks for the folder
                        if (!on) onAutoFrequency(AutoExportFrequency.OFF)
                        else if (autoExport?.folderName == null) pickers.openFolder { it?.let { uri -> onAutoFolder(uri); onAutoFrequency(AutoExportFrequency.WEEKLY) } }
                        else onAutoFrequency(AutoExportFrequency.WEEKLY)
                    },
                )
                // N-23 "Test a backup" and every other result: told here, under the card
                if (state.testing) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.S)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("Testing. Your data is not touched.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f).testTag("test_backup_busy"))
                }
                state.testResult?.let {
                    Text(
                        it, style = MaterialTheme.typography.bodyMedium, color = if (state.testFailed) Signal.watch else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("test_backup_result"),
                    )
                }
                if (state.busy) CircularProgressIndicator(Modifier.testTag("data_busy"))
                val feel = rememberFeel()
                LaunchedEffect(state.backupDone, state.status) { if (state.backupDone) feel(Feel.SAVE) }
                state.status?.let {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Space.S)) {
                        // the tick is the picture only: the confirmation's words are beside it and are what a screen reader reads
                        if (state.backupDone && !state.statusIsError) SuccessCheck(Modifier.padding(top = 2.dp).testTag("backup_done_check"), key = it)
                        Text(it, color = if (state.statusIsError) Signal.watch else MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("data_status"))
                    }
                }

                GroupHead("Open in a spreadsheet") {
                    HowLink(
                        "Spreadsheets", "Every entry as an Excel workbook or a CSV file. Amounts are numbers, so they add up. Free, always.\n\nFor moving to another phone use a backup: a spreadsheet leaves things out.",
                        "data_spreadsheet_details",
                    )
                }
                SettingsCard {
                    SettingsRow("Excel (.xlsx)", "Every entry; amounts are numbers, so they add up", "export_xlsx", enabled = !state.busy, icon = Icons.Outlined.GridOn, onClick = { pickers.createDocument("expenses-$today.xlsx", xlsxType) { it?.let(onExportXlsx) } })
                    SettingsDivider()
                    SettingsRow("CSV", "For other apps and tools", "export_csv", enabled = !state.busy, icon = Icons.Outlined.Description, onClick = { pickers.createDocument("expenses-$today.csv", "text/csv") { it?.let(onExportCsv) } })
                    SettingsDivider()
                    SettingsRow("Financial year summary", "${fyRange(fyStart)}, by category and month", "export_fy", enabled = !state.busy, icon = Icons.Outlined.CalendarMonth, onClick = { fyDialog = true })
                }

                GroupHead("Bring back") {
                    HowLink(
                        "Restoring and importing",
                        "Restore: choose a backup file. It is checked first, and you see what would be added before anything changes. Restoring never creates duplicates and never changes what is already on this phone.\n\n" +
                            "Test a backup: the file is opened in a scratch copy, never in your data, and what it holds is said.\n\n" +
                            "Import a statement: a CSV, Excel or PDF file from your bank or card, or a photo of a statement, read on this phone. Nothing is sent anywhere. The way a bank's file was read is remembered for next time. You check how it was read before anything is saved, and importing the same file twice adds nothing new.",
                        "data_import_details",
                    )
                }
                SettingsCard {
                    SettingsRow("Restore a backup", "Adds what is missing, after you confirm", "open_backup", enabled = !state.busy, icon = Icons.Outlined.Restore, onClick = { pickers.openDocument(listOf("*/*")) { it?.let(onOpenBackup) } })
                    SettingsDivider()
                    // N-23 "Test a backup": a chosen backup is restored into a scratch database (never this one) and what it held is said; the scratch database is then deleted
                    SettingsRow("Test a backup", "Opens a file and checks it; nothing is changed", "test_backup", enabled = !state.testing, icon = Icons.Outlined.TaskAlt, onClick = { pickers.openDocument(listOf("*/*")) { it?.let(onTestBackup) } })
                    SettingsDivider()
                    SettingsRow("Import a statement", "CSV, Excel, PDF or a photo, from your bank", "import_statement", enabled = !state.busy, icon = Icons.Outlined.InsertDriveFile, onClick = { pickers.openDocument(listOf("*/*")) { it?.let(onImportStatement) } })
                }
                Text(
                    "Nothing leaves this phone unless you choose where it goes.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = Space.M).testTag("data_summary"),
                )
            }
        }
        when (sheet) {
            DataSheet.BACKUP -> SettingsSheet("Back up now", "backup_sheet", onClose = { sheet = null }) {
                // 0.19 decision 12: what a backup needs, in one sheet: photos and files, the optional passphrase twice, save or send
                val files = state.files
                SettingsSwitchRow("Include photos and files", null, files.include, onIncludeFiles, "backup_files_switch")
                Text(
                    when {
                        files.count == 0 -> "No photos or files are attached to entries yet. When there are, this switch decides whether a backup carries them."
                        files.include -> "${fileCountText(files.count)}, ${AttachmentRules.sizeText(files.bytes)} together, will be in the backup, so the file is that much larger. A restore brings ${if (files.count == 1) "it" else "them"} back. A backup with photos or files needs this version of the app or a newer one to restore; one without them opens in any version."
                        else -> "${fileCountText(files.count)}, ${AttachmentRules.sizeText(files.bytes)} together, will stay out of the backup: a restore brings back your entries without their receipts, and if you lose this phone the files are lost too."
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.L).testTag("backup_files_info"),
                )
                Column(Modifier.fillMaxWidth().padding(horizontal = Space.L, vertical = Space.S), verticalArrangement = Arrangement.spacedBy(Space.S)) {
                    OutlinedTextField(
                        value = pass, onValueChange = { pass = it }, label = { Text("Passphrase (optional)") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        supportingText = { Text("Leave empty for no encryption. If you set one and forget it, the backup cannot be opened.") },
                        modifier = Modifier.fillMaxWidth().testTag("backup_pass"),
                    )
                    if (encrypting) {
                        OutlinedTextField(
                            value = pass2, onValueChange = { pass2 = it }, label = { Text("Type it again") }, singleLine = true, isError = passProblem != null,
                            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            supportingText = { passProblem?.let { Text(it) } },
                            modifier = Modifier.fillMaxWidth().testTag("backup_pass2"),
                        )
                    }
                    Button(
                        onClick = { pickers.createDocument("expenses-backup-$today.expbak", "application/octet-stream") { it?.let { uri -> sheet = null; onBackup(uri, pass.ifEmpty { null }) } } },
                        enabled = !state.busy && passProblem == null, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("create_backup"),
                    ) { Text("Save to a file") }
                    Text("Choose Google Drive in the list that opens to keep the file in your Drive.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("backup_drive_hint"))
                    if (canShareBackup) {
                        OutlinedButton(onClick = { sheet = null; onShareBackup("expenses-backup-$today.expbak", pass.ifEmpty { null }) }, enabled = !state.busy && passProblem == null, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("share_backup")) { Text("Send to…") }
                        Text("Opens the share sheet: Google Drive, email, WhatsApp. Sending is not confirmed here, so it does not count as a backup made." + (if (state.files.include && state.files.count > 0) " Photos and files go in up to ${AttachmentRules.sizeText(BackupKeys.SHARE_FILES_LIMIT_BYTES)}; a bigger set is left out of what is sent (the message says so), so use Save to a file to keep them." else "") + if (pass.isEmpty()) " Without a passphrase the file is not encrypted, and it leaves this phone through the app you choose: set one above first if that matters." else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HowLink(
                        "What a backup holds",
                        "The file holds your entries, categories, budgets, repeating expenses, and the photos and files attached to entries unless you switch that off above. Keep it somewhere safe, like your Google Drive or email to yourself. Uninstalling the app deletes the data on this phone, so make a backup first.",
                        "data_backup_details", label = "What is in a backup?",
                    )
                }
            }
            DataSheet.AUTO -> if (autoExport != null) SettingsSheet("Automatic copies", "auto_sheet", onClose = { sheet = null }) {
                Column(Modifier.fillMaxWidth().padding(horizontal = Space.L), verticalArrangement = Arrangement.spacedBy(Space.S)) {
                    Text("A backup and an Excel file, saved by themselves into a folder you choose: the safety net for losing or resetting the phone.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = { pickers.openFolder { it?.let(onAutoFolder) } }, modifier = Modifier.heightIn(min = 48.dp).testTag("auto_folder")) { Text(autoExport.folderName?.let { "Folder: $it" } ?: "Choose a folder") }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.S)) {
                        AutoExportFrequency.entries.forEach { f -> FilterChip(selected = autoExport.frequency == f, onClick = { onAutoFrequency(f) }, label = { Text(f.label) }, modifier = Modifier.testTag("auto_freq_${f.name}")) }
                    }
                }
                SettingsSwitchRow(
                    "Protect copies with a passphrase",
                    if (autoExport.protectedCopies) "Protected: new copies are sealed with your passphrase." else "Not protected: copies are plain files.",
                    autoExport.protectedCopies, { on -> if (on) protectDialog = true else onAutoProtect(null) }, "auto_protect_switch", enabled = !state.busy, lineTag = "auto_protect_status",
                )
                Column(Modifier.fillMaxWidth().padding(horizontal = Space.L), verticalArrangement = Arrangement.spacedBy(Space.S)) {
                    Text(
                        "Each copy is sealed with AES-256 and opens only with your passphrase, on any phone: choose the file under Restore and type it. " +
                            "The key made from the passphrase stays in this phone's secure storage so copies can be made by themselves, so this protects the files in your folder or drive, not your data from someone who has your unlocked phone. " +
                            "No Excel file is saved while it is on (it cannot be locked), and copies made before stay as they were.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("auto_protect_info"),
                    )
                    if (autoExport.protectedCopies) {
                        OutlinedButton(onClick = { protectDialog = true }, enabled = !state.busy, modifier = Modifier.heightIn(min = 48.dp).testTag("auto_protect_change")) { Text("Change the passphrase") }
                    }
                    if (autoExport.protectedCopies && autoExport.olderExcel > 0) {
                        // amber, not red (rule 1): something to tidy, not an error
                        Text(
                            (if (autoExport.olderExcel == 1) "1 older Excel file from before protection is still in the folder, unprotected." else "${autoExport.olderExcel} older Excel files from before protection are still in the folder, unprotected."),
                            color = Signal.watch, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("auto_protect_old_excel"),
                        )
                        OutlinedButton(onClick = onDeleteOldExcel, enabled = !autoRunning, modifier = Modifier.heightIn(min = 48.dp).testTag("auto_protect_delete_old_excel")) { Text("Delete them") }
                    }
                    autoExport.lastText?.let { Text("Last saved $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("auto_last")) }
                    autoExport.status?.let { Text(it, color = if (autoExport.statusOk) MaterialTheme.colorScheme.onSurfaceVariant else Signal.watch, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("auto_status")) }
                    OutlinedButton(onClick = onAutoNow, enabled = autoExport.folderName != null && !autoRunning, modifier = Modifier.heightIn(min = 48.dp).testTag("auto_now")) { Text(if (autoRunning) "Saving a copy…" else "Save a copy now") }
                    HowLink(
                        "Automatic copies",
                        "They go into a folder you choose, such as one on your drive, and only the newest ${platform.autoExportKeep} of each are kept. They are plain files unless you protect them with a passphrase, so choose a folder only you can reach. They carry your photos and files too while \"Include photos and files\" (Back up now) is on and together they are under ${AttachmentRules.sizeText(BackupKeys.AUTO_FILES_LIMIT_BYTES)}; over that the copies are made without them and the status says so.",
                        "data_auto_details",
                    )
                }
            }
            null -> Unit
        }
    }
}

/** The two sheets of Your data: Back up now (decision 12) and the automatic copies' controls (decision 13). */
private enum class DataSheet { BACKUP, AUTO }

/** A group label with a "How?" link at its right ("OPEN IN A SPREADSHEET · How?"). */
@Composable
private fun GroupHead(label: String, how: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = Space.S), verticalAlignment = Alignment.CenterVertically) {
        SettingsGroupLabel(label, Modifier.weight(1f))
        how()
    }
}

/**
 * The backup card (Slice 153, board `Data`): "Backup" with the Due / Safe chip (decision 15: More's rule, [BackupNudge.chip]), the headline "Last backup 12 days ago" (`backup_status_line`) and what was
 * added since, what a backup holds, "Back up now", and the weekly switch of the automatic copies with a link to their controls (decision 13). The headline waits for the entry count, so "No backup yet"
 * is never drawn for a ledger that has one.
 */
@Composable
private fun BackupCard(
    state: DataUi, accountCount: Int?, autoExport: AutoExportUi?, supportsAuto: Boolean, autoRunning: Boolean,
    onBackUpNow: () -> Unit, onAutoSettings: () -> Unit, onWeekly: (Boolean) -> Unit,
) {
    val b = state.backup
    val now = nowMillis()
    val live = b.liveCount
    Column(Modifier.fillMaxWidth().standardCard()) {
        Column(Modifier.fillMaxWidth().padding(Space.L), verticalArrangement = Arrangement.spacedBy(Space.S)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Backup", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                val chip = live?.let { BackupNudge.chip(it, b.lastAt?.let { at -> LastBackup(at, b.countAtBackup) }, now) }
                if (chip != null) {
                    val due = chip == "Due"
                    Text(
                        chip, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = if (due) Signal.watch else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.clip(Radius.Full).background(if (due) Signal.watchSoft else MaterialTheme.colorScheme.primaryContainer).padding(horizontal = Space.M, vertical = Space.XS).testTag("backup_chip"),
                    )
                }
            }
            if (live != null) {
                Text(
                    BackupStatus.headline(now, b.lastAt), style = MaterialTheme.typography.headlineSmall.copy(fontFamily = LocalDisplayFamily.current), fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() }.testTag("backup_status_line"),
                )
                BackupStatus.since(b.lastAt, b.countAtBackup, live)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("backup_since")) }
            }
            val holds = listOfNotNull(live?.let { if (it == 1L) "1 entry" else "$it entries" }, accountCount?.let { if (it == 1) "1 account" else "$it accounts" }).joinToString(", ")
            Text(
                (if (holds.isEmpty()) "Your entries, accounts and settings" else "$holds and your settings") + ", in one file you keep. Without one, a lost phone or uninstalling the app means lost entries.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("backup_holds"),
            )
            Button(onClick = onBackUpNow, enabled = !state.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = Space.XS).testTag("backup_now")) { Text("Back up now", fontWeight = FontWeight.SemiBold) }
        }
        if (autoExport != null && !supportsAuto) {
            SettingsDivider()
            SettingsRow("Back up every week", NOT_ON_IPHONE, "auto_unavailable", onClick = null)
        } else if (autoExport != null) {
            SettingsDivider()
            val on = autoExport.frequency != AutoExportFrequency.OFF
            // the line says what is true: where, how often, protected or not; a failed copy says so in amber
            val failed = autoExport.status != null && !autoExport.statusOk
            val line = when {
                failed -> autoExport.status
                !on -> "To a folder you choose" + if (autoExport.protectedCopies) ", protected by a passphrase" else ""
                else -> "${autoExport.frequency.label} to ${autoExport.folderName ?: "your folder"} · " + if (autoExport.protectedCopies) "protected" else "not protected"
            }
            SettingsSwitchRow(
                "Back up every week", line, on, onWeekly, "auto_weekly_row", switchTag = "auto_weekly_switch", enabled = !autoRunning, lineTag = "auto_weekly_line",
                lineColor = if (failed) Signal.watch else androidx.compose.ui.graphics.Color.Unspecified,
            )
            TextButton(onClick = onAutoSettings, modifier = Modifier.padding(start = Space.S, bottom = Space.S).heightIn(min = 48.dp).testTag("auto_settings")) { Text("Folder, how often, passphrase ›") }
        }
    }
}
