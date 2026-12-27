package com.privacyexpense.tracker.service

import com.privacyexpense.tracker.data.model.SourceChannel
import com.privacyexpense.tracker.data.model.Transaction
import com.privacyexpense.tracker.data.model.TransactionStatus
import com.privacyexpense.tracker.data.model.TransactionType
import java.util.regex.Pattern

object TransactionDetectionEngine {

    const val DEFAULT_DEDUP_WINDOW_MS = 300_000L // 5 minutes

    data class DetectionResult(
        val isTransaction: Boolean,
        val transaction: Transaction? = null
    )

    data class ClassificationResult(
        val type: TransactionType?,
        val isUncertain: Boolean = false
    )

    data class DeduplicationDecision(
        val isDuplicate: Boolean,
        val reason: String,
        val enrichedTransaction: Transaction? = null
    )

    private val AMOUNT_PATTERN = Pattern.compile(
        """(?:(?:[₹]|(?<!\w)(?:Rs\b\.?|INR\b))\s*([\d,]+(?:\.\d{1,2})?)|([\d,]+(?:\.\d{1,2})?)\s*\b(?:rupees?|rupee|rs|inr)\b)""",
        Pattern.CASE_INSENSITIVE
    )

    private val BALANCE_CLAUSE_REGEX = Regex(
        """(?i)(?:avl\.?\s*bal(?:ance)?|avbl\.?\s*bal(?:ance)?|available\s+bal(?:ance)?|clear\s+bal(?:ance)?|bal(?:ance)?\s*(?:is|:))\s*(?:[₹]|Rs\.?|INR)?\s*[\d,]+(?:\.\d{1,2})?"""
    )

    // Extensive keywords that identify marketing, investments, SIPs, loans, or non-transaction alerts
    private val IGNORE_KEYWORDS = listOf(
        "due date", "bill due", "reminder", "offer", "discount", "statement", "loan approved",
        "mutual fund", "portfolio", "stocks",
        "start a", "start your", "starting at", "starting from", "starting @", "starting ₹", "starting rs",
        "reward", "scratch card", "win ", "won ", "cashback of up to", "earn up to", "earn ₹", "earn rs",
        "pre-approved", "pre approved", "apply for", "apply now", "apply today", "cibil", "credit score",
        "gift card", "spin the wheel", "spin & win", "spin to win", "voucher", "insurance", "save daily", "grow your wealth",
        "claim your", "congratulations", "bonus", "unlock", "explore",
        "up to", "upto", "refer", "referral", "invite", "missing out", "someone's missing out",
        "stand a chance", "chance to win", "lucky draw", "coupon", "promocode", "promo code", "use code",
        "cashback points", "reward points", "flat ₹", "flat rs", "flat discount", "save up to"
    )

    private val UPI_REF_PATTERN = Pattern.compile(
        """\b(?:upi\s*ref(?:erence)?(?:\s*(?:no|number|id))?|utr(?:\s*(?:no|number))?|rrn(?:\s*(?:no|number))?|transaction\s*ref(?:erence)?(?:\s*(?:no|number))?|ref(?:erence)?\s*(?:no|number|id)|txn\s*(?:id|ref(?:erence)?)|ref)\s*[:\-/#]?\s*([0-9]{4}\s+[0-9]{4}\s+[0-9]{4}|[A-Z0-9]{10,18})\b""",
        Pattern.CASE_INSENSITIVE
    )

    private val GENERIC_MERCHANTS = setOf(
        "", "unknown merchant", "sender", "not available", "na", "n/a", "upi", "bank", "financial app"
    )

    private val IGNORE_KEYWORD_REGEXES: List<Regex> = IGNORE_KEYWORDS.map { keyword ->
        val escaped = Regex.escape(keyword.trim())
        Regex("""(?<!\w)$escaped(?!\w)""", RegexOption.IGNORE_CASE)
    }

