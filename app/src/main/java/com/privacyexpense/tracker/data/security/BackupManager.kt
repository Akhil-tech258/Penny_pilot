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
import java.util.Base64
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

sealed class BackupResult {
    data class Success(val counts: BackupCounts, val backup: ValidatedBackupPayload? = null) : BackupResult()
    object WrongPasswordOrDamaged : BackupResult()
    object NotABackup : BackupResult()
    data class UnsupportedVersion(val version: Int) : BackupResult()
    object TooLarge : BackupResult()
    data class IoError(val message: String) : BackupResult()
}

object BackupManager {
    const val MAX_BACKUP_BYTES = 20L * 1024L * 1024L
    const val BACKUP_FORMAT = "pennypilot-backup"
    const val BACKUP_KDF = "PBKDF2WithHmacSHA256"

    fun buildV2Aad(
        format: String,
        version: Int,
        kdf: String,
        iterations: Int,
        saltB64: String,
        ivB64: String
    ): ByteArray {
        return "$format|$version|$kdf|$iterations|$saltB64|$ivB64".toByteArray(Charsets.UTF_8)
    }

    fun createV2BackupEnvelope(
        payloadJson: String,
        password: String,
        iterations: Int = CryptoManager.V2_ITERATIONS
    ): String {
        require(password.length >= 8) { "Password must be at least 8 characters" }
        val salt = CryptoManager.generateSaltBytes(16)
        val iv = CryptoManager.generateIvBytes(12)
        val encoder = Base64.getEncoder()
        val saltB64 = encoder.encodeToString(salt)
        val ivB64 = encoder.encodeToString(iv)
        val aad = buildV2Aad(BACKUP_FORMAT, 2, BACKUP_KDF, iterations, saltB64, ivB64)
        val cipherBytes = CryptoManager.encryptAesGcm(payloadJson, password, salt, iv, iterations, aad)
        val payloadB64 = encoder.encodeToString(cipherBytes)

        return JSONObject().apply {
            put("format", BACKUP_FORMAT)
            put("version", 2)
            put("kdf", BACKUP_KDF)
            put("iterations", iterations)
            put("salt", saltB64)
            put("iv", ivB64)
            put("payload", payloadB64)
        }.toString(2)
    }

    fun parseAndDecryptBackup(
        rawContent: String,
        password: String,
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
            2 -> parseV2(wrapper, password)
            1 -> parseV1(wrapper, password)
            else -> BackupResult.UnsupportedVersion(version)
        }
    }

    private fun parseV2(wrapper: JSONObject, password: String): BackupResult {
        val format = wrapper.optString("format", "")
        val kdf = wrapper.optString("kdf", "")
        val saltB64 = wrapper.optString("salt", "")
        val ivB64 = wrapper.optString("iv", "")
        val payloadB64 = wrapper.optString("payload", "")
        val rawIterations = wrapper.opt("iterations")

        if (format != BACKUP_FORMAT ||
            kdf != BACKUP_KDF ||
            saltB64.isBlank() ||
            ivB64.isBlank() ||
            payloadB64.isBlank() ||
            rawIterations !is Number
        ) {
            return BackupResult.NotABackup
        }

        val iterations = rawIterations.toInt()
        if (iterations < CryptoManager.MIN_V2_ITERATIONS || iterations > CryptoManager.MAX_V2_ITERATIONS) {
            return BackupResult.NotABackup
        }

        val decoder = Base64.getDecoder()
        val salt = try { decoder.decode(saltB64) } catch (_: Exception) { return BackupResult.WrongPasswordOrDamaged }
        val iv = try { decoder.decode(ivB64) } catch (_: Exception) { return BackupResult.WrongPasswordOrDamaged }
        val cipherBytes = try { decoder.decode(payloadB64) } catch (_: Exception) { return BackupResult.WrongPasswordOrDamaged }

        val aad = buildV2Aad(format, 2, kdf, iterations, saltB64, ivB64)
        val decrypted = CryptoManager.decryptAesGcm(cipherBytes, password, salt, iv, iterations, aad)
            ?: return BackupResult.WrongPasswordOrDamaged

        val validated = validatePayloadJson(decrypted, version = 2)
            ?: return BackupResult.NotABackup

        return BackupResult.Success(validated.counts(), validated)
    }

    private fun parseV1(wrapper: JSONObject, password: String): BackupResult {
        val salt = wrapper.optString("salt", "")
        val payload = wrapper.optString("payload", "")
        if (salt.isBlank() || payload.isBlank()) {
            return BackupResult.NotABackup
        }

        val decrypted = CryptoManager.decryptLegacyV1(payload, salt)
            ?: (if (password.isNotEmpty()) CryptoManager.decryptPayload(payload, password, salt) else null)
            ?: return BackupResult.WrongPasswordOrDamaged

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

        for (candidate in incoming.transactions) {
            if (candidate.status == TransactionStatus.DELETED) continue
            val isDuplicate = isTransactionDuplicate(activeExistingTx + newTransactions, candidate)
            if (!isDuplicate) {
                newTransactions.add(candidate)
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

    private fun isTransactionDuplicate(existingList: List<Transaction>, incoming: Transaction): Boolean {
        val incomingRef = incoming.referenceId?.takeIf { it.isNotBlank() }
            ?: TransactionDetectionEngine.extractNormalizedReferenceId(incoming.description)

        for (existing in existingList) {
            val existingRef = existing.referenceId?.takeIf { it.isNotBlank() }
                ?: TransactionDetectionEngine.extractNormalizedReferenceId(existing.description)

            // 1. Valid UPI reference ID match (same ref + same direction)
            if (incomingRef != null && existingRef != null) {
                if (incomingRef == existingRef && existing.type == incoming.type) {
                    return true
                }
                // Conflicting explicit reference IDs are never duplicates
                if (incomingRef != existingRef) {
                    continue
                }
            }

            // 2. Same amount, direction, and timestamp within 5-minute window + compatible merchant
            if (existing.type == incoming.type &&
                abs(existing.amount - incoming.amount) < 0.01 &&
                abs(existing.transactionTime - incoming.transactionTime) <= SECONDARY_MATCH_WINDOW_MS
            ) {
                val m1 = existing.merchant.trim().lowercase()
                val m2 = incoming.merchant.trim().lowercase()
                if (m1 == m2 || m1.isBlank() || m2.isBlank() ||
                    m1 == "unknown merchant" || m2 == "unknown merchant" ||
                    m1 == "sender" || m2 == "sender"
                ) {
                    return true
                }
            }
        }
        return false
    }
}
