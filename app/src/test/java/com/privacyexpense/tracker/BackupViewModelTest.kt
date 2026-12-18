package com.privacyexpense.tracker

import com.privacyexpense.tracker.data.security.BackupViewModel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupViewModelTest {
    @Test
    fun safetySnapshotExpiresAtSevenDays() {
        val now = 1_700_000_000_000L
        assertFalse(
            BackupViewModel.isSafetySnapshotExpired(
                lastModified = now - BackupViewModel.SAFETY_SNAPSHOT_RETENTION_MS + 1,
                now = now
            )
        )
        assertTrue(
            BackupViewModel.isSafetySnapshotExpired(
                lastModified = now - BackupViewModel.SAFETY_SNAPSHOT_RETENTION_MS,
                now = now
            )
        )
    }

    @Test
    fun backupReminderUsesAgeOrNeverBackedUpTransactionThreshold() {
        val now = 1_700_000_000_000L
        assertFalse(BackupViewModel.shouldShowBackupReminder(0L, 20, now))
        assertTrue(BackupViewModel.shouldShowBackupReminder(0L, 21, now))
        assertFalse(
            BackupViewModel.shouldShowBackupReminder(
                now - BackupViewModel.BACKUP_REMINDER_INTERVAL_MS + 1,
                1,
                now
            )
        )
        assertTrue(
            BackupViewModel.shouldShowBackupReminder(
                now - BackupViewModel.BACKUP_REMINDER_INTERVAL_MS,
                1,
                now
            )
        )
    }
}
