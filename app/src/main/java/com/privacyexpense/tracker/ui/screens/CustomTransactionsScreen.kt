package com.privacyexpense.tracker.ui.screens

import java.util.Locale
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import com.privacyexpense.tracker.data.security.CsvExportHelper
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import com.privacyexpense.tracker.data.model.Category
import com.privacyexpense.tracker.data.model.Transaction
import com.privacyexpense.tracker.data.model.TransactionStatus
import com.privacyexpense.tracker.data.model.TransactionType
import com.privacyexpense.tracker.ui.theme.PennyTheme
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import com.privacyexpense.tracker.ui.theme.CategoryIconMapper
import com.privacyexpense.tracker.ui.theme.CatClothes
import com.privacyexpense.tracker.ui.theme.CatCollege
import com.privacyexpense.tracker.ui.theme.CatFood
import com.privacyexpense.tracker.ui.theme.CatGroceries
import com.privacyexpense.tracker.ui.theme.CatOthers
import com.privacyexpense.tracker.ui.theme.CatTravel

@Composable
fun CustomTransactionsScreen(
    pendingTransactions: List<Transaction>,
    savedTransactions: List<Transaction>,
    deletedTransactions: List<Transaction> = emptyList(),
    categories: List<Category>,
    initialAddNote: String? = null,
    onConsumeInitialAddNote: () -> Unit = {},
    onCategorizeTransaction: (transactionId: Long, categoryId: Long, categoryName: String) -> Unit,
    onDeleteTransaction: (transactionId: Long) -> Unit,
    onRestoreDeletedTransaction: (transactionId: Long) -> Unit = {},
    onMarkAsFake: (Transaction) -> Unit = {},
    onAlreadyCategorized: (transactionId: Long) -> Unit = {},
    onUpdateTransaction: (Transaction) -> Unit = {},
    onSwitchTransactionType: (Long) -> Unit = {},
    onAddManualTransaction: (Transaction) -> Unit,
    onBackToHome: () -> Unit
) {
    // Intercept back button to return to Home
    BackHandler {
        onBackToHome()
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedPendingTransaction by remember { mutableStateOf<Transaction?>(null) }
    var viewingTransactionDetail by remember { mutableStateOf<Transaction?>(null) }
    var isAddingManualTransaction by remember { mutableStateOf(false) }
    var prefillAddMerchant by remember { mutableStateOf("") }
    var showRecentlyDeletedDialog by remember { mutableStateOf(false) }

    LaunchedEffect(initialAddNote) {
        if (!initialAddNote.isNullOrBlank()) {
            prefillAddMerchant = initialAddNote.take(80)
            isAddingManualTransaction = true
            onConsumeInitialAddNote()
        }
    }

    fun showUndoSnackbar(txId: Long, message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val res = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (res == SnackbarResult.ActionPerformed) {
                onRestoreDeletedTransaction(txId)
            }
        }
    }

    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf("All") } // "All", "Debits", "Credits"
    var selectedMonth by remember { mutableStateOf("All") }

    val monthFormat = remember { SimpleDateFormat("MMM yyyy", Locale.US) }
    val availableMonths = remember(savedTransactions) {
        listOf("All") + savedTransactions
            .map { monthFormat.format(Date(it.transactionTime)) }
            .distinct()
    }

    val monthFilteredSaved = remember(savedTransactions, selectedMonth) {
        if (selectedMonth == "All") savedTransactions
        else savedTransactions.filter { monthFormat.format(Date(it.transactionTime)) == selectedMonth }
    }

    val debitedTransactions = monthFilteredSaved.filter { tx ->
        tx.type == TransactionType.DEBIT &&
                (tx.merchant.contains(searchQuery, ignoreCase = true) ||
                        (tx.categoryName ?: "").contains(searchQuery, ignoreCase = true) ||
                        tx.amount.toString().contains(searchQuery))
    }

    val creditedTransactions = monthFilteredSaved.filter { tx ->
        tx.type == TransactionType.CREDIT &&
                (tx.merchant.contains(searchQuery, ignoreCase = true) ||
                        (tx.categoryName ?: "").contains(searchQuery, ignoreCase = true) ||
                        tx.amount.toString().contains(searchQuery))
    }

    val totalSpent = monthFilteredSaved
        .filter { it.type == TransactionType.DEBIT }
        .sumOf { it.amount }

    val totalCredited = monthFilteredSaved
        .filter { it.type == TransactionType.CREDIT }
        .sumOf { it.amount }

    val categorySummary = remember(monthFilteredSaved) {
        monthFilteredSaved
            .filter { it.type == TransactionType.DEBIT }
            .groupBy { it.categoryName?.ifBlank { "Others" } ?: "Others" }
            .mapValues { (_, list) -> list.sumOf { it.amount } }
            .entries
            .sortedByDescending { it.value }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PennyTheme.colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Ambient warm glow in top-left matching user's Canva design
        Box(
            modifier = Modifier
                .size(320.dp)
                .offset(x = (-80).dp, y = (-80).dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            PennyTheme.colors.glow.copy(alpha = 0.50f),
                            PennyTheme.colors.glow.copy(alpha = 0.18f),
                            Color.Transparent
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState())
        ) {
            // Top Navigation Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "← Home",
                    fontSize = 14.sp,
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.Medium,
                    color = PennyTheme.colors.textPrimary,
                    modifier = Modifier.clickable(onClick = onBackToHome)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Export చరిత్ర Button
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, Color.LightGray, RoundedCornerShape(8.dp))
                            .clickable {
                                if (monthFilteredSaved.isEmpty()) {
                                    Toast.makeText(context, "No saved transactions to export", Toast.LENGTH_SHORT).show()
                                } else {
                                    try {
                                        val csv = CsvExportHelper.buildTransactionsCsv(monthFilteredSaved)
                                        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
                                        val dateTag = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                                        val csvFile = File(exportsDir, "pennyplaner-transactions-$dateTag.csv")
                                        csvFile.writeText(csv, Charsets.UTF_8)
                                        val uri = FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            csvFile
                                        )
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/csv"
                                            putExtra(Intent.EXTRA_SUBJECT, "Penny Planer - Transactions ($dateTag).csv")
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(shareIntent, "Export చరిత్ర (Transactions Statement)"))
                                    } catch (e: Exception) {
                                        Toast.makeText(context, "Export failed: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "Export చరిత్ర",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = PennyTheme.colors.textPrimary
                        )
                    }

                    // Quick Add Button
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, PennyTheme.colors.border, RoundedCornerShape(8.dp))
                            .clickable { isAddingManualTransaction = true }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "+ Add",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = PennyTheme.colors.textPrimary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // TITLE: TRANSCTIONS (Exact Canva design title)
            Text(
                text = "TRANSCTIONS",
                fontSize = 24.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp,
                color = PennyTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(16.dp))

            // ELEVATED DESIGN: Total Spent & Credited Summary Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, PennyTheme.colors.borderSubtle, RoundedCornerShape(14.dp)),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = PennyTheme.colors.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Total Spent",
                            fontSize = 11.sp,
                            fontStyle = FontStyle.Italic,
                            color = PennyTheme.colors.textSecondary
                        )
                        Text(
                            text = "₹${formatAmount(totalSpent)}",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = PennyTheme.colors.textPrimary
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "Total Received",
                            fontSize = 11.sp,
                            fontStyle = FontStyle.Italic,
                            color = PennyTheme.colors.textSecondary
                        )
                        Text(
                            text = "+₹${formatAmount(totalCredited)}",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF047857)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // SECTION 1: Pending (Italic font from Canva screen)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pending",
                    fontSize = 15.sp,
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.SemiBold,
                    color = PennyTheme.colors.textPrimary
                )

                if (pendingTransactions.isNotEmpty()) {
                    Text(
                        text = "${pendingTransactions.size} require category",
                        fontSize = 11.sp,
                        color = Color(0xFFD97706)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (pendingTransactions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, PennyTheme.colors.borderSubtle, RoundedCornerShape(10.dp))
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No pending transactions. All caught up!",
                        fontSize = 11.sp,
                        fontStyle = FontStyle.Italic,
                        color = PennyTheme.colors.textSecondary
                    )
                }
            } else {
                pendingTransactions.forEach { tx ->
                    PendingCard(
                        transaction = tx,
                        onCategorizeClick = { selectedPendingTransaction = tx },
                        onSwitchTypeClick = { onSwitchTransactionType(tx.id) },
                        onMarkAsFakeClick = {
                            onMarkAsFake(tx)
                            showUndoSnackbar(tx.id, "Marked as not a payment")
                        }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // SECTION 2: Last Transactions (Bold subheader from Canva screen)
            Text(
                text = "Last Transactions",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = PennyTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Clean Search Bar & Filter Chips
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search merchant or reason...", fontSize = 12.sp, color = PennyTheme.colors.textSecondary) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = PennyTheme.colors.border,
                    unfocusedBorderColor = Color.LightGray.copy(alpha = 0.8f)
                ),
                shape = RoundedCornerShape(8.dp)
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Month Filter Chips
            if (availableMonths.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableMonths.forEach { month ->
                        FilterChip(text = month, isSelected = selectedMonth == month) {
                            selectedMonth = month
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            // Category-wise Spending Summary
            if (categorySummary.isNotEmpty()) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, PennyTheme.colors.borderSubtle, RoundedCornerShape(12.dp)),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = PennyTheme.colors.surface)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Category Spending Summary (${if (selectedMonth == "All") "All Months" else selectedMonth})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = PennyTheme.colors.textPrimary
                        )
                        categorySummary.forEach { (catName, sum) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(text = catName, fontSize = 11.sp, color = PennyTheme.colors.textSecondary)
                                Text(text = "₹${formatAmount(sum)}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = PennyTheme.colors.textPrimary)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            // Filter Chips (All, Debits, Credits, Recently Deleted)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(text = "All", isSelected = activeFilter == "All") { activeFilter = "All" }
                FilterChip(text = "Debits (${debitedTransactions.size})", isSelected = activeFilter == "Debits") { activeFilter = "Debits" }
                FilterChip(text = "Credits (${creditedTransactions.size})", isSelected = activeFilter == "Credits") { activeFilter = "Credits" }
                if (deletedTransactions.isNotEmpty()) {
                    FilterChip(
                        text = "Recently deleted (${deletedTransactions.size})",
                        isSelected = false
                    ) { showRecentlyDeletedDialog = true }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // SECTION 3: TWO BORDERED TABLES (Debited & Credited)
            if (activeFilter == "All" || activeFilter == "Debits") {
                BorderedTransactionTable(
                    title = "Debited (Expenses)",
                    partyHeader = "Debited to",
                    isCredit = false,
                    transactions = debitedTransactions,
                    onRowClick = { tx -> viewingTransactionDetail = tx }
                )
            }

            if (activeFilter == "All") {
                Spacer(modifier = Modifier.height(20.dp))
            }

            if (activeFilter == "All" || activeFilter == "Credits") {
                BorderedTransactionTable(
                    title = "Credited (Income)",
                    partyHeader = "Credited from",
                    isCredit = true,
                    transactions = creditedTransactions,
                    onRowClick = { tx -> viewingTransactionDetail = tx }
                )
            }

            Spacer(modifier = Modifier.height(40.dp))
        }

        // SLIDE-UP CATEGORY SELECTION SHEET (Storyboard Screen 10)
        AnimatedVisibility(
            visible = selectedPendingTransaction != null,
            enter = fadeIn() + slideInVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy)) { it },
            exit = fadeOut() + slideOutVertically { it }
        ) {
            selectedPendingTransaction?.let { tx ->
                CategorySelectionSheet(
                    transaction = tx,
                    categories = categories,
                    onSelectCategory = { cat ->
                        onCategorizeTransaction(tx.id, cat.id, cat.name)
                        selectedPendingTransaction = null
                    },
                    onAlreadyCategorized = {
                        onAlreadyCategorized(tx.id)
                        selectedPendingTransaction = null
                        showUndoSnackbar(tx.id, "Marked as duplicate")
                    },
                    onMarkAsFake = {
                        onMarkAsFake(tx)
                        selectedPendingTransaction = null
                        showUndoSnackbar(tx.id, "Marked as not a payment")
                    },
                    onDismiss = { selectedPendingTransaction = null }
                )
            }
        }

        // TRANSACTION DETAIL & EDIT / DELETE MODAL
        AnimatedVisibility(
            visible = viewingTransactionDetail != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            viewingTransactionDetail?.let { tx ->
                TransactionDetailDialog(
                    transaction = tx,
                    categories = categories,
                    onUpdate = { updatedTx ->
                        onUpdateTransaction(updatedTx)
                        viewingTransactionDetail = null
                    },
                    onSwitchType = {
                        onSwitchTransactionType(tx.id)
                        viewingTransactionDetail = null
                    },
                    onDelete = {
                        onDeleteTransaction(tx.id)
                        viewingTransactionDetail = null
                        showUndoSnackbar(tx.id, "Transaction deleted")
                    },
                    onDismiss = { viewingTransactionDetail = null }
                )
            }
        }

        // MANUAL ADD TRANSACTION MODAL
        AnimatedVisibility(
            visible = isAddingManualTransaction,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            AddTransactionDialog(
                categories = categories,
                initialMerchant = prefillAddMerchant,
                onAdd = { newTx ->
                    onAddManualTransaction(newTx)
                    prefillAddMerchant = ""
                    isAddingManualTransaction = false
                },
                onDismiss = {
                    prefillAddMerchant = ""
                    isAddingManualTransaction = false
                }
            )
        }

        if (showRecentlyDeletedDialog) {
            AlertDialog(
                onDismissRequest = { showRecentlyDeletedDialog = false },
                title = { Text("Recently Deleted") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (deletedTransactions.isEmpty()) {
                            Text("No deleted transactions.", fontSize = 12.sp, color = PennyTheme.colors.textSecondary)
                        } else {
                            deletedTransactions.forEach { dtx ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, PennyTheme.colors.borderSubtle, RoundedCornerShape(8.dp))
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${dtx.merchant} • ₹${formatAmount(dtx.amount)}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PennyTheme.colors.textPrimary
                                        )
                                        Text(text = dtx.type.name, fontSize = 10.sp, color = PennyTheme.colors.textSecondary)
                                    }
                                    TextButton(onClick = { onRestoreDeletedTransaction(dtx.id) }) {
                                        Text("Restore", fontWeight = FontWeight.Bold, color = Color(0xFF065F46))
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showRecentlyDeletedDialog = false }) { Text("Close") }
                }
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp)
        )
    }
}

