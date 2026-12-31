package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.model.TransactionType
import com.example.data.model.UiState
import com.example.data.model.WalletTransaction
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.TransactionRowCard

private enum class TxFilter(val labelAr: String, val labelEn: String) {
    ALL("الكل", "All"),
    SENT("مرسلة", "Sent"),
    RECEIVED("مستلمة", "Received"),
    FINES("غرامات", "Fines"),
    QUIZ("مكافآت", "Rewards"),
    ADMIN("إدارية", "Admin");

    fun label(isArabic: Boolean): String = if (isArabic) labelAr else labelEn
}

@Composable
fun TransactionsScreen(
    currentUserId: String,
    transactionsState: UiState<List<WalletTransaction>>,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(TxFilter.ALL) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (isArabic) "سجل المعاملات" else "Transaction History",
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = {
                Text(
                    if (isArabic) "ابحث بالاسم أو اسم المستخدم أو الملاحظة..."
                    else "Search by name, username, or note..."
                )
            },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("tx_search_input"),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TxFilter.entries.forEach { filter ->
                FilterChip(
                    selected = activeFilter == filter,
                    onClick = { activeFilter = filter },
                    label = { Text(filter.label(isArabic)) },
                )
            }
        }

        when (transactionsState) {
            is UiState.Loading -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                }
            }

            is UiState.Error -> {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = transactionsState.message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }

            is UiState.Success -> {
                val filtered = remember(transactionsState.data, searchQuery, activeFilter) {
                    val q = searchQuery.trim().lowercase()
                    transactionsState.data.filter { tx ->
                        val matchesFilter = when (activeFilter) {
                            TxFilter.ALL -> true
                            TxFilter.SENT -> (
                                tx.parsedType == TransactionType.TRANSFER ||
                                    tx.parsedType == TransactionType.CARD_PAYMENT ||
                                    tx.parsedType == TransactionType.LAND_TRANSFER ||
                                    tx.parsedType == TransactionType.ID_RENEWAL ||
                                    tx.parsedType == TransactionType.FINE_PAYMENT
                                ) && tx.senderId == currentUserId
                            TxFilter.RECEIVED -> (
                                tx.parsedType == TransactionType.TRANSFER ||
                                    tx.parsedType == TransactionType.CARD_PAYMENT ||
                                    tx.parsedType == TransactionType.LAND_TRANSFER
                                ) && tx.recipientId == currentUserId
                            TxFilter.FINES -> tx.parsedType == TransactionType.FINE_PAYMENT
                            TxFilter.QUIZ -> tx.parsedType == TransactionType.QUIZ_REWARD
                            TxFilter.ADMIN -> tx.parsedType == TransactionType.ADMIN_ADJUST ||
                                tx.parsedType == TransactionType.ADMIN_DEPOSIT ||
                                tx.parsedType == TransactionType.CARD_WITHDRAW
                        }
                        val matchesQuery = q.isBlank() ||
                            tx.senderName.lowercase().contains(q) ||
                            tx.recipientName.lowercase().contains(q) ||
                            tx.senderUsername.lowercase().contains(q) ||
                            tx.recipientUsername.lowercase().contains(q) ||
                            tx.note.lowercase().contains(q) ||
                            tx.referenceNumber.lowercase().contains(q)
                        matchesFilter && matchesQuery
                    }
                }

                if (filtered.isEmpty()) {
                    EmptyStatePanel(
                        icon = Icons.Rounded.ReceiptLong,
                        title = if (isArabic) "لا توجد معاملات مطابقة" else "No matching transactions",
                        description = if (isArabic) {
                            "جرّب تغيير كلمة البحث أو نوع التصفية."
                        } else {
                            "Try changing your search term or filter."
                        },
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(filtered, key = { it.docId }) { tx ->
                            TransactionRowCard(
                                transaction = tx,
                                currentUserId = currentUserId,
                            )
                        }
                    }
                }
            }
        }
    }
}
