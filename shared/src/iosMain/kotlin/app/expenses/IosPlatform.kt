package app.expenses

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import app.expenses.core.domain.AttachmentRules
import app.expenses.core.domain.Notice
import app.expenses.core.domain.sync.NodeId
import app.expenses.core.storage.AutoCopyProtection
import app.expenses.core.storage.ByteSink
import app.expenses.core.storage.ByteSource
import app.expenses.core.storage.SecretStore
import app.expenses.core.storage.Sha256
import app.expenses.core.storage.db.ExpensesDb
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileProtectionCompleteUntilFirstUserAuthentication
import platform.Foundation.NSFileProtectionKey
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.writeToURL
import platform.UIKit.UIApplication
import platform.UIKit.UIDevice
import platform.UIKit.UIPasteboard
import platform.UniformTypeIdentifiers.UTType

/**
 * The iPhone implementation of [Platform].
 *
 * The database is SQLite in Application Support, under iOS Data Protection (readable after the first unlock; no separate key of the app's own,
 * so [Platform.openDriver] never reports a lost key). Files come from the Files picker as file URLs (opened files are copied to the temporary
 * folder first, so they read without a security scope; a scoped URL is still opened and closed properly). A file the person wants to *save* is
 * written to a staging folder and then handed to the share sheet ([IosExport]).
 *
 * Not on iPhone, and said so by the capability flags: SMS and notification capture (a Shortcuts automation and pasting stand in: [supportsShortcutsCapture]), the widget, automatic export to a folder. Reminders are local notifications ([IosNotifications]).
 * [host] supplies the Swift-only crypto behind passphrase-protected backups.
 */
@OptIn(ExperimentalForeignApi::class)
class IosPlatform(host: IosHostServices) : Platform {
    /** The Keychain item with the key of passphrase-protected automatic copies ([AutoExportKeys.PROTECT]); readable after the first unlock, this device only. */
    override val secretStore: SecretStore = IosSecretStore(host)

    override val supportsAppLock get() = true
    override val supportsBiometricLock get() = true
    override val supportsNotifications get() = true
    override val supportsAutoExport get() = true
    override val supportsCaptureSources get() = false
    override val supportsSmsCapture get() = false
    override val supportsNotificationCapture get() = false
    override val supportsWidget get() = true
    override val proportionalDigits get() = true
    override val fonts: AppFonts? get() = IosFonts.fonts
    override val seedingEnabled get() = false
    override val autoExportKeep get() = AutoExportKeys.KEEP
    override val backupMinPassphrase get() = IosBackupCipher.MIN_PASSPHRASE

    override fun trace(name: String) {}

    private val files = NSFileManager.defaultManager

    private fun ensureDir(path: String) {
        files.createDirectoryAtPath(path, withIntermediateDirectories = true, attributes = mapOf(NSFileProtectionKey to NSFileProtectionCompleteUntilFirstUserAuthentication), error = null)
    }

