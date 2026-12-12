package app.expenses

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.expenses.core.domain.BudgetPeriod
import app.expenses.core.domain.Currency
import app.expenses.core.domain.Money
import app.expenses.core.domain.RecurringItem
import app.expenses.core.domain.RepeatUnit
import app.expenses.core.domain.Schedule
import app.expenses.core.domain.ledger.AccountId
import app.expenses.core.domain.ledger.CategoryId
import app.expenses.core.domain.ledger.CategorySplit
import app.expenses.core.domain.ledger.EntryId
import app.expenses.core.domain.ledger.Expense
import app.expenses.core.storage.AutoCopyProtection
import app.expenses.core.storage.BackupException
import app.expenses.core.storage.EntryDetails
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class DataTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container get() = (context.applicationContext as ExpensesApp).container
    private val actions get() = DataActions(context, container)
    private val inr = Currency.INR
    private var scenario: ActivityScenario<MainActivity>? = null
    private val files = mutableListOf<File>()

    private fun resetApp() {
        runBlocking { container.startFresh(); container.write { it.templates.putSetting("first_week_dismissed", "1") } }
    }

    /** The less frequent places are in the "More" menu on the list. */
    private fun openFromMenu(tag: String) {
        compose.openMore()
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(tag).also { runCatching { it.performScrollTo() } }.performClick()
    }

    @Before fun fresh() = resetApp()

    @After fun cleanUp() {
        compose.waitForIdle(); scenario?.close()
        resetApp()
        files.forEach { it.delete() }
    }

    private fun file(name: String): Uri = Uri.fromFile(File(context.cacheDir, name).also { files += it })

    private fun populate() = runBlocking {
        container.write { ok ->
            val today = java.time.LocalDate.now().let { LocalDate(it.year, it.monthValue, it.dayOfMonth) }
            repeat(5) { i ->
                ok.store.save(
                    Expense(EntryId("e$i"), System.currentTimeMillis() - i * 1_000, AccountId("cash"), Money(10_000L * (i + 1), inr), listOf(CategorySplit(CategoryId("Food"), Money(10_000L * (i + 1), inr)))),
                    EntryDetails(merchant = "Shop, $i"),
                )
            }
            ok.budgets.setLimit(null, Money(5_000_000, inr)); ok.budgets.setPeriod(BudgetPeriod.Monthly(25))
            ok.recurring.save(RecurringItem("rent", "Rent", Money(1_500_000, inr), CategoryId("Bills"), AccountId("bank"), null, Schedule(RepeatUnit.MONTH, 1, today)))
        }
    }

    private fun entryCount() = runBlocking { container.write { it.db.schemaQueries.entryCount().executeAsOne() } }!!
    private fun foodTotal() = runBlocking { container.write { it.store.spendByCategory(inr)[CategoryId("Food")]?.minorUnits ?: 0L } }!!
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    private fun waitGone(tag: String) = compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }
    private fun waitText(tag: String, text: String) = compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(tag) and hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    private fun waitAnyText(text: String) = compose.waitUntil(10_000) { compose.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    private fun launch() {
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java))
        waitFor("add")
        openFromMenu("open_data")
        waitFor("open_backup")
    }

    /** Slice 153: Back up now and the automatic copies' controls are sheets opened from the backup card. */
    private fun openSheet(link: String, sheet: String) {
        waitFor(link); compose.onNodeWithTag(link, useUnmergedTree = true).also { runCatching { it.performScrollTo() } }.performClick(); waitFor(sheet)
    }
    private fun openBackupSheet() = openSheet("backup_now", "backup_sheet")
    private fun openAutoSheet() = openSheet("auto_settings", "auto_sheet")

    private fun viewModel(): LedgerViewModel { var vm: LedgerViewModel? = null; scenario!!.onActivity { vm = ViewModelProvider(it)[LedgerViewModel::class.java] }; return vm!! }

    // ---- encryption ----

    @Test
    fun encryptionRoundTripsAndEveryMistakeIsRefused() {
        val plain = "private ledger".repeat(1_000).encodeToByteArray()
        val sealed = BackupCrypto.encrypt(plain, "correct horse")
        assertTrue(BackupCrypto.isEncrypted(sealed))
        assertTrue(sealed.size > plain.size)
        assertEquals(plain.toList(), BackupCrypto.decrypt(sealed, "correct horse").toList())
        assertNotEquals(sealed.toList(), BackupCrypto.encrypt(plain, "correct horse").toList(), "a fresh salt and nonce every time")

        assertTrue(assertFailsWith<BackupException> { BackupCrypto.decrypt(sealed, "wrong passphrase") }.message!!.contains("passphrase is wrong"))
        val flipped = sealed.copyOf().also { it[it.size - 5] = (it[it.size - 5] + 1).toByte() }
        assertFailsWith<BackupException> { BackupCrypto.decrypt(flipped, "correct horse") }
        val salted = sealed.copyOf().also { it[8 + 4 + 2] = (it[8 + 4 + 2] + 1).toByte() } // a changed salt is detected too
        assertFailsWith<BackupException> { BackupCrypto.decrypt(salted, "correct horse") }
        val weakened = sealed.copyOf().also { it[8] = 0; it[9] = 0; it[10] = 0; it[11] = 1 } // iteration count of 1
        assertEquals("This backup file is damaged.", assertFailsWith<BackupException> { BackupCrypto.decrypt(weakened, "correct horse") }.message, "refused by the count itself, not by a failed key")
        // an absurd count must be refused at once rather than making the phone grind for minutes
        val huge = sealed.copyOf().also { it[8] = 0x7f; it[9] = 0xff.toByte(); it[10] = 0xff.toByte(); it[11] = 0xff.toByte() }
        val started = System.nanoTime()
        assertEquals("This backup file is damaged.", assertFailsWith<BackupException> { BackupCrypto.decrypt(huge, "correct horse") }.message)
        assertTrue((System.nanoTime() - started) / 1_000_000 < 1_000, "refused immediately")
        assertFailsWith<BackupException> { BackupCrypto.decrypt(sealed.copyOf(30), "correct horse") }
        assertFailsWith<IllegalArgumentException> { BackupCrypto.encrypt(plain, "short") }
        assertTrue(!BackupCrypto.isEncrypted(plain))
    }

    // ---- the whole path on the real encrypted database ----

    @Test
    fun aBackupSurvivesWipingTheAppAndRestoresEverythingIncludingTheTotals() {
        populate()
        val before = foodTotal()
        val uri = file("plain.expbak")
        val saved = runBlocking { actions.backup(uri, null) }
        assertEquals(5, saved.counts.entries)
        assertEquals(false, saved.encrypted)

        resetApp() // what uninstalling does
        assertEquals(0L, entryCount())
        val opened = runBlocking { actions.open(uri, null) } as DataActions.Opened.Ready
        assertEquals(5, opened.report.added.entries)
        assertEquals(0L, entryCount(), "opening a backup changes nothing")
        runBlocking { actions.restore(opened.data) }
        assertEquals(5L, entryCount())
        assertEquals(before, foodTotal())
        assertEquals(BudgetPeriod.Monthly(25), runBlocking { container.write { it.budgets.period() } })
        assertEquals(1, runBlocking { container.write { it.recurring.list().size } })
        runBlocking { actions.restore(opened.data) }
        assertEquals(5L, entryCount(), "restoring again duplicates nothing")
    }

    @Test
    fun anEncryptedBackupNeedsItsPassphraseAndRestoresWithIt() {
        populate()
        val uri = file("secret.expbak")
        val saved = runBlocking { actions.backup(uri, "correct horse") }
        assertTrue(saved.encrypted)
        assertTrue(!File(uri.path!!).readText(Charsets.ISO_8859_1).contains("Shop"), "the merchant names are not readable in the file")
        resetApp()
        assertTrue(runBlocking { actions.open(uri, null) } is DataActions.Opened.NeedsPassphrase)
        assertTrue(assertFailsWith<BackupException> { runBlocking { actions.open(uri, "nope nope nope") } }.message!!.contains("wrong"))
        val ready = runBlocking { actions.open(uri, "correct horse") } as DataActions.Opened.Ready
        runBlocking { actions.restore(ready.data) }
        assertEquals(5L, entryCount())
    }

    @Test
    fun aDamagedBackupFileIsRefusedAndNothingChanges() {
        populate()
        val uri = file("damaged.expbak")
        runBlocking { actions.backup(uri, null) }
        val f = File(uri.path!!)
        f.writeBytes(f.readBytes().also { it[it.size - 30] = (it[it.size - 30] + 1).toByte() })
        resetApp()
        assertTrue(assertFailsWith<BackupException> { runBlocking { actions.open(uri, null) } }.message!!.contains("damaged"))
        assertEquals(0L, entryCount())
    }

    @Test
    fun theFinancialYearSummaryIsAValidWorkbookNamedForTheYearAndTheScreenOffersBothYears() {
        populate(); launch()
        // Slice 153 (decision 14): one row, a dialog with the two years
        openSheet("export_fy", "export_fy_dialog"); waitFor("export_fy_this"); waitFor("export_fy_last")
        compose.onNodeWithTag("export_fy_cancel").performClick(); waitGone("export_fy_dialog")
        val uri = file("fy.xlsx")
        val label = runBlocking { actions.exportFinancialYear(uri, 0) }
        assertTrue(Regex("FY \\d{4}-\\d{2}").matches(label), label)
        val parts = java.util.zip.ZipInputStream(File(uri.path!!).inputStream()).use { z -> generateSequence { z.nextEntry }.associate { e -> e.name to z.readBytes().decodeToString() } }
        assertTrue(parts.getValue("xl/workbook.xml").contains(label), "the sheet is named for the year")
        val sheet = parts.getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheet.contains("Spending by category") && sheet.contains("Income minus spending") && sheet.contains(">Month<"))
        assertEquals(12, Regex("<t xml:space=\"preserve\">20\\d\\d-\\d\\d</t>").findAll(sheet).count(), "twelve months")
    }

    @Test
    fun theExcelExportIsAValidWorkbookWithNumericAmountsAndOneRowPerEntry() {
        populate()
        val uri = file("out.xlsx")
        assertEquals(5, runBlocking { actions.exportXlsx(uri) })
        val parts = java.util.zip.ZipInputStream(File(uri.path!!).inputStream()).use { z -> generateSequence { z.nextEntry }.associate { e -> e.name to z.readBytes().decodeToString() } }
        assertTrue("xl/worksheets/sheet1.xml" in parts && "xl/workbook.xml" in parts)
        val sheet = parts.getValue("xl/worksheets/sheet1.xml")
        assertEquals(6, Regex("<row ").findAll(sheet).count(), "a header and five entries")
        assertTrue(Regex("<c r=\"D2\"><v>[0-9.]+</v></c>").containsMatchIn(sheet), "the amount is a number cell")
        assertTrue(sheet.contains("Shop, 3"), "text with a comma is intact")
    }

    @Test
    fun theCsvExportHasTheHeaderTheEntriesAndTheByteOrderMark() {
        populate()
        val uri = file("out.csv")
        assertEquals(5, runBlocking { actions.exportCsv(uri) })
        val bytes = File(uri.path!!).readBytes()
        assertEquals(listOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()), bytes.take(3))
        val text = bytes.decodeToString(3, bytes.size)
        assertTrue(text.startsWith("Date,Time,Type,Amount"))
        assertTrue(text.contains("\"Shop, 3\""))
    }

    // ---- the screen ----

    @Test
    fun openingABackupShowsAPreviewAndNothingChangesUntilRestoreIsConfirmed() {
        populate()
        val uri = file("ui.expbak")
        runBlocking { actions.backup(uri, null) }
        resetApp()
        launch()
        viewModel().openBackup(uri.toString())
        waitFor("restore_preview")
        waitAnyText("5 entries are new to this phone")
        assertEquals(0L, entryCount())
        compose.onNodeWithTag("restore_cancel").performClick()
        waitGone("restore_preview")
        assertEquals(0L, entryCount())
        viewModel().openBackup(uri.toString())
        waitFor("restore_confirm")
        compose.onNodeWithTag("restore_confirm").performClick()
        waitText("data_status", "Restored: 5 entries added")
        assertEquals(5L, entryCount())
        viewModel().openBackup(uri.toString())
        waitAnyText("5 are already here")
    }

    @Test
    fun anEncryptedBackupAsksForThePassphraseOnTheScreenAndAWrongOneIsSaidOutLoud() {
        populate()
        val uri = file("ui-secret.expbak")
        runBlocking { actions.backup(uri, "correct horse") }
        resetApp()
        launch()
        viewModel().openBackup(uri.toString())
        waitFor("open_passphrase")
        compose.onNodeWithTag("open_passphrase").performTextInput("wrong one!")
        // a tap on Unlock can be lost while the keyboard moves the dialog: press again until the answer shows (the same wrong passphrase is refused again, harmlessly)
        repeat(4) { if (compose.onAllNodes(hasTestTag("data_status") and hasText("passphrase is wrong", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()) { runCatching { compose.onNodeWithTag("open_unlock").performClick() }; compose.waitForIdle(); Thread.sleep(500) } }
        waitText("data_status", "passphrase is wrong")
        waitFor("open_passphrase")
        compose.onNodeWithTag("open_passphrase").performTextInput("correct horse")
        compose.onNodeWithTag("open_unlock").performClick()
        waitFor("restore_preview")
    }

    @Test
    fun theBackupButtonStaysOffUntilThePassphrasesMatch() {
        launch(); openBackupSheet()
        compose.onNodeWithTag("backup_pass").performTextInput("abc")
        waitFor("backup_pass2")
        compose.onNodeWithTag("create_backup").assertIsNotEnabled()
        compose.onNodeWithTag("backup_pass").performTextInput("defgh")
        compose.onNodeWithTag("backup_pass2").performTextInput("abcdefgX")
        compose.onNodeWithTag("create_backup").assertIsNotEnabled()
    }

    // ---- sending a backup through the share sheet (Google Drive, email, a chat) ----

    @Test
    fun aBackupForTheShareSheetIsCheckedAndRestorableButIsNotCountedAsABackupMade() {
        populate(); launch(); openBackupSheet()
        waitFor("share_backup"); waitFor("backup_drive_hint")
        var plain: Pair<String, ByteArray>? = null
        viewModel().shareBackup("expenses-backup-test.expbak", null) { n, b -> plain = n to b }
        compose.waitUntil(10_000) { plain != null }
        val (header, data) = app.expenses.core.storage.BackupFile.decode(plain!!.second)
        assertEquals("expenses-backup", header.format); assertEquals(entryCount().toInt(), data.entries.size)
        assertEquals(null, runBlocking { container.write { it.templates.setting(DataTransfer.SETTING_BACKUP_AT) } }, "sending is not confirmed, so no backup is recorded as made")
        waitAnyText("Backup ready")
        // with a passphrase the bytes are sealed: unreadable without it, readable with it
        var sealed: ByteArray? = null
        viewModel().shareBackup("b.expbak", "correct horse battery") { _, b -> sealed = b }
        compose.waitUntil(90_000) { sealed != null }
        assertTrue(BackupCrypto.isEncrypted(sealed!!))
        assertTrue(runCatching { app.expenses.core.storage.BackupFile.decode(sealed!!) }.isFailure, "not readable as it is")
        assertEquals(entryCount().toInt(), app.expenses.core.storage.BackupFile.decode(BackupCrypto.decrypt(sealed!!, "correct horse battery")).second.entries.size)
    }

    // ---- automatic copies: protecting them with a passphrase ----

    private fun waitTextLong(tag: String, text: String) = compose.waitUntil(120_000) { compose.onAllNodes(hasTestTag(tag) and hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    private fun autoSetting(key: String) = runBlocking { container.write { it.templates.setting(key) } }
    private val secrets get() = (context.applicationContext as ExpensesApp).platform.secretStore!!

    @Test
    fun theProtectSwitchAsksForAPassphraseTwiceAndTurnsProtectionOnAndOffWithItsStatusLine() {
        runBlocking { container.write { it.templates.putSetting(AutoExportKeys.FOLDER, "content://tree/x"); it.templates.putSetting(AutoExportKeys.FREQ, "WEEKLY") } }
        launch(); openAutoSheet()
        waitFor("auto_protect_switch")
        compose.onNodeWithTag("auto_protect_switch").performScrollTo()
        waitText("auto_protect_status", "Not protected")
        waitText("auto_protect_info", "not your data from someone who has your unlocked phone")
        // cancelling changes nothing
        compose.onNodeWithTag("auto_protect_switch").performClick()
        waitFor("auto_protect_dialog")
        compose.onNodeWithTag("auto_protect_confirm").assertIsNotEnabled()
        compose.onNodeWithTag("auto_protect_cancel").performClick()
        waitGone("auto_protect_dialog")
        assertEquals(null, autoSetting(AutoExportKeys.PROTECT)); assertEquals(null, secrets.get(AutoCopyProtection.SECRET))
        // it stays off until the passphrase is long enough and typed twice the same
        compose.onNodeWithTag("auto_protect_switch").performClick()
        waitFor("auto_protect_dialog")
        compose.onNodeWithTag("auto_protect_pass").performTextInput("abc")
        compose.onNodeWithTag("auto_protect_pass2").performTextInput("abc")
        compose.onNodeWithTag("auto_protect_confirm").assertIsNotEnabled()
        compose.onNodeWithTag("auto_protect_pass").performTextReplacement("correct horse battery")
        compose.onNodeWithTag("auto_protect_pass2").performTextReplacement("correct horse batterX")
        compose.onNodeWithTag("auto_protect_confirm").assertIsNotEnabled()
        waitAnyText("The two passphrases are different")
        compose.onNodeWithTag("auto_protect_pass2").performTextReplacement("correct horse battery")
        compose.onNodeWithTag("auto_protect_confirm").assertIsEnabled().performClick()
        waitGone("auto_protect_dialog")
        waitTextLong("auto_protect_status", "Protected: new copies are sealed")
        waitText("data_status", "Automatic copies are protected from now on")
        assertEquals("1", autoSetting(AutoExportKeys.PROTECT))
        val kept = AutoCopyProtection.load(secrets)!!
        assertEquals(600_000, kept.iterations)
        assertEquals(57, secrets.get(AutoCopyProtection.SECRET)!!.size)
        // the passphrase is nowhere in the settings
        assertTrue(runBlocking { container.write { ok -> ok.templates.settingsWithPrefix("").none { (_, v) -> v.contains("correct horse battery") } } }!!, "the passphrase is not stored in the settings")
        // changing it asks again, under a title that says what it does
        compose.onNodeWithTag("auto_protect_change").performScrollTo().performClick()
        waitFor("auto_protect_dialog"); waitAnyText("Copies already in the folder keep the passphrase they were made with")
        compose.onNodeWithTag("auto_protect_cancel").performClick()
        waitGone("auto_protect_dialog")
        assertEquals(kept.salt.toList(), AutoCopyProtection.load(secrets)!!.salt.toList(), "cancelling kept the key as it was")
        // off again: the line says so, the key is forgotten
        compose.onNodeWithTag("auto_protect_switch").performScrollTo().performClick()
        waitText("auto_protect_status", "Not protected")
        waitText("data_status", "Protection is off")
        assertEquals("0", autoSetting(AutoExportKeys.PROTECT)); assertEquals(null, secrets.get(AutoCopyProtection.SECRET))
    }

    @Test
    fun aCouldNotProtectNoticeIsShownOnTheStatusLineAndGoesWhenThePassphraseIsSetAgain() {
        runBlocking { container.write { it.templates.putSetting(AutoExportKeys.FOLDER, "content://tree/x"); it.templates.putSetting(AutoExportKeys.PROTECT, "1"); it.templates.putSetting(AutoExportKeys.STATUS, "fail|" + AutoExportKeys.KEY_NOT_FOUND) } }
        launch(); openAutoSheet()
        waitFor("auto_status")
        compose.onNodeWithTag("auto_status").performScrollTo()
        waitText("auto_status", "No protection key on this phone: set the passphrase again.")
        waitText("auto_protect_status", "Protected")
        viewModel().setAutoProtect("correct horse battery")
        waitTextLong("data_status", "Automatic copies are protected")
        waitGone("auto_status")
    }

    @Test
    fun theOlderExcelNoteAndDeleteButtonShowOnlyWhileProtectedAndWhenSomeAreLeft() {
        runBlocking { container.write { it.templates.putSetting(AutoExportKeys.FOLDER, "content://tree/x"); it.templates.putSetting(AutoExportKeys.PROTECT, "1"); it.templates.putSetting(AutoExportKeys.OLD_EXCEL, "3") } }
        launch(); openAutoSheet()
        waitFor("auto_protect_old_excel")
        compose.onNodeWithTag("auto_protect_old_excel").performScrollTo()
        waitText("auto_protect_old_excel", "3 older Excel files from before protection are still in the folder, unprotected.")
        compose.onNodeWithTag("auto_protect_delete_old_excel").assertIsEnabled()
        // a copy that was never asked to delete anything leaves the count alone
        assertEquals("3", autoSetting(AutoExportKeys.OLD_EXCEL))
        runBlocking { container.write { it.templates.putSetting(AutoExportKeys.OLD_EXCEL, "0") } }
        viewModel().setAutoExportFrequency(app.expenses.core.domain.AutoExportFrequency.WEEKLY) // any change refreshes the screen state
        waitGone("auto_protect_old_excel"); waitGone("auto_protect_delete_old_excel")
    }
}