    private val NON_COMPLETED_REGEXES: List<Regex> = listOf(
        Regex("""\b(?:failed|declined|unsuccessful)\b""", RegexOption.IGNORE_CASE),
        Regex("""\bwill\s+be\s+(?:debited|deducted|charged)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:has\s+requested|requesting|requested\s+you|payment\s+request|collect\s+request)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:autopay\s+mandate|upi\s+mandate|e-?mandate|mandate\s+(?:created|approved|registered|set\s*up|upcoming)|upcoming\s+autopay)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:transaction|payment|transfer|order|txn|amount|request)\s+(?:is|are|was|remains?)\s*(?:pending|scheduled|in\s+progress|under\s+process)\b""", RegexOption.IGNORE_CASE),
        Regex("""\bstatus\s*[:\-]\s*(?:pending|failed|declined|unsuccessful)\b""", RegexOption.IGNORE_CASE),
        Regex("""\bscheduled\s+for\b""", RegexOption.IGNORE_CASE)
    )

    private fun isPromotional(lowerContent: String): Boolean {
        // Always reject OTP / verification code alerts regardless of account/amount wording
        if (Regex("""\b(?:otp|one[\s-]?time\s+password|verification\s+code)\b""").containsMatchIn(lowerContent)) {
            return true
        }

        val isCompletedRefundOrReversal = Regex("""\b(?:refund|reversal|reversed)\b""").containsMatchIn(lowerContent) &&
            Regex("""\b(?:credited|received|processed|completed)\b""").containsMatchIn(lowerContent) &&
            !Regex("""\b(?:failed|declined|unsuccessful)\b""").containsMatchIn(lowerContent)

        if (!isCompletedRefundOrReversal) {
            if (NON_COMPLETED_REGEXES.any { it.containsMatchIn(lowerContent) }) {
                return true
            }
        }

        val hasClearDebit = Regex("""\b(?:debited|deducted|paid|spent|withdrawn|transferred)\b""").containsMatchIn(lowerContent)

        for (ignoreRegex in IGNORE_KEYWORD_REGEXES) {
            if (ignoreRegex.containsMatchIn(lowerContent) && !hasClearDebit) {
                return true
            }
        }
        if (!hasClearDebit) {
            // Match standalone words to avoid substring collisions
            if (Regex("""\b(?:kyc|sip|gold)\b""").containsMatchIn(lowerContent)) {
                return true
            }
            if (Regex("""\b(?:mutual\s+)?funds?\b""").containsMatchIn(lowerContent)) {
                return true
            }
        }
        return false
    }

    fun parseNotification(
        packageName: String,
        title: String?,
        text: String?
    ): DetectionResult {
        val fullContent = "${title ?: ""} ${text ?: ""}".trim()
        if (fullContent.isBlank()) return DetectionResult(false)

        val lowerContent = fullContent.lowercase()

        // 1. Strict filter against promotional, referral, marketing, or non-transaction alerts
        if (isPromotional(lowerContent)) {
            return DetectionResult(false)
        }

        // 2. Determine Transaction Type (Context-Aware Credit vs Debit)
        val classification = determineTransactionTypeWithConfidence(lowerContent)
        val type = classification.type ?: return DetectionResult(false)

        // 3. Extract Amount (ignore Avl Bal / Available Balance figures)
        val amountSearchText = fullContent.replace(BALANCE_CLAUSE_REGEX, " ")
        val amountMatcher = AMOUNT_PATTERN.matcher(amountSearchText)
        val amount: Double
        if (amountMatcher.find()) {
            val amountStr = (amountMatcher.group(1) ?: amountMatcher.group(2))?.replace(",", "") ?: ""
            amount = amountStr.toDoubleOrNull() ?: return DetectionResult(false)
        } else {
            return DetectionResult(false)
        }

        // 4. Extract Merchant / Sender according to transaction direction
        val merchant = extractMerchant(title, text, fullContent, type)

        // 5. Extract & normalize Reference / UTR / RRN number if present
        val referenceId = extractNormalizedReferenceId(fullContent)
        val refDescription = if (referenceId != null) "Ref: $referenceId" else ""

        // 6. Resolve friendly source app name and channel
        val sourceApp = resolveAppName(packageName)
        val sourceChannel = classifySourceChannel(packageName, sourceApp)
        val now = System.currentTimeMillis()

        val transaction = Transaction(
            amount = amount,
            currency = "INR",
            type = type,
            merchant = merchant,
            description = refDescription,
            sourceApp = sourceApp,
            sourcePackage = packageName,
            sourceChannel = sourceChannel,
            referenceId = referenceId,
            rawNotificationText = fullContent,
            classificationUncertain = classification.isUncertain,
            transactionTime = now,
            detectedTime = now,
            createdAt = now,
            updatedAt = now,
            status = TransactionStatus.PENDING
        )

        return DetectionResult(isTransaction = true, transaction = transaction)
    }

