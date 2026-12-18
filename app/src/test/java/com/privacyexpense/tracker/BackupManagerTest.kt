package com.privacyexpense.tracker

import com.privacyexpense.tracker.data.model.Category
import com.privacyexpense.tracker.data.model.RecurringBill
import com.privacyexpense.tracker.data.model.Transaction
import com.privacyexpense.tracker.data.model.TransactionStatus
import com.privacyexpense.tracker.data.model.TransactionType
import com.privacyexpense.tracker.data.security.BackupAppSettings
import com.privacyexpense.tracker.data.security.BackupManager
import com.privacyexpense.tracker.data.security.BackupMergePlanner
import com.privacyexpense.tracker.data.security.BackupResult
import com.privacyexpense.tracker.data.security.CryptoManager
import com.privacyexpense.tracker.data.security.ValidatedBackupPayload
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupManagerTest {

    private fun samplePayloadJson(): String {
        val categories = listOf(
            Category(id = 1, name = "Food", iconKey = "fork.knife", colorHex = "#F97316", sortOrder = 0),
            Category(id = 2, name = "Travel", iconKey = "airplane", colorHex = "#06B6D4", sortOrder = 1)
        )
        val transactions = listOf(
            Transaction(
                amount = 250.50,
                type = TransactionType.DEBIT,
                merchant = "Swiggy",
                description = "Ref: 123456",
                categoryId = 1,
                categoryName = "Food",
                sourceApp = "PhonePe",
                sourcePackage = "com.phonepe.app",
                transactionTime = 1700000000000L,
                detectedTime = 1700000001000L,
                status = TransactionStatus.SAVED
            ),
            Transaction(
                amount = 100.0,
                type = TransactionType.CREDIT,
                merchant = "Akhil",
                status = TransactionStatus.DELETED,
                transactionTime = 1700000005000L,
                detectedTime = 1700000005000L
            )
        )
        val bills = listOf(
            RecurringBill(title = "Internet", amount = 799.0, dueDay = 5, categoryName = "Bills", isActive = true)
        )
        val patterns = listOf("refer and earn", "win cashback")
        val settings = BackupAppSettings(
            detectionEnabled = true,
            vibrationEnabled = false,
            appLockEnabled = true,
            monitoredPackages = listOf("com.phonepe.app", "com.google.android.apps.messaging")
        )
        return BackupManager.buildV2PayloadJson(
            displayName = "Akhil",
            categories = categories,
            transactions = transactions,
            recurringBills = bills,
            blockedPatterns = patterns,
            appSettings = settings,
            exportedAt = 1700000010000L
        )
    }

    @Test
    fun unencryptedBackupRoundTripPreservesAllDataAndOmitsPasswordSecrets() {
        val payloadJson = samplePayloadJson()
        assertFalse(payloadJson.contains("passwordHash"))
        assertFalse(payloadJson.contains("passwordSalt"))

        val envelope = BackupManager.createBackupEnvelope(payloadJson)

        val envObj = JSONObject(envelope)
        assertEquals("pennypilot-backup", envObj.getString("format"))
        assertEquals(3, envObj.getInt("version"))
        assertTrue(envObj.getJSONObject("payload").has("transactions"))
        assertFalse(envObj.has("salt"))

        val result = BackupManager.parseBackup(envelope)
        assertTrue(result is BackupResult.Success)
        val success = result as BackupResult.Success
        assertEquals(2, success.counts.transactions)
        assertEquals(2, success.counts.categories)
        assertEquals(1, success.counts.recurringBills)
        assertEquals(2, success.counts.blockedPatterns)

        val validated = success.backup!!
        assertEquals("Akhil", validated.displayName)
        assertNull(validated.legacyProfile)
        assertEquals(TransactionStatus.DELETED, validated.transactions[1].status)
        assertEquals(false, validated.appSettings?.vibrationEnabled)
    }

    @Test
    fun previousPasswordProtectedBackupIsRejectedWithPasswordProtectedResult() {
        val oldEncryptedBackup = JSONObject().apply {
            put("format", "pennypilot-backup")
            put("version", 2)
            put("kdf", "PBKDF2WithHmacSHA256")
            put("iterations", 600_000)
            put("salt", "c2FsdA==")
            put("iv", "aXY=")
            put("payload", "Y2lwaGVydGV4dA==")
        }.toString()
        assertTrue(BackupManager.parseBackup(oldEncryptedBackup) is BackupResult.PasswordProtected)
    }

    @Test
    fun legacyV1FixtureRestoresWithProfile() {
        val v1Payload = JSONObject().apply {
            put("profile", JSONObject().apply {
                put("displayName", "LegacyUser")
                put("passwordSalt", "ABCDEF")
                put("passwordHash", "123456")
                put("createdAt", 1700000000000L)
            })
            put("categories", JSONArray().put(JSONObject().apply {
                put("id", 1)
                put("name", "Food")
            }))
            put("transactions", JSONArray())
            put("recurringBills", JSONArray())
            put("fakePatterns", JSONArray().put("promo"))
        }.toString()

        val salt = CryptoManager.generateSalt()
        val encrypted = CryptoManager.encryptPayload(v1Payload, "local_backup_key", salt)
        val v1Wrapper = JSONObject().apply {
            put("version", 1)
            put("salt", salt)
            put("payload", encrypted)
        }.toString()

        val result = BackupManager.parseBackup(v1Wrapper)
        assertTrue(result is BackupResult.Success)
        val success = result as BackupResult.Success
        assertNotNull(success.backup?.legacyProfile)
        assertEquals("LegacyUser", success.backup?.legacyProfile?.displayName)
        assertEquals(1, success.counts.categories)
        assertEquals(1, success.counts.blockedPatterns)
    }

    @Test
    fun plainJsonAndEmptyOrMalformedObjectsAreRejected() {
        val plainJson = samplePayloadJson()
        assertTrue(BackupManager.parseBackup(plainJson) is BackupResult.NotABackup)
        assertTrue(BackupManager.parseBackup("{}") is BackupResult.NotABackup)
        assertTrue(BackupManager.parseBackup("""{"payload":"x"}""") is BackupResult.NotABackup)
        assertTrue(BackupManager.parseBackup("not json at all") is BackupResult.NotABackup)
    }

    @Test
    fun unsupportedVersionAndTooLargeAreRejected() {
        val futureBackup = JSONObject().apply {
            put("version", 99)
            put("payload", "abc")
        }.toString()
        val versionResult = BackupManager.parseBackup(futureBackup)
        assertTrue(versionResult is BackupResult.UnsupportedVersion)

        val tooLargeResult = BackupManager.parseBackup(
            "{}",
            contentByteLength = BackupManager.MAX_BACKUP_BYTES + 1
        )
        assertTrue(tooLargeResult is BackupResult.TooLarge)
    }

    @Test
    fun invalidPayloadFieldsFailValidation() {
        // Negative amount
        val badAmount = JSONObject(samplePayloadJson()).apply {
            getJSONArray("transactions").getJSONObject(0).put("amount", -10.0)
        }.toString()
        assertNull(BackupManager.validatePayloadJson(badAmount, 2))

        // Unknown enum
        val badEnum = JSONObject(samplePayloadJson()).apply {
            getJSONArray("transactions").getJSONObject(0).put("type", "UNKNOWN_TYPE")
        }.toString()
        assertNull(BackupManager.validatePayloadJson(badEnum, 2))

        // Missing required array
        val missingArray = JSONObject(samplePayloadJson()).apply {
            remove("transactions")
        }.toString()
        assertNull(BackupManager.validatePayloadJson(missingArray, 2))
    }

    @Test
    fun mergeMapsBackupCategoryIdsByNameInsteadOfAssumingIdsMatch() {
        val backupCategories = listOf(Category(id = 5, name = "Food"))
        val localCategories = listOf(
            Category(id = 5, name = "Travel"),
            Category(id = 9, name = "Food")
        )
        val transaction = Transaction(
            amount = 100.0,
            type = TransactionType.DEBIT,
            merchant = "Cafe",
            categoryId = 5,
            categoryName = "Food"
        )

        val remapped = BackupManager.remapTransactionCategoryIds(
            transactions = listOf(transaction),
            backupCategories = backupCategories,
            localCategories = localCategories
        )

        assertEquals(9L, remapped.single().categoryId)
        assertEquals("Food", remapped.single().categoryName)
    }

    @Test
    fun replaceRestoreKeepsLatestActiveReferenceAndDeletedRows() {
        val transactions = listOf(
            Transaction(
                amount = 100.0,
                type = TransactionType.DEBIT,
                merchant = "Old",
                referenceId = "ref-1",
                updatedAt = 10L
            ),
            Transaction(
                amount = 120.0,
                type = TransactionType.DEBIT,
                merchant = "Latest",
                referenceId = "ref-1",
                updatedAt = 20L
            ),
            Transaction(
                amount = 90.0,
                type = TransactionType.DEBIT,
                merchant = "Deleted",
                referenceId = "ref-1",
                status = TransactionStatus.DELETED,
                updatedAt = 30L
            )
        )

        val result = BackupManager.deduplicateTransactionsForReplace(transactions)

        assertEquals(1, result.duplicatesSkipped)
        assertEquals(listOf("Latest", "Deleted"), result.transactions.map { it.merchant })
    }

    @Test
    fun mergeBackupPreservesExistingAndDeduplicatesByRefAndSecondary() {
        val now = 1700000000000L
        val existingCats = listOf(Category(id = 1, name = "Food"))
        val existingTx = listOf(
            Transaction(
                id = 10,
                amount = 500.0,
                type = TransactionType.DEBIT,
                merchant = "Amazon",
                referenceId = "612345678901",
                transactionTime = now,
                status = TransactionStatus.SAVED
            ),
            Transaction(
                id = 11,
                amount = 120.0,
                type = TransactionType.DEBIT,
                merchant = "Chai Point",
                referenceId = null,
                transactionTime = now + 60_000L,
                status = TransactionStatus.SAVED
            )
        )
        val existingBills = listOf(
            RecurringBill(id = 1, title = "Internet", amount = 799.0, dueDay = 5)
        )

        val incoming = ValidatedBackupPayload(
            version = 2,
            exportedAt = now,
            displayName = "Akhil",
            legacyProfile = null,
            categories = listOf(
                Category(id = 1, name = "Food"),
                Category(id = 2, name = "Travel")
            ),
            transactions = listOf(
                // Duplicate by UPI reference ID -> should NOT be added
                Transaction(
                    amount = 500.0,
                    type = TransactionType.DEBIT,
                    merchant = "Amazon India",
                    referenceId = "612345678901",
                    transactionTime = now + 10_000L,
                    status = TransactionStatus.SAVED
                ),
                // Duplicate by secondary match (no ref, same amount/type/merchant within 5m) -> should NOT be added
                Transaction(
                    amount = 120.0,
                    type = TransactionType.DEBIT,
                    merchant = "Chai Point",
                    referenceId = null,
                    transactionTime = now + 90_000L,
                    status = TransactionStatus.SAVED
                ),
                // Brand new transaction -> SHOULD be added
                Transaction(
                    amount = 350.0,
                    type = TransactionType.CREDIT,
                    merchant = "Rahul",
                    referenceId = "777777777777",
                    transactionTime = now - 86_400_000L,
                    status = TransactionStatus.SAVED
                )
            ),
            recurringBills = listOf(
                RecurringBill(title = "Internet", amount = 799.0, dueDay = 5),
                RecurringBill(title = "Rent", amount = 12000.0, dueDay = 1)
            ),
            blockedPatterns = listOf("promo"),
            appSettings = null
        )

        val plan = BackupMergePlanner.planMerge(
            existingCategories = existingCats,
            existingTransactions = existingTx,
            existingBills = existingBills,
            existingPatterns = emptyList(),
            incoming = incoming
        )

        assertEquals(1, plan.newCategories.size)
        assertEquals("Travel", plan.newCategories[0].name)
        assertEquals(1, plan.newTransactions.size)
        assertEquals(350.0, plan.newTransactions[0].amount, 0.01)
        assertEquals(1, plan.newRecurringBills.size)
        assertEquals("Rent", plan.newRecurringBills[0].title)
        assertEquals(1, plan.newBlockedPatterns.size)
    }
}
