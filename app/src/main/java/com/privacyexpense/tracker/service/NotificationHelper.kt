package com.privacyexpense.tracker.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import com.privacyexpense.tracker.MainActivity
import com.privacyexpense.tracker.R
import com.privacyexpense.tracker.data.model.Category
import com.privacyexpense.tracker.data.model.SourceChannel
import com.privacyexpense.tracker.data.model.Transaction
import com.privacyexpense.tracker.data.model.TransactionType
import com.privacyexpense.tracker.ui.theme.CategoryIconMapper
import java.util.Locale

object NotificationContentFormatter {
    fun formatTitle(transaction: Transaction): String {
        val amt = String.format(Locale.US, "%.2f", transaction.amount)
        return if (transaction.type == TransactionType.CREDIT) {
            "RECEIVED / CREDITED +₹$amt"
        } else {
            "PAID / DEBITED -₹$amt"
        }
    }

    fun formatReferenceLine(referenceId: String?): String {
        val clean = referenceId?.trim().orEmpty()
        return if (clean.isNotEmpty()) {
            "UPI Reference ID:\n$clean"
        } else {
            "Reference ID unavailable"
        }
    }

    fun formatExpandedBody(transaction: Transaction, isPotentialDuplicate: Boolean): String {
        val method = when (transaction.sourceChannel) {
            SourceChannel.UPI_APP -> "UPI (${transaction.sourceApp.ifBlank { "UPI App" }})"
            SourceChannel.BANK_SMS -> "Bank SMS"
            SourceChannel.BANK_APP -> transaction.sourceApp.ifBlank { "Bank App" }
            SourceChannel.OTHER -> transaction.sourceApp.ifBlank { "UPI / Bank" }
        }
        val partyLabel = if (transaction.type == TransactionType.CREDIT) "From" else "Merchant"
        val dupNote = if (isPotentialDuplicate) "\nPossible duplicate alert" else ""
        val uncertainNote = if (transaction.classificationUncertain) "\nDirection uncertain — tap to verify" else ""
        return "$partyLabel: ${transaction.merchant}\nPayment Method: $method\n\n${formatReferenceLine(transaction.referenceId)}$dupNote$uncertainNote"
    }
}

object NotificationHelper {

    const val CHANNEL_ID_VIBRATE = "expense_alerts_vibrate"
    const val CHANNEL_ID_SILENT = "expense_alerts_silent"
    const val NOTIFICATION_ID_BASE = 1000

