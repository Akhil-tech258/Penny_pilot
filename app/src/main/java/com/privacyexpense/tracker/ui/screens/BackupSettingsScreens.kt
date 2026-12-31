package com.privacyexpense.tracker.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.privacyexpense.tracker.data.model.Category
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import com.privacyexpense.tracker.ui.theme.CategoryIconMapper
import com.privacyexpense.tracker.ui.theme.PennyTheme
import com.privacyexpense.tracker.ui.theme.ThemeMode

@Composable
fun BackupScreen(
    onBack: () -> Unit,
    onCreateBackupClick: () -> Unit,
    onRestoreBackupClick: () -> Unit,
    onClearAllDataClick: () -> Unit = {},
    onUndoLastRestoreClick: () -> Unit = {},
    hasSafetySnapshot: Boolean = false,
    lastBackupDateText: String = "Never",
    isBusy: Boolean = false,
    statusMessage: String? = null,
    statusIsError: Boolean = false
) {
    BackHandler(enabled = !isBusy) { onBack() }
    val colors = PennyTheme.colors
    var showClearDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = "← Home",
                fontSize = 14.sp,
                color = colors.textSecondary,
                modifier = Modifier
                    .clickable(onClick = onBack)
                    .padding(vertical = 8.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Backup",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )

            Text(
                text = "Zero-cloud local file export & restore",
                fontSize = 13.sp,
                color = colors.textSecondary
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Last backup: $lastBackupDateText",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = colors.textSecondary
            )

            Spacer(modifier = Modifier.height(20.dp))

            if (isBusy) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = colors.gold)
                    Text(text = "Processing backup...", fontSize = 13.sp, color = colors.textPrimary)
                }
            }

            // Create Backup Tile
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.5.dp, colors.border, RoundedCornerShape(14.dp))
                    .clickable(enabled = !isBusy) {
                        onCreateBackupClick()
                    },
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = colors.peach.copy(alpha = if (colors.isDark) 0.16f else 0.25f))
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "💾", fontSize = 28.sp)
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(text = "Create Backup", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                        Text(text = "Export a .ppbackup file to storage", fontSize = 12.sp, color = colors.textSecondary)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Restore Backup Tile
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                    .clickable(enabled = !isBusy) {
                        onRestoreBackupClick()
                    },
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = colors.surface)
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "📂", fontSize = 28.sp)
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(text = "Restore from Backup File", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                        Text(text = "Select a previously saved backup file", fontSize = 12.sp, color = colors.textSecondary)
                    }
                }
            }

            if (hasSafetySnapshot) {
                Spacer(modifier = Modifier.height(14.dp))
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, colors.gold, RoundedCornerShape(14.dp))
                        .clickable(enabled = !isBusy) { onUndoLastRestoreClick() },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.gold.copy(alpha = 0.14f))
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "↩️", fontSize = 24.sp)
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(text = "Undo last restore", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                            Text(text = "Available for 7 days after restore", fontSize = 11.sp, color = colors.textSecondary)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Clear All Data Tile (Wipes all transaction history)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, colors.errorBorder, RoundedCornerShape(14.dp))
                    .clickable { showClearDialog = true },
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = colors.errorBg)
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "🗑️", fontSize = 24.sp)
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(text = "Clear All Transactions", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = colors.debit)
                        Text(text = "Delete old records (e.g. ₹650 Reliance Fresh) from local database", fontSize = 11.sp, color = colors.errorText)
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Checklist Card (Storyboard Screen 12)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp)),
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Backup Includes:",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(text = "✓ All transaction history (amounts, merchants, dates)", fontSize = 12.sp, color = colors.textSecondary)
                    Text(text = "✓ Custom categories and notification priority", fontSize = 12.sp, color = colors.textSecondary)
                    Text(text = "✓ User profile credentials and settings", fontSize = 12.sp, color = colors.textSecondary)
                    Text(text = "Backup files are unencrypted; store them somewhere private.", fontSize = 12.sp, color = colors.textSecondary)
                }
            }

            statusMessage?.let { msg ->
                Spacer(modifier = Modifier.height(16.dp))
                val bgColor = if (statusIsError) colors.errorBg else colors.successBg
                val borderColor = if (statusIsError) colors.errorBorder else colors.successBorder
                val textColor = if (statusIsError) colors.errorText else colors.successText
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(bgColor)
                        .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                        .padding(14.dp)
                ) {
                    Text(text = msg, fontSize = 12.sp, color = textColor, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            Text(
                text = "🔒 Your data never leaves this device unless you export it.",
                fontSize = 11.sp,
                fontStyle = FontStyle.Italic,
                color = colors.textSecondary,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )

            Spacer(modifier = Modifier.height(20.dp))
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = colors.surface,
            title = { Text("Clear All Transactions?", color = colors.textPrimary) },
            text = { Text("Are you sure you want to delete all recorded transactions from the local database? We recommend creating a backup first.", color = colors.textSecondary) },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        showClearDialog = false
                        onCreateBackupClick()
                    }) {
                        Text("Backup First", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = {
                        onClearAllDataClick()
                        showClearDialog = false
                    }) {
                        Text("Clear All", color = colors.debit, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }

}

@Composable
fun SettingsScreen(
    categories: List<Category>,
    monitoredPackages: List<String> = emptyList(),
    blockedPatterns: List<String> = emptyList(),
    hasNotificationAccess: Boolean = false,
    hasAlertPermission: Boolean = false,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeModeSelected: (ThemeMode, Offset) -> Unit = { _, _ -> },
    detectionEnabledInitial: Boolean,
    vibrationEnabledInitial: Boolean,
    onAddCategory: (name: String, icon: String) -> Unit,
    onDeleteCategory: (Long) -> Unit,
    onToggleCategoryNotification: (Long, Boolean) -> Unit,
    onAddMonitoredPackage: (String) -> Unit = {},
    onRemoveMonitoredPackage: (String) -> Unit = {},
    onResetMonitoredPackages: () -> Unit = {},
    onRemoveBlockedPattern: (String) -> Unit = {},
    onOpenNotificationSettings: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onDetectionEnabledChange: (Boolean) -> Unit,
    onVibrationEnabledChange: (Boolean) -> Unit,
    onOpenPiggyStack: () -> Unit = {},
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val colors = PennyTheme.colors
    var detectionEnabled by remember(detectionEnabledInitial) { mutableStateOf(detectionEnabledInitial) }
    var vibrationEnabled by remember(vibrationEnabledInitial) { mutableStateOf(vibrationEnabledInitial) }

    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var showMonitoredAppsDialog by remember { mutableStateOf(false) }
    var showBlockedPatternsDialog by remember { mutableStateOf(false) }
    var newPackageInput by remember { mutableStateOf("") }
    var packageError by remember { mutableStateOf<String?>(null) }
    var newCatName by remember { mutableStateOf("") }
    var newCatIcon by remember { mutableStateOf("🏷️") }
    var categoryError by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = "← Home",
                fontSize = 14.sp,
                color = colors.textSecondary,
                modifier = Modifier
                    .clickable(onClick = onBack)
                    .padding(vertical = 8.dp)
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Settings",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )

            Text(
                text = "Theme, permissions, categorization rules & alerts",
                fontSize = 13.sp,
                color = colors.textSecondary
            )

            Spacer(modifier = Modifier.height(18.dp))

            // 1. Appearance / Theme Selector (Light / Dark / System)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp)),
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(text = "Appearance", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = "Choose Light, Dark, or follow System theme", fontSize = 11.sp, color = colors.textSecondary)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            val isSelected = themeMode == mode
                            var chipCenter by remember { mutableStateOf(Offset.Zero) }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) colors.gold else colors.borderSubtle,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .background(if (isSelected) colors.peach else colors.surfaceElevated)
                                    .onGloballyPositioned { coords ->
                                        val p = coords.positionInRoot()
                                        chipCenter = Offset(p.x + coords.size.width / 2f, p.y + coords.size.height / 2f)
                                    }
                                    .clickable {
                                        if (!isSelected) {
                                            onThemeModeSelected(mode, chipCenter)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) colors.onPeach else colors.textPrimary
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 2. System Permissions Access
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp)),
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(text = "System Permissions", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = "Required for real-time PhonePe, Google Pay & Paytm listening", fontSize = 11.sp, color = colors.textSecondary)
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(
                                    1.dp,
                                    if (hasNotificationAccess) colors.successBorder else colors.border,
                                    RoundedCornerShape(8.dp)
                                )
                                .background(if (hasNotificationAccess) colors.successBg else colors.surfaceElevated)
                                .clickable { onOpenNotificationSettings() },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(text = "Notification Access", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                                Text(
                                    text = if (hasNotificationAccess) "● On" else "○ Off",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (hasNotificationAccess) colors.successText else colors.debit
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(
                                    1.dp,
                                    if (hasAlertPermission) colors.successBorder else colors.peach,
                                    RoundedCornerShape(8.dp)
                                )
                                .background(if (hasAlertPermission) colors.successBg else colors.peach)
                                .clickable { onRequestNotificationPermission() },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Allow Alerts",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (hasAlertPermission) colors.textPrimary else colors.onPeach
                                )
                                Text(
                                    text = if (hasAlertPermission) "● On" else "○ Off",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (hasAlertPermission) colors.successText else colors.debit
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // 3. Category Manager
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(text = "Category Manager", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                    Text(text = "Top categories appear in notification 1-tap buttons", fontSize = 11.sp, color = colors.textSecondary)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.gold)
                        .clickable {
                            categoryError = null
                            showAddCategoryDialog = true
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(text = "+ Add", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.onGold)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                categories.forEach { cat ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                            .background(colors.surface)
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(colors.peach.copy(alpha = 0.55f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = CategoryIconMapper.iconResFor(cat.iconKey, cat.name)),
                                    contentDescription = cat.name,
                                    tint = colors.onPeach,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(text = cat.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                                Text(
                                    text = if (cat.isNotificationEnabled) "Shown in notification" else "Hidden from notification",
                                    fontSize = 10.sp,
                                    color = if (cat.isNotificationEnabled) colors.credit else colors.textSecondary
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(
                                checked = cat.isNotificationEnabled,
                                onCheckedChange = { onToggleCategoryNotification(cat.id, it) },
                                colors = SwitchDefaults.colors(checkedThumbColor = colors.onPeach, checkedTrackColor = colors.peach)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "✕",
                                fontSize = 16.sp,
                                color = colors.textSecondary,
                                modifier = Modifier
                                    .clickable { onDeleteCategory(cat.id) }
                                    .padding(4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // 4. App Preferences Toggles
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                        .background(colors.surface)
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(text = "Transaction Detection", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                        Text(text = "Listen for bank SMS & UPI notifications", fontSize = 11.sp, color = colors.textSecondary)
                    }
                    Switch(
                        checked = detectionEnabled,
                        onCheckedChange = {
                            detectionEnabled = it
                            onDetectionEnabledChange(it)
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = colors.onPeach, checkedTrackColor = colors.peach)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                        .background(colors.surface)
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(text = "Notification Vibration", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                        Text(text = "Vibrate on transaction detection", fontSize = 11.sp, color = colors.textSecondary)
                    }
                    Switch(
                        checked = vibrationEnabled,
                        onCheckedChange = {
                            vibrationEnabled = it
                            onVibrationEnabledChange(it)
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = colors.onPeach, checkedTrackColor = colors.peach)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                        .background(colors.surface)
                        .clickable {
                            newPackageInput = ""
                            packageError = null
                            showMonitoredAppsDialog = true
                        }
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Monitored Apps", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                        Text(
                            text = "${monitoredPackages.size} apps monitored (UPI, SMS & bank apps)",
                            fontSize = 11.sp,
                            color = colors.textSecondary
                        )
                    }
                    Text(text = "Manage →", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.gold)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                        .background(colors.surface)
                        .clickable { showBlockedPatternsDialog = true }
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Blocked Patterns", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                        Text(
                            text = "${blockedPatterns.size} blocked notification templates",
                            fontSize = 11.sp,
                            color = colors.textSecondary
                        )
                    }
                    Text(text = "View →", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.gold)
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                    .background(colors.surface)
                    .clickable { onOpenPiggyStack() }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Take a break", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                    Text(text = "Play Piggy Stack", fontSize = 11.sp, color = colors.textSecondary)
                }
                Text(text = "Play →", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.gold)
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "Penny Planer V1.0 • Privacy-First Expense Flight",
                fontSize = 11.sp,
                fontStyle = FontStyle.Italic,
                color = colors.textSecondary,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )

            Spacer(modifier = Modifier.height(20.dp))
        }
    }

    if (showAddCategoryDialog) {
        AlertDialog(
            onDismissRequest = { showAddCategoryDialog = false },
            containerColor = colors.surface,
            title = { Text("Add Category", color = colors.textPrimary) },
            text = {
                Column {
                    OutlinedTextField(
                        value = newCatName,
                        onValueChange = { newCatName = it; categoryError = null },
                        label = { Text("Category Name") },
                        placeholder = { Text("e.g. Investment, Fuel, Pets") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = newCatIcon,
                        onValueChange = { newCatIcon = it },
                        label = { Text("Icon Emoji") },
                        placeholder = { Text("e.g. ⛽, 📈, 🐶") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    categoryError?.let { err ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(text = err, fontSize = 11.sp, color = colors.debit)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = newCatName.trim()
                    when {
                        trimmed.isBlank() -> categoryError = "Please enter a category name."
                        categories.any { it.name.equals(trimmed, ignoreCase = true) } ->
                            categoryError = "Category \"$trimmed\" already exists."
                        else -> {
                            onAddCategory(trimmed, newCatIcon.trim().ifEmpty { "🏷️" })
                            newCatName = ""
                            newCatIcon = "🏷️"
                            categoryError = null
                            showAddCategoryDialog = false
                        }
                    }
                }) {
                    Text("Add", color = colors.gold, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddCategoryDialog = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }

    if (showMonitoredAppsDialog) {
        val suggestedBankApps = listOf(
            "HDFC MobileBanking" to "com.snapwork.hdfc",
            "SBI YONO" to "com.sbi.lotusintouch",
            "ICICI iMobile" to "com.csam.icici.bank.imobile",
            "Axis Mobile" to "com.axis.mobile",
            "Kotak811" to "com.msf.kbank.mobile"
        )
        AlertDialog(
            onDismissRequest = { showMonitoredAppsDialog = false },
            containerColor = colors.surface,
            title = { Text("Monitored Apps", color = colors.textPrimary) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Monitored packages (bank apps & default SMS are also accepted):",
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                    OutlinedTextField(
                        value = newPackageInput,
                        onValueChange = { newPackageInput = it; packageError = null },
                        label = { Text("Add app package name") },
                        placeholder = { Text("e.g. com.snapwork.hdfc") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    packageError?.let { err ->
                        Text(text = err, fontSize = 11.sp, color = colors.debit)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(
                            onClick = {
                                val trimmed = newPackageInput.trim()
                                when {
                                    !trimmed.contains(".") || trimmed.contains(" ") ->
                                        packageError = "Enter a valid package name (e.g. com.bank.app)."
                                    trimmed in monitoredPackages ->
                                        packageError = "Package is already in the list."
                                    else -> {
                                        onAddMonitoredPackage(trimmed)
                                        newPackageInput = ""
                                        packageError = null
                                    }
                                }
                            }
                        ) {
                            Text("+ Add Package", fontWeight = FontWeight.Bold, color = colors.gold)
                        }
                        TextButton(onClick = {
                            onResetMonitoredPackages()
                            packageError = null
                        }) {
                            Text("Reset Defaults", fontSize = 11.sp, color = colors.textSecondary)
                        }
                    }
                    Text(text = "Quick-add bank apps:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colors.textSecondary)
                    suggestedBankApps.filter { (_, pkg) -> pkg !in monitoredPackages }.forEach { (label, pkg) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                                .clickable { onAddMonitoredPackage(pkg) }
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                                Text(text = pkg, fontSize = 10.sp, color = colors.textSecondary)
                            }
                            Text(text = "+ Add", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colors.credit)
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = "Currently monitored (${monitoredPackages.size}):", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colors.textSecondary)
                    monitoredPackages.forEach { pkg ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = pkg, fontSize = 11.sp, color = colors.textPrimary, modifier = Modifier.weight(1f))
                            Text(
                                text = "Remove",
                                fontSize = 11.sp,
                                color = colors.debit,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clickable { onRemoveMonitoredPackage(pkg) }
                                    .padding(start = 8.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMonitoredAppsDialog = false }) { Text("Done", color = colors.gold) }
            }
        )
    }

    if (showBlockedPatternsDialog) {
        AlertDialog(
            onDismissRequest = { showBlockedPatternsDialog = false },
            containerColor = colors.surface,
            title = { Text("Blocked Patterns", color = colors.textPrimary) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (blockedPatterns.isEmpty()) {
                        Text(
                            text = "No blocked notification patterns yet.",
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    } else {
                        blockedPatterns.forEach { pattern ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = pattern, fontSize = 11.sp, color = colors.textPrimary, modifier = Modifier.weight(1f))
                                Text(
                                    text = "Remove",
                                    fontSize = 11.sp,
                                    color = colors.debit,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clickable { onRemoveBlockedPattern(pattern) }
                                        .padding(start = 8.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBlockedPatternsDialog = false }) { Text("Done", color = colors.gold) }
            }
        )
    }
}
