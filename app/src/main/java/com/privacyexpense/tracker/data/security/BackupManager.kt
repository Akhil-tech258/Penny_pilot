package com.privacyexpense.tracker.data.security

import com.privacyexpense.tracker.data.model.Category
import com.privacyexpense.tracker.data.model.LocalProfile
import com.privacyexpense.tracker.data.model.RecurringBill
import com.privacyexpense.tracker.data.model.SourceChannel
import com.privacyexpense.tracker.data.model.Transaction
import com.privacyexpense.tracker.data.model.TransactionStatus
import com.privacyexpense.tracker.data.model.TransactionType
import com.privacyexpense.tracker.service.TransactionDetectionEngine
import org.json.JSONArray
import org.json.JSONObject
import java.util.TreeMap
import kotlin.math.abs

data class BackupCounts(
    val transactions: Int,
    val categories: Int,
    val recurringBills: Int,
    val blockedPatterns: Int
)

data class BackupAppSettings(
    val detectionEnabled: Boolean,
    val vibrationEnabled: Boolean,
    val appLockEnabled: Boolean,
    val monitoredPackages: List<String>? = null
)

data class ValidatedBackupPayload(
    val version: Int,
    val exportedAt: Long,
    val displayName: String?,
    val legacyProfile: LocalProfile?,
    val categories: List<Category>,
    val transactions: List<Transaction>,
    val recurringBills: List<RecurringBill>,
    val blockedPatterns: List<String>,
    val appSettings: BackupAppSettings?
) {
    fun counts(): BackupCounts = BackupCounts(
        transactions = transactions.size,
        categories = categories.size,
        recurringBills = recurringBills.size,
        blockedPatterns = blockedPatterns.size
    )
}

data class ReplaceRestoreTransactions(
    val transactions: List<Transaction>,
    val duplicatesSkipped: Int
)

sealed class BackupResult {
    data class Success(val counts: BackupCounts, val backup: ValidatedBackupPayload? = null) : BackupResult()
    object PasswordProtected : BackupResult()
    object NotABackup : BackupResult()
    data class UnsupportedVersion(val version: Int) : BackupResult()
    object TooLarge : BackupResult()
    data class IoError(val message: String) : BackupResult()
}

object BackupManager {
    const val MAX_BACKUP_BYTES = 20L * 1024L * 1024L
    const val BACKUP_FORMAT = "pennypilot-backup"
    fun createBackupEnvelope(payloadJson: String): String {
        return JSONObject().apply {
            put("format", BACKUP_FORMAT)
            put("version", 3)
            put("payload", JSONObject(payloadJson))
        }.toString(2)
    }

    fun remapTransactionCategoryIds(
        transactions: List<Transaction>,
        backupCategories: List<Category>,
        localCategories: List<Category>
    ): List<Transaction> {
        val localIdsByName = localCategories.associate {
            it.name.trim().lowercase() to it.id
        }
        val backupIdsToLocalIds = backupCategories.mapNotNull { backupCategory ->
            val localId = localIdsByName[backupCategory.name.trim().lowercase()]
                ?: return@mapNotNull null
            backupCategory.id to localId
        }.toMap()
        return transactions.map { transaction ->
            transaction.copy(
                categoryId = transaction.categoryId?.let { backupIdsToLocalIds[it] }
            )
        }
    }

    fun deduplicateTransactionsForReplace(transactions: List<Transaction>): ReplaceRestoreTransactions {
        val latestIndicesByReference = mutableMapOf<Pair<String, TransactionType>, Int>()
        transactions.forEachIndexed { index, transaction ->
            if (transaction.status == TransactionStatus.DELETED) return@forEachIndexed
            val referenceId = transaction.referenceId?.takeIf { it.isNotBlank() } ?: return@forEachIndexed
            val key = referenceId to transaction.type
            val previousIndex = latestIndicesByReference[key]
            if (previousIndex == null || transaction.updatedAt >= transactions[previousIndex].updatedAt) {
                latestIndicesByReference[key] = index
            }
        }

        val deduplicated = transactions.filterIndexed { index, transaction ->
            if (transaction.status == TransactionStatus.DELETED) return@filterIndexed true
            val referenceId = transaction.referenceId?.takeIf { it.isNotBlank() }
                ?: return@filterIndexed true
            latestIndicesByReference[referenceId to transaction.type] == index
        }
        return ReplaceRestoreTransactions(
            transactions = deduplicated,
            duplicatesSkipped = transactions.size - deduplicated.size
        )
    }

