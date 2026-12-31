package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.formatNumberWestern
import com.example.data.localization.formatTimestampWestern
import com.example.data.media.ImageEncodingHelper
import com.example.data.model.CardStatus
import com.example.data.model.DigitalId
import com.example.data.model.LandRecord
import com.example.data.model.LandStatus
import com.example.data.model.VirtualCard
import com.example.data.model.formatRemainingTimeWestern
import com.example.ui.theme.ExpenseRed
import com.example.ui.theme.IncomeGreen
import com.example.ui.theme.Obsidian900

@Composable
fun VirtualCardView(
    card: VirtualCard,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    isSelected: Boolean = false,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val theme = card.parsedTheme
    val startColor = Color(theme.startColorHex)
    val endColor = Color(theme.endColorHex)
    val accent = Color(theme.accentHex)
    val isExpired = card.isExpiredAt()

    val (badgeLabel, statusColor) = when {
        card.parsedStatus == CardStatus.CANCELLED -> s.cancelled to ExpenseRed
        card.parsedStatus == CardStatus.FROZEN -> s.frozen to Color(0xFF94A3B8)
        isExpired -> s.expired to ExpenseRed
        else -> s.active to IncomeGreen
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(if (compact) 172.dp else 208.dp),
        shape = RoundedCornerShape(18.dp),
        shadowElevation = if (isSelected) 6.dp else 2.dp,
        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, if (isSelected) accent else Color.White.copy(alpha = 0.14f)),
        color = Color.Transparent,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(listOf(startColor, endColor)))
        ) {
            // Subtle matte institutional arc accents + gentle metallic sheen on selected card
            val sheenTransition = rememberInfiniteTransition(label = "card_sheen")
            val sheenOffset by sheenTransition.animateFloat(
                initialValue = -0.6f,
                targetValue = 1.6f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 4200, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "card_sheen_offset",
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = accent.copy(alpha = 0.08f),
                    radius = size.height * 0.9f,
                    center = Offset(size.width * 0.98f, size.height * 0.12f),
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.03f),
                    radius = size.height * 0.55f,
                    center = Offset(size.width * 0.06f, size.height * 0.98f),
                )
                if (isSelected) {
                    val startX = size.width * sheenOffset
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.07f),
                                Color.Transparent,
                            ),
                            start = Offset(startX - size.width * 0.25f, 0f),
                            end = Offset(startX + size.width * 0.25f, size.height),
                        ),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (compact) 16.dp else 20.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.CreditCard,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(if (compact) 20.dp else 24.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = card.displayCardName(isArabic),
                            color = Color.White,
                            style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Surface(
                        color = statusColor.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.65f)),
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(
                            text = badgeLabel,
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }

                Column {
                    // Decorative EMV gold chip + masked number
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = if (compact) 34.dp else 42.dp, height = if (compact) 24.dp else 30.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(accent.copy(alpha = 0.9f), Color(0xFFFFF7ED).copy(alpha = 0.7f))
                                    )
                                )
                        )
                        Text(
                            text = "•••• •••• •••• ${card.lastFour}",
                            color = Color.White,
                            fontSize = if (compact) 16.sp else 20.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.5.sp,
                        )
                    }

                    Spacer(Modifier.height(if (compact) 8.dp else 12.dp))

                    Text(
                        text = "${formatNumberWestern(card.balance)} ${s.virtualEgp}",
                        color = accent,
                        fontSize = if (compact) 16.sp else 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = s.cardHolder,
                            color = Color.White.copy(alpha = 0.65f),
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Text(
                            text = card.ownerName.ifBlank { "@${card.ownerUsername}" },
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (card.issuedDateLabel.isNotBlank() && !compact) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = s.issuedLabel,
                                    color = Color.White.copy(alpha = 0.65f),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                Text(
                                    text = card.issuedDateLabel,
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                        if (card.expiryDateLabel.isNotBlank()) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = s.expiryLabel,
                                    color = Color.White.copy(alpha = 0.65f),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                Text(
                                    text = card.expiryDateLabel,
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DigitalIdCardView(
    digitalId: DigitalId,
    photoBase64: String?,
    nowMillis: Long = System.currentTimeMillis(),
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val expired = digitalId.isExpiredAt(nowMillis)
    val suspended = digitalId.status == "SUSPENDED"

    val (badgeLabel, badgeColor) = when {
        suspended -> s.suspended to Color(0xFF64748B)
        expired -> s.expired to ExpenseRed
        else -> s.active to IncomeGreen
    }

    val photoBitmap = remember(photoBase64) { ImageEncodingHelper.decodeBase64ToBitmap(photoBase64) }
    val spacedId = remember(digitalId.idNumber) { digitalId.idNumber.toCharArray().joinToString("  ") }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Top official monochrome institutional header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Obsidian900)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Badge,
                            contentDescription = null,
                            tint = Color.White,
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = s.digitalIdTitle,
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = s.appShort,
                                color = Color.White.copy(alpha = 0.8f),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }

                    Surface(
                        color = badgeColor,
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(
                            text = badgeLabel,
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Photo frame
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (photoBitmap != null) {
                            Image(
                                bitmap = photoBitmap.asImageBitmap(),
                                contentDescription = s.digitalIdTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Person,
                                contentDescription = s.digitalIdTitle,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp),
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = digitalId.fullName,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "@${digitalId.username}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (digitalId.extraDetails.isNotBlank()) {
                            Text(
                                text = digitalId.extraDetails,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Bold spaced 4-digit ID panel
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = s.idNumberLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = spacedId,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                            letterSpacing = 2.sp,
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(s.issuedAtLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(formatTimestampWestern(digitalId.issuedAt), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(s.expiresAtLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(formatTimestampWestern(digitalId.expiresAt), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    }
                }

                val expiresMs = digitalId.expiresAt?.toDate()?.time ?: 0L
                Surface(
                    color = badgeColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Verified, contentDescription = null, tint = badgeColor, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.remainingLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
                        }
                        Text(
                            text = if (suspended) s.suspended else formatRemainingTimeWestern(expiresMs, nowMillis, isArabic),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                        )
                    }
                }

                if (digitalId.lastRenewedAt != null || digitalId.renewalHistory.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${s.renewalHistoryTitle}: ${digitalId.renewalHistory.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (digitalId.lastRenewedAt != null) {
                            Text(
                                text = formatTimestampWestern(digitalId.lastRenewedAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LandRecordCard(
    land: LandRecord,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val statusColor = when (land.parsedStatus) {
        LandStatus.OWNED, LandStatus.ACTIVE -> IncomeGreen
        LandStatus.AVAILABLE -> MaterialTheme.colorScheme.primary
        LandStatus.PENDING_TRANSFER -> Color(0xFF64748B)
        LandStatus.TRANSFERRED -> MaterialTheme.colorScheme.secondary
        LandStatus.DISPUTED -> ExpenseRed
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Landscape,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = land.displayTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${s.landNumberLabel}: ${land.landNumber} • ${land.ownerName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = statusColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(50),
                ) {
                    Text(
                        text = land.parsedStatus.label(isArabic),
                        color = statusColor,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LabeledValue(s.locationLabel, land.location)
                LabeledValue(s.priceLabel, "${formatNumberWestern(land.price)} ${s.virtualEgp}", Alignment.End)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LabeledValue(s.amountPaidLabel, "${formatNumberWestern(land.amountPaid)} ${s.virtualEgp}")
                LabeledValue(s.paymentSourceLabel, land.paymentSourceLabel, Alignment.End)
            }
            val transferDate = land.lastTransferDateLabel
            if (land.recipientEntity.isNotBlank()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    LabeledValue(s.recipientEntityLabel, land.recipientEntity)
                    if (transferDate != null) {
                        LabeledValue(s.lastTransferDateLabel, transferDate, Alignment.End)
                    }
                }
            } else if (transferDate != null) {
                LabeledValue(s.lastTransferDateLabel, transferDate)
            }
            if (land.isCurrentlyRented()) {
                val expiresMs = land.rentalExpiresAt?.toDate()?.time ?: 0L
                val remaining = if (expiresMs > 0L) formatRemainingTimeWestern(expiresMs, isArabic = isArabic) else ""
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = if (isArabic) "مؤجّرة حالياً • ${land.rentedByName}" else "Currently Rented • ${land.rentedByName}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Text(
                            text = buildString {
                                append("${formatNumberWestern(land.rentalRate)} ${s.virtualEgp} / ${land.parsedRentalUnit.unitShort(isArabic)}")
                                if (remaining.isNotBlank()) append(" • $remaining")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            } else if (land.isRentable && land.rentalRate > 0L) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                ) {
                    Text(
                        text = if (isArabic) {
                            "متاحة للإيجار: ${formatNumberWestern(land.rentalRate)} ج.م / ${land.parsedRentalUnit.unitShort(true)}"
                        } else {
                            "For rent: ${formatNumberWestern(land.rentalRate)} EGP / ${land.parsedRentalUnit.unitShort(false)}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            if (land.ownershipHistory.isNotEmpty()) {
                val summary = land.ownershipHistory.lastOrNull()?.let { entry ->
                    val owner = entry["ownerName"]?.toString().orEmpty()
                    val action = entry["action"]?.toString().orEmpty()
                    listOf(action, owner).filter { it.isNotBlank() }.joinToString(" • ")
                }.orEmpty()
                if (summary.isNotBlank()) {
                    Text(
                        text = "${s.ownershipHistoryLabel}: $summary (${land.ownershipHistory.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (land.notes.isNotBlank()) {
                Text(
                    text = "${s.notesLabel}: ${land.notes}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = formatTimestampWestern(land.createdAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LabeledValue(
    label: String,
    value: String,
    alignment: Alignment.Horizontal = Alignment.Start,
) {
    Column(horizontalAlignment = alignment) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