@Composable
private fun PillBadge(text: String, isHighlight: Boolean) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (isHighlight) Color(0xFFFEF3C7) else PennyTheme.colors.borderSubtle)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (isHighlight) Color(0xFFB45309) else PennyTheme.colors.textPrimary
        )
    }
}

@Composable
private fun FilterChip(text: String, isSelected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .border(1.dp, if (isSelected) PennyTheme.colors.border else Color.LightGray, RoundedCornerShape(6.dp))
            .background(if (isSelected) PennyTheme.colors.border else Color.White)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (isSelected) (if (PennyTheme.colors.isDark) PennyTheme.colors.onGold else Color.White) else PennyTheme.colors.textPrimary
        )
    }
}

@Composable
private fun PendingCard(
    transaction: Transaction,
    onCategorizeClick: () -> Unit,
    onSwitchTypeClick: () -> Unit = {},
    onMarkAsFakeClick: () -> Unit = {}
) {
    val isCredit = transaction.type == TransactionType.CREDIT
    val directionColor = if (isCredit) Color(0xFF059669) else Color(0xFFDC2626)
    val directionLabel = if (isCredit) "RECEIVED / CREDITED" else "PAID / DEBITED"
    val amountDisplay = (if (isCredit) "+₹" else "-₹") + formatAmount(transaction.amount)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color.LightGray.copy(alpha = 0.8f), RoundedCornerShape(12.dp)),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = PennyTheme.colors.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = directionLabel,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = directionColor
                    )
                    Text(
                        text = amountDisplay,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = directionColor
                    )
                    Text(
                        text = transaction.merchant,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = PennyTheme.colors.textPrimary.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!transaction.referenceId.isNullOrBlank()) {
                        Text(
                            text = "UPI Ref: ${transaction.referenceId}",
                            fontSize = 10.sp,
                            color = PennyTheme.colors.textSecondary
                        )
                    }
                    if (transaction.classificationUncertain) {
                        Text(
                            text = "Uncertain direction — tap Switch if needed",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFD97706)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(PennyTheme.colors.border)
                        .clickable(onClick = onCategorizeClick)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Categorize",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = (if (PennyTheme.colors.isDark) PennyTheme.colors.onGold else Color.White)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, directionColor.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .clickable(onClick = onSwitchTypeClick)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Switch Debit/Credit",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = directionColor
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, Color(0xFFFCA5A5), RoundedCornerShape(8.dp))
                        .clickable(onClick = onMarkAsFakeClick)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Not a payment",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFDC2626)
                    )
                }
            }
        }
    }
}

