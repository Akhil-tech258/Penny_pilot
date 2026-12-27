package com.privacyexpense.tracker.data.security

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.privacyexpense.tracker.data.db.AppDatabaseHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class RestoreMode {
    MERGE,
    REPLACE_ALL
}

data class PendingRestoreConfirmation(
    val payload: ValidatedBackupPayload,
    val backupCounts: BackupCounts,
    val currentCounts: BackupCounts,
    val backupDateFormatted: String
)

class BackupViewModel : ViewModel() {
    companion object {
        const val SAFETY_SNAPSHOT_FILENAME = "safety_snapshot_before_restore.json"
        const val PREF_LAST_BACKUP_TIME = "last_backup_time"
        const val PREF_LAST_RESTORE_TIME = "last_restore_applied_at"
        const val PREF_LEGACY_V1_WARNING_SHOWN = "legacy_v1_backup_warning_shown"
        const val SAFETY_SNAPSHOT_RETENTION_MS = 7L * 24L * 60L * 60L * 1000L
        const val BACKUP_REMINDER_INTERVAL_MS = 14L * 24L * 60L * 60L * 1000L

        fun isSafetySnapshotExpired(lastModified: Long, now: Long): Boolean {
            return lastModified > 0L && now - lastModified >= SAFETY_SNAPSHOT_RETENTION_MS
        }

        fun shouldShowBackupReminder(lastBackupTime: Long, transactionCount: Int, now: Long): Boolean {
            return if (lastBackupTime <= 0L) {
                transactionCount > 20
            } else {
                now - lastBackupTime >= BACKUP_REMINDER_INTERVAL_MS
            }
        }
    }

    var isBusy by mutableStateOf(false)
        private set

    var statusMessage by mutableStateOf<String?>(null)
        private set

    var statusIsError by mutableStateOf(false)
        private set

    var pendingConfirmation by mutableStateOf<PendingRestoreConfirmation?>(null)
        private set

    var hasSafetySnapshot by mutableStateOf(false)
        private set

    fun clearStatus() {
        statusMessage = null
        statusIsError = false
    }

    fun setError(message: String) {
        statusMessage = message
        statusIsError = true
    }

    fun refreshSnapshotState(context: Context, prefs: SharedPreferences? = null) {
        val snapshotFile = File(context.filesDir, SAFETY_SNAPSHOT_FILENAME)
        if (snapshotFile.exists() && isSafetySnapshotExpired(snapshotFile.lastModified(), System.currentTimeMillis())) {
            if (snapshotFile.delete()) {
                prefs?.edit()?.remove(PREF_LAST_RESTORE_TIME)?.apply()
            } else {
                setError("Could not remove the expired restore snapshot.")
            }
        }
        hasSafetySnapshot = snapshotFile.exists()
    }

    fun cancelRestoreConfirmation() {
        pendingConfirmation = null
    }

    fun exportBackupToUri(
        context: Context,
        uri: Uri,
        dbHelper: AppDatabaseHelper,
        prefs: SharedPreferences,
        onFinished: () -> Unit = {}
    ) {
        if (isBusy) return
        isBusy = true
        clearStatus()

        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val appSettings = readAppSettings(prefs)
                    val payloadJson = dbHelper.exportV2PayloadJson(appSettings)
                    val expectedPayload = BackupManager.validatePayloadJson(payloadJson, version = 3)
                        ?: return@withContext BackupResult.IoError("Backup data could not be validated.")
                    val envelope = BackupManager.createBackupEnvelope(payloadJson)
                    val verified = BackupManager.parseBackup(envelope)
                    if (verified !is BackupResult.Success || verified.counts != expectedPayload.counts()) {
                        return@withContext BackupResult.IoError("Backup verification failed; no file was saved.")
                    }
                    val outStream = context.contentResolver.openOutputStream(uri, "wt")
                        ?: return@withContext BackupResult.IoError("Could not open backup file for writing.")
                    outStream.use { stream ->
                        stream.write(envelope.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    }
                    val now = System.currentTimeMillis()
                    prefs.edit().putLong(PREF_LAST_BACKUP_TIME, now).apply()
                    BackupResult.Success(expectedPayload.counts())
                } catch (e: IOException) {
                    BackupResult.IoError(e.localizedMessage ?: "Failed to write backup file.")
                } catch (e: Exception) {
                    BackupResult.IoError(e.localizedMessage ?: "Unexpected error creating backup.")
                }
            }