    private fun determineTransactionType(lowerContent: String): TransactionType? {
        return determineTransactionTypeWithConfidence(lowerContent).type
    }

    fun determineTransactionTypeWithConfidence(lowerContent: String): ClassificationResult {
        val text = lowerContent.replace(Regex("""\s+"""), " ")

        // --- STEP 1: Explicit User Account DEBITS ---
        val isExplicitDebit = text.contains("debited from your") ||
                text.contains("debited from a/c") ||
                text.contains("debited from account") ||
                text.contains("debited from") ||
                text.contains("debited by") ||
                text.contains("debited for") ||
                text.contains("debited with") ||
                text.contains("is debited") ||
                text.contains("was debited") ||
                text.contains("has been debited") ||
                text.contains("amount deducted") ||
                text.contains("deducted from") ||
                Regex("""\b(?:a/c|acct|account)\s+.*?\bdebited\b""").containsMatchIn(text) ||
                Regex("""\bdebited\b.*?\b(?:a/c|acct|account)\b""").containsMatchIn(text)

        if (isExplicitDebit) {
            return ClassificationResult(TransactionType.DEBIT, isUncertain = false)
        }

        // --- STEP 2: Explicit User Account CREDITS ---
        val isExplicitCredit = Regex("""\b(?:a/c|acct|account)\s+.*?\bcredited\b""").containsMatchIn(text) ||
                text.contains("credited to your a/c") ||
                text.contains("credited to your account") ||
                text.contains("credited into your account") ||
                text.contains("credited with") ||
                text.contains("is credited") ||
                text.contains("has been credited") ||
                text.contains("payment received into your account") ||
                text.contains("deposited into your account") ||
                text.contains("deposited to your account") ||
                text.contains("deposited in your account") ||
                text.contains("received in your account") ||
                text.contains("received in your a/c")

        if (isExplicitCredit) {
            return ClassificationResult(TransactionType.CREDIT, isUncertain = false)
        }

        // --- STEP 3: Contextual Merchant / P2P Directions ---
        if (Regex("""\breceived\s+by\b""").containsMatchIn(text)) {
            return ClassificationResult(TransactionType.DEBIT, isUncertain = false)
        }

        val isP2pCredit = text.contains("sent you") ||
                Regex("""\breceived\s+(?:[₹]|rs|inr)?\s*[\d,.]*\s+from\b""").containsMatchIn(text) ||
                Regex("""\bpayment\s+(?:of\s+.*?\s+)?received\s+from\b""").containsMatchIn(text) ||
                text.contains("amount received") ||
                text.contains("money deposited") ||
                text.contains("refund of") ||
                text.contains("refund received") ||
                text.contains("refund credited") ||
                text.contains("reversal credited") ||
                text.contains("cashback of") ||
                text.contains("cashback credited") ||
                text.contains("cashback received") ||
                text.contains("cashback added") ||
                text.contains("money added to")

        val isP2pOrMerchantDebit = Regex("""\bpaid\s+to\b""").containsMatchIn(text) ||
                Regex("""\bpaid\s+successfully\b""").containsMatchIn(text) ||
                Regex("""\byou\s+paid\b""").containsMatchIn(text) ||
                Regex("""\bpurchase\s+completed\b""").containsMatchIn(text) ||
                Regex("""\bpayment\s+made\b""").containsMatchIn(text) ||
                Regex("""\bspent\s+on\b""").containsMatchIn(text) ||
                Regex("""\bspent\s+at\b""").containsMatchIn(text) ||
                Regex("""\bpurchase\s+at\b""").containsMatchIn(text) ||
                Regex("""\bwithdrawn\s+from\b""").containsMatchIn(text) ||
                Regex("""\btransferred\s+to\b""").containsMatchIn(text) ||
                Regex("""\bpayment\s+(?:of\s+.*?\s+)?to\b""").containsMatchIn(text) ||
                Regex("""\bsent\s+(?:[₹]|rs|inr)?\s*[\d,.]*\s*to\b""").containsMatchIn(text)

        if (isP2pCredit && isP2pOrMerchantDebit) {
            // Both signals present without explicit account cue -> mark uncertain
            return ClassificationResult(TransactionType.DEBIT, isUncertain = true)
        }

        if (isP2pCredit) {
            return ClassificationResult(TransactionType.CREDIT, isUncertain = false)
        }

        if (isP2pOrMerchantDebit) {
            return ClassificationResult(TransactionType.DEBIT, isUncertain = false)
        }

        // --- STEP 4: Fallback / Ambiguous checks ---
        val hasDebited = Regex("""\b(?:debited|paid|spent)\b""").containsMatchIn(text)
        val hasCredited = Regex("""\bcredited\b""").containsMatchIn(text)
        if (hasDebited && hasCredited) {
            return ClassificationResult(TransactionType.DEBIT, isUncertain = true)
        }
        if (hasDebited) {
            return ClassificationResult(TransactionType.DEBIT, isUncertain = false)
        }
        if (hasCredited) {
            return ClassificationResult(TransactionType.CREDIT, isUncertain = false)
        }

        return ClassificationResult(null, isUncertain = false)
    }

