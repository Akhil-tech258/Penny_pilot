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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.privacyexpense.tracker.R
import com.privacyexpense.tracker.ui.theme.PennyTheme

@Composable
fun WelcomeScreen(
    onCreateProfileClick: () -> Unit,
    onLoginClick: () -> Unit,
    onRestoreBackupClick: () -> Unit,
    hasExistingProfile: Boolean = false,
    onVerifyExistingProfilePassword: ((String) -> Boolean)? = null,
    isBusy: Boolean = false,
    statusMessage: String? = null,
    statusIsError: Boolean = false
) {
    var showRestorePasswordDialog by remember { mutableStateOf(false) }
    var existingProfilePassword by remember { mutableStateOf("") }
    var restoreDialogError by remember { mutableStateOf<String?>(null) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PennyTheme.colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Ambient warm glow
        Box(
            modifier = Modifier
                .size(340.dp)
                .offset(x = (-80).dp, y = (-80).dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            PennyTheme.colors.glow.copy(alpha = 0.55f),
                            PennyTheme.colors.glow.copy(alpha = 0.20f),
                            Color.Transparent
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Header: Emblem & Title
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 50.dp)
            ) {
                // Penny Pilot emblem
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFA6A6A6))
                        .border(2.dp, PennyTheme.colors.border, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_penny_pilot_splash),
                        contentDescription = "Penny Planer Emblem",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = "Penny Planer",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = PennyTheme.colors.textPrimary
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Personal Finance Co-Pilot",
                    fontSize = 14.sp,
                    color = PennyTheme.colors.textSecondary
                )
            }

            // Buttons Group (White/Warm Aesthetic)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Create Profile (Warm Gold Accent button)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(PennyTheme.colors.gold)
                        .clickable(onClick = onCreateProfileClick),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Create Profile",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = PennyTheme.colors.textPrimary
                    )
                }

                // Login (Crisp Bordered button)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.5.dp, PennyTheme.colors.border, RoundedCornerShape(14.dp))
                        .background(PennyTheme.colors.background)
                        .clickable(onClick = onLoginClick),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Login",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PennyTheme.colors.textPrimary
                    )
                }

                // Restore Backup (Subtle Bordered button)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, Color.LightGray, RoundedCornerShape(14.dp))
                        .background(PennyTheme.colors.background)
                        .clickable(enabled = !isBusy) {
                            if (hasExistingProfile) {
                                existingProfilePassword = ""
                                restoreDialogError = null
                                showRestorePasswordDialog = true
                            } else {
                                onRestoreBackupClick()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = PennyTheme.colors.textPrimary)
                    } else {
                        Text(
                            text = "Restore Backup",
                            fontSize = 14.sp,
                            color = PennyTheme.colors.textSecondary
                        )
                    }
                }

                statusMessage?.let { msg ->
                    val bgColor = if (statusIsError) Color(0xFFFEF2F2) else Color(0xFFECFDF5)
                    val borderColor = if (statusIsError) Color(0xFFFCA5A5) else Color(0xFFA7F3D0)
                    val textColor = if (statusIsError) Color(0xFF991B1B) else Color(0xFF065F46)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(bgColor)
                            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                            .padding(12.dp)
                    ) {
                        Text(text = msg, fontSize = 12.sp, color = textColor, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Text(
                text = "Local • Secure • Private",
                fontSize = 12.sp,
                fontStyle = FontStyle.Italic,
                color = PennyTheme.colors.textSecondary
            )
        }
    }

    if (showRestorePasswordDialog) {
        AlertDialog(
            onDismissRequest = { showRestorePasswordDialog = false },
            title = { Text("Restore Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (hasExistingProfile) {
                        Text(
                            text = "An existing profile is on this device. Enter your current profile password to authorize replacing data.",
                            fontSize = 12.sp,
                            color = Color(0xFFB45309)
                        )
                        OutlinedTextField(
                            value = existingProfilePassword,
                            onValueChange = { existingProfilePassword = it; restoreDialogError = null },
                            label = { Text("Current profile password") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation()
                        )
                    }
                    restoreDialogError?.let { err ->
                        Text(text = err, fontSize = 12.sp, color = Color.Red)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (hasExistingProfile) {
                        val verified = onVerifyExistingProfilePassword?.invoke(existingProfilePassword) ?: false
                        if (!verified) {
                            restoreDialogError = "Incorrect current profile password."
                            return@TextButton
                        }
                    }
                    showRestorePasswordDialog = false
                    onRestoreBackupClick()
                }) { Text("Select File") }
            },
            dismissButton = {
                TextButton(onClick = { showRestorePasswordDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun CreateProfileScreen(
    initialName: String = "",
    onCreateProfile: (name: String, password: String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    var name by remember(initialName) { mutableStateOf(initialName) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PennyTheme.colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp)
        ) {
            Text(
                text = "← Back",
                fontSize = 14.sp,
                color = PennyTheme.colors.textSecondary,
                modifier = Modifier
                    .clickable(onClick = onBack)
                    .padding(vertical = 8.dp)
            )

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "Create Your Profile",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = PennyTheme.colors.textPrimary
            )

            Text(
                text = "Set up your local profile to get started",
                fontSize = 13.sp,
                color = PennyTheme.colors.textSecondary
            )

            Spacer(modifier = Modifier.height(32.dp))

            // Name Field
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name") },
                placeholder = { Text("Enter your name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = PennyTheme.colors.border,
                    unfocusedBorderColor = Color.LightGray,
                    focusedLabelColor = PennyTheme.colors.border
                )
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Password Field
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password") },
                placeholder = { Text("Enter local password") },
                singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = PennyTheme.colors.border,
                    unfocusedBorderColor = Color.LightGray,
                    focusedLabelColor = PennyTheme.colors.border
                )
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Confirm Password Field
            OutlinedTextField(
                value = confirmPassword,
                onValueChange = { confirmPassword = it },
                label = { Text("Confirm Password") },
                placeholder = { Text("Re-enter password") },
                singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = PennyTheme.colors.border,
                    unfocusedBorderColor = Color.LightGray,
                    focusedLabelColor = PennyTheme.colors.border
                )
            )

            errorMessage?.let { msg ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = msg, color = Color.Red, fontSize = 12.sp)
            }

            Spacer(modifier = Modifier.weight(1f))

            // Submit Button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(PennyTheme.colors.border)
                    .clickable {
                        if (name.isBlank()) {
                            errorMessage = "Please enter your name"
                        } else if (password.length < 4) {
                            errorMessage = "Password must be at least 4 characters"
                        } else if (password != confirmPassword) {
                            errorMessage = "Passwords do not match"
                        } else {
                            onCreateProfile(name.trim(), password)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Create Profile",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Your data is saved locally on this device.",
                fontSize = 11.sp,
                fontStyle = FontStyle.Italic,
                color = PennyTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun LoginScreen(
    profileName: String,
    onLogin: (password: String) -> Boolean,
    onBack: () -> Unit,
    onResetProfileClick: () -> Unit = {}
) {
    BackHandler { onBack() }

    var password by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }
    var resetConfirmText by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PennyTheme.colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp)
        ) {
            Text(
                text = "← Back",
                fontSize = 14.sp,
                color = PennyTheme.colors.textSecondary,
                modifier = Modifier
                    .clickable(onClick = onBack)
                    .padding(vertical = 8.dp)
            )

            Spacer(modifier = Modifier.height(28.dp))

            Text(
                text = "Welcome Back",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = PennyTheme.colors.textPrimary
            )

            Text(
                text = "Please login to continue",
                fontSize = 13.sp,
                color = PennyTheme.colors.textSecondary
            )

            Spacer(modifier = Modifier.height(36.dp))

            // Profile Badge Card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.5.dp, Color.LightGray.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                    .background(PennyTheme.colors.surface)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(PennyTheme.colors.peach),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = profileName.take(1).uppercase(),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = PennyTheme.colors.textPrimary
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column {
                    Text(text = profileName, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = PennyTheme.colors.textPrimary)
                    Text(text = "Local Profile", fontSize = 11.sp, color = PennyTheme.colors.textSecondary)
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    errorMessage = null
                },
                label = { Text("Password") },
                placeholder = { Text("Enter your password") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = PennyTheme.colors.border,
                    unfocusedBorderColor = Color.LightGray,
                    focusedLabelColor = PennyTheme.colors.border
                )
            )

            errorMessage?.let { msg ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = msg, color = Color.Red, fontSize = 12.sp)
            }

            Spacer(modifier = Modifier.weight(1f))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(PennyTheme.colors.border)
                    .clickable {
                        val success = onLogin(password)
                        if (!success) {
                            errorMessage = "Incorrect password"
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Login",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, Color.LightGray.copy(alpha = 0.8f), RoundedCornerShape(12.dp))
                    .clickable {
                        resetConfirmText = ""
                        showResetConfirmDialog = true
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Switch or Reset Profile",
                    color = PennyTheme.colors.textSecondary,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            title = { Text("Reset Profile & Wipe Data?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "This will permanently delete your profile, all transactions, categories, recurring bills, blocked patterns, preferences, and safety snapshots.",
                        fontSize = 12.sp,
                        color = Color(0xFF991B1B)
                    )
                    OutlinedTextField(
                        value = resetConfirmText,
                        onValueChange = { resetConfirmText = it },
                        label = { Text("Type DELETE to confirm") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = resetConfirmText == "DELETE",
                    onClick = {
                        showResetConfirmDialog = false
                        onResetProfileClick()
                    }
                ) {
                    Text("Wipe Everything", color = if (resetConfirmText == "DELETE") Color.Red else Color.Gray, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun NamePromptScreen(
    onSaveName: (String) -> Unit,
    onSkip: () -> Unit
) {
    val colors = PennyTheme.colors
    var name by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(colors.peach)
                    .border(2.dp, colors.gold, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = name.trim().take(1).uppercase().ifEmpty { "👋" },
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onPeach
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "What should we call you?",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Stored locally on this device only",
                fontSize = 13.sp,
                color = colors.textSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(28.dp))

            OutlinedTextField(
                value = name,
                onValueChange = { input ->
                    if (input.length <= 24) {
                        name = input
                    }
                },
                label = { Text("Your Name") },
                placeholder = { Text("Enter your name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.gold,
                    unfocusedBorderColor = colors.borderSubtle,
                    focusedLabelColor = colors.gold
                )
            )

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = { onSaveName(name.trim()) },
                enabled = name.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.peach,
                    contentColor = colors.onPeach
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(text = "Continue", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }

            Spacer(modifier = Modifier.height(12.dp))

            TextButton(onClick = onSkip) {
                Text(text = "Skip", color = colors.textSecondary, fontSize = 14.sp)
            }
        }
    }
}
