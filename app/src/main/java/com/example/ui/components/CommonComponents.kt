package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.media.ImageEncodingHelper
import com.example.data.model.TransactionType
import com.example.data.model.WalletTransaction
import com.example.data.model.formatPoints
import com.example.ui.theme.AvatarPresetColors
import com.example.ui.theme.AdminIndigo
import com.example.ui.theme.Emerald800
import com.example.ui.theme.Emerald900
import com.example.ui.theme.ExpenseRed
import com.example.ui.theme.Gold400
import com.example.ui.theme.IncomeGreen
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.formatTimestampWestern
import com.google.firebase.Timestamp
import androidx.compose.runtime.remember
import androidx.compose.material.icons.rounded.Contactless

@Composable
fun BrandLogoBadge(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.onBackground,
        tonalElevation = 0.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.SwapHoriz,
                contentDescription = "شعار الأب تحويل",
                tint = MaterialTheme.colorScheme.background,
                modifier = Modifier.size(size * 0.56f),
            )
        }
    }
}

@Composable
fun UserAvatarBadge(
    displayName: String,
    avatarPreset: Int,
    photoUrl: String = "",
    avatarBase64: String = "",
    size: Dp = 48.dp,
    modifier: Modifier = Modifier,
) {
    val pair = AvatarPresetColors[avatarPreset.coerceIn(0, AvatarPresetColors.lastIndex)]
    val initial = displayName.trim().firstOrNull()?.uppercase() ?: "م"
    val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.ic_launcher_art) else null
    val base64Bitmap = remember(avatarBase64) {
        if (avatarBase64.isNotBlank()) ImageEncodingHelper.decodeBase64ToBitmap(avatarBase64) else null
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(pair.first, pair.second)))
            .border(1.5.dp, Color.White.copy(alpha = 0.35f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        when {
            base64Bitmap != null -> {
                Image(
                    bitmap = base64Bitmap.asImageBitmap(),
                    contentDescription = "صورة $displayName",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(size)
                        .clip(CircleShape),
                )
            }
            photoUrl.isNotBlank() -> {
                AsyncImage(
                    model = photoUrl,
                    contentDescription = "صورة $displayName",
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(size)
                        .clip(CircleShape),
                )
            }
            else -> {
                Text(
                    text = initial,
                    color = Color.White,
                    style = if (size >= 56.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun AvatarPresetPicker(
    selectedIndex: Int,
    displayName: String,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(AvatarPresetColors) { index, pair ->
            val isSelected = index == selectedIndex
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(pair.first, pair.second)))
                    .border(
                        width = if (isSelected) 3.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.secondary else Color.Transparent,
                        shape = CircleShape,
                    )
                    .clickable { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "الصورة المختارة",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                } else {
                    Text(
                        text = displayName.trim().firstOrNull()?.uppercase() ?: "م",
                        color = Color.White.copy(alpha = 0.9f),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
fun HeroBalanceCard(
    balance: Long,
    username: String,
    displayName: String,
    avatarPreset: Int,
    photoUrl: String,
    quizScore: Long,
    quizCompleted: Boolean,
    modifier: Modifier = Modifier,
) {
    val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.img_wallet_hero) else null

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        colors = CardDefaults.cardColors(containerColor = Emerald900),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            AsyncImage(
                model = R.drawable.img_wallet_hero,
                contentDescription = null,
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .matchParentSize(),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Emerald900.copy(alpha = 0.55f),
                                Emerald900.copy(alpha = 0.85f),
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        UserAvatarBadge(
                            displayName = displayName,
                            avatarPreset = avatarPreset,
                            photoUrl = photoUrl,
                            size = 46.dp,
                        )
                        Column {
                            Text(
                                text = displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "@$username",
                                style = MaterialTheme.typography.labelMedium,
                                color = Gold400,
                            )
                        }
                    }

                    Surface(
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(
                            text = "نقاط افتراضية",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "الرصيد الحالي",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.8f),
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = formatPoints(balance),
                            style = MaterialTheme.typography.displayLarge,
                            color = Gold400,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "نقطة",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                }

                if (quizCompleted) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EmojiEvents,
                            contentDescription = null,
                            tint = Gold400,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "نتيجة اختبار الترحيب: $quizScore / 10",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun QuickActionTile(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        tonalElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(26.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun TransactionRowCard(
    transaction: WalletTransaction,
    currentUserId: String,
    modifier: Modifier = Modifier,
    showFullParties: Boolean = false,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val isCardOrTransfer = transaction.parsedType == TransactionType.TRANSFER ||
        transaction.parsedType == TransactionType.CARD_PAYMENT ||
        transaction.parsedType == TransactionType.LAND_TRANSFER
    val isOutgoing = isCardOrTransfer && transaction.senderId == currentUserId
    val isPositive = when (transaction.parsedType) {
        TransactionType.ADMIN_ADJUST,
        TransactionType.CARD_WITHDRAW,
        TransactionType.ADMIN_DEPOSIT,
        TransactionType.LAND_PURCHASE -> transaction.amount >= 0
        TransactionType.QUIZ_REWARD -> true
        TransactionType.ID_RENEWAL,
        TransactionType.FINE_PAYMENT -> false
        TransactionType.TRANSFER,
        TransactionType.CARD_PAYMENT,
        TransactionType.LAND_TRANSFER -> !isOutgoing
    }
    val usesVirtualEgp = transaction.parsedType in setOf(
        TransactionType.TRANSFER,
        TransactionType.CARD_PAYMENT,
        TransactionType.CARD_WITHDRAW,
        TransactionType.ADMIN_DEPOSIT,
        TransactionType.LAND_PURCHASE,
        TransactionType.LAND_TRANSFER,
        TransactionType.ID_RENEWAL,
        TransactionType.FINE_PAYMENT,
    )
    val unitLabel = if (usesVirtualEgp) s.virtualEgp else s.pts

    val (icon, accentColor, titleText) = when (transaction.parsedType) {
        TransactionType.QUIZ_REWARD -> Triple(
            Icons.Rounded.EmojiEvents,
            MaterialTheme.colorScheme.primary,
            transaction.parsedType.label(isArabic),
        )
        TransactionType.ADMIN_ADJUST,
        TransactionType.ADMIN_DEPOSIT -> Triple(
            Icons.Rounded.Tune,
            AdminIndigo,
            if (showFullParties) "${transaction.parsedType.label(isArabic)} • ${transaction.recipientName}"
            else transaction.parsedType.label(isArabic),
        )
        TransactionType.CARD_WITHDRAW -> Triple(
            Icons.Rounded.ArrowUpward,
            ExpenseRed,
            if (transaction.cardLastFour.isNotBlank()) {
                "${transaction.parsedType.label(isArabic)} •••• ${transaction.cardLastFour}"
            } else {
                transaction.parsedType.label(isArabic)
            },
        )
        TransactionType.LAND_PURCHASE -> Triple(
            Icons.Rounded.SwapHoriz,
            MaterialTheme.colorScheme.onSurface,
            transaction.parsedType.label(isArabic),
        )
        TransactionType.ID_RENEWAL -> Triple(
            Icons.Rounded.Badge,
            ExpenseRed,
            if (transaction.cardLastFour.isNotBlank()) {
                "${transaction.parsedType.label(isArabic)} •••• ${transaction.cardLastFour}"
            } else {
                transaction.parsedType.label(isArabic)
            },
        )
        TransactionType.FINE_PAYMENT -> Triple(
            Icons.Rounded.Gavel,
            ExpenseRed,
            if (transaction.cardLastFour.isNotBlank()) {
                "${transaction.parsedType.label(isArabic)} •••• ${transaction.cardLastFour}"
            } else {
                transaction.parsedType.label(isArabic)
            },
        )
        TransactionType.LAND_TRANSFER -> {
            if (showFullParties) {
                Triple(
                    Icons.Rounded.SwapHoriz,
                    MaterialTheme.colorScheme.primary,
                    "${transaction.senderName} → ${transaction.recipientName}",
                )
            } else if (isOutgoing) {
                Triple(
                    Icons.Rounded.ArrowUpward,
                    ExpenseRed,
                    if (isArabic) "شراء أرض من ${transaction.recipientName}" else "Land bought from ${transaction.recipientName}",
                )
            } else {
                Triple(
                    Icons.Rounded.ArrowDownward,
                    IncomeGreen,
                    if (isArabic) "بيع أرض إلى ${transaction.senderName}" else "Land sold to ${transaction.senderName}",
                )
            }
        }
        TransactionType.CARD_PAYMENT -> {
            if (showFullParties) {
                Triple(
                    Icons.Rounded.Contactless,
                    MaterialTheme.colorScheme.primary,
                    "${transaction.senderName} → ${transaction.recipientName}",
                )
            } else if (isOutgoing) {
                Triple(
                    Icons.Rounded.ArrowUpward,
                    ExpenseRed,
                    if (isArabic) "دفع بالبطاقة إلى ${transaction.recipientName}" else "Card paid to ${transaction.recipientName}",
                )
            } else {
                Triple(
                    Icons.Rounded.ArrowDownward,
                    IncomeGreen,
                    if (isArabic) "استلام بطاقة من ${transaction.senderName}" else "Card received from ${transaction.senderName}",
                )
            }
        }
        TransactionType.TRANSFER -> {
            if (showFullParties) {
                Triple(
                    Icons.Rounded.SwapHoriz,
                    MaterialTheme.colorScheme.primary,
                    "${transaction.senderName} → ${transaction.recipientName}",
                )
            } else if (isOutgoing) {
                Triple(
                    Icons.Rounded.ArrowUpward,
                    ExpenseRed,
                    if (isArabic) "إرسال إلى ${transaction.recipientName}" else "Sent to ${transaction.recipientName}",
                )
            } else {
                Triple(
                    Icons.Rounded.ArrowDownward,
                    IncomeGreen,
                    if (isArabic) "استقبال من ${transaction.senderName}" else "Received from ${transaction.senderName}",
                )
            }
        }
    }

    val subtitleText = buildString {
        append(transaction.parsedMethod.label(isArabic))
        if (transaction.cardName.isNotBlank()) {
            append(" • ${transaction.cardName}")
        }
        if (transaction.cardLastFour.isNotBlank() &&
            (transaction.parsedType == TransactionType.CARD_PAYMENT || transaction.parsedType == TransactionType.ID_RENEWAL)
        ) {
            append(" •••• ${transaction.cardLastFour}")
        }
        if (isCardOrTransfer) {
            val handle = if (isOutgoing) transaction.recipientUsername else transaction.senderUsername
            if (handle.isNotBlank() && !showFullParties) append(" • @$handle")
        }
        append(" • ")
        append(formatTimestampWestern(transaction.createdAt))
    }

    val amountPrefix = if (isPositive) "+" else "-"
    val amountColor = if (showFullParties) MaterialTheme.colorScheme.onSurface else if (isPositive) IncomeGreen else ExpenseRed

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = titleText,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val metaNote = buildString {
                    if (transaction.referenceNumber.isNotBlank()) append(transaction.referenceNumber)
                    if (transaction.note.isNotBlank() && transaction.note != transaction.referenceNumber) {
                        if (isNotEmpty()) append(" • ")
                        append(transaction.note)
                    }
                }
                if (metaNote.isNotBlank()) {
                    Text(
                        text = metaNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "$amountPrefix${formatPoints(kotlin.math.abs(transaction.amount))}",
                    style = MaterialTheme.typography.titleMedium,
                    color = amountColor,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = unitLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun EmptyStatePanel(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(72.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp),
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

fun formatArabicTimestamp(timestamp: Timestamp?): String =
    formatTimestampWestern(timestamp)
