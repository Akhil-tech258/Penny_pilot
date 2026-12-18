package com.privacyexpense.tracker.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.privacyexpense.tracker.data.db.AppDatabaseHelper
import java.util.concurrent.Executors

class NotificationActionReceiver : BroadcastReceiver() {

    companion object {
        private val receiverExecutor = Executors.newSingleThreadExecutor()

        const val ACTION_CATEGORIZE = "com.privacyexpense.tracker.ACTION_CATEGORIZE_TRANSACTION"
        const val ACTION_REPLY_NOTE = "com.privacyexpense.tracker.ACTION_REPLY_NOTE"
        const val ACTION_ALREADY_CATEGORIZED = "com.privacyexpense.tracker.ACTION_ALREADY_CATEGORIZED"
        const val ACTION_MARK_FAKE = "com.privacyexpense.tracker.ACTION_MARK_FAKE"
        const val ACTION_COPY_REF = "com.privacyexpense.tracker.ACTION_COPY_REF"
        const val KEY_TEXT_REPLY = "key_text_reply"
        const val EXTRA_TRANSACTION_ID = "EXTRA_TRANSACTION_ID"
        const val EXTRA_CATEGORY_ID = "EXTRA_CATEGORY_ID"
        const val EXTRA_CATEGORY_NAME = "EXTRA_CATEGORY_NAME"
        const val EXTRA_AMOUNT = "EXTRA_AMOUNT"
        const val EXTRA_NOTIFICATION_ID = "EXTRA_NOTIFICATION_ID"
        const val EXTRA_MERCHANT = "EXTRA_MERCHANT"
        const val EXTRA_TEMPLATE = "EXTRA_TEMPLATE"
        const val EXTRA_REFERENCE_ID = "EXTRA_REFERENCE_ID"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        receiverExecutor.execute {
            try {
                handleAction(context.applicationContext, intent)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun handleAction(context: Context, intent: Intent) {
        val dbHelper = AppDatabaseHelper.getInstance(context)
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager

        when (intent.action) {
            ACTION_MARK_FAKE -> {
                val transactionId = intent.getLongExtra(EXTRA_TRANSACTION_ID, -1L)
                val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
                val template = intent.getStringExtra(EXTRA_TEMPLATE)?.trim().orEmpty()

                if (transactionId > 0) {
                    if (template.isNotBlank()) {
                        dbHelper.addFakePattern(template)
                    }
                    dbHelper.softDeleteTransaction(transactionId)
                }
                notificationManager.cancel(notificationId)

                Handler(Looper.getMainLooper()).post {
                    android.widget.Toast.makeText(context, "Marked as not a payment (Moved to Recently Deleted)", android.widget.Toast.LENGTH_SHORT).show()
                }
            }

            ACTION_ALREADY_CATEGORIZED -> {
                val transactionId = intent.getLongExtra(EXTRA_TRANSACTION_ID, -1L)
                val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)

                if (transactionId > 0) {
                    dbHelper.softDeleteTransaction(transactionId)
                }
                notificationManager.cancel(notificationId)

                Handler(Looper.getMainLooper()).post {
                    android.widget.Toast.makeText(context, "✓ Duplicate moved to Recently Deleted", android.widget.Toast.LENGTH_SHORT).show()
                }
            }

            ACTION_REPLY_NOTE -> {
                val transactionId = intent.getLongExtra(EXTRA_TRANSACTION_ID, -1L)
                val amount = intent.getDoubleExtra(EXTRA_AMOUNT, 0.0)
                val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)

                val remoteInputResults = androidx.core.app.RemoteInput.getResultsFromIntent(intent)
                val customText = remoteInputResults?.getCharSequence(KEY_TEXT_REPLY)?.toString()?.trim() ?: "Others"

                if (transactionId > 0) {
                    val existing = dbHelper.getTransactionById(transactionId)
                    val existingDesc = existing?.description?.trim().orEmpty()
                    val combinedDesc = when {
                        existingDesc.isBlank() -> customText
                        customText.isBlank() -> existingDesc
                        else -> "$customText • $existingDesc"
                    }
                    dbHelper.updateTransactionCategory(
                        transactionId = transactionId,
                        categoryId = null,
                        categoryName = "Others",
                        description = combinedDesc
                    )
                    NotificationHelper.showConfirmationNotification(context, notificationId, amount, customText)
                }
            }

            ACTION_COPY_REF -> {
                val refId = intent.getStringExtra(EXTRA_REFERENCE_ID)?.trim().orEmpty()
                if (refId.isNotBlank()) {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("UPI Reference ID", refId))
                    Handler(Looper.getMainLooper()).post {
                        android.widget.Toast.makeText(context, "Copied Reference ID: $refId", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }

            ACTION_CATEGORIZE -> {
                val transactionId = intent.getLongExtra(EXTRA_TRANSACTION_ID, -1L)
                val categoryId = intent.getLongExtra(EXTRA_CATEGORY_ID, -1L)
                val categoryName = intent.getStringExtra(EXTRA_CATEGORY_NAME) ?: "Categorized"
                val amount = intent.getDoubleExtra(EXTRA_AMOUNT, 0.0)
                val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)

                if (transactionId > 0 && categoryId > 0) {
                    dbHelper.updateTransactionCategory(transactionId, categoryId, categoryName)
                    NotificationHelper.showConfirmationNotification(context, notificationId, amount, categoryName)
                }
            }
        }
    }
}