@Composable
private fun BorderedTransactionTable(
    title: String,
    partyHeader: String,
    isCredit: Boolean,
    transactions: List<Transaction>,
    onRowClick: (Transaction) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        // Table Subheader Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isCredit) Color(0xFF059669) else PennyTheme.colors.border)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = PennyTheme.colors.textPrimary
                )
            }
            Text(
                text = "${transactions.size} records",
                fontSize = 11.sp,
                fontStyle = FontStyle.Italic,
                color = PennyTheme.colors.textSecondary
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Outer bold border
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(2.dp, PennyTheme.colors.border)
                .background(PennyTheme.colors.background)
        ) {
            // Table Header: amount | Date & Time | partyHeader (Debited to / Credited from) | Reasons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .background(PennyTheme.colors.surface),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "amount",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = PennyTheme.colors.textPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(0.25f)
                        .padding(vertical = 8.dp)
                )
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(PennyTheme.colors.border)
                )
                Text(
                    text = "Date & Time",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = PennyTheme.colors.textPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(0.24f)
                        .padding(vertical = 8.dp)
                )
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(PennyTheme.colors.border)
                )
                Text(
                    text = partyHeader,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = PennyTheme.colors.textPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(0.28f)
                        .padding(vertical = 8.dp)
                )
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(PennyTheme.colors.border)
                )
                Text(
                    text = "Reasons",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = PennyTheme.colors.textPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(0.23f)
                        .padding(vertical = 8.dp)
                )
            }

            // Horizontal divider under header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(PennyTheme.colors.border)
            )

            // Transactions Rows
            if (transactions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (isCredit) "No credited transactions found" else "No debited transactions found",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = PennyTheme.colors.textPrimary
                        )
                        Text(
                            text = if (isCredit) "Incoming UPI/bank credits will appear here" else "Payments from Google Pay/PhonePe will appear here",
                            fontSize = 10.sp,
                            fontStyle = FontStyle.Italic,
                            color = PennyTheme.colors.textSecondary
                        )
                    }
                }
            } else {
                val dateFormat = java.text.SimpleDateFormat("dd MMM", java.util.Locale.getDefault())
                val timeFormat = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.getDefault())

                transactions.forEach { tx ->
                    val txDate = java.util.Date(tx.transactionTime)
                    val dateStr = if (tx.transactionTime > 0) dateFormat.format(txDate) else "Today"
                    val timeStr = if (tx.transactionTime > 0) timeFormat.format(txDate) else ""

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .clickable { onRowClick(tx) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Amount with credit/debit indicator
                        Text(
                            text = (if (isCredit) "+₹" else "-₹") + formatAmount(tx.amount),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isCredit) Color(0xFF059669) else Color(0xFFDC2626),
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .weight(0.25f)
                                .padding(vertical = 8.dp)
                        )
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .fillMaxHeight()
                                .background(PennyTheme.colors.border)
                        )
                        // Date & Time Column
                        Column(
                            modifier = Modifier
                                .weight(0.24f)
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = dateStr,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = PennyTheme.colors.textPrimary,
                                textAlign = TextAlign.Center
                            )
                            if (timeStr.isNotEmpty()) {
                                Text(
                                    text = timeStr,
                                    fontSize = 9.sp,
                                    color = PennyTheme.colors.textSecondary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .fillMaxHeight()
                                .background(PennyTheme.colors.border)
                        )
                        Text(
                            text = tx.merchant,
                            fontSize = 11.sp,
                            color = PennyTheme.colors.textPrimary,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(0.28f)
                                .padding(horizontal = 4.dp, vertical = 8.dp)
                        )
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .fillMaxHeight()
                                .background(PennyTheme.colors.border)
                        )
                        Text(
                            text = tx.categoryName ?: "Others",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = PennyTheme.colors.textPrimary,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(0.23f)
                                .padding(vertical = 8.dp)
                        )
                    }

                    // Row horizontal divider
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(PennyTheme.colors.border)
                    )
                }
            }
        }
    }
}