    private fun extractMerchant(title: String?, text: String?, fullContent: String, type: TransactionType): String {
        if (type == TransactionType.CREDIT) {
            // Check if title itself is a personal contact/sender name (e.g. GPay or PhonePe notification title)
            val tClean = title?.trim() ?: ""
            val lowerT = tClean.lowercase()
            val appIndicators = listOf("phonepe", "google", "paytm", "bhim", "bank", "alert", "sms", "money", "received", "credited", "payment", "upi")
            if (tClean.length in 2..35 && appIndicators.none { lowerT.contains(it) }) {
                val sanitizedTitle = sanitizeParty(tClean)
                if (sanitizedTitle.isNotBlank()) return sanitizedTitle
            }

            val creditPatterns = listOf(
                // Bank SMS: "credited ... by Rs 2,500.00 on 27-Sep-26 by VIKRAM SINGH (UPI...)"
                Pattern.compile("""(?:credited.*?\s+by\s+(?:Rs\.?|INR)?\s*[\d,.]*.*?\s+by)\s+([A-Za-z0-9\s&'.-]{2,30}?)(?:\s*(?:[\n\r.,]|on\b|using\b|via\b|ref\b|upi\b|avl\b|bal\b|for\b|\(|$))""", Pattern.CASE_INSENSITIVE),
                // Parenthesized sender name: "from xxx@upi (Rahul Dravid)"
                Pattern.compile("""\((?:from\s+)?([A-Za-z\s]{3,30})\)""", Pattern.CASE_INSENSITIVE),
                // "Ramesh Kumar sent you ₹500" or "Akhil Reddy sent"
                Pattern.compile("""(?:^|[\n\r]|:\s*|\b(?:received|alert)\s+)?([A-Za-z0-9\s&'.-]{2,30}?)\s+(?:has\s+)?sent\b""", Pattern.CASE_INSENSITIVE),
                // "Received ₹500 from Ramesh Kumar"
                Pattern.compile("""(?:received.*?\s+from)\s+([A-Za-z0-9\s&'.-]{2,30}?)(?:\s*(?:[\n\r.,]|on\b|using\b|via\b|ref\b|upi\b|avl\b|bal\b|for\b|\(|$))""", Pattern.CASE_INSENSITIVE),
                // "Payment of ₹1,200 received from Suresh Raina"
                Pattern.compile("""(?:payment.*?\s+from)\s+([A-Za-z0-9\s&'.-]{2,30}?)(?:\s*(?:[\n\r.,]|on\b|using\b|via\b|ref\b|upi\b|avl\b|bal\b|for\b|\(|$))""", Pattern.CASE_INSENSITIVE),
                // "from Ramesh Kumar"
                Pattern.compile("""\bfrom\s+([A-Za-z0-9\s&'.-]{2,30}?)(?:\s*(?:[\n\r.,]|on\b|using\b|via\b|ref\b|upi\b|avl\b|bal\b|for\b|\(|$))""", Pattern.CASE_INSENSITIVE)
            )

            // Try matching in text first (avoids prepending title noise), then fullContent
            val candidates = listOfNotNull(text, fullContent)
            for (candidateText in candidates) {
                for (pattern in creditPatterns) {
                    val matcher = pattern.matcher(candidateText)
                    if (matcher.find()) {
                        val candidate = sanitizeParty(matcher.group(1) ?: "")
                        if (candidate.isNotBlank()) return candidate
                    }
                }
            }

            if (fullContent.contains("cashback", ignoreCase = true)) return "Cashback Reward"
            if (fullContent.contains("refund", ignoreCase = true)) return "Refund"

            return "Sender"
        } else {
            val debitPatterns = listOf(
                // "Payment of ₹250.00 received by Star Cafe"
                Pattern.compile("""(?:received\s+by)\s+([A-Za-z0-9\s&'-]{2,25}?)(?:\s*(?:[\n\r.,]|on\b|using\b|via\b|ref\b|upi\b|avl\b|bal\b|for\b|txn\b|\(|$))""", Pattern.CASE_INSENSITIVE),
                // "Paid ₹650 to Reliance Fresh"
                Pattern.compile("""(?:paid.*?\s+to)\s+([A-Za-z0-9\s&'-]{2,25}?)(?:\s*(?:[\n\r.,]|on\b|using\b|via\b|ref\b|upi\b|avl\b|bal\b|for\b|txn\b|\(|$))""", Pattern.CASE_INSENSITIVE),
                // "Sent ₹200 to Rohit"
                Pattern.compile("""(?:sent.*?\s+to)\s+([A-Za-z0-9\s&'-]{2,25}?)(?:\s*(?:[\n\r.,]|on\b|using\b|via\b|ref\b|upi\b|avl\b|bal\b|for\b|txn\b|\(|$))""", Pattern.CASE_INSENSITIVE),
                // "purchase at / spent at Amazon"
                Pattern.compile("""(?:purchase\s+at|spent\s+at|at)\s+([A-Za-z0-9\s&'-]{2,25}?)(?:\s*(?:[\n\r.,]|on\b|using\b|via\b|ref\b|upi\b|avl\b|bal\b|for\b|txn\b|\(|$))""", Pattern.CASE_INSENSITIVE),
                // "debited for APSRTC Bus Booking" / "transferred to..." / "spent on..."
                Pattern.compile("""(?:transferred\s+to|spent\s+on|debited\s+for)\s+([A-Za-z0-9\s&'-]{2,25}?)(?:\s*(?:[\n\r.,]|on\b|using\b|via\b|ref\b|upi\b|avl\b|bal\b|for\b|txn\b|\(|$))""", Pattern.CASE_INSENSITIVE),
                // "to Merchant"
                Pattern.compile("""(?:to|towards)\s+([A-Za-z0-9\s&'-]{2,25}?)(?:\s*(?:[\n\r.,]|on\b|using\b|via\b|ref\b|upi\b|avl\b|bal\b|for\b|txn\b|\(|$))""", Pattern.CASE_INSENSITIVE)
            )

            for (pattern in debitPatterns) {
                val matcher = pattern.matcher(fullContent)
                if (matcher.find()) {
                    val candidate = sanitizeParty(matcher.group(1) ?: "")
                    if (candidate.isNotBlank()) return candidate
                }
            }

            return "Unknown Merchant"
        }
    }

