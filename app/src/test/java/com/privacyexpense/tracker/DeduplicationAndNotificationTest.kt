package com.privacyexpense.tracker

import com.privacyexpense.tracker.data.db.resolveFailedTransactionInsert
import com.privacyexpense.tracker.data.model.SourceChannel
import com.privacyexpense.tracker.data.model.Transaction
import com.privacyexpense.tracker.data.model.TransactionType
import com.privacyexpense.tracker.service.NotificationContentFormatter
import com.privacyexpense.tracker.service.TransactionDetectionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeduplicationAndNotificationTest {

    @Test
    fun sourceClassificationSeparatesUpiBankAppAndSms() {
        assertEquals(
            SourceChannel.UPI_APP,
            TransactionDetectionEngine.classifySourceChannel("com.google.android.apps.nbu.paisa.user")
        )
        assertEquals(
            SourceChannel.BANK_APP,
            TransactionDetectionEngine.classifySourceChannel("com.snapwork.hdfc")
        )
        assertEquals(
            SourceChannel.BANK_SMS,
            TransactionDetectionEngine.classifySourceChannel("com.google.android.apps.messaging")
        )
        assertEquals(
            SourceChannel.OTHER,
            TransactionDetectionEngine.classifySourceChannel("com.example.unknown")
        )
    }

    @Test
    fun sameReferenceIdFromTwoSourcesMergesAndEnrichesMerchant() {
        val now = 1700000000000L
        val smsTx = Transaction(
            amount = 500.0,
            type = TransactionType.DEBIT,
            merchant = "Unknown Merchant",
            description = "Ref: 612345678901",
            sourceApp = "Bank SMS",
            sourcePackage = "com.google.android.apps.messaging",
            sourceChannel = SourceChannel.BANK_SMS,
            referenceId = "612345678901",
            rawNotificationText = "Rs 500 debited from A/c. Ref 612345678901",
            detectedTime = now,
            transactionTime = now
        )
        val upiTx = Transaction(
            amount = 500.0,
            type = TransactionType.DEBIT,
            merchant = "Amazon",
            description = "Ref: 612345678901",
            sourceApp = "Google Pay",
            sourcePackage = "com.google.android.apps.nbu.paisa.user",
            sourceChannel = SourceChannel.UPI_APP,
            referenceId = "612345678901",
            rawNotificationText = "Paid ₹500 to Amazon. UPI Ref No: 612345678901",
            detectedTime = now + 10_000L,
            transactionTime = now + 10_000L
        )

        val decision = TransactionDetectionEngine.evaluateDuplicate(smsTx, upiTx)
        assertTrue(decision.isDuplicate)
        assertNotNull(decision.enrichedTransaction)
        val merged = decision.enrichedTransaction!!
        assertEquals("Amazon", merged.merchant)
        assertEquals("612345678901", merged.referenceId)
        assertTrue(merged.sourceApp.contains("Bank SMS"))
        assertTrue(merged.sourceApp.contains("Google Pay"))
        assertTrue(merged.rawNotificationText.contains("Paid ₹500 to Amazon"))
    }

    @Test
    fun differentReferenceIdsWithIdenticalAmountsNeverMerge() {
        val now = 1700000000000L
        val tx1 = Transaction(
            amount = 500.0,
            type = TransactionType.DEBIT,
            merchant = "Amazon",
            referenceId = "612345678901",
            sourceChannel = SourceChannel.UPI_APP,
            detectedTime = now
        )
        val tx2 = Transaction(
            amount = 500.0,
            type = TransactionType.DEBIT,
            merchant = "Amazon",
            referenceId = "612345678902",
            sourceChannel = SourceChannel.BANK_SMS,
            detectedTime = now + 5_000L
        )
        assertFalse(TransactionDetectionEngine.evaluateDuplicate(tx1, tx2).isDuplicate)
    }

    @Test
    fun failedInsertWithMatchingReferenceReturnsExistingTransactionAsDuplicate() {
        val existing = Transaction(
            id = 42,
            amount = 450.0,
            type = TransactionType.DEBIT,
            merchant = "Existing merchant",
            referenceId = "612345678901"
        )

        val result = resolveFailedTransactionInsert(-1L, existing)

        assertEquals(false, result?.first)
        assertEquals(existing, result?.second)
        assertNull(resolveFailedTransactionInsert(43L, existing))
        assertNull(resolveFailedTransactionInsert(-1L, null))
    }

    @Test
    fun missingReferenceIdSecondaryMatchingRules() {
        val now = 1700000000000L
        val upiNoRef = Transaction(
            amount = 200.0,
            type = TransactionType.DEBIT,
            merchant = "Chai Point",
            sourceChannel = SourceChannel.UPI_APP,
            detectedTime = now
        )
        val smsNoRefCompatible = Transaction(
            amount = 200.0,
            type = TransactionType.DEBIT,
            merchant = "Unknown Merchant",
            sourceChannel = SourceChannel.BANK_SMS,
            detectedTime = now + 60_000L
        )
        assertTrue(TransactionDetectionEngine.evaluateDuplicate(upiNoRef, smsNoRefCompatible).isDuplicate)

        // Different merchants across channels -> do NOT merge
        val smsDifferentMerchant = smsNoRefCompatible.copy(merchant = "Uber")
        assertFalse(TransactionDetectionEngine.evaluateDuplicate(upiNoRef, smsDifferentMerchant).isDuplicate)

        // Different directions -> do NOT merge
        val smsCredit = smsNoRefCompatible.copy(type = TransactionType.CREDIT)
        assertFalse(TransactionDetectionEngine.evaluateDuplicate(upiNoRef, smsCredit).isDuplicate)

        // Delayed > 5 minutes without ref -> do NOT merge
        val smsDelayed = smsNoRefCompatible.copy(detectedTime = now + 360_000L)
        assertFalse(TransactionDetectionEngine.evaluateDuplicate(upiNoRef, smsDelayed).isDuplicate)

        // Two legitimate same-channel purchases without ref -> do NOT merge
        val upiSecondPurchase = upiNoRef.copy(merchant = "Chai Point", detectedTime = now + 30_000L)
        assertFalse(TransactionDetectionEngine.evaluateDuplicate(upiNoRef, upiSecondPurchase).isDuplicate)
    }

    @Test
    fun parserContextAwareDebitCreditAndAmbiguous() {
        val mixedDebit = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.messaging",
            "HDFC Bank",
            "Rs.500 debited from your account and credited to merchant@upi. RRN: 612345678901"
        )
        assertTrue(mixedDebit.isTransaction)
        assertEquals(TransactionType.DEBIT, mixedDebit.transaction!!.type)
        assertFalse(mixedDebit.transaction!!.classificationUncertain)
        assertEquals("612345678901", mixedDebit.transaction!!.referenceId)

        val mixedCredit = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.messaging",
            "HDFC Bank",
            "Rs.500 received from Rahul and credited to your account"
        )
        assertTrue(mixedCredit.isTransaction)
        assertEquals(TransactionType.CREDIT, mixedCredit.transaction!!.type)
        assertFalse(mixedCredit.transaction!!.classificationUncertain)

        val ambiguous = TransactionDetectionEngine.determineTransactionTypeWithConfidence(
            "upi transaction of rs 250 completed"
        )
        assertNotNull(ambiguous.type)
        assertTrue(ambiguous.isUncertain)
    }

    @Test
    fun referenceIdExtractionNormalizesAndRejectsShortIds() {
        assertEquals(
            "612345678901",
            TransactionDetectionEngine.extractNormalizedReferenceId("UPI Reference Number: 6123 4567 8901")
        )
        assertNull(
            TransactionDetectionEngine.extractNormalizedReferenceId("Ref: 12345")
        )
    }

    @Test
    fun notificationFormatterShowsReferenceOrUnavailable() {
        val withRef = Transaction(
            amount = 500.0,
            type = TransactionType.DEBIT,
            merchant = "Amazon",
            sourceApp = "Google Pay",
            sourceChannel = SourceChannel.UPI_APP,
            referenceId = "612345678901"
        )
        assertEquals("PAID / DEBITED -₹500.00", NotificationContentFormatter.formatTitle(withRef))
        val bodyWithRef = NotificationContentFormatter.formatExpandedBody(withRef, false)
        assertTrue(bodyWithRef.contains("UPI Reference ID:\n612345678901"))

        val withoutRef = withRef.copy(referenceId = null, type = TransactionType.CREDIT)
        assertEquals("RECEIVED / CREDITED +₹500.00", NotificationContentFormatter.formatTitle(withoutRef))
        val bodyWithoutRef = NotificationContentFormatter.formatExpandedBody(withoutRef, false)
        assertTrue(bodyWithoutRef.contains("Reference ID unavailable"))
    }
}