            isBusy = false
            when (result) {
                is BackupResult.Success -> {
                    statusMessage = "Backup saved (${result.counts.transactions} transactions, ${result.counts.categories} categories)."
                    statusIsError = false
                    onFinished()
                }
                is BackupResult.IoError -> setError("Error saving backup: ${result.message}")
                else -> setError("Error saving backup.")
            }
        }
    }

    fun prepareRestoreFromUri(
        context: Context,
        uri: Uri,
        dbHelper: AppDatabaseHelper
    ) {
        if (isBusy) return
        isBusy = true
        clearStatus()

        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val afdLength = try {
                        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
                    } catch (_: Exception) {
                        null
                    }
                    if (afdLength != null && afdLength > BackupManager.MAX_BACKUP_BYTES) {
                        return@withContext BackupResult.TooLarge
                    }

                    val inputStream = context.contentResolver.openInputStream(uri)
                        ?: return@withContext BackupResult.IoError("Could not open the selected file.")

                    val bytes = inputStream.use { stream ->
                        val buffer = ByteArray(8192)
                        val out = java.io.ByteArrayOutputStream()
                        var total = 0L
                        while (true) {
                            val read = stream.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > BackupManager.MAX_BACKUP_BYTES) {
                                return@withContext BackupResult.TooLarge
                            }
                            out.write(buffer, 0, read)
                        }
                        out.toByteArray()
                    }

                    val content = String(bytes, Charsets.UTF_8)
                    BackupManager.parseBackup(content, bytes.size.toLong())
                } catch (e: IOException) {
                    BackupResult.IoError(e.localizedMessage ?: "Could not read backup file.")
                } catch (e: Exception) {
                    BackupResult.IoError(e.localizedMessage ?: "Unexpected error reading backup.")
                }
            }

            when (result) {
                is BackupResult.Success -> {
                    val payload = result.backup
                    if (payload == null) {
                        isBusy = false
                        setError("Backup payload is empty or invalid.")
                    } else {
                        val currentCounts = withContext(Dispatchers.IO) { dbHelper.getCurrentCounts() }
                        val formattedDate = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
                            .format(Date(payload.exportedAt))
                        isBusy = false
                        pendingConfirmation = PendingRestoreConfirmation(
                            payload = payload,
                            backupCounts = result.counts,
                            currentCounts = currentCounts,
                            backupDateFormatted = formattedDate
                        )
                    }
                }
                is BackupResult.PasswordProtected -> {
                    isBusy = false
                    setError("This older backup is password-protected and can't be restored with password-free restore.")
                }
                is BackupResult.NotABackup -> {
                    isBusy = false
                    setError("Selected file is not a valid Penny Planer backup.")
                }
                is BackupResult.UnsupportedVersion -> {
                    isBusy = false
                    setError("Unsupported backup version (${result.version}). Please update Penny Planer.")
                }
                is BackupResult.TooLarge -> {
                    isBusy = false
                    setError("Backup file is too large (maximum 20 MB).")
                }
                is BackupResult.IoError -> {
                    isBusy = false
                    setError("File error: ${result.message}")
                }
            }
        }
    }

    fun confirmAndApplyRestore(
        context: Context,
        dbHelper: AppDatabaseHelper,
        prefs: SharedPreferences,
        mode: RestoreMode = RestoreMode.MERGE,
        onApplied: (ValidatedBackupPayload) -> Unit
    ) {
        val confirmation = pendingConfirmation ?: return
        if (isBusy) return
        pendingConfirmation = null
        isBusy = true
        clearStatus()

        viewModelScope.launch {
            val restoreResult: Pair<BackupCounts, Int>? = withContext(Dispatchers.IO) {
                var tempSnapshotFile: File? = null
                try {
                    val currentSettings = readAppSettings(prefs)
                    val snapshotJson = dbHelper.exportV2PayloadJson(currentSettings)
                    val snapshotFile = File(context.filesDir, SAFETY_SNAPSHOT_FILENAME)
                    val tempFile = File(context.filesDir, "$SAFETY_SNAPSHOT_FILENAME.tmp")
                    tempSnapshotFile = tempFile
                    tempFile.writeText(snapshotJson, Charsets.UTF_8)

                    val result = when (mode) {
                        RestoreMode.MERGE -> {
                            dbHelper.mergeFromValidatedPayload(
                                payload = confirmation.payload,
                                restoreLegacyProfileIfMissing = true
                            )?.let { it to 0 }
                        }
                        RestoreMode.REPLACE_ALL -> {
                            val duplicatesSkipped = dbHelper.restoreFromValidatedPayload(
                                payload = confirmation.payload,
                                restoreLegacyProfileIfMissing = true
                            )
                            if (duplicatesSkipped != null) {
                                applyAppSettings(prefs, confirmation.payload.appSettings)
                                confirmation.backupCounts to duplicatesSkipped
                            } else {
                                null
                            }
                        }
                    }
                    if (result == null) {
                        tempFile.delete()
                        return@withContext null
                    }

                    try {
                        Files.move(
                            tempFile.toPath(),
                            snapshotFile.toPath(),
                            StandardCopyOption.REPLACE_EXISTING,
                            StandardCopyOption.ATOMIC_MOVE
                        )
                    } catch (e: Exception) {
                        val snapshotPayload = BackupManager.validatePayloadJson(snapshotJson, version = 2)
                        if (snapshotPayload != null) {
                            dbHelper.restoreFromValidatedPayload(snapshotPayload, restoreLegacyProfileIfMissing = false)
                            applyAppSettings(prefs, currentSettings)
                        }
                        throw e
                    }
                    prefs.edit().putLong(PREF_LAST_RESTORE_TIME, System.currentTimeMillis()).apply()
                    result
                } catch (_: Exception) {
                    tempSnapshotFile?.delete()
                    null
                }
            }

            refreshSnapshotState(context, prefs)
            isBusy = false
            if (restoreResult != null) {
                val (appliedCounts, duplicatesSkipped) = restoreResult
                val showLegacyWarning = confirmation.payload.version == 1 &&
                    !prefs.getBoolean(PREF_LEGACY_V1_WARNING_SHOWN, false)
                val skippedMessage = if (duplicatesSkipped > 0) {
                    " $duplicatesSkipped duplicate transactions skipped."
                } else {
                    ""
                }
                val legacyWarning = if (showLegacyWarning) {
                    prefs.edit().putBoolean(PREF_LEGACY_V1_WARNING_SHOWN, true).apply()
                    " This is an old backup format with weak protection. Create a new backup after restoring."
                } else {
                    ""
                }
                statusMessage = if (mode == RestoreMode.MERGE) {
                    "Merged ${appliedCounts.transactions} new transactions, ${appliedCounts.categories} categories, ${appliedCounts.recurringBills} bills (existing data kept).$skippedMessage$legacyWarning"
                } else {
                    "Replaced data with ${appliedCounts.transactions} transactions, ${appliedCounts.categories} categories, ${appliedCounts.recurringBills} bills.$skippedMessage$legacyWarning"
                }
                statusIsError = false
                onApplied(confirmation.payload)
            } else {
                setError("Restore failed; your existing data was kept unchanged.")
            }
        }
    }

    fun undoLastRestore(
        context: Context,
        dbHelper: AppDatabaseHelper,
        prefs: SharedPreferences,
        onRestored: () -> Unit
    ) {
        if (isBusy) return
        isBusy = true
        clearStatus()

        viewModelScope.launch {
            val restored = withContext(Dispatchers.IO) {
                try {
                    val snapshotFile = File(context.filesDir, SAFETY_SNAPSHOT_FILENAME)
                    if (!snapshotFile.exists()) return@withContext false
                    val snapshotJson = snapshotFile.readText(Charsets.UTF_8)
                    val validated = BackupManager.validatePayloadJson(snapshotJson, version = 2)
                        ?: return@withContext false
                    val restoreAppliedAt = prefs.getLong(PREF_LAST_RESTORE_TIME, 0L)
                    val ok = dbHelper.undoRestoreFromSnapshot(
                        snapshotPayload = validated,
                        restoreAppliedAt = restoreAppliedAt
                    )
                    if (ok) {
                        applyAppSettings(prefs, validated.appSettings)
                        snapshotFile.delete()
                        prefs.edit().remove(PREF_LAST_RESTORE_TIME).apply()
                    }
                    ok
                } catch (_: Exception) {
                    false
                }
            }

            refreshSnapshotState(context, prefs)
            isBusy = false
            if (restored) {
                statusMessage = "Undid last restore and recovered previous data."
                statusIsError = false
                onRestored()
            } else {
                setError("Could not undo last restore.")
            }
        }
    }

    private fun readAppSettings(prefs: SharedPreferences): BackupAppSettings {
        val monitored = prefs.getStringSet("monitored_packages", null)?.toList()
        return BackupAppSettings(
            detectionEnabled = prefs.getBoolean("detection_enabled", true),
            vibrationEnabled = prefs.getBoolean("vibration_enabled", true),
            appLockEnabled = prefs.getBoolean("app_lock_enabled", true),
            monitoredPackages = monitored
        )
    }

    private fun applyAppSettings(prefs: SharedPreferences, appSettings: BackupAppSettings?) {
        if (appSettings == null) return
        val editor = prefs.edit()
            .putBoolean("detection_enabled", appSettings.detectionEnabled)
            .putBoolean("vibration_enabled", appSettings.vibrationEnabled)
            .putBoolean("app_lock_enabled", appSettings.appLockEnabled)
        appSettings.monitoredPackages?.let {
            editor.putStringSet("monitored_packages", it.toSet())
        }
        editor.apply()
    }
}
