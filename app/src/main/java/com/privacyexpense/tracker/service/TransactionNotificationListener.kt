package com.privacyexpense.tracker.service

import android.app.Notification
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.privacyexpense.tracker.data.db.AppDatabaseHelper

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

    val OEM_SMS_PACKAGES: Set<String> = setOf(
        "com.miui.sms",
        "com.coloros.mms",
        "com.oneplus.mms"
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

    fun allows(
        packageName: String,
        monitoredPackages: Set<String> = DEFAULT_MONITORED_PACKAGES,
        defaultSmsPackage: String? = null
    ): Boolean {
        val normalized = packageName.lowercase()
        if (packageName in monitoredPackages || normalized in monitoredPackages) return true
        if (normalized in OEM_SMS_PACKAGES) return true
        if (!defaultSmsPackage.isNullOrBlank() && packageName.equals(defaultSmsPackage, ignoreCase = true)) {
            return true
        }
        val packageSegments = normalized.split('.').toSet()
        return packageSegments.any { seg ->
            seg in legacyBankMarkers || seg.endsWith("bank") || seg.startsWith("bank")
        }
    }
}

class TransactionNotificationListener : NotificationListenerService() {

    private fun logRejected(pkg: String, reason: String) {
        val isDebuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (isDebuggable) {
            Log.d("PennyPilotDetect", "Rejected pkg=$pkg reason=$reason")
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        // Skip notifications from our own app
        if (sbn.packageName == packageName) return

        val prefs = getSharedPreferences("expense_tracker_session", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("detection_enabled", true)) {
            logRejected(sbn.packageName, "detection_disabled")
            return
        }

        // Skip group summaries and ongoing notifications
        val flags = sbn.notification.flags
        if ((flags and Notification.FLAG_GROUP_SUMMARY) != 0) {
            logRejected(sbn.packageName, "group_summary")
            return
        }
        if ((flags and Notification.FLAG_ONGOING_EVENT) != 0 || sbn.isOngoing) {
            logRejected(sbn.packageName, "ongoing_notification")
            return
        }

        val monitoredPackages = NotificationSourceAllowlist.getMonitoredPackages(prefs)
        val defaultSmsPackage = try {
            Telephony.Sms.getDefaultSmsPackage(this)
        } catch (_: Exception) {
            null
        }
        if (!NotificationSourceAllowlist.allows(sbn.packageName, monitoredPackages, defaultSmsPackage)) {
            logRejected(sbn.packageName, "unmonitored_package")
            return
        }

        val extras = sbn.notification.extras ?: run {
            logRejected(sbn.packageName, "missing_extras")
            return
        }
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val text = if (!bigText.isNullOrBlank()) bigText else normalText

        val fullContent = "${title ?: ""} ${text ?: ""}".trim()
        if (fullContent.isBlank()) {
            logRejected(sbn.packageName, "empty_content")
            return
        }

        val dbHelper = AppDatabaseHelper.getInstance(applicationContext)
        val normalizedTemplate = TransactionDetectionEngine.normalizeTemplateForBlock(fullContent)

        // Skip if message matches any blocked pattern or template
        if (dbHelper.isFakePattern(fullContent) || dbHelper.isFakePattern(normalizedTemplate)) {
            logRejected(sbn.packageName, "blocked_pattern")
            return
        }

        val result = TransactionDetectionEngine.parseNotification(sbn.packageName, title, text)
        if (!result.isTransaction || result.transaction == null) {
            logRejected(sbn.packageName, "not_a_transaction")
            return
        }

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
        } else {
            logRejected(sbn.packageName, "duplicate_or_enriched")
        }
    }
}
