package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.formatNumberWestern
import com.example.data.model.VirtualCard
import com.example.ui.theme.BankingAccent400
import com.example.ui.theme.BankingAccent700
import com.example.ui.theme.BankingAccent800
import com.example.ui.theme.BankingAccent900
import com.example.ui.theme.Obsidian950

/**
 * Full-screen deep forest green numeric keypad for entering the requested Receive amount
 * BEFORE transitioning to the Apple Pay–style "Ready to Receive" screen.
 */
@Composable
fun GreenAmountKeypadScreen(
    amountInput: String,
    activeCards: List<VirtualCard>,
    selectedCard: VirtualCard?,
    onSelectCard: (VirtualCard) -> Unit,
    onAmountChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onSwitchToPay: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val haptic = LocalHapticFeedback.current
    val amountValue = amountInput.toLongOrNull() ?: 0L

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        BankingAccent800,
                        BankingAccent900,
                        Obsidian950,
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar: close + clean Pay/Receive pill switcher
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("receive_keypad_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = s.back,
                            tint = Color.White,
                        )
                    }
                }

                // Subtle toggle to switch back to Pay
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                ) {
                    Row(
                        modifier = Modifier.padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable(onClick = onSwitchToPay)
                                .padding(horizontal = 16.dp, vertical = 7.dp)
                                .testTag("receive_keypad_switch_pay"),
                        ) {
                            Text(
                                text = s.payButton,
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White.copy(alpha = 0.78f),
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.White,
                        ) {
                            Text(
                                text = s.receive,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = BankingAccent900,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                            )
                        }
                    }
                }

                Spacer(Modifier.size(48.dp))
            }

            Spacer(Modifier.weight(0.6f))

            // Amount prompt & big live display
            Text(
                text = if (isArabic) "أدخل المبلغ المطلوب للاستلام" else "Enter amount to receive",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(14.dp))

            AnimatedContent(
                targetState = amountValue,
                transitionSpec = {
                    (fadeIn(tween(120)) + scaleIn(tween(120), initialScale = 0.94f)) togetherWith fadeOut(tween(90))
                },
                label = "receive_amount_anim",
            ) { value ->
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = formatNumberWestern(value),
                        fontSize = if (amountInput.length > 7) 40.sp else 54.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (value > 0L) Color.White else Color.White.copy(alpha = 0.42f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("receive_keypad_amount_display"),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isArabic) "ج.م" else "EGP",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = BankingAccent400,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Cards-only subtle chip row (no Main Wallet)
            if (activeCards.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    items(activeCards, key = { it.docId }) { card ->
                        val isSel = selectedCard?.docId == card.docId
                        Surface(
                            onClick = { onSelectCard(card) },
                            shape = RoundedCornerShape(50),
                            color = if (isSel) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
                            border = BorderStroke(
                                width = if (isSel) 1.5.dp else 1.dp,
                                color = if (isSel) Color.White else Color.White.copy(alpha = 0.16f),
                            ),
                            modifier = Modifier.testTag("receive_keypad_card_${card.lastFour}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CreditCard,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "•••• ${card.lastFour}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.weight(0.7f))

            // Tactile Numeric Keypad (always LTR so 1-2-3 matches banking PIN pad)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    rows.forEach { row ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterHorizontally),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            row.forEach { digit ->
                                GreenPadDigitKey(
                                    label = digit,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val next = if (amountInput == "0") digit else (amountInput + digit)
                                        if (next.length <= 9) onAmountChange(next)
                                    },
                                    modifier = Modifier.testTag("receive_key_$digit"),
                                )
                            }
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        // Quick "00" or Clear key
                        GreenPadActionKey(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onAmountChange("")
                            },
                            modifier = Modifier.testTag("receive_key_clear"),
                        ) {
                            Text(
                                text = "C",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.82f),
                            )
                        }

                        GreenPadDigitKey(
                            label = "0",
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (amountInput.isNotEmpty() && amountInput.length < 9) {
                                    onAmountChange(amountInput + "0")
                                }
                            },
                            modifier = Modifier.testTag("receive_key_0"),
                        )

                        GreenPadActionKey(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (amountInput.isNotEmpty()) {
                                    onAmountChange(amountInput.dropLast(1))
                                }
                            },
                            modifier = Modifier.testTag("receive_key_backspace"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                contentDescription = if (isArabic) "حذف" else "Delete",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            // Bold Confirm button -> transitions straight to full-screen "Ready to Receive"
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onConfirm()
                },
                enabled = amountValue > 0L,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = BankingAccent900,
                    disabledContainerColor = Color.White.copy(alpha = 0.22f),
                    disabledContentColor = Color.White.copy(alpha = 0.5f),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("receive_keypad_confirm_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isArabic) "تأكيد" else "Confirm",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * Full-screen, distraction-free Apple Pay–style "جاهز للاستلام" waiting screen.
 * No text inputs — shows only the confirmed amount, target card badge, glowing ripple, and Edit/Close actions.
 */
@Composable
fun ReadyToReceiveFullScreen(
    amount: Long,
    selectedCard: VirtualCard?,
    onEditAmount: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Obsidian950,
                        BankingAccent900,
                        Obsidian950,
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.1f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("ready_receive_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = s.back,
                            tint = Color.White,
                        )
                    }
                }

                selectedCard?.let { card ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.White.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CreditCard,
                                contentDescription = null,
                                tint = BankingAccent400,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "•••• ${card.lastFour}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                        }
                    }
                }

                Spacer(Modifier.size(48.dp))
            }

            Spacer(Modifier.weight(1f))

            ContactlessRippleIndicator(
                isReceiveMode = true,
                isConnecting = false,
                size = 196.dp,
                contentDescription = s.ble.readyToReceive,
            )

            Spacer(Modifier.height(28.dp))

            Text(
                text = s.ble.readyToReceive,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("ready_receive_title"),
            )

            Spacer(Modifier.height(10.dp))

            Text(
                text = "${formatNumberWestern(amount)} ${s.virtualEgp}",
                fontSize = 38.sp,
                fontWeight = FontWeight.Bold,
                color = BankingAccent400,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("ready_receive_amount"),
            )

            Spacer(Modifier.height(10.dp))

            Text(
                text = s.ble.bringCloseHint,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.weight(1f))

            Surface(
                onClick = onEditAmount,
                shape = RoundedCornerShape(14.dp),
                color = Color.White.copy(alpha = 0.1f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("ready_receive_edit_amount_button"),
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isArabic) "تعديل المبلغ" else "Edit Amount",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun GreenPadDigitKey(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = tween(90),
        label = "green_pad_scale",
    )
    Surface(
        shape = CircleShape,
        color = if (pressed) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        modifier = modifier
            .size(72.dp)
            .scale(scale)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 28.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White,
            )
        }
    }
}

@Composable
private fun GreenPadActionKey(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = tween(90),
        label = "green_pad_action_scale",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(72.dp)
            .scale(scale)
            .clip(CircleShape)
            .background(if (pressed) Color.White.copy(alpha = 0.18f) else Color.Transparent)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        content()
    }
}
