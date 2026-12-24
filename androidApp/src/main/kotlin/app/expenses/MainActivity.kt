package app.expenses

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import app.expenses.core.domain.BatteryState
import app.expenses.core.domain.PhoneMaker
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.glance.appwidget.updateAll
import app.expenses.core.domain.LockSettings
import app.expenses.core.domain.LockTimeout
import app.expenses.ui.LockAvailability
import app.expenses.ui.PermissionRow
import app.expenses.ui.rememberResumeState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private val viewModel: LedgerViewModel by viewModels()

    /**
     * The screen's view model takes the shared container and platform, so it is built by the app's factory. Every other view model of this activity
     * (the system fingerprint/PIN prompt and the fragment manager each keep one) is built by the activity's usual factory: giving the app's factory
     * to them made turning on the app lock crash with "No initializer set for given class".
     */
    override val defaultViewModelProviderFactory: androidx.lifecycle.ViewModelProvider.Factory
        get() {
            val app = (application as ExpensesApp).viewModelFactory
            val usual = super.defaultViewModelProviderFactory
            return object : androidx.lifecycle.ViewModelProvider.Factory {
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>, extras: androidx.lifecycle.viewmodel.CreationExtras): T =
                    if (modelClass == LedgerViewModel::class.java) app.create(modelClass, extras) else usual.create(modelClass, extras)
            }
        }

    /** Counts requests to open the add screen from the launcher shortcut or the Quick Settings tile. */
    private val addRequests = MutableStateFlow(0)
    private val billsRequests = MutableStateFlow(0)
    private val payCardRequests = MutableStateFlow<PayCardRequest?>(null)
    private val shortcutRequests = MutableStateFlow<ShortcutRequest?>(null)
    private val sharedTexts = MutableStateFlow<SharedText?>(null)
    private val personRequests = MutableStateFlow<PersonRequest?>(null)

    /** A reminder of money lent or borrowed: open that person's page (release 0.21). */
    private fun takePerson(from: Intent) {
        if (from.action != ACTION_OPEN_PERSON) return
        val id = from.getStringExtra(EXTRA_PERSON_ID) ?: return
        personRequests.value = PersonRequest((personRequests.value?.n ?: 0) + 1, id)
        viewModel.deferGuide()
    }
    private var sharedCount = 0 // counts shares for the screen to tell a new one from one it took; it never goes back, whatever happens to [sharedTexts]

    /** Words another app shared (Share, RupeeLog): handed to "Check a message" and dropped from the intent, so they live in memory only. */
    private fun takeShared(from: Intent) {
        if (from.action != Intent.ACTION_SEND || from.type != "text/plain") return
        val words = from.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() } ?: return
        from.removeExtra(Intent.EXTRA_TEXT)
        sharedTexts.value = SharedText(++sharedCount, words.take(4000))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        StartupTrace.mark("onCreate: begin")
        super.onCreate(savedInstanceState)
        (application as ExpensesApp).platform.activity = this
        if (savedInstanceState == null && intent.action == ACTION_ADD_EXPENSE) addRequests.value = 1
        if (savedInstanceState == null && intent.action == ACTION_OPEN_BILLS) billsRequests.value = 1
        if (savedInstanceState == null && intent.action == ACTION_PAY_CARD) intent.getStringExtra(EXTRA_CARD_ID)?.let { payCardRequests.value = PayCardRequest(1, it) }
        if (savedInstanceState == null && (intent.action == ACTION_ADD_EXPENSE || intent.action == ACTION_OPEN_BILLS || intent.action == Intent.ACTION_SEND)) viewModel.deferGuide()
        if (savedInstanceState == null) takeShared(intent)
        if (savedInstanceState == null) takePerson(intent)
        if (savedInstanceState == null) takeQuickShortcut(intent)
        // Measurement builds only: `am start -n app.expenses/.MainActivity --ei seed_rows 100000`
        intent.getIntExtra("seed_rows", 0).takeIf { it > 0 && BuildConfig.SEEDING_ENABLED && savedInstanceState == null }?.let { viewModel.seed(it, full = intent.getBooleanExtra("seed_full", false)) }

        val host = ActivityRootHost()
        setContent { androidx.compose.runtime.CompositionLocalProvider(app.expenses.ui.LocalHinge provides hinge) { ExpensesRoot(viewModel, host) } }
        // debug builds only (a constant false elsewhere): frame times per screen change and burst in the log, and a small box when started with `--ez frame_overlay true`
        FrameLog.install(this, showOverlay = intent.getBooleanExtra("frame_overlay", false))
        watchFold()
        // the widgets draw the accent chosen here (More, Appearance), and (UI S8) follow Hide amounts and "Allow widgets", as do the launcher shortcuts: when one of them changes they are drawn again
        // at once, not when the person next leaves the app. Only these settings: nothing here runs on a save.
        val appContext = applicationContext
        lifecycleScope.launch {
            viewModel.state.map { (it as? app.expenses.UiState.Ready)?.let { s -> Triple(s.appearance.accent.key, s.hideAmounts, s.widgetsAllowed) } }.filterNotNull().distinctUntilChanged().drop(1)
                .collect { withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { app.expenses.widget.refreshWidgets(appContext) }; LauncherShortcuts.publish(appContext) } }
        }
    }

    /** A quick entry's launcher shortcut (UI S8): records it once. Not again when the task is brought back from the recent apps with the same intent. */
    private fun takeQuickShortcut(from: Intent) {
        if (from.action != LauncherShortcuts.ACTION_QUICK_ADD || from.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val id = from.getStringExtra(LauncherShortcuts.EXTRA_TEMPLATE_ID) ?: return
        from.removeExtra(LauncherShortcuts.EXTRA_TEMPLATE_ID)
        viewModel.deferGuide()
        viewModel.quickAddFromShortcut(id)
    }

    /** The fold that separates the window while a foldable is half open (null otherwise); read by the layout (WidePane.kt). */
    private var hinge by mutableStateOf<app.expenses.ui.Hinge?>(null)

    private fun watchFold() {
        // only a phone with a hinge angle sensor can be folded: nothing is started (nor its classes loaded) on any other
        if (!packageManager.hasSystemFeature("android.hardware.sensor.hinge_angle")) return
        val activity = this
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                androidx.window.layout.WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).collect { info ->
                    val d = resources.displayMetrics.density
                    hinge = info.displayFeatures.filterIsInstance<androidx.window.layout.FoldingFeature>().firstOrNull { it.isSeparating }?.let { f ->
                        val b = f.bounds
                        app.expenses.ui.Hinge(b.left / d, b.top / d, b.right / d, b.bottom / d, vertical = f.orientation == androidx.window.layout.FoldingFeature.Orientation.VERTICAL)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        val platform = (application as ExpensesApp).platform
        if (platform.activity === this) platform.activity = null
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        (application as ExpensesApp).lock.onStart(this)
        viewModel.postAutomatic()
        viewModel.refreshIfChangedOutside() // the widget's quick add or Undo, a capture or a notification button may have written while the screen was away
    }

    /** When the screen leaves the foreground the user is not waiting on anything: a good moment to tidy the search index. */
    override fun onStop() {
        super.onStop()
        (application as ExpensesApp).lock.onStop(this)
        // the widget shows this month's spending: bring it up to date when the person leaves the app; the launcher shortcuts (UI S8) follow the quick entries the same way
        val appContext = applicationContext
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { runCatching { app.expenses.widget.refreshWidgets(appContext) }; LauncherShortcuts.publish(appContext) }
        val app = application as ExpensesApp
        app.appScope.launch { runCatching { app.container.maintain() } }
    }

    private inner class ActivityRootHost : RootHost {
        private val app = application as ExpensesApp
        override val platform get() = app.platform
        override val addRequests get() = this@MainActivity.addRequests
        override val billsRequests get() = this@MainActivity.billsRequests
        override val personRequests get() = this@MainActivity.personRequests
        override val payCardRequests get() = this@MainActivity.payCardRequests
        override val shortcutRequests get() = this@MainActivity.shortcutRequests
        override val sharedTexts get() = this@MainActivity.sharedTexts
        override fun sharedTextTaken() { this@MainActivity.sharedTexts.value = null }
        // read on each use: tests replace ExpensesApp.lock
        private var port: ActivityLockPort? = null
        override val lock: AppLockPort get() = port?.takeIf { it.lock === app.lock } ?: ActivityLockPort(app.lock, this@MainActivity).also { port = it }

        override val canShareFiles get() = true

        override fun shareFile(name: String, mime: String, bytes: ByteArray) {
            val dir = java.io.File(cacheDir, "backups").also { it.mkdirs() }
            dir.listFiles().orEmpty().forEach { it.delete() } // earlier ones: a file of yours should not sit in the cache longer than it must
            val file = java.io.File(dir, name.substringAfterLast('/').ifEmpty { "backup.expbak" })
            file.writeBytes(bytes)
            val uri = androidx.core.content.FileProvider.getUriForFile(this@MainActivity, "$packageName.files", file)
            val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, file.name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            try { startActivity(Intent.createChooser(send, "Send backup to")) } catch (e: android.content.ActivityNotFoundException) { android.widget.Toast.makeText(this@MainActivity, "No app on this phone can take it.", android.widget.Toast.LENGTH_LONG).show() }
        }

        override fun shareText(text: String) {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            try { startActivity(Intent.createChooser(send, "Send with")) } catch (e: android.content.ActivityNotFoundException) { android.widget.Toast.makeText(this@MainActivity, "No app on this phone can take it.", android.widget.Toast.LENGTH_LONG).show() }
        }

        override fun openAttachment(uri: String, mime: String) {
            val view = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), mime.ifBlank { "*/*" }).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            try { startActivity(Intent.createChooser(view, "Open with")) } catch (e: android.content.ActivityNotFoundException) { android.widget.Toast.makeText(this@MainActivity, "No app on this phone can open that file.", android.widget.Toast.LENGTH_LONG).show() }
        }

        // On Android 15 and later the app draws under the system bars, which keep light icons unless told otherwise: white clock and battery on a pale screen.
        override fun onDarkChanged(dark: Boolean) {
            val view = window.decorView
            // posted to the view's own thread: a side effect normally runs on the main thread, but under the test harness's clock it has run on a worker, and touching the window from there throws
            view.post {
                val bars = WindowCompat.getInsetsController(window, view)
                bars.isAppearanceLightStatusBars = !dark; bars.isAppearanceLightNavigationBars = !dark
            }
        }

        // While the lock is on, the app is hidden from the recent-apps view and from screenshots.
        override fun onSecureChanged(secure: Boolean) {
            if (secure) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }

        // Lets `am start` and tracing measure cold start up to the first screen with data, not just the spinner.
        override fun onReady() = reportFullyDrawn()

        @Composable
        override fun rememberSmsPermission(onResult: (Boolean) -> Unit): SmsPermission {
            val state = rememberResumeState { ContextCompat.checkSelfPermission(this@MainActivity, android.Manifest.permission.RECEIVE_SMS) == android.content.pm.PackageManager.PERMISSION_GRANTED }
            val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> state.refresh(); onResult(ok) }
            return object : SmsPermission {
                override val granted get() = state.value
                override fun request() = launcher.launch(android.Manifest.permission.RECEIVE_SMS)
            }
        }

        override fun notificationAccessGranted() = NotificationCaptureService.accessGranted(this@MainActivity)
        override fun openNotificationAccessSettings() = startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        override fun privacyRows(): List<PermissionRow> = PermissionNotes.rows(this@MainActivity)
        override val canUseInternet get() = PermissionNotes.canUseInternet(this@MainActivity)

        /** The checkup's cheap reads: three calls to system services and one permission check, nothing from the database. */
        override fun phoneStatus(): PhoneStatus {
            val power = getSystemService(android.os.PowerManager::class.java)
            val battery = when {
                power == null -> BatteryState.UNKNOWN
                power.isIgnoringBatteryOptimizations(packageName) -> BatteryState.UNRESTRICTED
                android.os.Build.VERSION.SDK_INT >= 28 && getSystemService(android.app.ActivityManager::class.java)?.isBackgroundRestricted == true -> BatteryState.RESTRICTED
                else -> BatteryState.OPTIMISED
            }
            val reminders = if (android.os.Build.VERSION.SDK_INT >= 33) ContextCompat.checkSelfPermission(this@MainActivity, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED else null
            return PhoneStatus(reminders, battery, NotificationCaptureService.connected, PhoneMaker.of(android.os.Build.MANUFACTURER))
        }

        override fun openAppSettings() { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", packageName, null))) }

        /** App info, where Battery is one tap away; no phone gives an app a deeper link, and asking to be exempt from battery optimisation needs a permission this app does not have. */
        override fun openBatterySettings() = openAppSettings()

        override fun reconnectNotificationListener() = android.service.notification.NotificationListenerService.requestRebind(android.content.ComponentName(this@MainActivity, NotificationCaptureService::class.java))
    }

    /** Ctrl+N adds an expense and Ctrl+F searches, from a hardware keyboard (a tablet or foldable with one, DeX). Tried after the view has had the key, so a text field keeps its own Ctrl keys. */
    override fun onKeyShortcut(keyCode: Int, event: android.view.KeyEvent): Boolean {
        val which = when (keyCode) { android.view.KeyEvent.KEYCODE_N -> Shortcut.ADD; android.view.KeyEvent.KEYCODE_F -> Shortcut.SEARCH; else -> null }
        if (which == null || !(event.isCtrlPressed || event.isMetaPressed)) return super.onKeyShortcut(keyCode, event)
        shortcutRequests.value = ShortcutRequest((shortcutRequests.value?.n ?: 0) + 1, which)
        return true
    }

    /** The shortcuts, in the system's keyboard shortcuts list (Meta + /). */
    override fun onProvideKeyboardShortcuts(data: MutableList<android.view.KeyboardShortcutGroup>, menu: android.view.Menu?, deviceId: Int) {
        data.add(android.view.KeyboardShortcutGroup("RupeeLog", listOf(
            android.view.KeyboardShortcutInfo("Add an expense", android.view.KeyEvent.KEYCODE_N, android.view.KeyEvent.META_CTRL_ON),
            android.view.KeyboardShortcutInfo("Activity", android.view.KeyEvent.KEYCODE_F, android.view.KeyEvent.META_CTRL_ON),
        )))
    }

    /** The activity is `singleTop`, so a shortcut or tile tap while the app is open arrives here. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_ADD_EXPENSE) addRequests.value += 1
        if (intent.action == ACTION_OPEN_BILLS) billsRequests.value += 1
        if (intent.action == ACTION_PAY_CARD) intent.getStringExtra(EXTRA_CARD_ID)?.let { payCardRequests.value = PayCardRequest((payCardRequests.value?.n ?: 0) + 1, it) }
        if (intent.action == ACTION_ADD_EXPENSE || intent.action == ACTION_OPEN_BILLS || intent.action == Intent.ACTION_SEND) viewModel.deferGuide()
        takeShared(intent)
        takePerson(intent)
        takeQuickShortcut(intent)
    }

    companion object {
        const val ACTION_ADD_EXPENSE = "app.expenses.action.ADD_EXPENSE"
        /** A bill notification: open the bills page. */
        const val ACTION_OPEN_BILLS = "app.expenses.action.OPEN_BILLS"
        /** A card notice's Pay now: open the add form as a transfer to the card in [EXTRA_CARD_ID]. */
        const val ACTION_PAY_CARD = "app.expenses.action.PAY_CARD"
        const val EXTRA_CARD_ID = "card_id"
        /** A reminder of money lent or borrowed: open the page of the person in [EXTRA_PERSON_ID]. */
        const val ACTION_OPEN_PERSON = "app.expenses.action.OPEN_PERSON"
        const val EXTRA_PERSON_ID = "person_id"
    }
}

/** The app lock as the shared UI sees it: [AppLock] bound to the activity that shows the system prompt. */
private class ActivityLockPort(val lock: AppLock, private val activity: FragmentActivity) : AppLockPort {
    override val locked: StateFlow<Boolean> get() = lock.locked
    override val settings: StateFlow<LockSettings> get() = lock.settings
    override val message: StateFlow<String?> get() = lock.message
    override fun requestUnlock() = lock.requestUnlock(activity)
    override fun enable(timeout: LockTimeout) = lock.enable(activity, timeout)
    override fun disable() = lock.disable(activity)
    override fun setTimeout(timeout: LockTimeout) = lock.setTimeout(activity, timeout)
    override fun availability(): LockAvailability = LockAvailability.valueOf(lock.availability().name)
    override fun dismissMessage() = lock.dismissMessage()
}