    fun parseBackup(
        rawContent: String,
        contentByteLength: Long? = null
    ): BackupResult {
        if (contentByteLength != null && contentByteLength > MAX_BACKUP_BYTES) {
            return BackupResult.TooLarge
        }
        if (rawContent.toByteArray(Charsets.UTF_8).size.toLong() > MAX_BACKUP_BYTES) {
            return BackupResult.TooLarge
        }

        val wrapper = try {
            JSONObject(rawContent)
        } catch (_: Exception) {
            return BackupResult.NotABackup
        }

        val rawVersion = wrapper.opt("version")
        if (rawVersion !is Number) {
            return BackupResult.NotABackup
        }
        val version = rawVersion.toInt()

        return when (version) {
            3 -> parseV3(wrapper)
            2 -> BackupResult.PasswordProtected
            1 -> parseV1(wrapper)
            else -> BackupResult.UnsupportedVersion(version)
        }
    }

    private fun parseV3(wrapper: JSONObject): BackupResult {
        if (wrapper.optString("format", "") != BACKUP_FORMAT) {
            return BackupResult.NotABackup
        }
        val payload = wrapper.optJSONObject("payload") ?: return BackupResult.NotABackup
        val validated = validatePayloadJson(payload.toString(), version = 3)
            ?: return BackupResult.NotABackup

        return BackupResult.Success(validated.counts(), validated)
    }

    private fun parseV1(wrapper: JSONObject): BackupResult {
        val salt = wrapper.optString("salt", "")
        val payload = wrapper.optString("payload", "")
        if (salt.isBlank() || payload.isBlank()) {
            return BackupResult.NotABackup
        }

        val decrypted = CryptoManager.decryptLegacyV1(payload, salt)
            ?: return BackupResult.PasswordProtected

        val validated = validatePayloadJson(decrypted, version = 1)
            ?: return BackupResult.NotABackup

        return BackupResult.Success(validated.counts(), validated)
    }