    /** Application Support/expenses: not shown in the Files app. */
    private val supportDir: String by lazy {
        val base = (NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).firstOrNull() as? String) ?: error("No Application Support folder")
        "$base/expenses".also(::ensureDir)
    }
    private val databaseName = "expenses.db"

    override fun openDriver(): SqlDriver = NativeSqliteDriver(ExpensesDb.Schema, databaseName, onConfiguration = { it.copy(extendedConfig = it.extendedConfig.copy(basePath = supportDir)) })

    /** N-23: Caches/restore-test, never Application Support; a file of its own, deleted (with its -wal, -shm and -journal) before it is made and when the test ends. */
    private val scratchDir: String by lazy {
        val base = (NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).firstOrNull() as? String) ?: error("No Caches folder")
        "$base/restore-test"
    }
    private val scratchName = "scratch.db"

    private fun removeScratch() {
        for (suffix in listOf("", "-wal", "-shm", "-journal")) files.removeItemAtPath("$scratchDir/$scratchName$suffix", error = null)
    }

    override fun openScratchDatabase(): ScratchDatabase {
        ensureDir(scratchDir)
        removeScratch()
        val driver = NativeSqliteDriver(ExpensesDb.Schema, scratchName, onConfiguration = { it.copy(extendedConfig = it.extendedConfig.copy(basePath = scratchDir)) })
        return ScratchDatabase(driver) { removeScratch() }
    }

    override fun resetDatabase() {
        for (suffix in listOf("", "-wal", "-shm", "-journal")) files.removeItemAtPath("$supportDir/$databaseName$suffix", error = null)
        // the setting that says copies are protected is gone with the database, so the key that went with it goes too
        AutoCopyProtection.disable(secretStore)
    }

    /** Kept in the app's defaults; a stored value that is not a usable id is replaced and a usable one is kept ([NodeId]). */
    override fun nodeId(): String {
        val defaults = NSUserDefaults.standardUserDefaults
        return NodeId.loadOrCreate(read = { defaults.stringForKey("node_id") }) { defaults.setObject(it, forKey = "node_id") }
    }

    private fun urlOf(uri: String): NSURL = NSURL.URLWithString(uri)?.takeIf { it.scheme != null } ?: NSURL.fileURLWithPath(uri)

    override fun readBytes(uri: String): ByteArray {
        val url = urlOf(uri)
        val started = url.startAccessingSecurityScopedResource()
        try {
            return NSData.dataWithContentsOfURL(url)?.toByteArray() ?: throw IllegalArgumentException("That file could not be opened.")
        } finally {
            if (started) url.stopAccessingSecurityScopedResource()
        }
    }

    override fun writeBytes(uri: String, bytes: ByteArray) {
        val url = urlOf(uri)
        val started = url.startAccessingSecurityScopedResource()
        try {
            if (!bytes.toNSData().writeToURL(url, atomically = true)) throw IllegalArgumentException("That location could not be written to.")
        } finally {
            if (started) url.stopAccessingSecurityScopedResource()
        }
        IosExport.offer(url)
    }

    override fun openRead(uri: String): ByteSource {
        val url = urlOf(uri)
        val started = url.startAccessingSecurityScopedResource()
        return openFileForReading(url) { if (started) url.stopAccessingSecurityScopedResource() } ?: throw IllegalArgumentException("That file could not be opened.")
    }

    override fun openWrite(uri: String): ByteSink {
        val url = urlOf(uri)
        val started = url.startAccessingSecurityScopedResource()
        var finished = false
        return openFileForWriting(url) {
            if (started) url.stopAccessingSecurityScopedResource()
            if (finished) IosExport.offer(url) // a file written for the share sheet is offered once it is whole, as writeBytes does
        }?.let { sink ->
            object : ByteSink {
                override fun write(buf: ByteArray, off: Int, len: Int) = sink.write(buf, off, len)
                override fun close() { finished = true; sink.close() }
                override fun abort() = sink.close() // a failed backup is not offered to the share sheet
            }
        } ?: throw IllegalArgumentException("That location could not be written to.")
    }

    /** Only the staging copy made for the share sheet ([IosExport]) is removed: a file the person chose in the Files app is not ours to delete. */
    override fun discard(uri: String) {
        val url = urlOf(uri)
        if (url.path?.contains("/export/") == true) files.removeItemAtURL(url, error = null)
    }

    override fun displayName(uri: String): String? = urlOf(uri).lastPathComponent
    override fun mimeType(uri: String): String? = urlOf(uri).pathExtension?.takeIf { it.isNotEmpty() }?.let { UTType.typeWithFilenameExtension(it)?.preferredMIMEType }
    override fun folderDisplayName(uri: String): String? = urlOf(uri).lastPathComponent

    override val attachmentFiles: AttachmentFileStore = object : AttachmentFileStore {
        private val dir: String by lazy { "$supportDir/attachments".also(::ensureDir) }

        override fun copyIn(id: String, source: String): AttachmentCopy {
            val bytes = readBytes(source)
            AttachmentRules.checkAdd(0, bytes.size.toLong())?.let { throw IllegalArgumentException(it) }
            if (!bytes.toNSData().writeToURL(NSURL.fileURLWithPath("$dir/$id"), atomically = true)) throw IllegalArgumentException("That file could not be read: it could not be stored.")
            return AttachmentCopy(bytes.size.toLong(), Sha256.hex(bytes))
        }

        override fun delete(id: String) { files.removeItemAtPath("$dir/$id", error = null) }
        override fun size(id: String): Long = (files.attributesOfItemAtPath("$dir/$id", error = null)?.get(NSFileSize) as? NSNumber)?.longLongValue ?: -1L
        override fun open(id: String): ByteSource? = openFileForReading(NSURL.fileURLWithPath("$dir/$id"))
        override fun create(id: String): ByteSink = openFileForWriting(NSURL.fileURLWithPath("$dir/$id")) ?: throw IllegalArgumentException("That file could not be stored.")
        override fun shareUri(id: String): String = NSURL.fileURLWithPath("$dir/$id").absoluteString.orEmpty()
        override fun sweep(recorded: Set<String>): Int =
            files.contentsOfDirectoryAtPath(dir, error = null).orEmpty().filterIsInstance<String>().filter { it !in recorded }.count { files.removeItemAtPath("$dir/$it", error = null) }
    }

    override val backupCipher: BackupCipher = IosBackupCipher(host)

    override suspend fun runAutoExport(container: AppContainer, folderUri: String?, nowMillis: Long, force: Boolean) = IosAutoExport.run(container, folderUri, nowMillis, force)

    override suspend fun deleteOldAutoExcel(container: AppContainer, folderUri: String?) = IosAutoExport.deleteOldExcel(container, folderUri)

    // Bank messages reach the iPhone app by a Shortcuts automation or by pasting ([IosCapture]); either one bumps this so an open To review refreshes.
    override val captureChanges: Flow<Unit> = MessageIngest.changes.map { }
    override fun isSmsPermissionGranted(): Boolean = false
    override val supportsShortcutsCapture get() = true

    /** The text on the clipboard. iOS asks the person to allow the paste when it comes from another app; nothing is read without a button press in the app. */
    override fun readClipboardText(): String? {
        val board = UIPasteboard.generalPasteboard
        return if (board.hasStrings) board.string?.takeIf { it.isNotBlank() } else null
    }

    override fun copyText(text: String): Boolean { UIPasteboard.generalPasteboard.string = text; return true }

    /** iPhone cannot list apps by the links they answer: the known UPI apps, opened by their own scheme with nothing in it (no `canOpenURL`, so no LSApplicationQueriesSchemes). */
    override fun upiApps(): List<Pair<String, String>> = IOS_UPI_APPS.map { it.first to it.second }

    override fun openUpiApp(id: String): Boolean {
        val scheme = IOS_UPI_APPS.firstOrNull { it.first == id }?.third ?: return false
        return openExternalUrl(scheme)
    }

    /** TRIAL: each app's own payment link (IOS_UPI_PAY_PREFIX); [done] gets what iOS answers (false: no app took the link), on the main queue. */
    override fun openUpiPayment(id: String, query: String, done: (Boolean) -> Unit) {
        val target = IOS_UPI_PAY_PREFIX[id]?.let { NSURL.URLWithString(it + query) } ?: return done(false)
        UIApplication.sharedApplication.openURL(target, options = emptyMap<Any?, Any?>(), completionHandler = { ok -> done(ok) })
    }

    override fun openExternalUrl(url: String): Boolean {
        val target = NSURL.URLWithString(url) ?: return false
        UIApplication.sharedApplication.openURL(target, options = emptyMap<Any?, Any?>(), completionHandler = null)
        return true
    }

    override val appVersionText: String get() = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: ""
    override val osVersionText: String get() = UIDevice.currentDevice.let { "${it.systemName} ${it.systemVersion}" }
    override val deviceModelText: String get() = UIDevice.currentDevice.model
    override val signingExpiresAtMillis: Long? by lazy { IosSigning.expiresAtMillis() }

    override fun notificationsAllowed(): Boolean = IosNotificationCenter.allowed()
    override val notificationTimingNote get() = "iPhone decides when the app may look in the background, which can be rarely. So reminders for bills, cards and money lent or borrowed in the next 7 days are handed to the phone ahead of time and arrive at the hour above even if the app is not opened; budget alerts, the weekly recap and bills found in a message appear when the app next runs, at the latest when you open it."
    override fun showNotices(notices: List<Notice>): List<Notice> = IosNotificationCenter.show(notices)

    override fun authenticate(title: String, subtitle: String?, onResult: (success: Boolean, message: String?, cancelled: Boolean) -> Unit) = IosAuthentication.authenticate(title, onResult)

    override fun decodeStatementText(bytes: ByteArray): String = IosStatementText.decode(bytes)
    override fun looksLikeXlsx(bytes: ByteArray): Boolean = bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
    override fun readXlsx(bytes: ByteArray): List<List<String>> = IosXlsx.read(bytes)
    override fun readPdfText(bytes: ByteArray, password: String?): PdfText = IosPdf.read(bytes, password)
    override fun recognizeText(bytes: ByteArray): String = IosOcr.recognize(bytes)
}

