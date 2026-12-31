package com.privacyexpense.tracker

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.privacyexpense.tracker.data.db.AppDatabaseHelper
import com.privacyexpense.tracker.data.model.Category
import com.privacyexpense.tracker.data.model.LocalProfile
import com.privacyexpense.tracker.data.model.Transaction
import com.privacyexpense.tracker.data.model.TransactionStatus
import com.privacyexpense.tracker.data.model.TransactionType
import com.privacyexpense.tracker.data.security.BackupViewModel
import com.privacyexpense.tracker.data.security.CryptoManager
import com.privacyexpense.tracker.data.security.RestoreMode
import com.privacyexpense.tracker.service.NotificationHelper
import com.privacyexpense.tracker.service.NotificationSourceAllowlist
import com.privacyexpense.tracker.service.TransactionDetectionEngine
import com.privacyexpense.tracker.service.TransactionNotificationListener
import com.privacyexpense.tracker.ui.screens.BackupScreen
import com.privacyexpense.tracker.ui.screens.CreateProfileScreen
import com.privacyexpense.tracker.ui.screens.CustomTransactionsScreen
import com.privacyexpense.tracker.ui.screens.LoginScreen
import com.privacyexpense.tracker.ui.screens.NamePromptScreen
import com.privacyexpense.tracker.ui.screens.OpeningSplashScreen
import com.privacyexpense.tracker.ui.screens.SettingsScreen
import com.privacyexpense.tracker.ui.screens.SignatureSplitHomeScreen
import com.privacyexpense.tracker.data.model.RecurringBill
import com.privacyexpense.tracker.ui.screens.RecurringBillsScreen
import com.privacyexpense.tracker.ui.screens.WelcomeScreen
import com.privacyexpense.tracker.ui.games.PiggyMiniIconButton
import com.privacyexpense.tracker.ui.games.PiggyStackScreen
import com.privacyexpense.tracker.ui.theme.InkSpreadTransitionContainer
import com.privacyexpense.tracker.ui.theme.PrivacyExpenseTrackerTheme
import com.privacyexpense.tracker.ui.theme.ThemeMode
import com.privacyexpense.tracker.ui.theme.isThemeDark
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

enum class AppNavState {
    SPLASH,
    NAME_PROMPT,
    WELCOME,
    CREATE_PROFILE,
    LOGIN,
    HOME,
    TRANSACTIONS,
    RECURRING_BILLS,
    BACKUP,
    SETTINGS,
    PIGGY_STACK
}

fun AppNavState.navDepth(): Int = when (this) {
    AppNavState.SPLASH -> 0
    AppNavState.NAME_PROMPT -> 1
    AppNavState.WELCOME -> 1
    AppNavState.CREATE_PROFILE -> 2
    AppNavState.LOGIN -> 2
    AppNavState.HOME -> 3
    AppNavState.TRANSACTIONS -> 4
    AppNavState.RECURRING_BILLS -> 4
    AppNavState.BACKUP -> 4
    AppNavState.SETTINGS -> 4
    AppNavState.PIGGY_STACK -> 5
}

private data class AppDataSnapshot(
    val pending: List<Transaction>,
    val saved: List<Transaction>,
    val deleted: List<Transaction>,
    val categories: List<Category>,
    val recurringBills: List<RecurringBill>,
    val blockedPatterns: List<String>
)

class MainActivity : ComponentActivity() {

    private lateinit var dbHelper: AppDatabaseHelper
    private var pendingNavigateTarget by mutableStateOf<String?>(null)
    private var pendingManualAddText by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dbHelper = AppDatabaseHelper.getInstance(this)
        handleIncomingIntent(intent)

