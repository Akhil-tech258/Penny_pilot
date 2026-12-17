package com.privacyexpense.tracker.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.content.SharedPreferences
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.privacyexpense.tracker.data.db.AppDatabaseHelper
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

object NotificationSourceAllowlist {
    const val PREF_MONITORED_PACKAGES = "monitored_packages"

    val DEFAULT_MONITORED_PACKAGES: Set<String> = linkedSetOf(
        "com.google.android.apps.nbu.paisa.user", // Google Pay
        "com.phonepe.app",                        // PhonePe
        "net.one97.paytm",                        // Paytm
        "com.dreamplug.androidapp",               // CRED
        "in.org.npci.upiapp",                     // BHIM
        "com.google.android.apps.messaging",      // Google Messages
        "com.samsung.android.messaging",          // Samsung Messages
        "com.android.mms"                         // AOSP Messages
    )

    private val legacyBankMarkers = setOf(
        "bank", "banking", "sbi", "hdfc", "icici", "axis", "kotak",
        "idfc", "yesbank", "bob", "pnb", "canara", "unionbank", "indusind", "federalbank", "rbl"
    )

    fun getMonitoredPackages(prefs: SharedPreferences): Set<String> {
        val stored = prefs.getStringSet(PREF_MONITORED_PACKAGES, null)
        return if (stored == null) DEFAULT_MONITORED_PACKAGES else stored.toSet()
    }

    fun saveMonitoredPackages(prefs: SharedPreferences, packages: Set<String>) {
        prefs.edit().putStringSet(PREF_MONITORED_PACKAGES, packages.toSet()).apply()
    }

    fun allows(packageName: String, monitoredPackages: Set<String>): Boolean {
        return packageName in monitoredPackages
    }

    fun allows(packageName: String): Boolean {
        val normalized = packageName.lowercase()
        if (normalized in DEFAULT_MONITORED_PACKAGES) return true
        val packageSegments = normalized.split('.').toSet()
        return packageSegments.any(legacyBankMarkers::contains)
    }
}

class TransactionNotificationListener : NotificationListenerService() {
    companion object {
        private const val TAG = "TransactionListener"
    }

    private val notificationExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        try {
            notificationExecutor.execute {
                try {
                    processNotification(sbn)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to process transaction notification.", e)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to queue transaction notification.", e)
        }
    }

    private fun processNotification(sbn: StatusBarNotification) {
        val prefs = getSharedPreferences("expense_tracker_session", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("detection_enabled", true)) return

        // Skip notifications from our own app
        if (sbn.packageName == packageName) return

        // Skip group summaries and ongoing notifications
        val flags = sbn.notification.flags
        if ((flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if ((flags and Notification.FLAG_ONGOING_EVENT) != 0 || sbn.isOngoing) return

        val monitoredPackages = NotificationSourceAllowlist.getMonitoredPackages(prefs)
        if (!NotificationSourceAllowlist.allows(sbn.packageName, monitoredPackages)) return

        val extras = sbn.notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val text = if (!bigText.isNullOrBlank()) bigText else normalText

        val fullContent = "${title ?: ""} ${text ?: ""}".trim()
        if (fullContent.isBlank()) return

        val dbHelper = AppDatabaseHelper.getInstance(applicationContext)
        val normalizedTemplate = TransactionDetectionEngine.normalizeTemplateForBlock(fullContent)

        // Skip if message matches any blocked pattern or template
        if (dbHelper.isFakePattern(fullContent) || dbHelper.isFakePattern(normalizedTemplate)) {
            return
        }

        val result = TransactionDetectionEngine.parseNotification(sbn.packageName, title, text)
        if (result.isTransaction && result.transaction != null) {
            val isPotentialDuplicate = dbHelper.hasRecentSimilarTransaction(result.transaction.amount)
            val normalizedText = TransactionDetectionEngine.normalizeForDuplicateCheck(fullContent)

            val (wasInsertedAsNew, savedTransaction) = dbHelper.deduplicateAndSaveTransaction(
                incoming = result.transaction,
                normalizedText = normalizedText
            )

            if (wasInsertedAsNew) {
                val categories = dbHelper.getCategories()
                NotificationHelper.showInteractiveTransactionNotification(
                    applicationContext,
                    savedTransaction,
                    categories,
                    isPotentialDuplicate = isPotentialDuplicate,
                    blockedTemplate = normalizedTemplate
                )
            }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            requestRebind(ComponentName(this, TransactionNotificationListener::class.java))
        }
    }

    override fun onDestroy() {
        notificationExecutor.shutdown()
        super.onDestroy()
    }
}