    fun validatePayloadJson(jsonStr: String, version: Int): ValidatedBackupPayload? {
        return try {
            val root = JSONObject(jsonStr)

            val catArr = root.optJSONArray("categories") ?: return null
            val txArr = root.optJSONArray("transactions") ?: return null
            val billArr = root.optJSONArray("recurringBills") ?: return null
            val patternArr = root.optJSONArray("blockedPatterns")
                ?: root.optJSONArray("fakePatterns")
                ?: return null

            val categories = mutableListOf<Category>()
            for (i in 0 until catArr.length()) {
                val c = catArr.optJSONObject(i) ?: return null
                val idVal = c.opt("id")
                val id = if (idVal is Number) idVal.toLong() else return null
                val name = c.opt("name") as? String ?: return null
                if (name.isBlank()) return null
                val iconKey = c.optString("iconKey", "sparkles")
                val colorHex = c.optString("colorHex", "#F4D3A1")
                val sortOrder = c.optInt("sortOrder", i)
                val isEnabled = c.optBoolean("isEnabled", true)
                val isNotificationEnabled = c.optBoolean("isNotificationEnabled", true)
                categories.add(
                    Category(
                        id = id,
                        name = name,
                        iconKey = iconKey,
                        colorHex = colorHex,
                        sortOrder = sortOrder,
                        isEnabled = isEnabled,
                        isNotificationEnabled = isNotificationEnabled
                    )
                )
            }

            val transactions = mutableListOf<Transaction>()
            for (i in 0 until txArr.length()) {
                val t = txArr.optJSONObject(i) ?: return null
                val amtVal = t.opt("amount")
                if (amtVal !is Number) return null
                val amount = amtVal.toDouble()
                if (!amount.isFinite() || amount < 0.0) return null

                val merchant = t.opt("merchant") as? String ?: return null
                val currency = t.optString("currency", "INR")
                if (currency.isBlank()) return null

                val typeStr = t.opt("type") as? String ?: return null
                val type = try { TransactionType.valueOf(typeStr) } catch (_: Exception) { return null }

                val statusStr = t.opt("status") as? String ?: return null
                val status = try { TransactionStatus.valueOf(statusStr) } catch (_: Exception) { return null }

                val txTimeVal = t.opt("transactionTime")
                val txTime = if (txTimeVal is Number) txTimeVal.toLong() else return null
                if (txTime < 0L) return null

                val detTimeVal = t.opt("detectedTime")
                val detTime = if (detTimeVal is Number) detTimeVal.toLong() else txTime
                if (detTime < 0L) return null

                val cIdRaw = t.optLong("categoryId", -1L)
                val categoryId = if (cIdRaw > 0) cIdRaw else null
                val categoryName = t.optString("categoryName", "").takeIf { it.isNotBlank() }
                val desc = t.optString("description", "")
                val sourceApp = t.optString("sourceApp", "")
                val sourcePkg = t.optString("sourcePackage", "")
                val sourceChannel = try {
                    val ch = t.optString("sourceChannel", "")
                    if (ch.isNotBlank()) SourceChannel.valueOf(ch)
                    else TransactionDetectionEngine.classifySourceChannel(sourcePkg, sourceApp)
                } catch (_: Exception) {
                    TransactionDetectionEngine.classifySourceChannel(sourcePkg, sourceApp)
                }
                val refId = t.optString("referenceId", "").takeIf { it.isNotBlank() }
                    ?: TransactionDetectionEngine.extractNormalizedReferenceId(desc)
                val rawText = t.optString("rawNotificationText", "")
                val uncertain = t.optBoolean("classificationUncertain", false)
                val createdAt = t.optLong("createdAt", detTime).let { if (it > 0L) it else detTime }
                val updatedAt = t.optLong("updatedAt", detTime).let { if (it > 0L) it else detTime }

                transactions.add(
                    Transaction(
                        amount = amount,
                        currency = currency,
                        type = type,
                        merchant = merchant,
                        description = desc,
                        categoryId = categoryId,
                        categoryName = categoryName,
                        sourceApp = sourceApp,
                        sourcePackage = sourcePkg,
                        sourceChannel = sourceChannel,
                        referenceId = refId,
                        rawNotificationText = rawText,
                        classificationUncertain = uncertain,
                        transactionTime = txTime,
                        detectedTime = detTime,
                        createdAt = createdAt,
                        updatedAt = updatedAt,
                        status = status
                    )
                )
            }

            val recurringBills = mutableListOf<RecurringBill>()
            for (i in 0 until billArr.length()) {
                val b = billArr.optJSONObject(i) ?: return null
                val title = b.opt("title") as? String ?: return null
                if (title.isBlank()) return null

                val amtVal = b.opt("amount")
                if (amtVal !is Number) return null
                val amount = amtVal.toDouble()
                if (!amount.isFinite() || amount < 0.0) return null

                val dueDayVal = b.opt("dueDay")
                if (dueDayVal !is Number) return null
                val dueDay = dueDayVal.toInt()
                if (dueDay !in 1..31) return null

                recurringBills.add(
                    RecurringBill(
                        title = title,
                        amount = amount,
                        dueDay = dueDay,
                        categoryName = b.optString("categoryName", "Bills"),
                        isActive = b.optBoolean("isActive", true)
                    )
                )
            }

            val blockedPatterns = mutableListOf<String>()
            for (i in 0 until patternArr.length()) {
                val p = patternArr.opt(i) as? String ?: return null
                if (p.isNotBlank()) blockedPatterns.add(p)
            }

            var displayName: String? = (root.opt("displayName") as? String)?.takeIf { it.isNotBlank() }
            var legacyProfile: LocalProfile? = null
            val profileObj = root.optJSONObject("profile")
            if (profileObj != null) {
                val pName = (profileObj.opt("displayName") as? String)?.takeIf { it.isNotBlank() }
                if (displayName == null) displayName = pName
                if (version == 1 && pName != null) {
                    val salt = profileObj.optString("passwordSalt", "")
                    val hash = profileObj.optString("passwordHash", "")
                    val createdAt = profileObj.optLong("createdAt", System.currentTimeMillis())
                    if (salt.isNotBlank() && hash.isNotBlank()) {
                        legacyProfile = LocalProfile(
                            displayName = pName,
                            passwordSalt = salt,
                            passwordHash = hash,
                            createdAt = createdAt
                        )
                    }
                }
            }

            val settingsObj = root.optJSONObject("appSettings") ?: root.optJSONObject("settings")
            val appSettings = settingsObj?.let { s ->
                val monitoredArr = s.optJSONArray("monitoredPackages")
                val monitored = if (monitoredArr != null) {
                    (0 until monitoredArr.length()).mapNotNull { idx ->
                        (monitoredArr.opt(idx) as? String)?.takeIf { it.isNotBlank() }
                    }
                } else null
                BackupAppSettings(
                    detectionEnabled = s.optBoolean("detectionEnabled", true),
                    vibrationEnabled = s.optBoolean("vibrationEnabled", true),
                    appLockEnabled = s.optBoolean("appLockEnabled", true),
                    monitoredPackages = monitored
                )
            }

            val exportedAt = root.optLong("exportedAt", System.currentTimeMillis())

            ValidatedBackupPayload(
                version = version,
                exportedAt = exportedAt,
                displayName = displayName,
                legacyProfile = legacyProfile,
                categories = categories,
                transactions = transactions,
                recurringBills = recurringBills,
                blockedPatterns = blockedPatterns,
                appSettings = appSettings
            )
        } catch (_: Exception) {
            null
        }
    }

