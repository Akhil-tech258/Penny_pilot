package com.privacyexpense.tracker.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.privacyexpense.tracker.ui.theme.InkwellToggle
import com.privacyexpense.tracker.ui.theme.PennyTheme

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding

@Composable
fun SignatureSplitHomeScreen(
    userName: String = "there",
    pendingCount: Int = 1,
    showBackupReminder: Boolean = false,
    isDarkTheme: Boolean = false,
    onToggleTheme: (Offset) -> Unit = {},
    onUpdateProfileName: (String) -> Unit = {},
    onResetProfile: () -> Unit = {},
    onNavigateToTransactions: () -> Unit,
    onNavigateToRecurringBills: () -> Unit = {},
    onNavigateToBackup: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    val colors = PennyTheme.colors
    var isProfileMaximized by remember { mutableStateOf(false) }
    var activeDualSection by remember { mutableStateOf<String?>(null) }

    // Intercept back button if profile is maximized
    BackHandler(enabled = isProfileMaximized) {
        isProfileMaximized = false
    }

    // Apple-style spring animation specs
    val springSpec = spring<Float>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    val avatarSize by animateDpAsState(
        targetValue = if (isProfileMaximized) 100.dp else 84.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "avatarSize"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Subtle top-left warm ambient glow matching user's Canva design
        Box(
            modifier = Modifier
                .size(340.dp)
                .offset(x = (-80).dp, y = (-80).dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            colors.glow.copy(alpha = 0.55f),
                            colors.glow.copy(alpha = 0.20f),
                            Color.Transparent
                        )
                    )
                )
        )

        // Inkwell theme toggle in top-right corner (48dp touch target)
        InkwellToggle(
            isDark = isDarkTheme,
            onToggle = onToggleTheme,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 8.dp, end = 12.dp)
        )

        // Main Vertical Split Content
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 24.dp)
        ) {
            // LEFT PANEL: Lowercase italic navigation items
            Column(
                modifier = Modifier
                    .weight(0.52f)
                    .fillMaxHeight()
                    .padding(start = 12.dp, end = 8.dp),
                verticalArrangement = Arrangement.Center
            ) {
                // "profile" item
                NavItem(
                    text = "profile",
                    isSelected = isProfileMaximized,
                    onClick = { isProfileMaximized = true }
                )

                Spacer(modifier = Modifier.height(36.dp))

                // "transactions" item with Apple dual trigger
                NavItem(
                    text = "transactions",
                    badgeCount = pendingCount,
                    isSelected = activeDualSection == "transactions",
                    onClick = {
                        activeDualSection = "transactions"
                        onNavigateToTransactions()
                    }
                )

                Spacer(modifier = Modifier.height(28.dp))

                // "recurring bills" item
                NavItem(
                    text = "recurring bills",
                    isSelected = activeDualSection == "recurring_bills",
                    onClick = {
                        activeDualSection = "recurring_bills"
                        onNavigateToRecurringBills()
                    }
                )

                Spacer(modifier = Modifier.height(28.dp))

                // "backup" item
                NavItem(
                    text = "backup",
                    isSelected = activeDualSection == "backup",
                    onClick = {
                        activeDualSection = "backup"
                        onNavigateToBackup()
                    }
                )

                Spacer(modifier = Modifier.height(36.dp))

                // "settings" item
                NavItem(
                    text = "settings",
                    isSelected = activeDualSection == "settings",
                    onClick = {
                        activeDualSection = "settings"
                        onNavigateToSettings()
                    }
                )
            }

            // VERTICAL DIVIDING LINE (Crisp 1.5dp border line from user's design)
            Box(
                modifier = Modifier
                    .width(1.5.dp)
                    .fillMaxHeight(0.85f)
                    .align(Alignment.CenterVertically)
                    .background(colors.border.copy(alpha = 0.85f))
            )

            // RIGHT PANEL: Peach Avatar + "Hi there" (Minimized Bar)
            Column(
                modifier = Modifier
                    .weight(0.48f)
                    .fillMaxHeight()
                    .padding(start = 8.dp, end = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Circular Avatar (#F4D3A1 peach circle)
                Box(
                    modifier = Modifier
                        .size(avatarSize)
                        .clip(CircleShape)
                        .background(colors.peach)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            isProfileMaximized = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = userName.take(1).uppercase(),
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onPeach
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // "Hi there" in bold centered underneath
                Text(
                    text = "Hi $userName",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Tap to expand",
                    fontSize = 11.sp,
                    fontStyle = FontStyle.Italic,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center
                )
            }
        }

        if (showBackupReminder && !isProfileMaximized) {
            Card(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 64.dp, top = 10.dp)
                    .clickable(onClick = onNavigateToBackup),
                colors = CardDefaults.cardColors(containerColor = colors.peach.copy(alpha = 0.9f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = "Reminder: create a backup of your transactions",
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onPeach
                )
            }
        }

        // FULLSCREEN MAXIMIZED PROFILE OVERLAY (Clean White/Warm Aesthetic)
        AnimatedVisibility(
            visible = isProfileMaximized,
            enter = fadeIn(springSpec) + slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it / 2 },
            exit = fadeOut(springSpec) + slideOutHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it / 2 }
        ) {
            MaximizedProfileView(
                userName = userName,
                onUpdateProfileName = onUpdateProfileName,
                onResetProfile = {
                    isProfileMaximized = false
                    onResetProfile()
                },
                onClose = { isProfileMaximized = false }
            )
        }
    }
}

