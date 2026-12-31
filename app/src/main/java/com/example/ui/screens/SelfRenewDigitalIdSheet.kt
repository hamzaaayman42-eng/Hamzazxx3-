package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.localization.formatDateWestern
import com.example.data.model.DigitalId
import com.example.data.model.IdRenewalPlan
import com.example.data.model.IdSelfRenewalResult
import com.example.data.model.VirtualCard
import com.example.data.model.computeStackedExpiryDate
import com.example.data.model.formatVirtualEgp
import com.example.ui.theme.IncomeGreen
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelfRenewDigitalIdSheet(
    digitalId: DigitalId,
    plans: List<IdRenewalPlan>,
    cards: List<VirtualCard>,
    isArabic: Boolean,
    nowMillis: Long,
    isSubmitting: Boolean,
    errorMessage: String?,
    completedResult: IdSelfRenewalResult?,
    onDismiss: () -> Unit,
    onRequestConfirm: (plan: IdRenewalPlan, card: VirtualCard) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val activePlans = remember(plans) { plans.filter { it.active && it.price > 0L && it.durationValue > 0L } }
    val usableCards = remember(cards, nowMillis) {
        cards.filter { it.parsedStatus == com.example.data.model.CardStatus.ACTIVE && !it.isExpiredAt(nowMillis) }
    }

    var selectedPlanId by remember(activePlans) {
        mutableStateOf(activePlans.firstOrNull()?.id.orEmpty())
    }
    val selectedPlan = activePlans.firstOrNull { it.id == selectedPlanId } ?: activePlans.firstOrNull()

    var selectedCardId by remember(usableCards, selectedPlan?.price) {
        val needed = selectedPlan?.price ?: 0L
        mutableStateOf(
            usableCards.firstOrNull { it.balance >= needed }?.docId
                ?: usableCards.firstOrNull()?.docId.orEmpty(),
        )
    }
    val selectedCard = usableCards.firstOrNull { it.docId == selectedCardId }
        ?: usableCards.firstOrNull()

    val isSuspended = digitalId.status == "SUSPENDED"
    val isExpired = digitalId.isExpiredAt(nowMillis)
    val currentExpiryMillis = digitalId.expiresAt?.toDate()?.time
    val canStack = currentExpiryMillis != null && currentExpiryMillis > nowMillis && !isSuspended

    ModalBottomSheet(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        AnimatedContent(
            targetState = completedResult,
            transitionSpec = {
                (fadeIn() + scaleIn(initialScale = 0.92f)) togetherWith fadeOut()
            },
            label = "renewal_sheet_content",
        ) { result ->
            if (result != null) {
                RenewalSuccessContent(
                    result = result,
                    isArabic = isArabic,
                    onDone = onDismiss,
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Header
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (isSuspended) {
                                if (isArabic) "إعادة تفعيل وتجديد الهوية" else "Reactivate & Renew ID"
                            } else {
                                if (isArabic) "تجديد الهوية الرقمية" else "Renew Digital ID"
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = when {
                                isSuspended -> if (isArabic) {
                                    "ادفع رسوم الباقة من كارت البنك لإعادة تفعيل هويتك الموقوفة وتجديد صلاحيتها فوراً."
                                } else {
                                    "Pay a plan fee from an active bank card to reactivate and renew your suspended ID immediately."
                                }
                                canStack -> if (isArabic) {
                                    "المدة الجديدة تُضاف مباشرة فوق صلاحيتك الحالية دون خسارة أي وقت."
                                } else {
                                    "New duration stacks on top of your current validity with zero lost time."
                                }
                                isExpired -> if (isArabic) {
                                    "هويتك منتهية الصلاحية — اختر باقة لتفعيلها فوراً."
                                } else {
                                    "Your ID has expired — pick a plan to restore it immediately."
                                }
                                else -> if (isArabic) {
                                    "اختر الباقة وكارت البنك النشط لإتمام التجديد."
                                } else {
                                    "Choose a plan and an active bank card to renew."
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (activePlans.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Rounded.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = if (isArabic) "التجديد الذاتي غير متاح حالياً" else "Self-renewal unavailable",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = if (isArabic) {
                                        "لم تقم الإدارة بتفعيل باقات تجديد في الوقت الحالي."
                                    } else {
                                        "No active renewal plans are configured right now."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    } else {
                        // 1. Plan Selection
                        Text(
                            text = if (isArabic) "1. اختر باقة التجديد" else "1. Choose a renewal plan",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            activePlans.forEach { plan ->
                                val isSelected = selectedPlan?.id == plan.id
                                val cardScale by animateFloatAsState(
                                    targetValue = if (isSelected) 1.015f else 1f,
                                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                    label = "plan_scale",
                                )
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                    },
                                    border = BorderStroke(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        },
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .scale(cardScale)
                                        .clickable { selectedPlanId = plan.id }
                                        .testTag("renewal_plan_${plan.id}"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                text = plan.label(isArabic),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Text(
                                                text = plan.durationText(isArabic),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                text = formatVirtualEgp(plan.price, isArabic),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = if (isSelected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                            )
                                            if (isSelected) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(22.dp)
                                                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onPrimary,
                                                        modifier = Modifier.size(14.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Live stacked expiry preview
                        if (selectedPlan != null) {
                            val projectedDate = remember(currentExpiryMillis, nowMillis, selectedPlan, isSuspended) {
                                val baseExpiry = if (isSuspended) null else currentExpiryMillis
                                computeStackedExpiryDate(
                                    currentExpiresAtMillis = baseExpiry,
                                    nowMillis = nowMillis,
                                    durationValue = selectedPlan.durationValue,
                                    unit = selectedPlan.parsedUnit,
                                )
                            }
                            val projectedLabel = formatDateWestern(projectedDate, "dd/MM/yyyy HH:mm")
                            val currentLabel = currentExpiryMillis?.let { formatDateWestern(Date(it), "dd/MM/yyyy HH:mm") }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (isArabic) "الصلاحية الجديدة بعد التجديد" else "New expiry after renewal",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        AnimatedContent(
                                            targetState = projectedLabel,
                                            label = "projected_expiry",
                                        ) { label ->
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                        if (canStack && currentLabel != null) {
                                            Text(
                                                text = if (isArabic) "تُضاف فوق صلاحيتك ($currentLabel)" else "Stacked onto ($currentLabel)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider()

                        // 2. Bank Card Picker (Active cards only)
                        Text(
                            text = if (isArabic) "2. اختر كارت البنك للدفع" else "2. Select an active bank card",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )

                        if (usableCards.isEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.CreditCard,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                    Text(
                                        text = if (isArabic) {
                                            "لا يوجد لديك كارت بنك نشط حالياً. الدفع متاح من كروت البنك النشطة فقط."
                                        } else {
                                            "No active bank cards found. Renewal requires an active virtual bank card."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                val requiredFee = selectedPlan?.price ?: 0L
                                usableCards.forEach { card ->
                                    val isSelected = selectedCard?.docId == card.docId
                                    val hasFunds = card.balance >= requiredFee
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = when {
                                            !hasFunds -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                                            isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                        },
                                        border = BorderStroke(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = when {
                                                !hasFunds -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                                isSelected -> MaterialTheme.colorScheme.primary
                                                else -> MaterialTheme.colorScheme.outlineVariant
                                            },
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = hasFunds) { selectedCardId = card.docId }
                                            .testTag("renewal_card_${card.lastFour}"),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Icon(
                                                Icons.Rounded.CreditCard,
                                                contentDescription = null,
                                                tint = if (hasFunds) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${card.displayCardName(isArabic)} •••• ${card.lastFour}",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    color = if (hasFunds) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                                Text(
                                                    text = if (hasFunds) {
                                                        formatVirtualEgp(card.balance, isArabic)
                                                    } else {
                                                        val bal = formatVirtualEgp(card.balance, isArabic)
                                                        if (isArabic) "$bal • رصيد غير كافٍ" else "$bal • Insufficient balance"
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = if (hasFunds) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                                                )
                                            }
                                            if (isSelected && hasFunds) {
                                                Icon(
                                                    Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (!errorMessage.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = errorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }

                        val canSubmit = !isSubmitting &&
                            selectedPlan != null &&
                            selectedCard != null &&
                            selectedCard.balance >= selectedPlan.price

                        Button(
                            enabled = canSubmit,
                            onClick = {
                                if (selectedPlan != null && selectedCard != null) {
                                    onRequestConfirm(selectedPlan, selectedCard)
                                }
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("renewal_confirm_pay_button"),
                        ) {
                            if (isSubmitting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (selectedPlan != null) {
                                        if (isArabic) "تأكيد ودفع ${formatVirtualEgp(selectedPlan.price, true)}"
                                        else "Confirm & Pay ${formatVirtualEgp(selectedPlan.price, false)}"
                                    } else {
                                        if (isArabic) "تأكيد ودفع" else "Confirm & Pay"
                                    },
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        Text(
                            text = if (isArabic) {
                                "سيُطلب منك الرقم السري للبنك أو البصمة قبل خصم المبلغ."
                            } else {
                                "Bank PIN or biometric verification is required before charging your card."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RenewalSuccessContent(
    result: IdSelfRenewalResult,
    isArabic: Boolean,
    onDone: () -> Unit,
) {
    var popped by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { popped = true }
    val checkScale by animateFloatAsState(
        targetValue = if (popped) 1f else 0.4f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "renewal_check_scale",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 20.dp)
            .padding(bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .scale(checkScale)
                .background(IncomeGreen, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.surface,
                modifier = Modifier.size(46.dp),
            )
        }

        Text(
            text = if (result.wasReactivated) {
                if (isArabic) "تمت إعادة التفعيل والتجديد بنجاح" else "ID Reactivated & Renewed"
            } else {
                if (isArabic) "تم تجديد الهوية بنجاح" else "Digital ID Renewed"
            },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RenewalReceiptRow(
                    label = if (isArabic) "الباقة" else "Plan",
                    value = result.planLabel,
                )
                RenewalReceiptRow(
                    label = if (isArabic) "المبلغ المدفوع" else "Amount Paid",
                    value = formatVirtualEgp(result.amountPaid, isArabic),
                )
                RenewalReceiptRow(
                    label = if (isArabic) "الكارت المستخدم" else "Card Used",
                    value = "•••• ${result.cardLastFour}",
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                RenewalReceiptRow(
                    label = if (isArabic) "صالحة حتى" else "Valid Until",
                    value = result.newExpiryLabel,
                    highlight = true,
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        Button(
            onClick = onDone,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("renewal_success_done_button"),
        ) {
            Text(if (isArabic) "تم" else "Done", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun RenewalReceiptRow(
    label: String,
    value: String,
    highlight: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = if (highlight) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.SemiBold,
            color = if (highlight) IncomeGreen else MaterialTheme.colorScheme.onSurface,
        )
    }
}