    private fun getChannelId(context: Context): String {
        val prefs = context.getSharedPreferences("expense_tracker_session", Context.MODE_PRIVATE)
        val vibrationEnabled = prefs.getBoolean("vibration_enabled", true)
        return if (vibrationEnabled) CHANNEL_ID_VIBRATE else CHANNEL_ID_SILENT
    }

    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = context.getString(R.string.notification_channel_name)
            val descriptionText = context.getString(R.string.notification_channel_desc)
            val importance = NotificationManager.IMPORTANCE_HIGH
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val vibrateChannel = NotificationChannel(CHANNEL_ID_VIBRATE, name, importance).apply {
                description = descriptionText
                enableVibration(true)
            }
            val silentChannel = NotificationChannel(CHANNEL_ID_SILENT, "$name (Silent)", importance).apply {
                description = descriptionText
                enableVibration(false)
                vibrationPattern = longArrayOf(0L)
            }
            notificationManager.createNotificationChannel(vibrateChannel)
            notificationManager.createNotificationChannel(silentChannel)
        }
    }

    fun showInteractiveTransactionNotification(
        context: Context,
        transaction: Transaction,
        categories: List<Category>,
        isPotentialDuplicate: Boolean = false,
        blockedTemplate: String = ""
    ) {
        createNotificationChannel(context)
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val notificationId = (NOTIFICATION_ID_BASE + transaction.id).toInt()

        // Content intent: Opens app on click
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("EXTRA_NAVIGATE_TO", "TRANSACTIONS")
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val typeTitle = NotificationContentFormatter.formatTitle(transaction)
        val isCredit = transaction.type == TransactionType.CREDIT
        val refShort = transaction.referenceId?.takeIf { it.isNotBlank() }
        val typeSubtitle = if (isPotentialDuplicate) {
            "${transaction.merchant} • Possible duplicate alert"
        } else if (isCredit) {
            "From ${transaction.merchant} • ${refShort?.let { "Ref: $it" } ?: "Reference ID unavailable"}"
        } else {
            "To ${transaction.merchant} • ${refShort?.let { "Ref: $it" } ?: "Reference ID unavailable"}"
        }
        val expandedBody = NotificationContentFormatter.formatExpandedBody(transaction, isPotentialDuplicate)

        val channelId = getChannelId(context)
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_menu_agenda)
            .setContentTitle(typeTitle)
            .setContentText(typeSubtitle)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(contentPendingIntent)
            .setAutoCancel(true)
        if (channelId == CHANNEL_ID_SILENT) {
            builder.setVibrate(longArrayOf(0L))
        }

        // 'Already Categorized' Action (Duplicate dismissal)
        val alreadyCategorizedIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_ALREADY_CATEGORIZED
            putExtra(NotificationActionReceiver.EXTRA_TRANSACTION_ID, transaction.id)
            putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val alreadyCategorizedPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + 95,
            alreadyCategorizedIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // 'Not a payment' Action (Remove & block normalised message template)
        val fakeIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_MARK_FAKE
            putExtra(NotificationActionReceiver.EXTRA_TRANSACTION_ID, transaction.id)
            putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            putExtra(NotificationActionReceiver.EXTRA_MERCHANT, transaction.merchant)
            putExtra(NotificationActionReceiver.EXTRA_TEMPLATE, blockedTemplate)
        }
        val fakePendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + 96,
            fakeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // 'Others' with WhatsApp-style direct text reply input (RemoteInput)
        val remoteInput = androidx.core.app.RemoteInput.Builder(NotificationActionReceiver.KEY_TEXT_REPLY)
            .setLabel("Type reason/note...")
            .build()

        val replyIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_REPLY_NOTE
            putExtra(NotificationActionReceiver.EXTRA_TRANSACTION_ID, transaction.id)
            putExtra(NotificationActionReceiver.EXTRA_AMOUNT, transaction.amount)
            putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val replyPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + 98,
            replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        val replyAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_send,
            "Others (Type)",
            replyPendingIntent
        )
            .addRemoteInput(remoteInput)
            .build()

        val copyRefPendingIntent = if (refShort != null) {
            val copyIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_COPY_REF
                putExtra(NotificationActionReceiver.EXTRA_REFERENCE_ID, refShort)
                putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            }
            PendingIntent.getBroadcast(
                context,
                notificationId * 10 + 99,
                copyIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else null

        if (isPotentialDuplicate) {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(expandedBody))
            builder.addAction(0, "Duplicate", alreadyCategorizedPendingIntent)
            if (copyRefPendingIntent != null) {
                builder.addAction(0, "Copy Ref ID", copyRefPendingIntent)
            } else {
                builder.addAction(replyAction)
            }
            builder.addAction(0, "Not a payment", fakePendingIntent)
        } else {
            val selectedCategories = CategoryIconMapper.selectNotificationCategories(categories)
            if (selectedCategories.isNotEmpty()) {
                val expandedView = buildExpandedCategoryRemoteViews(
                    context = context,
                    notificationId = notificationId,
                    transaction = transaction,
                    expandedBody = expandedBody,
                    categories = selectedCategories
                )
                builder
                    .setStyle(NotificationCompat.DecoratedCustomViewStyle())
                    .setCustomBigContentView(expandedView)
            } else {
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(expandedBody))
            }

            builder.addAction(replyAction)
            if (copyRefPendingIntent != null) {
                builder.addAction(0, "Copy Ref ID", copyRefPendingIntent)
            }
            builder.addAction(0, "Not a payment", fakePendingIntent)
        }

        notificationManager.notify(notificationId, builder.build())
    }

    private fun buildExpandedCategoryRemoteViews(
        context: Context,
        notificationId: Int,
        transaction: Transaction,
        expandedBody: String,
        categories: List<Category>
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.notification_transaction_expanded)
        rv.setTextViewText(R.id.notif_expanded_body, expandedBody)

        val slotIds = intArrayOf(
            R.id.cat_slot_0,
            R.id.cat_slot_1,
            R.id.cat_slot_2,
            R.id.cat_slot_3,
            R.id.cat_slot_4
        )
        val iconIds = intArrayOf(
            R.id.cat_icon_0,
            R.id.cat_icon_1,
            R.id.cat_icon_2,
            R.id.cat_icon_3,
            R.id.cat_icon_4
        )
        val labelIds = intArrayOf(
            R.id.cat_label_0,
            R.id.cat_label_1,
            R.id.cat_label_2,
            R.id.cat_label_3,
            R.id.cat_label_4
        )

        for (i in slotIds.indices) {
            if (i < categories.size) {
                val cat = categories[i]
                rv.setViewVisibility(slotIds[i], View.VISIBLE)
                rv.setImageViewResource(iconIds[i], CategoryIconMapper.iconResFor(cat.iconKey, cat.name))
                rv.setTextViewText(labelIds[i], cat.name)
                rv.setContentDescription(slotIds[i], "Categorize as ${cat.name}")
                rv.setContentDescription(iconIds[i], cat.name)

                val actionIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                    action = NotificationActionReceiver.ACTION_CATEGORIZE
                    putExtra(NotificationActionReceiver.EXTRA_TRANSACTION_ID, transaction.id)
                    putExtra(NotificationActionReceiver.EXTRA_CATEGORY_ID, cat.id)
                    putExtra(NotificationActionReceiver.EXTRA_CATEGORY_NAME, cat.name)
                    putExtra(NotificationActionReceiver.EXTRA_AMOUNT, transaction.amount)
                    putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
                }
                val actionPendingIntent = PendingIntent.getBroadcast(
                    context,
                    notificationId * 100 + i + 1,
                    actionIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                rv.setOnClickPendingIntent(slotIds[i], actionPendingIntent)
            } else {
                rv.setViewVisibility(slotIds[i], View.GONE)
            }
        }
        return rv
    }

    fun showConfirmationNotification(
        context: Context,
        notificationId: Int,
        amount: Double,
        categoryName: String
    ) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("EXTRA_NAVIGATE_TO", "TRANSACTIONS")
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        createNotificationChannel(context)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID_SILENT)
            .setSmallIcon(android.R.drawable.checkbox_on_background)
            .setContentTitle("✓ ₹${String.format(Locale.US, "%.2f", amount)} saved as $categoryName")
            .setContentText("Saved on this device")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setTimeoutAfter(4000)

        notificationManager.notify(notificationId, builder.build())
    }
}
