package com.privacyexpense.tracker

import com.privacyexpense.tracker.data.model.TransactionType
import com.privacyexpense.tracker.service.NotificationSourceAllowlist
import com.privacyexpense.tracker.service.TransactionDetectionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetectionRegressionTest {

    @Test
    fun bankAppsAndOemSmsAndDefaultSmsAreAllowed() {
        val monitored = NotificationSourceAllowlist.DEFAULT_MONITORED_PACKAGES
        // Bank apps matched by package segment
        assertTrue(NotificationSourceAllowlist.allows("com.snapwork.hdfc", monitored))
        assertTrue(NotificationSourceAllowlist.allows("com.sbi.lotusintouch", monitored))
        assertTrue(NotificationSourceAllowlist.allows("com.csam.icici.bank.imobile", monitored))
        assertTrue(NotificationSourceAllowlist.allows("com.axis.mobile", monitored))
        assertTrue(NotificationSourceAllowlist.allows("com.bank.mobile", monitored))

        // Common OEM SMS apps
        assertTrue(NotificationSourceAllowlist.allows("com.miui.sms", monitored))
        assertTrue(NotificationSourceAllowlist.allows("com.coloros.mms", monitored))
        assertTrue(NotificationSourceAllowlist.allows("com.oneplus.mms", monitored))

        // Device default SMS app
        assertTrue(
            NotificationSourceAllowlist.allows(
                packageName = "com.custom.sms.carrier",
                monitoredPackages = monitored,
                defaultSmsPackage = "com.custom.sms.carrier"
            )
        )

        // Custom saved monitored_packages list must still accept bank apps and default SMS app
        val customSavedList = setOf("com.phonepe.app")
        assertTrue(NotificationSourceAllowlist.allows("com.hdfcbank.payzapp", customSavedList))
        assertTrue(NotificationSourceAllowlist.allows("com.snapwork.hdfc", customSavedList))
        assertTrue(NotificationSourceAllowlist.allows("com.sbi.lotusintouch", customSavedList))
        assertTrue(
            NotificationSourceAllowlist.allows(
                packageName = "com.google.android.apps.messaging",
                monitoredPackages = customSavedList,
                defaultSmsPackage = "com.google.android.apps.messaging"
            )
        )

        // Unrelated non-financial apps remain blocked
        assertFalse(NotificationSourceAllowlist.allows("com.whatsapp", monitored))
        assertFalse(NotificationSourceAllowlist.allows("com.instagram.android", monitored))
    }

    @Test
    fun realisticBankSmsDebitWithBalanceAndRefFollowedByWords() {
        val res = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.messaging",
            "HDFC Bank",
            "Rs.450.00 debited from A/c **1234 at ZOMATO on 27-Dec. UPI Ref: 421098451234 on 27-12. Avl Bal Rs 12,340.50"
        )
        assertTrue(res.isTransaction)
        val tx = res.transaction!!
        assertEquals(TransactionType.DEBIT, tx.type)
        assertEquals(450.0, tx.amount, 0.01)
        assertEquals("421098451234", tx.referenceId)
    }

    @Test
    fun realisticUpiAppCreditAndBankAppDebit() {
        val upiCredit = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.nbu.paisa.user",
            "Akhil Reddy",
            "Sent you ₹1,200.00 via Google Pay. UPI Ref No: 512345678901"
        )
        assertTrue(upiCredit.isTransaction)
        assertEquals(TransactionType.CREDIT, upiCredit.transaction!!.type)
        assertEquals(1200.0, upiCredit.transaction!!.amount, 0.01)
        assertEquals("512345678901", upiCredit.transaction!!.referenceId)

        val bankAppDebit = TransactionDetectionEngine.parseNotification(
            "com.snapwork.hdfc",
            "HDFC MobileBanking",
            "Paid ₹799.00 to Airtel Postpaid via UPI. Ref: 612345678901"
        )
        assertTrue(bankAppDebit.isTransaction)
        assertEquals(TransactionType.DEBIT, bankAppDebit.transaction!!.type)
        assertEquals(799.0, bankAppDebit.transaction!!.amount, 0.01)
    }

    @Test
    fun realisticRefundCreditedIsDetected() {
        val refund = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.messaging",
            "ICICI Bank",
            "Refund of Rs 649.00 credited to your A/c *5678 from AMAZON PAY. RRN: 712345678901"
        )
        assertTrue(refund.isTransaction)
        assertEquals(TransactionType.CREDIT, refund.transaction!!.type)
        assertEquals(649.0, refund.transaction!!.amount, 0.01)
    }

    @Test
    fun completedPaymentWithIncidentalScheduledOrPendingWordIsNotDropped() {
        val scheduledPaid = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.messaging",
            "SBI Alert",
            "Your scheduled payment of Rs 599.00 was debited from A/c *1122 to NETFLIX"
        )
        assertTrue("Completed scheduled debit should be detected", scheduledPaid.isTransaction)
        assertEquals(TransactionType.DEBIT, scheduledPaid.transaction!!.type)
        assertEquals(599.0, scheduledPaid.transaction!!.amount, 0.01)

        val noPendingDues = TransactionDetectionEngine.parseNotification(
            "com.phonepe.app",
            "PhonePe",
            "Paid ₹450 to Jio Fiber. No pending dues."
        )
        assertTrue("Completed payment mentioning 'No pending dues' should be detected", noPendingDues.isTransaction)
        assertEquals(TransactionType.DEBIT, noPendingDues.transaction!!.type)
    }

    @Test
    fun actualPendingAndFailedPaymentsAreRejected() {
        val pendingTx = TransactionDetectionEngine.parseNotification(
            "com.phonepe.app",
            "PhonePe",
            "Payment of ₹450 to Swiggy is pending. Status: Pending"
        )
        assertFalse(pendingTx.isTransaction)

        val failedTx = TransactionDetectionEngine.parseNotification(
            "com.phonepe.app",
            "PhonePe",
            "Payment of ₹450 to Swiggy failed"
        )
        assertFalse(failedTx.isTransaction)
    }

    @Test
    fun otpAndPromoMentioningAccountAreAlwaysRejected() {
        val otpWithAccount = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.messaging",
            "HDFC Bank",
            "OTP is 482910 for Rs 5000 transaction on your account. Do not share with anyone."
        )
        assertFalse("OTP mentioning account must be rejected", otpWithAccount.isTransaction)

        val promoWithAccount = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.messaging",
            "HDFC Bank",
            "Special offer on your account! Get 10% discount up to Rs 500 on shopping."
        )
        assertFalse("Promo mentioning account must not bypass ignore list", promoWithAccount.isTransaction)
    }

    @Test
    fun genericPaymentOrTransactionTextWithoutDirectionVerbIsNotForcedToDebit() {
        val genericAlert = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.messaging",
            "Bank Alert",
            "Transaction limit of Rs 50,000 updated for your card"
        )
        assertFalse("Generic transaction notice should not become a DEBIT", genericAlert.isTransaction)
    }

    @Test
    fun samePaymentFromTwoSourcesDeduplicatesAndEnriches() {
        val sms = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.messaging",
            "HDFC Bank",
            "Rs 500.00 debited from A/c *1234. UPI Ref: 812345678901"
        ).transaction!!
        val upi = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.nbu.paisa.user",
            "Google Pay",
            "Paid ₹500.00 to Swiggy. UPI Ref No: 812345678901"
        ).transaction!!

        val decision = TransactionDetectionEngine.evaluateDuplicate(sms, upi)
        assertTrue(decision.isDuplicate)
        assertNotNull(decision.enrichedTransaction)
        assertEquals("Swiggy", decision.enrichedTransaction!!.merchant)
        assertEquals("812345678901", decision.enrichedTransaction!!.referenceId)
    }
}
