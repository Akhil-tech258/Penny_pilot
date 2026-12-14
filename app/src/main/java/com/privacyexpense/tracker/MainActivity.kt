package com.privacyexpense.tracker

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import com.privacyexpense.tracker.ui.screens.BackupScreen
import com.privacyexpense.tracker.ui.screens.CreateProfileScreen
import com.privacyexpense.tracker.ui.screens.CustomTransactionsScreen
import com.privacyexpense.tracker.ui.screens.LoginScreen
import com.privacyexpense.tracker.ui.screens.OpeningSplashScreen
import com.privacyexpense.tracker.ui.screens.SettingsScreen
import com.privacyexpense.tracker.ui.screens.SignatureSplitHomeScreen
import com.privacyexpense.tracker.data.model.RecurringBill
import com.privacyexpense.tracker.ui.screens.RecurringBillsScreen
import com.privacyexpense.tracker.ui.screens.WelcomeScreen
import com.privacyexpense.tracker.ui.theme.PrivacyExpenseTrackerTheme
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

enum class AppNavState {
    SPLASH,
    WELCOME,
    CREATE_PROFILE,
    LOGIN,
    HOME,
    TRANSACTIONS,
    RECURRING_BILLS,
    BACKUP,
    SETTINGS
}

fun AppNavState.navDepth(): Int = when (this) {
    AppNavState.SPLASH -> 0
    AppNavState.WELCOME -> 1
    AppNavState.CREATE_PROFILE -> 2
    AppNavState.LOGIN -> 2
    AppNavState.HOME -> 3
    AppNavState.TRANSACTIONS -> 4
    AppNavState.RECURRING_BILLS -> 4
    AppNavState.BACKUP -> 4
    AppNavState.SETTINGS -> 4
}

class MainActivity : ComponentActivity() {

    private lateinit var dbHelper: AppDatabaseHelper
    private var pendingNavigateTarget by mutableStateOf<String?>(null)
    private var pendingManualAddText by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dbHelper = AppDatabaseHelper.getInstance(this)
        handleIncomingIntent(intent)