        setContent {
            val prefs = remember { getSharedPreferences("expense_tracker_session", Context.MODE_PRIVATE) }
            var themeMode by remember {
                mutableStateOf(ThemeMode.fromStorage(prefs.getString(ThemeMode.PREF_KEY, null)))
            }
            val isDark = isThemeDark(themeMode)
            var statusBarDark by remember { mutableStateOf(isDark) }
            var navBarDark by remember { mutableStateOf(isDark) }

            PrivacyExpenseTrackerTheme(
                darkTheme = isDark,
                systemStatusBarDark = statusBarDark,
                systemNavBarDark = navBarDark
            ) {
                InkSpreadTransitionContainer(
                    isDarkTheme = isDark,
                    durationMs = 2000,
                    onSystemBarDarkChange = { sDark, nDark ->
                        statusBarDark = sDark
                        navBarDark = nDark
                    }
                ) { triggerInkTransition ->
                    ExpenseTrackerRootApp(
                        dbHelper = dbHelper,
                        isDarkTheme = isDark,
                        themeMode = themeMode,
                        onChangeThemeMode = { newMode, origin ->
                            triggerInkTransition(origin) {
                                themeMode = newMode
                                prefs.edit().putString(ThemeMode.PREF_KEY, newMode.name).apply()
                            }
                        },
                        pendingNavigateTarget = pendingNavigateTarget,
                        onConsumeNavigateTarget = { pendingNavigateTarget = null },
                        pendingManualAddText = pendingManualAddText,
                        onConsumeManualAddText = { pendingManualAddText = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val navTo = intent?.getStringExtra("EXTRA_NAVIGATE_TO")
        if (!navTo.isNullOrBlank()) {
            pendingNavigateTarget = navTo
            intent.removeExtra("EXTRA_NAVIGATE_TO")
        }
        handleSharedReceipt(intent)
    }

    private fun handleSharedReceipt(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        if (intent.getBooleanExtra("EXTRA_SHARE_HANDLED", false)) return
        intent.putExtra("EXTRA_SHARE_HANDLED", true)

        var sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        if (sharedText.isNullOrBlank()) {
            sharedText = intent.getStringExtra(Intent.EXTRA_SUBJECT)
        }
        if (sharedText.isNullOrBlank()) {
            sharedText = intent.getStringExtra("sms_body")
        }
        if (sharedText.isNullOrBlank() && intent.clipData != null && intent.clipData!!.itemCount > 0) {
            val itemText = intent.clipData!!.getItemAt(0).text?.toString()
            if (!itemText.isNullOrBlank()) {
                sharedText = itemText
            }
        }

        if (!sharedText.isNullOrBlank()) {
            val detection = TransactionDetectionEngine.parseNotification(
                packageName = "shared.receipt",
                title = "Shared Receipt",
                text = sharedText
            )
            if (detection.isTransaction && detection.transaction != null) {
                val tx = detection.transaction.copy(
                    status = TransactionStatus.SAVED,
                    sourceApp = "Shared Receipt"
                )
                val normalized = TransactionDetectionEngine.normalizeForDuplicateCheck(sharedText)
                if (!dbHelper.isDuplicateOrEnrich(tx, normalizedText = normalized)) {
                    dbHelper.insertTransaction(tx)
                    Toast.makeText(this, "✓ Captured ₹${tx.amount} to ${tx.merchant}", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "Receipt already recorded (Duplicate ignored)", Toast.LENGTH_SHORT).show()
                }
                pendingNavigateTarget = "TRANSACTIONS"
                return
            }

            // Unparsed shared text: open the Add Transaction dialog prefilled
            pendingManualAddText = sharedText.trim()
            pendingNavigateTarget = "TRANSACTIONS"
        }
    }
}

@Composable
fun ExpenseTrackerRootApp(
    dbHelper: AppDatabaseHelper,
    isDarkTheme: Boolean = false,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onChangeThemeMode: (ThemeMode, androidx.compose.ui.geometry.Offset) -> Unit = { _, _ -> },
    pendingNavigateTarget: String? = null,
    onConsumeNavigateTarget: () -> Unit = {},
    pendingManualAddText: String? = null,
    onConsumeManualAddText: () -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("expense_tracker_session", Context.MODE_PRIVATE) }
    var currentScreen by remember { mutableStateOf(AppNavState.SPLASH) }
    var piggyReturnScreen by remember { mutableStateOf(AppNavState.SETTINGS) }
    var currentProfile by remember { mutableStateOf<LocalProfile?>(null) }
    val backupViewModel: BackupViewModel = viewModel()
    var prefilledProfileName by remember { mutableStateOf("") }

    val pendingList = remember { mutableStateListOf<Transaction>() }
    val savedList = remember { mutableStateListOf<Transaction>() }
    val deletedList = remember { mutableStateListOf<Transaction>() }
    val categoriesList = remember { mutableStateListOf<Category>() }
    val recurringBillsList = remember { mutableStateListOf<RecurringBill>() }
    val blockedPatternsList = remember { mutableStateListOf<String>() }

    suspend fun refreshData() {
        val snapshot = withContext(Dispatchers.IO) {
            AppDataSnapshot(
                pending = dbHelper.getPendingTransactions(),
                saved = dbHelper.getSavedTransactions(),
                deleted = dbHelper.getDeletedTransactions(),
                categories = dbHelper.getCategories(),
                recurringBills = dbHelper.getRecurringBills(),
                blockedPatterns = dbHelper.getFakePatterns()
            )
        }
        pendingList.clear()
        pendingList.addAll(snapshot.pending)

        savedList.clear()
        savedList.addAll(snapshot.saved)

        deletedList.clear()
        deletedList.addAll(snapshot.deleted)

        categoriesList.clear()
        categoriesList.addAll(snapshot.categories)

        recurringBillsList.clear()
        recurringBillsList.addAll(snapshot.recurringBills)

        blockedPatternsList.clear()
        blockedPatternsList.addAll(snapshot.blockedPatterns)
    }

    suspend fun proceedFromSplash() {
        if (currentScreen != AppNavState.SPLASH) return
        val profile = withContext(Dispatchers.IO) { dbHelper.getProfile() }
        currentProfile = profile
        currentScreen = if (profile == null) AppNavState.NAME_PROMPT else AppNavState.HOME
    }

    var hasNotificationAccess by remember { mutableStateOf(hasNotificationListenerAccess(context)) }
    var hasAlertPermission by remember { mutableStateOf(hasPostNotificationsPermission(context)) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationAccess = hasNotificationListenerAccess(context)
                hasAlertPermission = hasPostNotificationsPermission(context)
                if (hasNotificationAccess) {
                    requestListenerRebindIfGranted(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Permission launcher for Android 13+
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasAlertPermission = hasPostNotificationsPermission(context)
        if (isGranted) {
            Toast.makeText(context, "Expense alerts enabled", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Notification permission is needed for expense alerts", Toast.LENGTH_SHORT).show()
        }
    }

    // Storage Access Framework (SAF) Launchers
    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        if (uri != null) {
            backupViewModel.exportBackupToUri(context, uri, dbHelper, prefs)
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            backupViewModel.prepareRestoreFromUri(context, uri, dbHelper)
        }
    }

    LaunchedEffect(Unit) {
        requestListenerRebindIfGranted(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                prefs.edit().putBoolean("asked_post_notifications", true).apply()
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        refreshData()
        backupViewModel.refreshSnapshotState(context, prefs)
        delay(1300L)
        proceedFromSplash()
    }

    LaunchedEffect(currentScreen, pendingNavigateTarget) {
        if (currentScreen == AppNavState.HOME && pendingNavigateTarget == "TRANSACTIONS") {
            onConsumeNavigateTarget()
            refreshData()
            currentScreen = AppNavState.TRANSACTIONS
        }
    }

    // Apple-style fluid spring screen transition for every phone
    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
        targetState = currentScreen,
        transitionSpec = {
            val isForward = targetState.navDepth() >= initialState.navDepth()
            if (isForward) {
                // Forward (Push): slide in from right, slide out with subtle parallax to left
                (slideInHorizontally(
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 380f)
                ) { fullWidth -> fullWidth } + fadeIn(animationSpec = tween(300)))
                    .togetherWith(
                        slideOutHorizontally(
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 380f)
                        ) { fullWidth -> -fullWidth / 3 } + fadeOut(animationSpec = tween(250))
                    )
            } else {
                // Backward (Pop): parent screen slides in from left, current screen slides off to right
                (slideInHorizontally(
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 380f)
                ) { fullWidth -> -fullWidth / 3 } + fadeIn(animationSpec = tween(300)))
                    .togetherWith(
                        slideOutHorizontally(
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 380f)
                        ) { fullWidth -> fullWidth } + fadeOut(animationSpec = tween(250))
                    )
            }
        },
        label = "ScreenTransition"
    ) { screen ->
        when (screen) {
            AppNavState.SPLASH -> {
                OpeningSplashScreen(
                        onSplashFinished = { coroutineScope.launch { proceedFromSplash() } }
                    )
            }

            AppNavState.NAME_PROMPT -> {
                NamePromptScreen(
                    onSaveName = { enteredName ->
                        coroutineScope.launch {
                            val savedProfile = withContext(Dispatchers.IO) {
                                dbHelper.updateProfileName(enteredName)
                                dbHelper.getProfile()
                            }
                            currentProfile = savedProfile
                            currentScreen = AppNavState.HOME
                        }
                    },
                    onSkip = {
                        coroutineScope.launch {
                            val savedProfile = withContext(Dispatchers.IO) {
                                dbHelper.updateProfileName("there")
                                dbHelper.getProfile()
                            }
                            currentProfile = savedProfile
                            currentScreen = AppNavState.HOME
                        }
                    }
                )
            }

            AppNavState.WELCOME,
            AppNavState.CREATE_PROFILE,
            AppNavState.LOGIN,
            AppNavState.HOME -> {
                val lastBackupTime = prefs.getLong(BackupViewModel.PREF_LAST_BACKUP_TIME, 0L)
                val transactionCount = pendingList.size + savedList.size + deletedList.size
                val backupReminderDue = BackupViewModel.shouldShowBackupReminder(
                    lastBackupTime = lastBackupTime,
                    transactionCount = transactionCount,
                    now = System.currentTimeMillis()
                )
                SignatureSplitHomeScreen(
                    userName = currentProfile?.displayName ?: "there",
                    pendingCount = pendingList.size,
                    showBackupReminder = backupReminderDue,
                    isDarkTheme = isDarkTheme,
                    onToggleTheme = { origin ->
                        val next = if (isDarkTheme) ThemeMode.LIGHT else ThemeMode.DARK
                        onChangeThemeMode(next, origin)
                    },
                    onUpdateProfileName = { newName ->
                        coroutineScope.launch {
                            val updated = withContext(Dispatchers.IO) {
                                val ok = dbHelper.updateProfileName(newName)
                                if (ok) dbHelper.getProfile() else null
                            }
                            if (updated != null) {
                                currentProfile = updated
                                Toast.makeText(context, "Profile name updated", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onResetProfile = {
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) {
                                dbHelper.clearProfile()
                            }
                            currentProfile = null
                            refreshData()
                            currentScreen = AppNavState.NAME_PROMPT
                        }
                    },
                    onNavigateToTransactions = {
                        coroutineScope.launch {
                            refreshData()
                            currentScreen = AppNavState.TRANSACTIONS
                        }
                    },
                    onNavigateToRecurringBills = {
                        coroutineScope.launch {
                            refreshData()
                            currentScreen = AppNavState.RECURRING_BILLS
                        }
                    },
                    onNavigateToBackup = {
                        backupViewModel.clearStatus()
                        backupViewModel.refreshSnapshotState(context, prefs)
                        currentScreen = AppNavState.BACKUP
                    },
                    onNavigateToSettings = { currentScreen = AppNavState.SETTINGS }
                )
            }

            AppNavState.RECURRING_BILLS -> {
                val monthKeyFormat = remember { SimpleDateFormat("yyyy-MM", Locale.US) }
                val currentMonthKey = monthKeyFormat.format(Date())
                val paidThisMonth = remember(savedList.toList(), currentMonthKey) {
                    savedList
                        .filter {
                            it.sourceApp == "Recurring Bill" &&
                                monthKeyFormat.format(Date(it.transactionTime)) == currentMonthKey
                        }
                        .map { it.merchant }
                        .toSet()
                }
                RecurringBillsScreen(
                    bills = recurringBillsList,
                    paidBillTitlesThisMonth = paidThisMonth,
                    onAddBill = { newBill ->
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) { dbHelper.addRecurringBill(newBill) }
                            refreshData()
                        }
                    },
                    onDeleteBill = { id ->
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) { dbHelper.deleteRecurringBill(id) }
                            refreshData()
                        }
                    },
                    onMarkAsPaid = { bill ->
                        if (bill.title in paidThisMonth) {
                            Toast.makeText(context, "${bill.title} is already marked paid for this month.", Toast.LENGTH_SHORT).show()
                        } else {
                            val tx = Transaction(
                                amount = bill.amount,
                                merchant = bill.title,
                                categoryName = bill.categoryName,
                                type = TransactionType.DEBIT,
                                status = TransactionStatus.SAVED,
                                sourceApp = "Recurring Bill",
                                transactionTime = System.currentTimeMillis(),
                                detectedTime = System.currentTimeMillis()
                            )
                            coroutineScope.launch {
                                withContext(Dispatchers.IO) { dbHelper.insertTransaction(tx) }
                                refreshData()
                                Toast.makeText(context, "✓ Logged ₹${bill.amount} for ${bill.title}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onBack = {
                        coroutineScope.launch {
                            refreshData()
                            currentScreen = AppNavState.HOME
                        }
                    }
                )
            }

            AppNavState.TRANSACTIONS -> {
                CustomTransactionsScreen(
                    pendingTransactions = pendingList,
                    savedTransactions = savedList,
                    deletedTransactions = deletedList,
                    categories = categoriesList,
                    initialAddNote = pendingManualAddText,
                    onConsumeInitialAddNote = onConsumeManualAddText,
                    onCategorizeTransaction = { txId, catId, catName ->
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) { dbHelper.updateTransactionCategory(txId, catId, catName) }
                            refreshData()
                        }
                    },
                    onDeleteTransaction = { txId ->
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) { dbHelper.softDeleteTransaction(txId) }
                            refreshData()
                        }
                    },
                    onRestoreDeletedTransaction = { txId ->
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) { dbHelper.restoreDeletedTransaction(txId) }
                            refreshData()
                        }
                    },
                    onMarkAsFake = { tx ->
                        val templateSource = "${tx.sourceApp} ${tx.description}".trim()
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) {
                                if (templateSource.isNotBlank() && tx.description.isNotBlank()) {
                                    val tpl = TransactionDetectionEngine.normalizeTemplateForBlock(templateSource)
                                    dbHelper.addFakePattern(tpl)
                                }
                                dbHelper.softDeleteTransaction(tx.id)
                            }
                            refreshData()
                        }
                    },
                    onAlreadyCategorized = { txId ->
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) { dbHelper.softDeleteTransaction(txId) }
                            refreshData()
                        }
                    },
                    onUpdateTransaction = { updatedTx ->
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) { dbHelper.updateTransaction(updatedTx) }
                            refreshData()
                        }
                    },
                    onSwitchTransactionType = { txId ->
                        coroutineScope.launch {
                            val updated = withContext(Dispatchers.IO) { dbHelper.switchTransactionType(txId) }
                            if (updated != null) {
                                refreshData()
                                val label = if (updated.type == TransactionType.CREDIT) "RECEIVED / CREDITED" else "PAID / DEBITED"
                                Toast.makeText(context, "Switched to $label", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onAddManualTransaction = { tx ->
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) { dbHelper.insertTransaction(tx) }
                            refreshData()
                        }
                    },
                    onBackToHome = {
                        coroutineScope.launch {
                            refreshData()
                            currentScreen = AppNavState.HOME
                        }
                    }
                )
            }

            AppNavState.BACKUP -> {
                val lastBackupMillis = prefs.getLong(BackupViewModel.PREF_LAST_BACKUP_TIME, 0L)
                val lastBackupDateText = if (lastBackupMillis > 0L) {
                    SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(lastBackupMillis))
                } else {
                    "Never"
                }
                BackupScreen(
                    onBack = { currentScreen = AppNavState.HOME },
                    onCreateBackupClick = {
                        backupViewModel.clearStatus()
                        val defaultName = "pennypilot-${LocalDate.now()}.ppbackup"
                        exportBackupLauncher.launch(defaultName)
                    },
                    onRestoreBackupClick = {
                        backupViewModel.clearStatus()
                        importBackupLauncher.launch(arrayOf("*/*"))
                    },
                    onClearAllDataClick = {
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) { dbHelper.clearAllTransactions() }
                            refreshData()
                            backupViewModel.clearStatus()
                            Toast.makeText(context, "All transactions deleted from database.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onUndoLastRestoreClick = {
                        backupViewModel.undoLastRestore(context, dbHelper, prefs) {
                            coroutineScope.launch { refreshData() }
                        }
                    },
                    hasSafetySnapshot = backupViewModel.hasSafetySnapshot,
                    lastBackupDateText = lastBackupDateText,
                    isBusy = backupViewModel.isBusy,
                    statusMessage = backupViewModel.statusMessage,
                    statusIsError = backupViewModel.statusIsError
                )
            }

            AppNavState.SETTINGS -> {
                var monitoredPackagesState by remember {
                    mutableStateOf(NotificationSourceAllowlist.getMonitoredPackages(prefs).toList().sorted())
                }
                SettingsScreen(
                    categories = categoriesList,
                    monitoredPackages = monitoredPackagesState,
                    blockedPatterns = blockedPatternsList,
                    hasNotificationAccess = hasNotificationAccess,
                    hasAlertPermission = hasAlertPermission,
                    themeMode = themeMode,
                    onThemeModeSelected = { newMode, origin ->
                        onChangeThemeMode(newMode, origin)
                    },
                    detectionEnabledInitial = prefs.getBoolean("detection_enabled", true),
                    vibrationEnabledInitial = prefs.getBoolean("vibration_enabled", true),
                    onAddCategory = { name, icon ->
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) {
                                dbHelper.addCategory(Category(name = name, iconKey = icon, colorHex = "#F4D3A1", sortOrder = categoriesList.size))
                            }
                            refreshData()
                            Toast.makeText(context, "Added category \"$name\"", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onDeleteCategory = { id ->
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) { dbHelper.deleteCategory(id) }
                            refreshData()
                            Toast.makeText(context, "Category removed", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onToggleCategoryNotification = { id, enabled ->
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) { dbHelper.updateCategoryNotification(id, enabled) }
                            refreshData()
                            Toast.makeText(
                                context,
                                if (enabled) "Category shown in notifications" else "Category hidden from notifications",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    onAddMonitoredPackage = { pkg ->
                        val updated = (monitoredPackagesState + pkg).toSet()
                        NotificationSourceAllowlist.saveMonitoredPackages(prefs, updated)
                        monitoredPackagesState = updated.toList().sorted()
                        Toast.makeText(context, "Added $pkg to monitored apps", Toast.LENGTH_SHORT).show()
                    },
                    onRemoveMonitoredPackage = { pkg ->
                        val updated = (monitoredPackagesState - pkg).toSet()
                        NotificationSourceAllowlist.saveMonitoredPackages(prefs, updated)
                        monitoredPackagesState = updated.toList().sorted()
                        Toast.makeText(context, "Removed $pkg from monitored apps", Toast.LENGTH_SHORT).show()
                    },
                    onResetMonitoredPackages = {
                        val defaults = NotificationSourceAllowlist.DEFAULT_MONITORED_PACKAGES
                        NotificationSourceAllowlist.saveMonitoredPackages(prefs, defaults)
                        monitoredPackagesState = defaults.toList().sorted()
                        Toast.makeText(context, "Reset monitored apps to defaults", Toast.LENGTH_SHORT).show()
                    },
                    onRemoveBlockedPattern = { pattern ->
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) { dbHelper.deleteFakePattern(pattern) }
                            refreshData()
                            Toast.makeText(context, "Removed blocked pattern", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onOpenNotificationSettings = {
                        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        context.startActivity(intent)
                    },
                    onRequestNotificationPermission = {
                        val activity = context as? Activity
                        val permanentlyDenied = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            prefs.getBoolean("asked_post_notifications", false) &&
                            activity != null &&
                            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)

                        if (hasAlertPermission || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || permanentlyDenied) {
                            openAppNotificationSettings(context)
                        } else {
                            prefs.edit().putBoolean("asked_post_notifications", true).apply()
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onDetectionEnabledChange = { enabled ->
                        prefs.edit().putBoolean("detection_enabled", enabled).apply()
                        Toast.makeText(
                            context,
                            if (enabled) "Transaction detection enabled" else "Transaction detection paused",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onVibrationEnabledChange = { enabled ->
                        prefs.edit().putBoolean("vibration_enabled", enabled).apply()
                        Toast.makeText(
                            context,
                            if (enabled) "Notification vibration enabled" else "Notification vibration muted",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onOpenPiggyStack = {
                        piggyReturnScreen = AppNavState.SETTINGS
                        currentScreen = AppNavState.PIGGY_STACK
                    },
                    onBack = { currentScreen = AppNavState.HOME }
                )
            }

            AppNavState.PIGGY_STACK -> {
                PiggyStackScreen(
                    vibrationEnabled = prefs.getBoolean("vibration_enabled", true),
                    onBack = { currentScreen = piggyReturnScreen }
                )
            }
        }
    }

        if (currentScreen in setOf(
                AppNavState.HOME,
                AppNavState.TRANSACTIONS,
                AppNavState.RECURRING_BILLS,
                AppNavState.BACKUP,
                AppNavState.SETTINGS
            )
        ) {
            PiggyMiniIconButton(
                onClick = {
                    piggyReturnScreen = currentScreen
                    currentScreen = AppNavState.PIGGY_STACK
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 18.dp)
            )
        }
    }

    backupViewModel.pendingConfirmation?.let { conf ->
        var selectedMode by remember(conf) { mutableStateOf(RestoreMode.MERGE) }
        var confirmDestructiveReplace by remember(conf) { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { backupViewModel.cancelRestoreConfirmation() },
            containerColor = com.privacyexpense.tracker.ui.theme.PennyTheme.colors.surface,
            title = { Text("Restore Backup", color = com.privacyexpense.tracker.ui.theme.PennyTheme.colors.textPrimary) },
            text = {
                Column {
                    Text("Backup date: ${conf.backupDateFormatted}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "• Backup: ${conf.backupCounts.transactions} tx, ${conf.backupCounts.categories} categories, ${conf.backupCounts.recurringBills} bills\n" +
                            "• Current: ${conf.currentCounts.transactions} tx, ${conf.currentCounts.categories} categories, ${conf.currentCounts.recurringBills} bills",
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Restore Mode:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(onClick = { selectedMode = RestoreMode.MERGE; confirmDestructiveReplace = false }) {
                        Text(
                            text = (if (selectedMode == RestoreMode.MERGE) "● " else "○ ") +
                                "Merge (Default) — Keep current data & add missing records",
                            fontSize = 12.sp,
                            fontWeight = if (selectedMode == RestoreMode.MERGE) FontWeight.Bold else FontWeight.Normal,
                            color = Color(0xFF065F46)
                        )
                    }
                    TextButton(onClick = { selectedMode = RestoreMode.REPLACE_ALL }) {
                        Text(
                            text = (if (selectedMode == RestoreMode.REPLACE_ALL) "● " else "○ ") +
                                "Replace All — Overwrite current data with backup",
                            fontSize = 12.sp,
                            fontWeight = if (selectedMode == RestoreMode.REPLACE_ALL) FontWeight.Bold else FontWeight.Normal,
                            color = Color(0xFFDC2626)
                        )
                    }
                    if (selectedMode == RestoreMode.REPLACE_ALL) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Warning: Replace All will overwrite your current transactions (a safety snapshot will be saved for Undo).",
                            fontSize = 11.sp,
                            color = Color(0xFF991B1B)
                        )
                        TextButton(onClick = { confirmDestructiveReplace = !confirmDestructiveReplace }) {
                            Text(
                                text = (if (confirmDestructiveReplace) "☑ " else "☐ ") + "I understand, replace all current data",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF991B1B)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                val canProceed = selectedMode == RestoreMode.MERGE || confirmDestructiveReplace
                TextButton(
                    enabled = canProceed,
                    onClick = {
                        backupViewModel.confirmAndApplyRestore(context, dbHelper, prefs, mode = selectedMode) { _ ->
                            coroutineScope.launch {
                                refreshData()
                                currentProfile = withContext(Dispatchers.IO) { dbHelper.getProfile() }
                                currentScreen = AppNavState.HOME
                            }
                        }
                    }
                ) {
                    Text(
                        text = if (selectedMode == RestoreMode.MERGE) "Merge & Restore" else "Replace All",
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { backupViewModel.cancelRestoreConfirmation() }) {
                    Text("Cancel")
                }
            }
        )
    }
}

private fun hasNotificationListenerAccess(context: Context): Boolean {
    return NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
}

private fun hasPostNotificationsPermission(context: Context): Boolean {
    val notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
    if (!notificationsEnabled) return false
    return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}

private fun requestListenerRebindIfGranted(context: Context) {
    if (!hasNotificationListenerAccess(context)) return
    try {
        NotificationListenerService.requestRebind(
            ComponentName(context, TransactionNotificationListener::class.java)
        )
    } catch (_: Exception) {
    }
}

private fun openAppNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK
    }
    context.startActivity(intent)
}