/** Release 0.21: the UPI apps the iPhone's Pay sheet offers, (id, name, scheme). Not verified on a phone yet (plan decision 17): one that does not open is left out after the owner's check. */
private val IOS_UPI_APPS = listOf(
    Triple("gpay", "Google Pay", "gpay://"), Triple("phonepe", "PhonePe", "phonepe://"), Triple("paytm", "Paytm", "paytmmp://"), Triple("bhim", "BHIM", "bhim://"),
)

/**
 * TRIAL (try-upi-filled): each app's own payment link on iPhone, followed by the UpiPayLink query. Taken from payment providers' docs (Dec 2026), none tried on a phone yet:
 * - Google Pay `tez://upi/pay?`: Cashfree's UPI intent docs and Razorpay's iOS scheme list (`tez`); PayU lists `gpay://upi/pay?` instead.
 * - PhonePe `phonepe://pay?`: Cashfree; PayU lists `phonepe://upi/pay?`.
 * - Paytm `paytmmp://pay?`: Cashfree and Razorpay's scheme list (`paytmmp`).
 * - BHIM `bhim://upi/pay?`: PayU; Cashfree writes `bhim://upi://pay?`. Least certain.
 */
private val IOS_UPI_PAY_PREFIX = mapOf("gpay" to "tez://upi/pay?", "phonepe" to "phonepe://pay?", "paytm" to "paytmmp://pay?", "bhim" to "bhim://upi/pay?")