    private fun sanitizeParty(raw: String): String {
        var candidate = raw.trim().trimEnd('.', ',', ':', ';', '-')
        // Strip trailing preposition noise
        candidate = candidate.replace(Regex("""(?i)\s+(?:via|using|on|upi|ref|bal|avl|txn)$"""), "").trim()

        // Strip leading app names if accidentally captured
        val leadingApps = listOf("PhonePe", "Google Pay", "Paytm", "BHIM", "Bank SMS", "HDFC Bank", "SBI", "ICICI")
        for (app in leadingApps) {
            if (candidate.startsWith(app, ignoreCase = true)) {
                candidate = candidate.substring(app.length).trim()
            }
        }

        val lower = candidate.lowercase()
        val invalidTokens = setOf("your account", "account", "a/c", "inr", "rs", "rupees", "upi", "google pay", "phonepe", "paytm", "bank")
        if (invalidTokens.contains(lower) || candidate.length < 2 || candidate.equals("google", ignoreCase = true)) {
            return ""
        }
        return candidate
    }

    fun normalizeForDuplicateCheck(text: String): String {
        return text.lowercase().replace(Regex("""\s+"""), " ").trim()
    }

    fun normalizeTemplateForBlock(text: String): String {
        return text.lowercase()
            .replace(Regex("""[₹]\s*[\d,]+(?:\.\d{1,2})?"""), "<amt>")
            .replace(Regex("""\b(?:rs\.?|inr)\s*[\d,]+(?:\.\d{1,2})?"""), "<amt>")
            .replace(Regex("""\d+"""), "#")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun extractNormalizedReferenceId(text: String): String? {
        val m = UPI_REF_PATTERN.matcher(text)
        while (m.find()) {
            val raw = m.group(1) ?: continue
            val normalized = raw.replace(Regex("""[\s-]+"""), "").uppercase()
            // Valid UPI ref / UTR / RRN: 10..18 alphanumeric chars, must contain at least 6 digits
            val digitCount = normalized.count { it.isDigit() }
            if (normalized.length in 10..18 && digitCount >= 6) {
                return normalized
            }
        }
        return null
    }

    fun extractRef(desc: String): String? {
        return extractNormalizedReferenceId(desc)
    }

    fun classifySourceChannel(packageName: String, sourceApp: String = ""): SourceChannel {
        val pkg = packageName.lowercase()
        val app = sourceApp.lowercase()
        if (pkg in setOf(
                "com.google.android.apps.nbu.paisa.user",
                "com.phonepe.app",
                "net.one97.paytm",
                "com.dreamplug.androidapp",
                "in.org.npci.upiapp"
            ) || pkg.contains("nbu.paisa") || pkg.contains("phonepe") || pkg.contains("paytm") ||
            pkg.contains("dreamplug") || pkg.contains("npci") || pkg.contains("bhim") ||
            app.contains("google pay") || app.contains("phonepe") || app.contains("paytm") ||
            app.contains("cred") || app.contains("bhim")
        ) {
            return SourceChannel.UPI_APP
        }

        if (pkg in setOf(
                "com.google.android.apps.messaging",
                "com.samsung.android.messaging",
                "com.android.mms",
                "com.miui.sms",
                "com.coloros.mms",
                "com.oneplus.mms"
            ) || pkg.contains("messaging") || pkg.contains("sms") || pkg.endsWith(".mms") ||
            app == "bank sms"
        ) {
            return SourceChannel.BANK_SMS
        }

        val bankMarkers = setOf(
            "bank", "banking", "sbi", "hdfc", "icici", "axis", "kotak",
            "idfc", "yesbank", "bob", "pnb", "canara", "unionbank", "indusind", "federalbank", "rbl"
        )
        val segments = pkg.split('.').toSet()
        if (segments.any { it in bankMarkers } || bankMarkers.any { app.contains(it) }) {
            return SourceChannel.BANK_APP
        }

        return SourceChannel.OTHER
    }

    fun isUpiApp(sourceApp: String): Boolean {
        return classifySourceChannel("", sourceApp) == SourceChannel.UPI_APP
    }

    fun isSmsApp(sourceApp: String): Boolean {
        val ch = classifySourceChannel("", sourceApp)
        return ch == SourceChannel.BANK_SMS || ch == SourceChannel.BANK_APP
    }

    private fun isGenericMerchant(merchant: String): Boolean {
        return merchant.trim().lowercase() in GENERIC_MERCHANTS
    }

    private fun areMerchantsCompatible(m1: String, m2: String): Boolean {
        if (isGenericMerchant(m1) || isGenericMerchant(m2)) return true
        val n1 = m1.trim().lowercase()
        val n2 = m2.trim().lowercase()
        return n1 == n2 || n1.contains(n2) || n2.contains(n1)
    }

    fun mergeEnrichedTransaction(existing: Transaction, incoming: Transaction): Transaction {
        val bestRef = existing.referenceId?.takeIf { it.isNotBlank() }
            ?: incoming.referenceId?.takeIf { it.isNotBlank() }
            ?: extractNormalizedReferenceId(existing.description)
            ?: extractNormalizedReferenceId(incoming.description)

        val bestMerchant = when {
            !isGenericMerchant(existing.merchant) && isGenericMerchant(incoming.merchant) -> existing.merchant
            isGenericMerchant(existing.merchant) && !isGenericMerchant(incoming.merchant) -> incoming.merchant
            incoming.merchant.length > existing.merchant.length && !isGenericMerchant(incoming.merchant) -> incoming.merchant
            else -> existing.merchant
        }

        val combinedSources = listOf(existing.sourceApp, incoming.sourceApp)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" + ")

        val combinedRaw = listOf(existing.rawNotificationText, incoming.rawNotificationText)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString("\n---\n")

        val bestDescription = when {
            bestRef != null && !existing.description.contains(bestRef, ignoreCase = true) ->
                if (existing.description.isBlank()) "Ref: $bestRef" else "${existing.description} • Ref: $bestRef"
            existing.description.isNotBlank() -> existing.description
            else -> incoming.description
        }

        val bestTime = minOf(existing.transactionTime, incoming.transactionTime)
        val bestChannel = if (existing.sourceChannel == SourceChannel.UPI_APP) existing.sourceChannel else incoming.sourceChannel

        return existing.copy(
            merchant = bestMerchant,
            description = bestDescription,
            referenceId = bestRef,
            sourceApp = combinedSources.ifBlank { existing.sourceApp },
            sourceChannel = bestChannel,
            rawNotificationText = combinedRaw,
            classificationUncertain = existing.classificationUncertain && incoming.classificationUncertain,
            transactionTime = bestTime,
            updatedAt = System.currentTimeMillis()
        )
    }

