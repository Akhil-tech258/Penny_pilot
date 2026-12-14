package com.privacyexpense.tracker.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.privacyexpense.tracker.data.model.Category
import com.privacyexpense.tracker.data.model.LocalProfile
import com.privacyexpense.tracker.data.model.RecurringBill
import com.privacyexpense.tracker.data.model.SourceChannel
import com.privacyexpense.tracker.data.model.Transaction
import com.privacyexpense.tracker.data.model.TransactionStatus
import com.privacyexpense.tracker.data.model.TransactionType
import com.privacyexpense.tracker.data.security.BackupAppSettings
import com.privacyexpense.tracker.data.security.BackupCounts
import com.privacyexpense.tracker.data.security.BackupManager
import com.privacyexpense.tracker.data.security.BackupMergePlanner
import com.privacyexpense.tracker.data.security.ValidatedBackupPayload
import com.privacyexpense.tracker.service.TransactionDetectionEngine
import java.util.concurrent.ConcurrentHashMap

class AppDatabaseHelper(context: Context) : SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        const val DATABASE_NAME = "privacy_expense_tracker.db"
        const val DATABASE_VERSION = 2

        private var instance: AppDatabaseHelper? = null
        private val recentNormalizedTexts = ConcurrentHashMap<String, Long>()

        @Synchronized
        fun getInstance(context: Context): AppDatabaseHelper {
            if (instance == null) {
                instance = AppDatabaseHelper(context.applicationContext)
            }
            return instance!!
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        // Local Profile table
        db.execSQL(
            """
            CREATE TABLE local_profile (
                id INTEGER PRIMARY KEY,
                display_name TEXT NOT NULL,
                password_salt TEXT NOT NULL,
                password_hash TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        // Categories table
        db.execSQL(
            """
            CREATE TABLE categories (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                icon_key TEXT NOT NULL,
                color_hex TEXT NOT NULL,
                sort_order INTEGER NOT NULL,
                is_enabled INTEGER NOT NULL DEFAULT 1,
                is_notification_enabled INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )

        // Transactions table
        db.execSQL(
            """
            CREATE TABLE transactions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                amount REAL NOT NULL,
                currency TEXT NOT NULL DEFAULT 'INR',
                type TEXT NOT NULL,
                merchant TEXT NOT NULL,
                description TEXT DEFAULT '',
                category_id INTEGER,
                category_name TEXT,
                source_app TEXT DEFAULT '',
                source_package TEXT DEFAULT '',
                source_channel TEXT DEFAULT 'OTHER',
                reference_id TEXT,
                raw_notification_text TEXT DEFAULT '',
                classification_uncertain INTEGER NOT NULL DEFAULT 0,
                transaction_time INTEGER NOT NULL,
                detected_time INTEGER NOT NULL,
                created_at INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL DEFAULT 0,
                status TEXT NOT NULL
            )
            """.trimIndent()
        )
        createTransactionIndexes(db)

        // Detection Rules table
        db.execSQL(
            """
            CREATE TABLE detection_rules (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                source_package TEXT,
                pattern TEXT NOT NULL,
                rule_type TEXT NOT NULL,
                is_enabled INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )

        // Recurring Bills table
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS recurring_bills (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                amount REAL NOT NULL,
                due_day INTEGER NOT NULL,
                category_name TEXT NOT NULL,
                is_active INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )

        // Fake patterns table to remember discarded promo/spam messages
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS fake_patterns (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                pattern TEXT UNIQUE NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        // Seed Default Categories matching Storyboard
        seedCategories(db)
    }

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS recurring_bills (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                amount REAL NOT NULL,
                due_day INTEGER NOT NULL,
                category_name TEXT NOT NULL,
                is_active INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS fake_patterns (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                pattern TEXT UNIQUE NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    private fun seedCategories(db: SQLiteDatabase) {
        val defaultCategories = listOf(
            Triple("Food", "fork.knife", "#F97316"),       // Orange
            Triple("Groceries", "cart", "#10B981"),        // Green
            Triple("Clothes", "tshirt", "#3B82F6"),        // Blue
            Triple("Travel", "airplane", "#06B6D4"),       // Cyan
            Triple("College", "graduationcap", "#EF4444"), // Red
            Triple("Others", "sparkles", "#8B5CF6")        // Purple
        )

        defaultCategories.forEachIndexed { index, (name, icon, color) ->
            val values = ContentValues().apply {
                put("name", name)
                put("icon_key", icon)
                put("color_hex", color)
                put("sort_order", index)
                put("is_enabled", 1)
                put("is_notification_enabled", 1)
            }
            db.insert("categories", null, values)
        }
    }

    private fun createTransactionIndexes(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_time ON transactions(transaction_time DESC)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_status ON transactions(status)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_ref_id ON transactions(reference_id)")
        db.execSQL(
            """
            CREATE UNIQUE INDEX IF NOT EXISTS idx_tx_unique_ref
            ON transactions(reference_id, type)
            WHERE reference_id IS NOT NULL AND reference_id != '' AND status != 'DELETED'
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            val existingCols = mutableSetOf<String>()
            db.rawQuery("PRAGMA table_info(transactions)", null).use { c ->
                while (c.moveToNext()) {
                    existingCols.add(c.getString(1))
                }
            }
            if ("source_channel" !in existingCols) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN source_channel TEXT DEFAULT 'OTHER'")
            }
            if ("reference_id" !in existingCols) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN reference_id TEXT")
            }
            if ("raw_notification_text" !in existingCols) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN raw_notification_text TEXT DEFAULT ''")
            }
            if ("classification_uncertain" !in existingCols) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN classification_uncertain INTEGER NOT NULL DEFAULT 0")
            }
            if ("created_at" !in existingCols) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN created_at INTEGER NOT NULL DEFAULT 0")
            }
            if ("updated_at" !in existingCols) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN updated_at INTEGER NOT NULL DEFAULT 0")
            }
            createTransactionIndexes(db)
        }
    }

    // --- Profile Operations ---
    fun getProfile(): LocalProfile? {
        val db = readableDatabase
        val cursor = db.rawQuery("SELECT id, display_name, password_salt, password_hash, created_at FROM local_profile LIMIT 1", null)
        cursor.use {
            if (it.moveToFirst()) {
                return LocalProfile(
                    id = it.getLong(0),
                    displayName = it.getString(1),
                    passwordSalt = it.getString(2),
                    passwordHash = it.getString(3),
                    createdAt = it.getLong(4)
                )
            }
        }
        return null
    }

    fun saveProfile(profile: LocalProfile): Boolean {
        val db = writableDatabase
        db.delete("local_profile", null, null)
        val values = ContentValues().apply {
            put("id", profile.id)
            put("display_name", profile.displayName)
            put("password_salt", profile.passwordSalt)
            put("password_hash", profile.passwordHash)
            put("created_at", profile.createdAt)
        }
        return db.insert("local_profile", null, values) > 0
    }

    fun clearProfile() {
        val db = writableDatabase
        db.delete("local_profile", null, null)
        db.delete("transactions", null, null)
        db.delete("fake_patterns", null, null)
        db.delete("recurring_bills", null, null)
    }

    // --- Category Operations ---
    fun getCategories(): List<Category> {
        val list = mutableListOf<Category>()
        val db = readableDatabase
        val cursor = db.rawQuery("SELECT id, name, icon_key, color_hex, sort_order, is_enabled, is_notification_enabled FROM categories ORDER BY sort_order ASC", null)
        cursor.use {
            while (it.moveToNext()) {
                list.add(
                    Category(
                        id = it.getLong(0),
                        name = it.getString(1),
                        iconKey = it.getString(2),
                        colorHex = it.getString(3),
                        sortOrder = it.getInt(4),
                        isEnabled = it.getInt(5) == 1,
                        isNotificationEnabled = it.getInt(6) == 1
                    )
                )
            }
        }
        return list
    }

    private val txSelectColumns = """
        id, amount, currency, type, merchant, description, category_id, category_name,
        source_app, source_package, source_channel, reference_id, raw_notification_text,
        classification_uncertain, transaction_time, detected_time, created_at, updated_at, status
    """.trimIndent()

    private fun readTransactionCursor(c: android.database.Cursor): Transaction {
        val detTime = c.getLong(15)
        val created = c.getLong(16).let { if (it > 0L) it else detTime }
        val updated = c.getLong(17).let { if (it > 0L) it else detTime }
        val desc = c.getString(5) ?: ""
        val refId = c.getString(11)?.takeIf { it.isNotBlank() }
            ?: TransactionDetectionEngine.extractNormalizedReferenceId(desc)
        return Transaction(
            id = c.getLong(0),
            amount = c.getDouble(1),
            currency = c.getString(2),
            type = try { TransactionType.valueOf(c.getString(3)) } catch (_: Exception) { TransactionType.DEBIT },
            merchant = c.getString(4),
            description = desc,
            categoryId = if (c.isNull(6)) null else c.getLong(6),
            categoryName = c.getString(7),
            sourceApp = c.getString(8) ?: "",
            sourcePackage = c.getString(9) ?: "",
            sourceChannel = try { SourceChannel.valueOf(c.getString(10) ?: "OTHER") } catch (_: Exception) { SourceChannel.OTHER },
            referenceId = refId,
            rawNotificationText = c.getString(12) ?: "",
            classificationUncertain = c.getInt(13) == 1,
            transactionTime = c.getLong(14),
            detectedTime = detTime,
            createdAt = created,
            updatedAt = updated,
            status = try { TransactionStatus.valueOf(c.getString(18)) } catch (_: Exception) { TransactionStatus.PENDING }
        )
    }

    private fun transactionToContentValues(transaction: Transaction): ContentValues {
        return ContentValues().apply {
            put("amount", transaction.amount)
            put("currency", transaction.currency)
            put("type", transaction.type.name)
            put("merchant", transaction.merchant)
            put("description", transaction.description)
            if (transaction.categoryId != null && transaction.categoryId > 0) {
                put("category_id", transaction.categoryId)
            } else {
                putNull("category_id")
            }
            put("category_name", transaction.categoryName)
            put("source_app", transaction.sourceApp)
            put("source_package", transaction.sourcePackage)
            put("source_channel", transaction.sourceChannel.name)
            if (!transaction.referenceId.isNullOrBlank()) {
                put("reference_id", transaction.referenceId)
            } else {
                putNull("reference_id")
            }
            put("raw_notification_text", transaction.rawNotificationText)
            put("classification_uncertain", if (transaction.classificationUncertain) 1 else 0)
            put("transaction_time", transaction.transactionTime)
            put("detected_time", transaction.detectedTime)
            put("created_at", transaction.createdAt)
            put("updated_at", transaction.updatedAt)
            put("status", transaction.status.name)
        }
    }

    // --- Transaction Operations ---
    fun insertTransaction(transaction: Transaction): Long {
        val db = writableDatabase
        return db.insert("transactions", null, transactionToContentValues(transaction))
    }

    fun updateTransactionCategory(
        transactionId: Long,
        categoryId: Long?,
        categoryName: String,
        description: String? = null
    ): Boolean {
        val db = writableDatabase
        val values = ContentValues().apply {
            if (categoryId != null) {
                put("category_id", categoryId)
            }
            put("category_name", categoryName)
            if (description != null) {
                put("description", description)
            }
            put("updated_at", System.currentTimeMillis())
            put("status", TransactionStatus.SAVED.name)
        }
        return db.update("transactions", values, "id = ?", arrayOf(transactionId.toString())) > 0
    }

    fun getPendingTransactions(): List<Transaction> {
        return getTransactionsByStatus(TransactionStatus.PENDING)
    }

    fun getSavedTransactions(): List<Transaction> {
        return getTransactionsByStatus(TransactionStatus.SAVED)
    }

    fun getDeletedTransactions(): List<Transaction> {
        return getTransactionsByStatus(TransactionStatus.DELETED)
    }

    fun getTransactionById(id: Long): Transaction? {
        val db = readableDatabase
        val cursor = db.rawQuery(
            "SELECT $txSelectColumns FROM transactions WHERE id = ? LIMIT 1",
            arrayOf(id.toString())
        )
        cursor.use {
            if (it.moveToFirst()) return readTransactionCursor(it)
        }
        return null
    }

    fun getAllTransactions(): List<Transaction> {
        val list = mutableListOf<Transaction>()
        val db = readableDatabase
        val cursor = db.rawQuery(
            "SELECT $txSelectColumns FROM transactions ORDER BY transaction_time DESC",
            null
        )
        cursor.use {
            while (it.moveToNext()) {
                list.add(readTransactionCursor(it))
            }
        }
        return list
    }

    private fun getTransactionsByStatus(status: TransactionStatus): List<Transaction> {
        val list = mutableListOf<Transaction>()
        val db = readableDatabase
        val cursor = db.rawQuery(
            "SELECT $txSelectColumns FROM transactions WHERE status = ? ORDER BY transaction_time DESC",
            arrayOf(status.name)
        )
        cursor.use {
            while (it.moveToNext()) {
                list.add(readTransactionCursor(it))
            }
        }
        return list
    }

    /**
     * Atomically checks for cross-channel or reference-ID duplicates, enriches the canonical record
     * if matched, or inserts a new transaction if unique.
     * Returns Pair(wasInsertedAsNew, resultingTransaction).
     */
    @Synchronized
    fun deduplicateAndSaveTransaction(
        incoming: Transaction,
        withinMs: Long = TransactionDetectionEngine.DEFAULT_DEDUP_WINDOW_MS,
        normalizedText: String = ""
    ): Pair<Boolean, Transaction> {
        val now = System.currentTimeMillis()
        val minTime = now - withinMs
        recentNormalizedTexts.entries.removeIf { it.value < minTime }

        val db = writableDatabase
        db.beginTransaction()
        try {
            val candidates = mutableListOf<Transaction>()
            val incomingRef = incoming.referenceId?.takeIf { it.isNotBlank() }

            // 1. Always check by explicit reference ID regardless of time window
            if (incomingRef != null) {
                db.rawQuery(
                    "SELECT $txSelectColumns FROM transactions WHERE reference_id = ? AND type = ? AND status != ? LIMIT 5",
                    arrayOf(incomingRef, incoming.type.name, TransactionStatus.DELETED.name)
                ).use { c ->
                    while (c.moveToNext()) {
                        candidates.add(readTransactionCursor(c))
                    }
                }
            }

            // 2. Also check recent same-type, same-amount candidates within window
            db.rawQuery(
                "SELECT $txSelectColumns FROM transactions WHERE type = ? AND ABS(amount - ?) < 0.01 AND detected_time > ? AND status != ? ORDER BY detected_time DESC",
                arrayOf(incoming.type.name, incoming.amount.toString(), minTime.toString(), TransactionStatus.DELETED.name)
            ).use { c ->
                while (c.moveToNext()) {
                    val tx = readTransactionCursor(c)
                    if (candidates.none { it.id == tx.id }) {
                        candidates.add(tx)
                    }
                }
            }

            val recentSet = recentNormalizedTexts.keys.toSet()
            for (existing in candidates) {
                val decision = TransactionDetectionEngine.evaluateDuplicate(
                    existing = existing,
                    incoming = incoming,
                    windowMs = withinMs,
                    incomingNormalizedText = normalizedText,
                    recentNormalizedTexts = recentSet
                )
                if (decision.isDuplicate && decision.enrichedTransaction != null) {
                    val enriched = decision.enrichedTransaction
                    db.update(
                        "transactions",
                        transactionToContentValues(enriched),
                        "id = ?",
                        arrayOf(existing.id.toString())
                    )
                    db.setTransactionSuccessful()
                    return false to enriched
                }
            }

            val newId = db.insert("transactions", null, transactionToContentValues(incoming))
            if (newId == -1L) {
                throw IllegalStateException("Insert failed")
            }
            if (normalizedText.isNotBlank()) {
                recentNormalizedTexts[normalizedText] = now
            }
            db.setTransactionSuccessful()
            return true to incoming.copy(id = newId)
        } finally {
            db.endTransaction()
        }
    }

    fun isDuplicateOrEnrich(
        incoming: Transaction,
        withinMs: Long = TransactionDetectionEngine.DEFAULT_DEDUP_WINDOW_MS,
        normalizedText: String = ""
    ): Boolean {
        val now = System.currentTimeMillis()
        val minTime = now - withinMs
        recentNormalizedTexts.entries.removeIf { it.value < minTime }

        val db = writableDatabase
        val candidates = mutableListOf<Transaction>()
        db.rawQuery(
            "SELECT $txSelectColumns FROM transactions WHERE type = ? AND ABS(amount - ?) < 0.01 AND detected_time > ? AND status != ? ORDER BY detected_time DESC",
            arrayOf(incoming.type.name, incoming.amount.toString(), minTime.toString(), TransactionStatus.DELETED.name)
        ).use { c ->
            while (c.moveToNext()) {
                candidates.add(readTransactionCursor(c))
            }
        }
        val recentSet = recentNormalizedTexts.keys.toSet()
        for (existing in candidates) {
            val decision = TransactionDetectionEngine.evaluateDuplicate(
                existing = existing,
                incoming = incoming,
                windowMs = withinMs,
                incomingNormalizedText = normalizedText,
                recentNormalizedTexts = recentSet
            )
            if (decision.isDuplicate && decision.enrichedTransaction != null) {
                db.update(
                    "transactions",
                    transactionToContentValues(decision.enrichedTransaction),
                    "id = ?",
                    arrayOf(existing.id.toString())
                )
                return true
            }
        }
        if (normalizedText.isNotBlank()) {
            recentNormalizedTexts[normalizedText] = now
        }
        return false
    }

    fun isDuplicateTransaction(amount: Double, merchant: String, withinMs: Long = 60_000): Boolean {
        val db = readableDatabase
        val minTime = System.currentTimeMillis() - withinMs
        val cursor = db.rawQuery(
            "SELECT id FROM transactions WHERE amount = ? AND merchant = ? AND detected_time > ? LIMIT 1",
            arrayOf(amount.toString(), merchant, minTime.toString())
        )
        val exists = cursor.count > 0
        cursor.close()
        return exists
    }

    fun softDeleteTransaction(transactionId: Long): Boolean {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("status", TransactionStatus.DELETED.name)
        }
        return db.update("transactions", values, "id = ?", arrayOf(transactionId.toString())) > 0
    }

    fun restoreDeletedTransaction(transactionId: Long): Boolean {
        val existing = getTransactionById(transactionId) ?: return false
        val targetStatus = if (existing.categoryName.isNullOrBlank()) {
            TransactionStatus.PENDING
        } else {
            TransactionStatus.SAVED
        }
        val db = writableDatabase
        val values = ContentValues().apply {
            put("status", targetStatus.name)
        }
        return db.update("transactions", values, "id = ?", arrayOf(transactionId.toString())) > 0
    }

    fun deleteTransaction(transactionId: Long): Boolean {
        return softDeleteTransaction(transactionId)
    }

    fun addFakePattern(pattern: String) {
        val clean = pattern.trim().lowercase()
        if (clean.length < 2 || clean == "sender" || clean == "unknown merchant") return
        val db = writableDatabase
        val values = ContentValues().apply {
            put("pattern", clean)
            put("created_at", System.currentTimeMillis())
        }
        db.insertWithOnConflict("fake_patterns", null, values, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun isFakePattern(text: String): Boolean {
        val lower = text.lowercase()
        if (lower == "sender" || lower == "unknown merchant") return false
        val normalizedTemplate = TransactionDetectionEngine.normalizeTemplateForBlock(text)
        val db = readableDatabase
        return try {
            val cursor = db.rawQuery("SELECT pattern FROM fake_patterns", null)
            cursor.use {
                while (it.moveToNext()) {
                    val p = it.getString(0)?.trim()?.lowercase().orEmpty()
                    if (p.isBlank() || p == "sender" || p == "unknown merchant") continue
                    if (lower.contains(p) || normalizedTemplate.contains(p)) {
                        return true
                    }
                }
            }
            false
        } catch (e: Exception) {
            false
        }
    }

    fun hasRecentSimilarTransaction(amount: Double, withinMs: Long = 600_000): Boolean {
        val db = readableDatabase
        val minTime = System.currentTimeMillis() - withinMs
        return try {
            val cursor = db.rawQuery(
                "SELECT id FROM transactions WHERE ABS(amount - ?) < 0.01 AND detected_time > ? AND status != ? LIMIT 1",
                arrayOf(amount.toString(), minTime.toString(), TransactionStatus.DELETED.name)
            )
            cursor.use { it.moveToFirst() }
        } catch (e: Exception) {
            false
        }
    }

    fun updateTransaction(transaction: Transaction): Boolean {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("amount", transaction.amount)
            put("merchant", transaction.merchant)
            put("category_id", transaction.categoryId)
            put("category_name", transaction.categoryName)
            put("description", transaction.description)
            put("type", transaction.type.name)
            put("classification_uncertain", if (transaction.classificationUncertain) 1 else 0)
            put("updated_at", System.currentTimeMillis())
            put("status", transaction.status.name)
        }
        return db.update("transactions", values, "id = ?", arrayOf(transaction.id.toString())) > 0
    }

    fun switchTransactionType(transactionId: Long): Transaction? {
        val existing = getTransactionById(transactionId) ?: return null
        val newType = if (existing.type == TransactionType.CREDIT) {
            TransactionType.DEBIT
        } else {
            TransactionType.CREDIT
        }
        val updated = existing.copy(
            type = newType,
            classificationUncertain = false,
            updatedAt = System.currentTimeMillis()
        )
        return if (updateTransaction(updated)) updated else null
    }

    fun addCategory(category: Category): Long {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("name", category.name)
            put("icon_key", category.iconKey)
            put("color_hex", category.colorHex)
            put("sort_order", category.sortOrder)
            put("is_enabled", if (category.isEnabled) 1 else 0)
            put("is_notification_enabled", if (category.isNotificationEnabled) 1 else 0)
        }
        return db.insert("categories", null, values)
    }

    fun updateCategoryNotification(categoryId: Long, enabled: Boolean): Boolean {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("is_notification_enabled", if (enabled) 1 else 0)
        }
        return db.update("categories", values, "id = ?", arrayOf(categoryId.toString())) > 0
    }

    fun deleteCategory(categoryId: Long): Boolean {
        val db = writableDatabase
        return db.delete("categories", "id = ?", arrayOf(categoryId.toString())) > 0
    }

    fun clearAllTransactions() {
        val db = writableDatabase
        db.delete("transactions", null, null)
    }

    fun wipeAllData() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("local_profile", null, null)
            db.delete("transactions", null, null)
            db.delete("categories", null, null)
            db.delete("recurring_bills", null, null)
            db.delete("fake_patterns", null, null)
            db.delete("detection_rules", null, null)
            seedCategories(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getFakePatterns(): List<String> {
        val list = mutableListOf<String>()
        val cursor = readableDatabase.rawQuery("SELECT pattern FROM fake_patterns ORDER BY created_at DESC", null)
        cursor.use {
            while (it.moveToNext()) {
                list.add(it.getString(0))
            }
        }
        return list
    }

    fun deleteFakePattern(pattern: String): Boolean {
        val rows = writableDatabase.delete("fake_patterns", "pattern = ?", arrayOf(pattern))
        return rows > 0
    }

    fun getCurrentCounts(): BackupCounts {
        val db = readableDatabase
        fun countTable(table: String): Int {
            db.rawQuery("SELECT COUNT(*) FROM $table", null).use { c ->
                return if (c.moveToFirst()) c.getInt(0) else 0
            }
        }
        return BackupCounts(
            transactions = countTable("transactions"),
            categories = countTable("categories"),
            recurringBills = countTable("recurring_bills"),
            blockedPatterns = countTable("fake_patterns")
        )
    }

    fun exportV2PayloadJson(appSettings: BackupAppSettings? = null): String {
        val profile = getProfile()
        return BackupManager.buildV2PayloadJson(
            displayName = profile?.displayName,
            categories = getCategories(),
            transactions = getAllTransactions(),
            recurringBills = getRecurringBills(),
            blockedPatterns = getFakePatterns(),
            appSettings = appSettings
        )
    }

    fun restoreFromValidatedPayload(
        payload: ValidatedBackupPayload,
        restoreLegacyProfileIfMissing: Boolean = true
    ): Boolean {
        return try {
            val existingProfile = getProfile()
            val db = writableDatabase
            db.beginTransaction()
            try {
                // Never overwrite an existing device profile.
                // Only restore legacy v1 profile on a fresh install.
                if (existingProfile == null && restoreLegacyProfileIfMissing && payload.legacyProfile != null) {
                    val p = payload.legacyProfile
                    val values = ContentValues().apply {
                        put("id", 1)
                        put("display_name", p.displayName)
                        put("password_salt", p.passwordSalt)
                        put("password_hash", p.passwordHash)
                        put("created_at", p.createdAt)
                    }
                    if (db.insert("local_profile", null, values) == -1L) {
                        throw IllegalStateException("Failed to insert profile")
                    }
                }

                db.delete("categories", null, null)
                for (c in payload.categories) {
                    val values = ContentValues().apply {
                        put("id", c.id)
                        put("name", c.name)
                        put("icon_key", c.iconKey)
                        put("color_hex", c.colorHex)
                        put("sort_order", c.sortOrder)
                        put("is_enabled", if (c.isEnabled) 1 else 0)
                        put("is_notification_enabled", if (c.isNotificationEnabled) 1 else 0)
                    }
                    if (db.insert("categories", null, values) == -1L) {
                        throw IllegalStateException("Failed to insert category")
                    }
                }

                db.delete("transactions", null, null)
                for (t in payload.transactions) {
                    if (db.insert("transactions", null, transactionToContentValues(t)) == -1L) {
                        throw IllegalStateException("Failed to insert transaction")
                    }
                }

                db.delete("recurring_bills", null, null)
                for (bill in payload.recurringBills) {
                    val values = ContentValues().apply {
                        put("title", bill.title)
                        put("amount", bill.amount)
                        put("due_day", bill.dueDay)
                        put("category_name", bill.categoryName)
                        put("is_active", if (bill.isActive) 1 else 0)
                    }
                    if (db.insert("recurring_bills", null, values) == -1L) {
                        throw IllegalStateException("Failed to insert recurring bill")
                    }
                }

                db.delete("fake_patterns", null, null)
                for (pattern in payload.blockedPatterns.distinct()) {
                    val values = ContentValues().apply {
                        put("pattern", pattern)
                        put("created_at", System.currentTimeMillis())
                    }
                    if (db.insert("fake_patterns", null, values) == -1L) {
                        throw IllegalStateException("Failed to insert blocked pattern")
                    }
                }

                db.setTransactionSuccessful()
                true
            } finally {
                db.endTransaction()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun mergeFromValidatedPayload(
        payload: ValidatedBackupPayload,
        restoreLegacyProfileIfMissing: Boolean = true
    ): BackupCounts? {
        return try {
            val existingProfile = getProfile()
            val plan = BackupMergePlanner.planMerge(
                existingCategories = getCategories(),
                existingTransactions = getAllTransactions(),
                existingBills = getRecurringBills(),
                existingPatterns = getFakePatterns(),
                incoming = payload
            )

            val db = writableDatabase
            db.beginTransaction()
            try {
                if (existingProfile == null && restoreLegacyProfileIfMissing && payload.legacyProfile != null) {
                    val p = payload.legacyProfile
                    val values = ContentValues().apply {
                        put("id", 1)
                        put("display_name", p.displayName)
                        put("password_salt", p.passwordSalt)
                        put("password_hash", p.passwordHash)
                        put("created_at", p.createdAt)
                    }
                    if (db.insert("local_profile", null, values) == -1L) {
                        throw IllegalStateException("Failed to insert profile")
                    }
                }

                for (c in plan.newCategories) {
                    val values = ContentValues().apply {
                        put("name", c.name)
                        put("icon_key", c.iconKey)
                        put("color_hex", c.colorHex)
                        put("sort_order", c.sortOrder)
                        put("is_enabled", if (c.isEnabled) 1 else 0)
                        put("is_notification_enabled", if (c.isNotificationEnabled) 1 else 0)
                    }
                    if (db.insert("categories", null, values) == -1L) {
                        throw IllegalStateException("Failed to merge category")
                    }
                }

                for (t in plan.newTransactions) {
                    if (db.insert("transactions", null, transactionToContentValues(t)) == -1L) {
                        throw IllegalStateException("Failed to merge transaction")
                    }
                }

                for (bill in plan.newRecurringBills) {
                    val values = ContentValues().apply {
                        put("title", bill.title)
                        put("amount", bill.amount)
                        put("due_day", bill.dueDay)
                        put("category_name", bill.categoryName)
                        put("is_active", if (bill.isActive) 1 else 0)
                    }
                    if (db.insert("recurring_bills", null, values) == -1L) {
                        throw IllegalStateException("Failed to merge recurring bill")
                    }
                }

                for (pattern in plan.newBlockedPatterns) {
                    val values = ContentValues().apply {
                        put("pattern", pattern)
                        put("created_at", System.currentTimeMillis())
                    }
                    if (db.insert("fake_patterns", null, values) == -1L) {
                        throw IllegalStateException("Failed to merge blocked pattern")
                    }
                }

                db.setTransactionSuccessful()
                plan.counts()
            } finally {
                db.endTransaction()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun undoRestoreFromSnapshot(
        snapshotPayload: ValidatedBackupPayload,
        restoreAppliedAt: Long
    ): Boolean {
        val postRestoreTransactions = if (restoreAppliedAt > 0L) {
            getAllTransactions().filter { it.createdAt > restoreAppliedAt }
        } else {
            emptyList()
        }

        val restored = restoreFromValidatedPayload(
            payload = snapshotPayload,
            restoreLegacyProfileIfMissing = false
        )
        if (!restored) return false

        if (postRestoreTransactions.isNotEmpty()) {
            val db = writableDatabase
            db.beginTransaction()
            try {
                for (tx in postRestoreTransactions) {
                    db.insert("transactions", null, transactionToContentValues(tx))
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        return true
    }

    // Export all local data to clean JSON for encrypted backup
    fun exportDataAsJson(settings: org.json.JSONObject? = null): String {
        val profile = getProfile()
        val categories = getCategories()
        val saved = getSavedTransactions()
        val pending = getPendingTransactions()
        val recurringBills = getRecurringBills()

        val json = org.json.JSONObject()
        profile?.let {
            val profObj = org.json.JSONObject().apply {
                put("displayName", it.displayName)
                put("passwordSalt", it.passwordSalt)
                put("passwordHash", it.passwordHash)
                put("createdAt", it.createdAt)
            }
            json.put("profile", profObj)
        }

        val catArray = org.json.JSONArray()
        for (c in categories) {
            val obj = org.json.JSONObject().apply {
                put("id", c.id)
                put("name", c.name)
                put("iconKey", c.iconKey)
                put("colorHex", c.colorHex)
                put("sortOrder", c.sortOrder)
                put("isEnabled", c.isEnabled)
                put("isNotificationEnabled", c.isNotificationEnabled)
            }
            catArray.put(obj)
        }
        json.put("categories", catArray)

        val txArray = org.json.JSONArray()
        val allTx = saved + pending
        for (tx in allTx) {
            val obj = org.json.JSONObject().apply {
                put("amount", tx.amount)
                put("currency", tx.currency)
                put("type", tx.type.name)
                put("merchant", tx.merchant)
                put("description", tx.description)
                put("categoryId", tx.categoryId ?: -1L)
                put("categoryName", tx.categoryName ?: "")
                put("sourceApp", tx.sourceApp)
                put("sourcePackage", tx.sourcePackage)
                put("transactionTime", tx.transactionTime)
                put("detectedTime", tx.detectedTime)
                put("status", tx.status.name)
            }
            txArray.put(obj)
        }
        json.put("transactions", txArray)

        val billArray = org.json.JSONArray()
        for (bill in recurringBills) {
            val obj = org.json.JSONObject().apply {
                put("title", bill.title)
                put("amount", bill.amount)
                put("dueDay", bill.dueDay)
                put("categoryName", bill.categoryName)
                put("isActive", bill.isActive)
            }
            billArray.put(obj)
        }
        json.put("recurringBills", billArray)

        val fakeArray = org.json.JSONArray()
        val fakeCursor = readableDatabase.rawQuery("SELECT pattern FROM fake_patterns", null)
        fakeCursor.use {
            while (it.moveToNext()) {
                fakeArray.put(it.getString(0))
            }
        }
        json.put("fakePatterns", fakeArray)

        settings?.let { json.put("settings", it) }
        json.put("exportedAt", System.currentTimeMillis())

        return json.toString()
    }

    // Restore data from decrypted JSON
    fun importDataFromJson(jsonStr: String): Boolean {
        return try {
            val json = org.json.JSONObject(jsonStr)
            val db = writableDatabase
            db.beginTransaction()
            try {
                // Restore profile if present
                if (json.has("profile")) {
                    val p = json.getJSONObject("profile")
                    val profile = LocalProfile(
                        displayName = p.getString("displayName"),
                        passwordSalt = p.getString("passwordSalt"),
                        passwordHash = p.getString("passwordHash"),
                        createdAt = p.getLong("createdAt")
                    )
                    saveProfile(profile)
                }

                // Restore categories if present
                if (json.has("categories")) {
                    val catArr = json.getJSONArray("categories")
                    db.delete("categories", null, null)
                    for (i in 0 until catArr.length()) {
                        val c = catArr.getJSONObject(i)
                        val values = ContentValues().apply {
                            put("id", c.getLong("id"))
                            put("name", c.getString("name"))
                            put("icon_key", c.optString("iconKey", "sparkles"))
                            put("color_hex", c.optString("colorHex", "#F4D3A1"))
                            put("sort_order", c.optInt("sortOrder", i))
                            put("is_enabled", if (c.optBoolean("isEnabled", true)) 1 else 0)
                            put("is_notification_enabled", if (c.optBoolean("isNotificationEnabled", true)) 1 else 0)
                        }
                        db.insert("categories", null, values)
                    }
                }

                // Restore transactions
                if (json.has("transactions")) {
                    val txArr = json.getJSONArray("transactions")
                    db.delete("transactions", null, null)
                    for (i in 0 until txArr.length()) {
                        val t = txArr.getJSONObject(i)
                        val values = ContentValues().apply {
                            put("amount", t.getDouble("amount"))
                            put("currency", t.optString("currency", "INR"))
                            put("type", t.optString("type", "DEBIT"))
                            put("merchant", t.getString("merchant"))
                            put("description", t.optString("description", ""))
                            val cId = t.optLong("categoryId", -1L)
                            if (cId > 0) put("category_id", cId)
                            put("category_name", t.optString("categoryName", ""))
                            put("source_app", t.optString("sourceApp", ""))
                            put("source_package", t.optString("sourcePackage", ""))
                            put("transaction_time", t.optLong("transactionTime", System.currentTimeMillis()))
                            put("detected_time", t.optLong("detectedTime", System.currentTimeMillis()))
                            put("status", t.optString("status", "SAVED"))
                        }
                        db.insert("transactions", null, values)
                    }
                }

                if (json.has("recurringBills")) {
                    val billArr = json.getJSONArray("recurringBills")
                    db.delete("recurring_bills", null, null)
                    for (i in 0 until billArr.length()) {
                        val bill = billArr.getJSONObject(i)
                        val values = ContentValues().apply {
                            put("title", bill.getString("title"))
                            put("amount", bill.getDouble("amount"))
                            put("due_day", bill.getInt("dueDay"))
                            put("category_name", bill.optString("categoryName", ""))
                            put("is_active", if (bill.optBoolean("isActive", true)) 1 else 0)
                        }
                        db.insert("recurring_bills", null, values)
                    }
                }

                if (json.has("fakePatterns")) {
                    val fakeArr = json.getJSONArray("fakePatterns")
                    db.delete("fake_patterns", null, null)
                    for (i in 0 until fakeArr.length()) {
                        val pattern = fakeArr.optString(i)
                        if (pattern.isNotBlank()) {
                            val values = ContentValues().apply {
                                put("pattern", pattern)
                                put("created_at", System.currentTimeMillis())
                            }
                            db.insertWithOnConflict(
                                "fake_patterns",
                                null,
                                values,
                                SQLiteDatabase.CONFLICT_IGNORE
                            )
                        }
                    }
                }

                db.setTransactionSuccessful()
                true
            } finally {
                db.endTransaction()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    // --- Recurring Bills Operations ---
    fun getRecurringBills(): List<RecurringBill> {
        val list = mutableListOf<RecurringBill>()
        val db = readableDatabase
        val cursor = db.rawQuery("SELECT id, title, amount, due_day, category_name, is_active FROM recurring_bills ORDER BY due_day ASC", null)
        cursor.use {
            while (it.moveToNext()) {
                list.add(
                    RecurringBill(
                        id = it.getLong(0),
                        title = it.getString(1),
                        amount = it.getDouble(2),
                        dueDay = it.getInt(3),
                        categoryName = it.getString(4),
                        isActive = it.getInt(5) == 1
                    )
                )
            }
        }
        return list
    }

    fun addRecurringBill(bill: RecurringBill): Long {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("title", bill.title)
            put("amount", bill.amount)
            put("due_day", bill.dueDay)
            put("category_name", bill.categoryName)
            put("is_active", if (bill.isActive) 1 else 0)
        }
        return db.insert("recurring_bills", null, values)
    }

    fun deleteRecurringBill(id: Long): Boolean {
        val db = writableDatabase
        return db.delete("recurring_bills", "id = ?", arrayOf(id.toString())) > 0
    }
}