@Composable
private fun CategorySelectionSheet(
    transaction: Transaction,
    categories: List<Category>,
    onSelectCategory: (Category) -> Unit,
    onAlreadyCategorized: () -> Unit = {},
    onMarkAsFake: () -> Unit = {},
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            colors = CardDefaults.cardColors(containerColor = PennyTheme.colors.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 38.dp, height = 4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.LightGray)
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "Select Category",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = PennyTheme.colors.textPrimary
                )
                Text(
                    text = "₹${formatAmount(transaction.amount)} • ${transaction.merchant}",
                    fontSize = 12.sp,
                    color = PennyTheme.colors.textSecondary
                )

                Spacer(modifier = Modifier.height(20.dp))

                // 6 Category Circular Icons
                val defaultCategoryDisplay = listOf(
                    Triple("Food", CatFood, "🍴"),
                    Triple("Groceries", CatGroceries, "🛍️"),
                    Triple("Clothes", CatClothes, "👕"),
                    Triple("Travel", CatTravel, "✈️"),
                    Triple("College", CatCollege, "🎓"),
                    Triple("Others", CatOthers, "✨")
                )

                Column(modifier = Modifier.fillMaxWidth()) {
                    for (row in 0..1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            for (col in 0..2) {
                                val idx = row * 3 + col
                                val (name, color, emoji) = defaultCategoryDisplay[idx]
                                val matchedCat = categories.find { it.name.equals(name, true) }
                                    ?: Category(id = (idx + 1).toLong(), name = name)

                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .clickable { onSelectCategory(matchedCat) }
                                        .padding(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(CircleShape)
                                            .background(color.copy(alpha = 0.20f))
                                            .border(1.5.dp, color, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(text = emoji, fontSize = 22.sp)
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = name,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = PennyTheme.colors.textPrimary
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Action: Already Categorized
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, Color(0xFFD1D5DB), RoundedCornerShape(10.dp))
                        .clickable(onClick = onAlreadyCategorized),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "🔁 Already Categorized (Duplicate)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF374151)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Action: Fake Transaction
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFFEF2F2))
                        .border(1.dp, Color(0xFFFECACA), RoundedCornerShape(10.dp))
                        .clickable(onClick = onMarkAsFake),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "🚫 Fake Transaction (Spam / Promo)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFDC2626)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, Color.LightGray, RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Cancel",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = PennyTheme.colors.textPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun TransactionDetailDialog(
    transaction: Transaction,
    categories: List<Category>,
    onUpdate: (Transaction) -> Unit,
    onSwitchType: () -> Unit = {},
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var amountText by remember { mutableStateOf(transaction.amount.toString()) }
    var merchantText by remember { mutableStateOf(transaction.merchant) }
    var selectedCat by remember { mutableStateOf<Category?>(categories.find { it.id == transaction.categoryId || it.name.equals(transaction.categoryName, ignoreCase = true) } ?: categories.firstOrNull()) }
    var txType by remember { mutableStateOf(transaction.type) }
    var descriptionText by remember { mutableStateOf(transaction.description) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = PennyTheme.colors.surface),
            border = androidx.compose.foundation.BorderStroke(2.dp, PennyTheme.colors.border)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Edit Transaction",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = PennyTheme.colors.textPrimary
                    )

                    Text(
                        text = "✕",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = PennyTheme.colors.textSecondary,
                        modifier = Modifier
                            .clickable(onClick = onDismiss)
                            .padding(4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Type Toggle (Debited vs Credited)
                Text(text = "Transaction Type", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PennyTheme.colors.textPrimary)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Debit Chip
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.5.dp, if (txType == TransactionType.DEBIT) Color(0xFFDC2626) else Color.LightGray, RoundedCornerShape(8.dp))
                            .background(if (txType == TransactionType.DEBIT) Color(0xFFDC2626) else Color.White)
                            .clickable { txType = TransactionType.DEBIT }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "PAID / DEBITED",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (txType == TransactionType.DEBIT) Color.White else PennyTheme.colors.textPrimary
                        )
                    }

                    // Credit Chip
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.5.dp, if (txType == TransactionType.CREDIT) Color(0xFF059669) else Color.LightGray, RoundedCornerShape(8.dp))
                            .background(if (txType == TransactionType.CREDIT) Color(0xFF059669) else Color.White)
                            .clickable { txType = TransactionType.CREDIT }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "RECEIVED / CREDITED",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (txType == TransactionType.CREDIT) Color.White else PennyTheme.colors.textPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                TextButton(onClick = onSwitchType) {
                    Text("⚡ Quick Switch Debit/Credit", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PennyTheme.colors.border)
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Amount Input
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount (₹)") },
                    placeholder = { Text("e.g. 500") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PennyTheme.colors.border,
                        unfocusedBorderColor = Color.LightGray
                    )
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Merchant / Party Input
                OutlinedTextField(
                    value = merchantText,
                    onValueChange = { merchantText = it },
                    label = { Text(if (txType == TransactionType.CREDIT) "Received From (Sender)" else "Paid To (Merchant)") },
                    placeholder = { Text("e.g. Reliance Fresh, Ramesh") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PennyTheme.colors.border,
                        unfocusedBorderColor = Color.LightGray
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Reason / Category Selector
                Text(text = "Reason / Category", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PennyTheme.colors.textPrimary)
                Spacer(modifier = Modifier.height(6.dp))

                // Scrollable Category Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categories.forEach { cat ->
                        val isSel = selectedCat?.id == cat.id
                        val contentColor = if (isSel) (if (PennyTheme.colors.isDark) PennyTheme.colors.onGold else Color.White) else PennyTheme.colors.textPrimary
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.5.dp, if (isSel) PennyTheme.colors.border else Color.LightGray.copy(alpha = 0.8f), RoundedCornerShape(8.dp))
                                .background(if (isSel) PennyTheme.colors.border else PennyTheme.colors.surfaceElevated)
                                .clickable { selectedCat = cat }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    painter = painterResource(id = CategoryIconMapper.iconResFor(cat.iconKey, cat.name)),
                                    contentDescription = cat.name,
                                    tint = contentColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = cat.name,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                    color = contentColor
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Optional Note / Description
                OutlinedTextField(
                    value = descriptionText,
                    onValueChange = { descriptionText = it },
                    label = { Text("Notes (Optional)") },
                    placeholder = { Text("Add specific details...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PennyTheme.colors.border,
                        unfocusedBorderColor = Color.LightGray
                    )
                )

                Spacer(modifier = Modifier.height(16.dp))

                // UPI Reference ID & Copy Box
                val refId = transaction.referenceId?.takeIf { it.isNotBlank() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(PennyTheme.colors.surfaceElevated)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "UPI Reference ID", fontSize = 10.sp, color = PennyTheme.colors.textSecondary)
                        Text(
                            text = refId ?: "Reference ID unavailable",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (refId != null) PennyTheme.colors.textPrimary else PennyTheme.colors.textSecondary
                        )
                    }
                    if (refId != null) {
                        TextButton(onClick = {
                            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("UPI Reference ID", refId))
                            Toast.makeText(context, "Copied Reference ID: $refId", Toast.LENGTH_SHORT).show()
                        }) {
                            Text("Copy", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PennyTheme.colors.border)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Meta Info Box (Source App, Status)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(PennyTheme.colors.surfaceElevated)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Source: ${transaction.sourceApp.ifEmpty { "Bank Alert" }}",
                            fontSize = 11.sp,
                            color = PennyTheme.colors.textSecondary
                        )
                        Text(
                            text = "Status: ${transaction.status.name}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = PennyTheme.colors.textSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Actions: Save Changes and Delete
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Delete Button
                    Box(
                        modifier = Modifier
                            .weight(0.38f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.5.dp, Color(0xFFDC2626), RoundedCornerShape(8.dp))
                            .clickable(onClick = onDelete),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "Delete", color = Color(0xFFDC2626), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }

                    // Save Button
                    Box(
                        modifier = Modifier
                            .weight(0.62f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(PennyTheme.colors.border)
                            .clickable {
                                val amountVal = amountText.toDoubleOrNull()
                                if (amountVal != null && amountVal > 0 && merchantText.isNotBlank()) {
                                    val updated = transaction.copy(
                                        amount = amountVal,
                                        merchant = merchantText.trim(),
                                        categoryId = selectedCat?.id,
                                        categoryName = selectedCat?.name ?: "Others",
                                        type = txType,
                                        description = descriptionText.trim(),
                                        status = TransactionStatus.SAVED
                                    )
                                    onUpdate(updated)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "Save Changes", color = (if (PennyTheme.colors.isDark) PennyTheme.colors.onGold else Color.White), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AddTransactionDialog(
    categories: List<Category>,
    initialMerchant: String = "",
    onAdd: (Transaction) -> Unit,
    onDismiss: () -> Unit
) {
    var amountText by remember { mutableStateOf("") }
    var merchantText by remember(initialMerchant) { mutableStateOf(initialMerchant) }
    var selectedCat by remember { mutableStateOf<Category?>(categories.firstOrNull()) }
    var txType by remember { mutableStateOf(TransactionType.DEBIT) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.40f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = PennyTheme.colors.surface),
            border = androidx.compose.foundation.BorderStroke(1.5.dp, PennyTheme.colors.border)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "Add Transaction",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = PennyTheme.colors.textPrimary
                )

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount (₹)") },
                    placeholder = { Text("e.g. 250") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = merchantText,
                    onValueChange = { merchantText = it },
                    label = { Text("Paid To / Received From") },
                    placeholder = { Text("e.g. Cafe Coffee Day") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(text = "Category", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PennyTheme.colors.textPrimary)
                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.take(4).forEach { cat ->
                        val isSel = selectedCat?.id == cat.id
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .border(1.dp, if (isSel) PennyTheme.colors.border else Color.LightGray, RoundedCornerShape(6.dp))
                                .background(if (isSel) PennyTheme.colors.border else Color.White)
                                .clickable { selectedCat = cat }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = cat.name,
                                fontSize = 11.sp,
                                color = if (isSel) (if (PennyTheme.colors.isDark) PennyTheme.colors.onGold else Color.White) else PennyTheme.colors.textPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, Color.LightGray, RoundedCornerShape(8.dp))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "Cancel", fontSize = 12.sp, color = PennyTheme.colors.textPrimary)
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(PennyTheme.colors.border)
                            .clickable {
                                val amt = amountText.toDoubleOrNull()
                                if (amt != null && merchantText.isNotBlank()) {
                                    val newTx = Transaction(
                                        amount = amt,
                                        merchant = merchantText.trim(),
                                        categoryId = selectedCat?.id,
                                        categoryName = selectedCat?.name ?: "Others",
                                        type = txType,
                                        sourceApp = "Manual",
                                        status = TransactionStatus.SAVED
                                    )
                                    onAdd(newTx)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "Save", color = (if (PennyTheme.colors.isDark) PennyTheme.colors.onGold else Color.White), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, fontSize = 12.sp, color = PennyTheme.colors.textSecondary)
        Text(text = value, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PennyTheme.colors.textPrimary)
    }
}

private fun formatAmount(amount: Double): String {
    return if (amount % 1.0 == 0.0) {
        amount.toInt().toString()
    } else {
        String.format(Locale.US, "%.2f", amount)
    }
}