        setContent {
            PrivacyExpenseTrackerTheme {
                ExpenseTrackerRootApp(
                    dbHelper = dbHelper,
                    pendingNavigateTarget = pendingNavigateTarget,
                    onConsumeNavigateTarget = { pendingNavigateTarget = null },
                    pendingManualAddText = pendingManualAddText,
                    onConsumeManualAddText = { pendingManualAddText = null }
                )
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
    pendingNavigateTarget: String? = null,
    onConsumeNavigateTarget: () -> Unit = {},
    pendingManualAddText: String? = null,
    onConsumeManualAddText: () -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("expense_tracker_session", Context.MODE_PRIVATE) }
    var currentScreen by remember { mutableStateOf(AppNavState.SPLASH) }
    var currentProfile by remember { mutableStateOf<LocalProfile?>(null) }
    val backupViewModel: BackupViewModel = viewModel()
    var prefilledProfileName by remember { mutableStateOf("") }

    val pendingList = remember { mutableStateListOf<Transaction>() }
    val savedList = remember { mutableStateListOf<Transaction>() }
    val deletedList = remember { mutableStateListOf<Transaction>() }
    val categoriesList = remember { mutableStateListOf<Category>() }
    val recurringBillsList = remember { mutableStateListOf<RecurringBill>() }

    fun refreshData() {
        pendingList.clear()
        pendingList.addAll(dbHelper.getPendingTransactions())

        savedList.clear()
        savedList.addAll(dbHelper.getSavedTransactions())

        deletedList.clear()
        deletedList.addAll(dbHelper.getDeletedTransactions())

        categoriesList.clear()
        categoriesList.addAll(dbHelper.getCategories())

        recurringBillsList.clear()
        recurringBillsList.addAll(dbHelper.getRecurringBills())
    }

    fun proceedFromSplash() {
        if (currentScreen != AppNavState.SPLASH) return
        val profile = dbHelper.getProfile()
        val isLoggedIn = prefs.getBoolean("is_logged_in", false)
        val appLockEnabled = prefs.getBoolean("app_lock_enabled", true)
        if (profile == null) {
            currentProfile = null
            currentScreen = AppNavState.WELCOME
        } else if (!appLockEnabled && isLoggedIn) {
            currentProfile = profile
            currentScreen = AppNavState.HOME
        } else {
            currentProfile = profile
            prefs.edit().putBoolean("is_logged_in", false).apply()
            currentScreen = AppNavState.LOGIN
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var lastBackgroundedAt by remember { mutableLongStateOf(0L) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    lastBackgroundedAt = System.currentTimeMillis()
                }
                Lifecycle.Event.ON_START -> {
                    val bgAt = lastBackgroundedAt
                    lastBackgroundedAt = 0L
                    if (bgAt > 0L && System.currentTimeMillis() - bgAt > 30_000L) {
                        val appLockEnabled = prefs.getBoolean("app_lock_enabled", true)
                        val profile = dbHelper.getProfile()
                        if (appLockEnabled && profile != null && currentScreen !in setOf(
                                AppNavState.SPLASH,
                                AppNavState.WELCOME,
                                AppNavState.CREATE_PROFILE,
                                AppNavState.LOGIN
                            )
                        ) {
                            currentProfile = profile
                            prefs.edit().putBoolean("is_logged_in", false).apply()
                            currentScreen = AppNavState.LOGIN
                        }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Permission launcher for Android 13+
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (!isGranted) {
            Toast.makeText(context, "Notification permission is needed for expense alerts", Toast.LENGTH_SHORT).show()
        }
    }

    // Storage Access Framework (SAF) Launchers
    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        if (uri != null) {
            backupViewModel.exportBackupToUri(context, uri, dbHelper, prefs)
        } else {
            backupViewModel.clearPendingPassword()
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            backupViewModel.prepareRestoreFromUri(context, uri, dbHelper)
        } else {
            backupViewModel.clearPendingPassword()
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        refreshData()
        backupViewModel.refreshSnapshotState(context)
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
                    onSplashFinished = { proceedFromSplash() }
                )
            }

            AppNavState.WELCOME -> {
                val existingProfile = remember(currentScreen) { dbHelper.getProfile() }
                WelcomeScreen(
                    onCreateProfileClick = {
                        prefilledProfileName = ""
                        currentScreen = AppNavState.CREATE_PROFILE
                    },
                    onLoginClick = {
                        val profile = dbHelper.getProfile()
                        if (profile != null) {
                            currentProfile = profile
                            currentScreen = AppNavState.LOGIN
                        } else {
                            prefilledProfileName = ""
                            currentScreen = AppNavState.CREATE_PROFILE
                        }
                    },
                    onRestoreBackupClick = { password ->
                        backupViewModel.setPendingPassword(password)
                        backupViewModel.clearStatus()
                        importBackupLauncher.launch(arrayOf("*/*"))
                    },
                    hasExistingProfile = existingProfile != null,
                    onVerifyExistingProfilePassword = { entered ->
                        val p = dbHelper.getProfile()
                        p != null && CryptoManager.verifyPassword(entered, p.passwordSalt, p.passwordHash)
                    },
                    isBusy = backupViewModel.isBusy,
                    statusMessage = backupViewModel.statusMessage,
                    statusIsError = backupViewModel.statusIsError
                )
            }

            AppNavState.CREATE_PROFILE -> {
                CreateProfileScreen(
                    initialName = prefilledProfileName,
                    onCreateProfile = { name, password ->
                        val salt = CryptoManager.generateSalt()
                        val hash = CryptoManager.hashPassword(password, salt)
                        val profile = LocalProfile(displayName = name, passwordSalt = salt, passwordHash = hash)
                        dbHelper.saveProfile(profile)
                        currentProfile = profile
                        prefilledProfileName = ""
                        prefs.edit().putBoolean("is_logged_in", true).apply()
                        currentScreen = AppNavState.HOME
                    },
                    onBack = { currentScreen = AppNavState.WELCOME }
                )
            }

            AppNavState.LOGIN -> {
                LoginScreen(
                    profileName = currentProfile?.displayName ?: "User",
                    onLogin = { enteredPass ->
                        val p = currentProfile ?: dbHelper.getProfile()
                        if (p != null && CryptoManager.verifyPassword(enteredPass, p.passwordSalt, p.passwordHash)) {
                            currentProfile = p
                            prefs.edit().putBoolean("is_logged_in", true).apply()
                            currentScreen = AppNavState.HOME
                            true
                        } else {
                            false
                        }
                    },
                    onBack = { currentScreen = AppNavState.WELCOME },
                    onResetProfileClick = {
                        dbHelper.wipeAllData()
                        prefs.edit().clear().apply()
                        java.io.File(context.filesDir, BackupViewModel.SAFETY_SNAPSHOT_FILENAME).delete()
                        backupViewModel.refreshSnapshotState(context)
                        backupViewModel.clearStatus()
                        refreshData()
                        currentProfile = null
                        currentScreen = AppNavState.WELCOME
                    }
                )
            }

            AppNavState.HOME -> {
                SignatureSplitHomeScreen(
                    userName = currentProfile?.displayName ?: "Akhil",
                    pendingCount = pendingList.size,
                    onNavigateToTransactions = {
                        refreshData()
                        currentScreen = AppNavState.TRANSACTIONS
                    },
                    onNavigateToRecurringBills = {
                        refreshData()
                        currentScreen = AppNavState.RECURRING_BILLS
                    },
                    onNavigateToBackup = {
                        backupViewModel.clearStatus()
                        backupViewModel.refreshSnapshotState(context)
                        currentScreen = AppNavState.BACKUP
                    },
                    onNavigateToSettings = { currentScreen = AppNavState.SETTINGS },
                    onLogout = {
                        prefs.edit().putBoolean("is_logged_in", false).apply()
                        currentScreen = AppNavState.LOGIN
                    }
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
                        dbHelper.addRecurringBill(newBill)
                        refreshData()
                    },
                    onDeleteBill = { id ->
                        dbHelper.deleteRecurringBill(id)
                        refreshData()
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
                            dbHelper.insertTransaction(tx)
                            refreshData()
                            Toast.makeText(context, "✓ Logged ₹${bill.amount} for ${bill.title}", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onBack = {
                        refreshData()
                        currentScreen = AppNavState.HOME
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
                        dbHelper.updateTransactionCategory(txId, catId, catName)
                        refreshData()
                    },
                    onDeleteTransaction = { txId ->
                        dbHelper.softDeleteTransaction(txId)
                        refreshData()
                    },
                    onRestoreDeletedTransaction = { txId ->
                        dbHelper.restoreDeletedTransaction(txId)
                        refreshData()
                    },
                    onMarkAsFake = { tx ->
                        val templateSource = "${tx.sourceApp} ${tx.description}".trim()
                        if (templateSource.isNotBlank() && tx.description.isNotBlank()) {
                            val tpl = TransactionDetectionEngine.normalizeTemplateForBlock(templateSource)
                            dbHelper.addFakePattern(tpl)
                        }
                        dbHelper.softDeleteTransaction(tx.id)
                        refreshData()
                    },
                    onAlreadyCategorized = { txId ->
                        dbHelper.softDeleteTransaction(txId)
                        refreshData()
                    },
                    onUpdateTransaction = { updatedTx ->
                        dbHelper.updateTransaction(updatedTx)
                        refreshData()
                    },
                    onSwitchTransactionType = { txId ->
                        val updated = dbHelper.switchTransactionType(txId)
                        if (updated != null) {
                            refreshData()
                            val label = if (updated.type == TransactionType.CREDIT) "RECEIVED / CREDITED" else "PAID / DEBITED"
                            Toast.makeText(context, "Switched to $label", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onAddManualTransaction = { tx ->
                        dbHelper.insertTransaction(tx)
                        refreshData()
                    },
                    onBackToHome = {
                        refreshData()
                        currentScreen = AppNavState.HOME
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
                    onCreateBackupClick = { password ->
                        backupViewModel.setPendingPassword(password)
                        backupViewModel.clearStatus()
                        val defaultName = "pennypilot-${LocalDate.now()}.ppbackup"
                        exportBackupLauncher.launch(defaultName)
                    },
                    onRestoreBackupClick = { password ->
                        backupViewModel.setPendingPassword(password)
                        backupViewModel.clearStatus()
                        importBackupLauncher.launch(arrayOf("*/*"))
                    },
                    onClearAllDataClick = {
                        dbHelper.clearAllTransactions()
                        refreshData()
                        backupViewModel.clearStatus()
                        Toast.makeText(context, "All transactions deleted from database.", Toast.LENGTH_SHORT).show()
                    },
                    onUndoLastRestoreClick = {
                        backupViewModel.undoLastRestore(context, dbHelper, prefs) {
                            refreshData()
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
                var blockedPatternsState by remember {
                    mutableStateOf(dbHelper.getFakePatterns())
                }
                SettingsScreen(
                    categories = categoriesList,
                    monitoredPackages = monitoredPackagesState,
                    blockedPatterns = blockedPatternsState,
                    detectionEnabledInitial = prefs.getBoolean("detection_enabled", true),
                    vibrationEnabledInitial = prefs.getBoolean("vibration_enabled", true),
                    appLockEnabledInitial = prefs.getBoolean("app_lock_enabled", true),
                    onAddCategory = { name, icon ->
                        dbHelper.addCategory(Category(name = name, iconKey = icon, colorHex = "#F4D3A1", sortOrder = categoriesList.size))
                        refreshData()
                    },
                    onDeleteCategory = { id ->
                        dbHelper.deleteCategory(id)
                        refreshData()
                    },
                    onToggleCategoryNotification = { id, enabled ->
                        dbHelper.updateCategoryNotification(id, enabled)
                        refreshData()
                    },
                    onAddMonitoredPackage = { pkg ->
                        val updated = (monitoredPackagesState + pkg).toSet()
                        NotificationSourceAllowlist.saveMonitoredPackages(prefs, updated)
                        monitoredPackagesState = updated.toList().sorted()
                    },
                    onRemoveMonitoredPackage = { pkg ->
                        val updated = (monitoredPackagesState - pkg).toSet()
                        NotificationSourceAllowlist.saveMonitoredPackages(prefs, updated)
                        monitoredPackagesState = updated.toList().sorted()
                    },
                    onRemoveBlockedPattern = { pattern ->
                        dbHelper.deleteFakePattern(pattern)
                        blockedPatternsState = dbHelper.getFakePatterns()
                    },
                    onOpenNotificationSettings = {
                        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        context.startActivity(intent)
                    },
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            Toast.makeText(context, "Notification permission already active", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onDetectionEnabledChange = { enabled ->
                        prefs.edit().putBoolean("detection_enabled", enabled).apply()
                    },
                    onVibrationEnabledChange = { enabled ->
                        prefs.edit().putBoolean("vibration_enabled", enabled).apply()
                    },
                    onAppLockEnabledChange = { enabled ->
                        prefs.edit().putBoolean("app_lock_enabled", enabled).apply()
                    },
                    onBack = { currentScreen = AppNavState.HOME }
                )
            }
        }
    }

    backupViewModel.pendingConfirmation?.let { conf ->
        var selectedMode by remember(conf) { mutableStateOf(RestoreMode.MERGE) }
        var confirmDestructiveReplace by remember(conf) { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { backupViewModel.cancelRestoreConfirmation() },
            title = { Text("Restore Backup") },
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
                        backupViewModel.confirmAndApplyRestore(context, dbHelper, prefs, mode = selectedMode) { appliedPayload ->
                            refreshData()
                            val prof = dbHelper.getProfile()
                            if (prof != null) {
                                currentProfile = prof
                                prefs.edit().putBoolean("is_logged_in", true).apply()
                                currentScreen = AppNavState.HOME
                            } else if (appliedPayload.version == 2) {
                                prefilledProfileName = appliedPayload.displayName ?: ""
                                currentScreen = AppNavState.CREATE_PROFILE
                            } else {
                                prefilledProfileName = ""
                                currentScreen = AppNavState.CREATE_PROFILE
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