    fun evaluateDuplicate(
        existing: Transaction,
        incoming: Transaction,
        windowMs: Long = DEFAULT_DEDUP_WINDOW_MS,
        incomingNormalizedText: String = "",
        recentNormalizedTexts: Set<String> = emptySet()
    ): DeduplicationDecision {
        if (existing.type != incoming.type) {
            return DeduplicationDecision(false, "Different transaction direction")
        }
        if (kotlin.math.abs(existing.amount - incoming.amount) >= 0.01) {
            return DeduplicationDecision(false, "Different amount")
        }

        val existingRef = existing.referenceId?.takeIf { it.isNotBlank() }
            ?: extractNormalizedReferenceId(existing.description)
        val incomingRef = incoming.referenceId?.takeIf { it.isNotBlank() }
            ?: extractNormalizedReferenceId(incoming.description)

        // Rule: Conflicting explicit UPI reference IDs NEVER merge
        if (existingRef != null && incomingRef != null && existingRef != incomingRef) {
            return DeduplicationDecision(false, "Conflicting explicit reference IDs")
        }

        // Primary deduplication: Matching explicit UPI reference ID
        if (existingRef != null && incomingRef != null && existingRef == incomingRef) {
            return DeduplicationDecision(
                isDuplicate = true,
                reason = "Matching UPI reference ID",
                enrichedTransaction = mergeEnrichedTransaction(existing, incoming)
            )
        }

        // Exact identical normalised notification text within window
        val timeDiff = kotlin.math.abs(incoming.detectedTime - existing.detectedTime)
        if (timeDiff <= windowMs && incomingNormalizedText.isNotBlank() && incomingNormalizedText in recentNormalizedTexts) {
            return DeduplicationDecision(
                isDuplicate = true,
                reason = "Identical normalised notification text",
                enrichedTransaction = mergeEnrichedTransaction(existing, incoming)
            )
        }

        // Secondary deduplication: conservative cross-channel matching within window
        if (timeDiff > windowMs) {
            return DeduplicationDecision(false, "Outside deduplication window")
        }

        val existingChannel = if (existing.sourceChannel != SourceChannel.OTHER) {
            existing.sourceChannel
        } else {
            classifySourceChannel(existing.sourcePackage, existing.sourceApp)
        }
        val incomingChannel = if (incoming.sourceChannel != SourceChannel.OTHER) {
            incoming.sourceChannel
        } else {
            classifySourceChannel(incoming.sourcePackage, incoming.sourceApp)
        }

        val isCrossChannel = (existingChannel == SourceChannel.UPI_APP &&
            (incomingChannel == SourceChannel.BANK_SMS || incomingChannel == SourceChannel.BANK_APP)) ||
            (incomingChannel == SourceChannel.UPI_APP &&
                (existingChannel == SourceChannel.BANK_SMS || existingChannel == SourceChannel.BANK_APP))

        if (!isCrossChannel) {
            return DeduplicationDecision(false, "Same channel without matching reference ID")
        }

        if (!areMerchantsCompatible(existing.merchant, incoming.merchant)) {
            return DeduplicationDecision(false, "Incompatible merchants across channels")
        }

        return DeduplicationDecision(
            isDuplicate = true,
            reason = "Cross-channel secondary match",
            enrichedTransaction = mergeEnrichedTransaction(existing, incoming)
        )
    }

