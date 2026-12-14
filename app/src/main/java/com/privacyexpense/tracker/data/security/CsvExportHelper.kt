package com.privacyexpense.tracker.data.security

import com.privacyexpense.tracker.data.model.Transaction
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CsvExportHelper {
    private val FORMULA_PREFIXES = charArrayOf('=', '+', '-', '@')

    fun escapeAndNeutralizeCell(raw: String): String {
        val neutralized = if (raw.isNotEmpty() && raw[0] in FORMULA_PREFIXES) {
            "'$raw"
        } else {
            raw
        }
        val escaped = neutralized.replace("\"", "\"\"")
        return "\"$escaped\""
    }

    fun buildTransactionsCsv(transactions: List<Transaction>): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        return buildString {
            append(
                listOf("ID", "Amount", "Type", "Merchant", "Category", "Date", "Status", "Source")
                    .joinToString(",") { escapeAndNeutralizeCell(it) }
            )
            append("\n")
            for (tx in transactions) {
                val dateStr = sdf.format(Date(tx.transactionTime))
                val fields = listOf(
                    tx.id.toString(),
                    tx.amount.toString(),
                    tx.type.name,
                    tx.merchant,
                    tx.categoryName ?: "Others",
                    dateStr,
                    tx.status.name,
                    tx.sourceApp
                )
                append(fields.joinToString(",") { escapeAndNeutralizeCell(it) })
                append("\n")
            }
        }
    }
}