@Composable
private fun NavItem(
    text: String,
    badgeCount: Int = 0,
    isSelected: Boolean = false,
    onClick: () -> Unit
) {
    val colors = PennyTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = text,
            fontSize = 20.sp,
            fontStyle = FontStyle.Italic,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            color = if (isSelected) colors.textPrimary else colors.textPrimary.copy(alpha = 0.85f),
            letterSpacing = 0.5.sp
        )

        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(colors.gold)
            )
        }
    }
}

@Composable
private fun MaximizedProfileView(
    userName: String,
    onUpdateProfileName: (String) -> Unit,
    onResetProfile: () -> Unit,
    onClose: () -> Unit
) {
    val colors = PennyTheme.colors
    var showEditNameDialog by remember { mutableStateOf(false) }
    var showResetProfileDialog by remember { mutableStateOf(false) }
    var draftName by remember(userName) { mutableStateOf(userName) }
    var nameError by remember { mutableStateOf<String?>(null) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(24.dp)
    ) {
        // Close button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Profile",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .border(1.dp, colors.borderSubtle, CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Text(text = "✕", fontSize = 13.sp, color = colors.textPrimary)
            }
        }

        // Expanded Profile Details
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 60.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Large peach avatar with gold ring
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(CircleShape)
                    .background(colors.peach)
                    .border(3.dp, colors.gold, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = userName.take(1).uppercase(),
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onPeach
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = userName,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )

            Text(
                text = "Local Profile",
                fontSize = 13.sp,
                fontStyle = FontStyle.Italic,
                color = colors.textSecondary
            )

            Spacer(modifier = Modifier.height(32.dp))

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.5.dp, colors.border, RoundedCornerShape(16.dp)),
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "Hi, $userName",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Good to see you!",
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.borderSubtle))
                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "Name", fontSize = 13.sp, color = colors.textSecondary)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(text = userName, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Edit",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.gold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, colors.gold.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                    .clickable {
                                        draftName = userName
                                        nameError = null
                                        showEditNameDialog = true
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Account", fontSize = 13.sp, color = colors.textSecondary)
                        Text(text = "Local Profile", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Storage", fontSize = 13.sp, color = colors.textSecondary)
                        Text(text = "Offline • 100% Private", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.credit)
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            TextButton(onClick = { showResetProfileDialog = true }) {
                Text(
                    text = "Reset / Clear Profile",
                    fontSize = 13.sp,
                    color = colors.debit
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (showResetProfileDialog) {
        AlertDialog(
            onDismissRequest = { showResetProfileDialog = false },
            containerColor = colors.surface,
            title = { Text("Reset Profile?", color = colors.textPrimary) },
            text = {
                Text(
                    text = "This clears your local profile and data and returns to the setup screen.",
                    fontSize = 13.sp,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetProfileDialog = false
                        onResetProfile()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.debit,
                        contentColor = Color.White
                    )
                ) {
                    Text("Reset", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetProfileDialog = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }

    if (showEditNameDialog) {
        AlertDialog(
            onDismissRequest = { showEditNameDialog = false },
            containerColor = colors.surface,
            title = { Text("Edit Profile Name", color = colors.textPrimary) },
            text = {
                Column {
                    OutlinedTextField(
                        value = draftName,
                        onValueChange = {
                            draftName = it
                            nameError = null
                        },
                        label = { Text("Profile Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    nameError?.let { err ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(text = err, fontSize = 11.sp, color = colors.debit)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = draftName.trim()
                        if (trimmed.isBlank()) {
                            nameError = "Please enter a valid name."
                        } else {
                            onUpdateProfileName(trimmed)
                            showEditNameDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.peach,
                        contentColor = colors.onPeach
                    )
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditNameDialog = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }
}