    /**
     * Pure-Kotlin deduplication check between an incoming transaction and an existing recent transaction
     * with the same type and amount within the dedup window.
     */
    fun isDuplicatePair(
        incomingSourceApp: String,
        incomingDescription: String,
        existingSourceApp: String,
        existingDescription: String,
        incomingNormalizedText: String = "",
        recentNormalizedTexts: Set<String> = emptySet()
    ): Boolean {
        val now = System.currentTimeMillis()
        val existing = Transaction(
            amount = 1.0,
            merchant = "Merchant",
            description = existingDescription,
            sourceApp = existingSourceApp,
            sourceChannel = classifySourceChannel("", existingSourceApp),
            referenceId = extractNormalizedReferenceId(existingDescription),
            detectedTime = now
        )
        val incoming = Transaction(
            amount = 1.0,
            merchant = "Merchant",
            description = incomingDescription,
            sourceApp = incomingSourceApp,
            sourceChannel = classifySourceChannel("", incomingSourceApp),
            referenceId = extractNormalizedReferenceId(incomingDescription),
            detectedTime = now
        )
        return evaluateDuplicate(
            existing = existing,
            incoming = incoming,
            incomingNormalizedText = incomingNormalizedText,
            recentNormalizedTexts = recentNormalizedTexts
        ).isDuplicate
    }

    private fun resolveAppName(packageName: String): String {
        return when {
            packageName.contains("nbu.paisa") -> "Google Pay"
            packageName.contains("phonepe") -> "PhonePe"
            packageName.contains("paytm") -> "Paytm"
            packageName.contains("dreamplug") -> "CRED"
            packageName.contains("npci") -> "BHIM"
            packageName.contains("messaging") || packageName.contains("sms") || packageName.endsWith(".mms") -> "Bank SMS"
            classifySourceChannel(packageName) == SourceChannel.BANK_APP -> "Bank App"
            else -> "Financial App"
        }
    }
}
