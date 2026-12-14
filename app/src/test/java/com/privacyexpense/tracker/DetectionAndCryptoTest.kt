package com.privacyexpense.tracker

import com.privacyexpense.tracker.data.model.TransactionType
import com.privacyexpense.tracker.data.security.CryptoManager
import com.privacyexpense.tracker.service.NotificationSourceAllowlist
import com.privacyexpense.tracker.service.TransactionDetectionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetectionAndCryptoTest {
    @Test
    fun notificationSourceAllowlistOnlyAcceptsFinancialAndSmsApps() {
        assertTrue(NotificationSourceAllowlist.allows("com.phonepe.app"))
        assertTrue(NotificationSourceAllowlist.allows("com.bank.mobile"))
        assertTrue(NotificationSourceAllowlist.allows("com.google.android.apps.messaging"))
        assertFalse(NotificationSourceAllowlist.allows("com.whatsapp"))
        assertFalse(NotificationSourceAllowlist.allows("com.shopping.app"))
    }

    @Test
    fun testRejectFailedAndFuturePayments() {
        val failed = TransactionDetectionEngine.parseNotification(
            "com.phonepe.app",
            "PhonePe",
            "Payment of ₹300 to Raju failed"
        )
        assertFalse(failed.isTransaction)

        val future = TransactionDetectionEngine.parseNotification(
            "com.phonepe.app",
            "PhonePe",
            "Rs 800 will be debited from your account"
        )
        assertFalse(future.isTransaction)
    }

    @Test
    fun testPromoWordsDoNotOverrideClearDebit() {
        val result = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.messaging",
            "HDFC Bank",
            "Rs. 450 debited from a/c 1234 at GOLDEN BAKERY"
        )
        assertTrue(result.isTransaction)
        assertEquals(450.0, result.transaction!!.amount, 0.01)
        assertEquals(TransactionType.DEBIT, result.transaction!!.type)
    }

    @Test
    fun testTransactionDetection_GooglePay() {
        val packageName = "com.google.android.apps.nbu.paisa.user"
        val title = "Google Pay"
        val text = "Paid ₹650.00 to Reliance Fresh. UPI Ref: 421098451234"

        val result = TransactionDetectionEngine.parseNotification(packageName, title, text)
        assertTrue("Should detect transaction", result.isTransaction)
        assertNotNull(result.transaction)

        val tx = result.transaction!!
        assertEquals(650.0, tx.amount, 0.01)
        assertEquals(TransactionType.DEBIT, tx.type)
        assertEquals("Reliance Fresh", tx.merchant)
        assertEquals("Google Pay", tx.sourceApp)
    }

    @Test
    fun testTransactionDetection_PhonePe() {
        val packageName = "com.phonepe.app"
        val title = "PhonePe Alert"
        val text = "₹120.00 debited for APSRTC Bus Booking via UPI"

        val result = TransactionDetectionEngine.parseNotification(packageName, title, text)
        assertTrue(result.isTransaction)
        val tx = result.transaction!!
        assertEquals(120.0, tx.amount, 0.01)
        assertEquals(TransactionType.DEBIT, tx.type)
        assertEquals("PhonePe", tx.sourceApp)
    }

    @Test
    fun testTransactionDetection_IgnorePromotional() {
        val packageName = "com.bank.app"
        val title = "Special Offer!"
        val text = "Use your debit card and get 10% discount on flight tickets"

        val result = TransactionDetectionEngine.parseNotification(packageName, title, text)
        assertFalse("Promotional alerts should be ignored", result.isTransaction)
    }

    @Test
    fun testTransactionDetection_PhonePe_SIP_Promo() {
        val packageName = "com.phonepe.app"
        val title = "PhonePe"
        val text = "Start your ₹10 SIP fund on PhonePe and grow your wealth"

        val result = TransactionDetectionEngine.parseNotification(packageName, title, text)
        assertFalse("PhonePe SIP fund promo should be ignored as non-transaction", result.isTransaction)
    }

    @Test
    fun testTransactionDetection_InvestGold_Promo() {
        val packageName = "com.phonepe.app"
        val title = "PhonePe Investment"
        val text = "Invest ₹10 in 24K Gold daily starting today!"

        val result = TransactionDetectionEngine.parseNotification(packageName, title, text)
        assertFalse("Invest promo should be ignored", result.isTransaction)
    }

    @Test
    fun testTransactionDetection_Credit_SentYou() {
        val packageName = "com.google.android.apps.nbu.paisa.user"
        val title = "Google Pay"
        val text = "Abhi sent you ₹100 via UPI"

        val result = TransactionDetectionEngine.parseNotification(packageName, title, text)
        assertTrue("Should detect transaction", result.isTransaction)
        val tx = result.transaction!!
        assertEquals(100.0, tx.amount, 0.01)
        assertEquals(TransactionType.CREDIT, tx.type)
        assertEquals("Abhi", tx.merchant)
    }

    @Test
    fun testTransactionDetection_Credit_SentToYourAccount() {
        val packageName = "com.phonepe.app"
        val title = "PhonePe"
        val text = "Abhi sent 1 rupee to your account credited to XXXXX acc via UPI"

        val result = TransactionDetectionEngine.parseNotification(packageName, title, text)
        assertTrue("Should detect credit transaction", result.isTransaction)
        val tx = result.transaction!!
        assertEquals(1.0, tx.amount, 0.01)
        assertEquals(TransactionType.CREDIT, tx.type)
        assertEquals("Abhi", tx.merchant)
    }

    @Test
    fun testTransactionDetection_Credit_ReceivedFrom() {
        val packageName = "com.phonepe.app"
        val title = "PhonePe"
        val text = "Received ₹500.00 from Ramesh Kumar using PhonePe"

        val result = TransactionDetectionEngine.parseNotification(packageName, title, text)
        assertTrue("Should detect credit transaction", result.isTransaction)
        val tx = result.transaction!!
        assertEquals(500.0, tx.amount, 0.01)
        assertEquals(TransactionType.CREDIT, tx.type)
        assertEquals("Ramesh Kumar", tx.merchant)
    }

    @Test
    fun testTransactionDetection_Credit_MultiWord_SentYou() {
        val packageName = "com.phonepe.app"
        val title = "PhonePe"
        val text = "Suresh Raina sent you ₹1,500.00 via UPI"

        val result = TransactionDetectionEngine.parseNotification(packageName, title, text)
        assertTrue("Should detect credit transaction", result.isTransaction)
        val tx = result.transaction!!
        assertEquals(1500.0, tx.amount, 0.01)
        assertEquals(TransactionType.CREDIT, tx.type)
        assertEquals("Suresh Raina", tx.merchant)
    }

    @Test
    fun testTransactionDetection_Credit_TitleIsSender() {
        val packageName = "com.google.android.apps.nbu.paisa.user"
        val title = "Akhil Reddy"
        val text = "Sent you ₹750 via Google Pay"

        val result = TransactionDetectionEngine.parseNotification(packageName, title, text)
        assertTrue("Should detect credit transaction", result.isTransaction)
        val tx = result.transaction!!
        assertEquals(750.0, tx.amount, 0.01)
        assertEquals(TransactionType.CREDIT, tx.type)
        assertEquals("Akhil Reddy", tx.merchant)
    }

    @Test
    fun testTransactionDetection_Credit_BankSms() {
        val packageName = "com.google.android.apps.messaging"
        val title = "Bank SMS"
        val text = "A/c *1234 credited by Rs 2,500.00 on 27-Sep-26 by VIKRAM SINGH UPI/12345/P2A"

        val result = TransactionDetectionEngine.parseNotification(packageName, title, text)
        assertTrue("Should detect credit transaction", result.isTransaction)
        val tx = result.transaction!!
        assertEquals(2500.0, tx.amount, 0.01)
        assertEquals(TransactionType.CREDIT, tx.type)
        assertEquals("VIKRAM SINGH", tx.merchant)
    }

    @Test
    fun testTransactionDetection_Debit_MixedDebitAndCreditKeywords() {
        val packageName = "com.google.android.apps.messaging"
        val title = "Bank Alert"
        val text = "Your A/c *1234 is debited by Rs 500.00 on 28-Sep. Transfer to XYZ credited. Ref: 987654321012"

        val result = TransactionDetectionEngine.parseNotification(packageName, title, text)
        assertTrue("Should detect transaction", result.isTransaction)
        val tx = result.transaction!!
        assertEquals(500.0, tx.amount, 0.01)
        assertEquals(TransactionType.DEBIT, tx.type)
        assertEquals("Ref: 987654321012", tx.description)
    }

    @Test
    fun testTransactionDetection_Debit_ReceivedByMerchant() {
        val packageName = "com.google.android.apps.nbu.paisa.user"
        val title = "Google Pay"
        val text = "Payment of ₹250.00 received by Star Cafe. Txn ID: 123456789012"

        val result = TransactionDetectionEngine.parseNotification(packageName, title, text)
        assertTrue("Should detect transaction", result.isTransaction)
        val tx = result.transaction!!
        assertEquals(250.0, tx.amount, 0.01)
        assertEquals(TransactionType.DEBIT, tx.type)
        assertEquals("Star Cafe", tx.merchant)
        assertEquals("Ref: 123456789012", tx.description)
    }

    @Test
    fun testTransactionDetection_Debit_CreditCardSpent() {
        val packageName = "com.google.android.apps.messaging"
        val title = "HDFC Bank"
        val text = "Spent Rs 1,499.00 on HDFC Bank Credit Card ending 9876 at AMAZON INDIA"

        val result = TransactionDetectionEngine.parseNotification(packageName, title, text)
        assertTrue("Should detect transaction", result.isTransaction)
        val tx = result.transaction!!
        assertEquals(1499.0, tx.amount, 0.01)
        assertEquals(TransactionType.DEBIT, tx.type)
    }

    @Test
    fun testTransactionDetection_Credit_Refund() {
        val packageName = "com.google.android.apps.messaging"
        val title = "SBI Alert"
        val text = "Refund of Rs 399.00 credited to your A/c *4321 from SWIGGY"

        val result = TransactionDetectionEngine.parseNotification(packageName, title, text)
        assertTrue("Should detect transaction", result.isTransaction)
        val tx = result.transaction!!
        assertEquals(399.0, tx.amount, 0.01)
        assertEquals(TransactionType.CREDIT, tx.type)
    }

    @Test
    fun testTransactionDetection_IgnorePaytmReferralPromo() {
        val packageName = "net.one97.paytm"
        val title = "Someone's Missing Out 👀"
        val text = "Know a friend or family member who could use Paytm? Refer them and get up to ₹200 cashback."

        val result = TransactionDetectionEngine.parseNotification(packageName, title, text)
        assertFalse("Paytm referral cashback promo should be ignored", result.isTransaction)
    }

    @Test
    fun testTransactionDetection_IgnoreGPayInvitePromo() {
        val packageName = "com.google.android.apps.nbu.paisa.user"
        val title = "Google Pay"
        val text = "Invite friends to Google Pay and earn up to ₹201 on their first payment"

        val result = TransactionDetectionEngine.parseNotification(packageName, title, text)
        assertFalse("Google Pay invite referral promo should be ignored", result.isTransaction)
    }

    @Test
    fun testTransactionDetection_IgnorePhonePeFlatCashbackPromo() {
        val packageName = "com.phonepe.app"
        val title = "PhonePe Offers"
        val text = "Get flat ₹50 cashback on your mobile recharge with code FLAT50"

        val result = TransactionDetectionEngine.parseNotification(packageName, title, text)
        assertFalse("PhonePe promo coupon should be ignored", result.isTransaction)
    }

    @Test
    fun testTransactionDetection_LegitCashback() {
        val packageName = "net.one97.paytm"
        val title = "Paytm"
        val text = "Cashback of ₹25.00 credited to your Paytm Wallet for order at Swiggy"

        val result = TransactionDetectionEngine.parseNotification(packageName, title, text)
        assertTrue("Legitimate cashback should be detected", result.isTransaction)
        val tx = result.transaction!!
        assertEquals(25.0, tx.amount, 0.01)
        assertEquals(TransactionType.CREDIT, tx.type)
        assertEquals("Cashback Reward", tx.merchant)
    }

    @Test
    fun testCryptoManager_PasswordHashAndVerify() {
        val password = "SuperSecretPassword123"
        val salt = CryptoManager.generateSalt()
        val hash = CryptoManager.hashPassword(password, salt)

        assertTrue(CryptoManager.verifyPassword(password, salt, hash))
        assertFalse(CryptoManager.verifyPassword("WrongPassword", salt, hash))
    }

    @Test
    fun testCryptoManager_EncryptionAndDecryption() {
        val sensitiveData = """{"transactions":[{"amount":500.0,"merchant":"Zara"}]}"""
        val password = "UserBackupPassword"
        val salt = CryptoManager.generateSalt()

        val encrypted = CryptoManager.encryptPayload(sensitiveData, password, salt)
        assertNotNull(encrypted)
        assertTrue(encrypted.contains(":"))

        val decrypted = CryptoManager.decryptPayload(encrypted, password, salt)
        assertEquals(sensitiveData, decrypted)
    }

    @Test
    fun testCryptoManager_RejectsWrongBackupPassword() {
        val sensitiveData = """{"profile":{"displayName":"Akhil"}}"""
        val salt = CryptoManager.generateSalt()
        val encrypted = CryptoManager.encryptPayload(sensitiveData, "CorrectPassword123", salt)

        assertEquals(null, CryptoManager.decryptPayload(encrypted, "WrongPassword123", salt))
    }

    @Test
    fun testUpiReferenceNoNotDroppedByReferKeyword() {
        val result = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.messaging",
            "Bank SMS",
            "Rs 320.00 credited to A/c 1234 from AKHIL. UPI Reference No 421098451234"
        )
        assertTrue("UPI Reference No should not be blocked by 'refer'", result.isTransaction)
        assertEquals(320.0, result.transaction!!.amount, 0.01)
        assertEquals("Ref: 421098451234", result.transaction!!.description)
    }

    @Test
    fun testNonCompletedAndAutopayMandateIgnoredButRefundDetected() {
        val declined = TransactionDetectionEngine.parseNotification(
            "com.phonepe.app", "PhonePe", "Payment of ₹450 to Swiggy was declined"
        )
        assertFalse(declined.isTransaction)

        val unsuccessful = TransactionDetectionEngine.parseNotification(
            "com.phonepe.app", "PhonePe", "Transaction of ₹450 to Zomato unsuccessful"
        )
        assertFalse(unsuccessful.isTransaction)

        val mandate = TransactionDetectionEngine.parseNotification(
            "com.phonepe.app", "PhonePe", "UPI Autopay Mandate created for ₹199 to Netflix"
        )
        assertFalse(mandate.isTransaction)

        val requested = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.nbu.paisa.user", "Google Pay", "Raju has requested ₹500 from you"
        )
        assertFalse(requested.isTransaction)

        val requesting = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.nbu.paisa.user", "Google Pay", "Raju is requesting ₹500"
        )
        assertFalse(requesting.isTransaction)

        val reversal = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.messaging",
            "SBI Alert",
            "Reversal of Rs 299.00 credited to your A/c *4321"
        )
        assertTrue("Completed reversal credit should be detected", reversal.isTransaction)
        assertEquals(TransactionType.CREDIT, reversal.transaction!!.type)
        assertEquals(299.0, reversal.transaction!!.amount, 0.01)
    }

    @Test
    fun testUnpaidAndPrepaidDoNotCountAsPaid() {
        val unpaid = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.messaging",
            "Alert",
            "Your electricity bill of Rs 900 is unpaid"
        )
        assertFalse(unpaid.isTransaction)

        val prepaid = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.messaging",
            "Alert",
            "Recharge your prepaid mobile for Rs 299"
        )
        assertFalse(prepaid.isTransaction)
    }

    @Test
    fun testAmountWordBoundaryAndIgnoresAvlBal() {
        val result = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.messaging",
            "HDFC Bank",
            "Avl Bal Rs 25,400.00. Rs 150.00 debited from A/c *1234 at Tea Shop"
        )
        assertTrue(result.isTransaction)
        assertEquals(150.0, result.transaction!!.amount, 0.01)

        val noBoundary = TransactionDetectionEngine.parseNotification(
            "com.google.android.apps.messaging",
            "Alert",
            "Paid at CARS2400"
        )
        assertFalse(noBoundary.isTransaction)
    }

    @Test
    fun testMonitoredAppsListDefaultsAndCustom() {
        val defaults = NotificationSourceAllowlist.DEFAULT_MONITORED_PACKAGES
        assertTrue(NotificationSourceAllowlist.allows("com.google.android.apps.nbu.paisa.user", defaults))
        assertTrue(NotificationSourceAllowlist.allows("com.phonepe.app", defaults))
        assertTrue(NotificationSourceAllowlist.allows("net.one97.paytm", defaults))
        assertTrue(NotificationSourceAllowlist.allows("com.dreamplug.androidapp", defaults))
        assertTrue(NotificationSourceAllowlist.allows("in.org.npci.upiapp", defaults))
        assertTrue(NotificationSourceAllowlist.allows("com.google.android.apps.messaging", defaults))
        assertTrue(NotificationSourceAllowlist.allows("com.samsung.android.messaging", defaults))
        assertTrue(NotificationSourceAllowlist.allows("com.android.mms", defaults))
        assertFalse(NotificationSourceAllowlist.allows("com.whatsapp", defaults))

        val withBank = defaults + "com.snapwork.hdfc"
        assertTrue(NotificationSourceAllowlist.allows("com.snapwork.hdfc", withBank))
    }

    @Test
    fun testDeduplicationTwoDifferent20RupeePaymentsWithin3MinutesAreNotDuplicates() {
        // Different reference numbers -> NOT duplicates
        assertFalse(
            TransactionDetectionEngine.isDuplicatePair(
                incomingSourceApp = "PhonePe",
                incomingDescription = "Ref: 111111111111",
                existingSourceApp = "PhonePe",
                existingDescription = "Ref: 222222222222"
            )
        )

        // Same app, no refs, different normalised text -> NOT duplicates
        assertFalse(
            TransactionDetectionEngine.isDuplicatePair(
                incomingSourceApp = "PhonePe",
                incomingDescription = "",
                existingSourceApp = "PhonePe",
                existingDescription = "",
                incomingNormalizedText = "phonepe paid ₹20 to tea stall",
                recentNormalizedTexts = setOf("phonepe paid ₹20 to auto")
            )
        )

        // Identical normalised text -> IS duplicate
        assertTrue(
            TransactionDetectionEngine.isDuplicatePair(
                incomingSourceApp = "PhonePe",
                incomingDescription = "",
                existingSourceApp = "PhonePe",
                existingDescription = "",
                incomingNormalizedText = "phonepe paid ₹20 to tea stall",
                recentNormalizedTexts = setOf("phonepe paid ₹20 to tea stall")
            )
        )

        // Cross-channel (UPI + SMS) with matching ref -> IS duplicate
        assertTrue(
            TransactionDetectionEngine.isDuplicatePair(
                incomingSourceApp = "PhonePe",
                incomingDescription = "Ref: 123456789012",
                existingSourceApp = "Bank SMS",
                existingDescription = "Ref: 123456789012"
            )
        )
    }
}