    fun buildV2PayloadJson(
        displayName: String?,
        categories: List<Category>,
        transactions: List<Transaction>,
        recurringBills: List<RecurringBill>,
        blockedPatterns: List<String>,
        appSettings: BackupAppSettings? = null,
        exportedAt: Long = System.currentTimeMillis()
    ): String {
        val json = JSONObject()
        if (!displayName.isNullOrBlank()) {
            json.put("displayName", displayName)
        }

        val catArray = JSONArray()
        for (c in categories) {
            catArray.put(JSONObject().apply {
                put("id", c.id)
                put("name", c.name)
                put("iconKey", c.iconKey)
                put("colorHex", c.colorHex)
                put("sortOrder", c.sortOrder)
                put("isEnabled", c.isEnabled)
                put("isNotificationEnabled", c.isNotificationEnabled)
            })
        }
        json.put("categories", catArray)

        val txArray = JSONArray()
        for (tx in transactions) {
            txArray.put(JSONObject().apply {
                put("amount", tx.amount)
                put("currency", tx.currency)
                put("type", tx.type.name)
                put("merchant", tx.merchant)
                put("description", tx.description)
                put("categoryId", tx.categoryId ?: -1L)
                put("categoryName", tx.categoryName ?: "")
                put("sourceApp", tx.sourceApp)
                put("sourcePackage", tx.sourcePackage)
                put("sourceChannel", tx.sourceChannel.name)
                if (!tx.referenceId.isNullOrBlank()) {
                    put("referenceId", tx.referenceId)
                }
                if (tx.rawNotificationText.isNotBlank()) {
                    put("rawNotificationText", tx.rawNotificationText)
                }
                put("classificationUncertain", tx.classificationUncertain)
                put("transactionTime", tx.transactionTime)
                put("detectedTime", tx.detectedTime)
                put("createdAt", tx.createdAt)
                put("updatedAt", tx.updatedAt)
                put("status", tx.status.name)
            })
        }
        json.put("transactions", txArray)

        val billArray = JSONArray()
        for (bill in recurringBills) {
            billArray.put(JSONObject().apply {
                put("title", bill.title)
                put("amount", bill.amount)
                put("dueDay", bill.dueDay)
                put("categoryName", bill.categoryName)
                put("isActive", bill.isActive)
            })
        }
        json.put("recurringBills", billArray)

        val patternArray = JSONArray()
        for (p in blockedPatterns) {
            patternArray.put(p)
        }
        json.put("blockedPatterns", patternArray)

        appSettings?.let { s ->
            val sObj = JSONObject().apply {
                put("detectionEnabled", s.detectionEnabled)
                put("vibrationEnabled", s.vibrationEnabled)
                put("appLockEnabled", s.appLockEnabled)
                s.monitoredPackages?.let { pkgs ->
                    put("monitoredPackages", JSONArray(pkgs))
                }
            }
            json.put("appSettings", sObj)
        }

        json.put("exportedAt", exportedAt)
        return json.toString()
    }
}

data class MergePlan(
    val newCategories: List<Category>,
    val newTransactions: List<Transaction>,
    val newRecurringBills: List<RecurringBill>,
    val newBlockedPatterns: List<String>
) {
    fun counts(): BackupCounts = BackupCounts(
        transactions = newTransactions.size,
        categories = newCategories.size,
        recurringBills = newRecurringBills.size,
        blockedPatterns = newBlockedPatterns.size
    )
}

object BackupMergePlanner {
    private const val SECONDARY_MATCH_WINDOW_MS = 300_000L

    fun planMerge(
        existingCategories: List<Category>,
        existingTransactions: List<Transaction>,
        existingBills: List<RecurringBill>,
        existingPatterns: List<String>,
        incoming: ValidatedBackupPayload
    ): MergePlan {
        val existingCatNames = existingCategories.map { it.name.trim().lowercase() }.toSet()
        val newCategories = incoming.categories.filter {
            it.name.trim().lowercase() !in existingCatNames
        }

        val activeExistingTx = existingTransactions.filter { it.status != TransactionStatus.DELETED }
        val newTransactions = mutableListOf<Transaction>()
        val transactionIndex = TransactionDedupIndex()
        activeExistingTx.forEach(transactionIndex::add)

        for (candidate in incoming.transactions) {
            if (candidate.status == TransactionStatus.DELETED) continue
            if (!transactionIndex.hasDuplicate(candidate)) {
                newTransactions.add(candidate)
                transactionIndex.add(candidate)
            }
        }

        val existingBillKeys = existingBills.map {
            "${it.title.trim().lowercase()}|${it.amount}|${it.dueDay}"
        }.toSet()
        val newBills = incoming.recurringBills.filter {
            "${it.title.trim().lowercase()}|${it.amount}|${it.dueDay}" !in existingBillKeys
        }

        val existingPatternSet = existingPatterns.map { it.trim().lowercase() }.toSet()
        val newPatterns = incoming.blockedPatterns
            .map { it.trim() }
            .filter { it.isNotBlank() && it.lowercase() !in existingPatternSet }
            .distinct()

        return MergePlan(
            newCategories = newCategories,
            newTransactions = newTransactions,
            newRecurringBills = newBills,
            newBlockedPatterns = newPatterns
        )
    }

    private class TransactionDedupIndex {
        private val byReference = mutableMapOf<String, MutableList<Transaction>>()
        private val byTypeAndTime = mutableMapOf<TransactionType, TreeMap<Long, MutableList<Transaction>>>()
        private val referencesByTransaction = mutableMapOf<Transaction, String?>()

        fun add(transaction: Transaction) {
            val reference = referenceId(transaction)
            referencesByTransaction[transaction] = reference
            if (reference != null) {
                byReference.getOrPut(reference) { mutableListOf() }.add(transaction)
            }
            val timeIndex = byTypeAndTime.getOrPut(transaction.type) { TreeMap() }
            timeIndex.getOrPut(transaction.transactionTime) { mutableListOf() }.add(transaction)
        }

        fun hasDuplicate(incoming: Transaction): Boolean {
            val incomingReference = referenceId(incoming)
            if (incomingReference != null &&
                byReference[incomingReference].orEmpty().any { it.type == incoming.type }
            ) {
                return true
            }

            val start = incoming.transactionTime - SECONDARY_MATCH_WINDOW_MS
            val end = incoming.transactionTime + SECONDARY_MATCH_WINDOW_MS
            val candidates = byTypeAndTime[incoming.type]
                ?.subMap(start, true, end, true)
                ?.values
                ?: return false

            for (transactionsAtTime in candidates) {
                for (existing in transactionsAtTime) {
                    val existingReference = referencesByTransaction[existing]
                    if (incomingReference != null && existingReference != null &&
                        incomingReference != existingReference
                    ) {
                        continue
                    }
                    if (abs(existing.amount - incoming.amount) < 0.01 &&
                        merchantsCompatible(existing.merchant, incoming.merchant)
                    ) {
                        return true
                    }
                }
            }
            return false
        }

        private fun referenceId(transaction: Transaction): String? {
            return transaction.referenceId?.takeIf { it.isNotBlank() }
                ?: TransactionDetectionEngine.extractNormalizedReferenceId(transaction.description)
        }

        private fun merchantsCompatible(first: String, second: String): Boolean {
            val firstName = first.trim().lowercase()
            val secondName = second.trim().lowercase()
            return firstName == secondName ||
                firstName.isBlank() || secondName.isBlank() ||
                firstName == "unknown merchant" || secondName == "unknown merchant" ||
                firstName == "sender" || secondName == "sender"
        }
    }
}
