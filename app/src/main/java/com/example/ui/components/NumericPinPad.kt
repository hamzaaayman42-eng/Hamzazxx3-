package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.security.BiometricHardwareKind
import com.example.ui.theme.ExpenseRed
import com.example.ui.theme.Obsidian900
import kotlinx.coroutines.launch

const val MIN_BANK_PIN_LENGTH = 4
const val MAX_BANK_PIN_LENGTH = 8

fun isValidBankPin(pin: String): Boolean =
    pin.length in MIN_BANK_PIN_LENGTH..MAX_BANK_PIN_LENGTH && pin.all { it in '0'..'9' }

/**
 * Full-screen banking numeric-only PIN pad dialog.
 * Strictly prohibits text/letter/symbol input — accepts Western digits 0-9 only via custom keypad.
 */
@Composable
fun NumericPinDialog(
    isSetupMode: Boolean,
    title: String? = null,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    onSetPin: suspend (String) -> Result<Unit>,
    onVerifyPin: suspend (String) -> Result<Boolean>,
    onSuccess: () -> Unit,
    showBiometricButton: Boolean = false,
    biometricKind: BiometricHardwareKind = BiometricHardwareKind.FINGERPRINT,
    onBiometricClick: (() -> Unit)? = null,
    externalError: String? = null,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        NumericPinPadScreen(
            isSetupMode = isSetupMode,
            title = title,
            subtitle = subtitle,
            onDismiss = onDismiss,
            onSetPin = onSetPin,
            onVerifyPin = onVerifyPin,
            onSuccess = onSuccess,
            showBiometricButton = showBiometricButton,
            biometricKind = biometricKind,
            onBiometricClick = onBiometricClick,
            externalError = externalError,
        )
    }
}

@Composable
fun NumericPinPadScreen(
    isSetupMode: Boolean,
    title: String? = null,
    subtitle: String? = null,
    onDismiss: (() -> Unit)? = null,
    onSetPin: suspend (String) -> Result<Unit>,
    onVerifyPin: suspend (String) -> Result<Boolean>,
    onSuccess: () -> Unit,
    showBiometricButton: Boolean = false,
    biometricKind: BiometricHardwareKind = BiometricHardwareKind.FINGERPRINT,
    onBiometricClick: (() -> Unit)? = null,
    externalError: String? = null,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    var enteredPin by remember { mutableStateOf("") }
    var firstStepPin by remember { mutableStateOf<String?>(null) }
    var isConfirmingSetup by remember { mutableStateOf(false) }
    var isWorking by remember { mutableStateOf(false) }
    var errorMessage by remember(externalError) { mutableStateOf(externalError) }

    if (onDismiss != null) {
        BackHandler(enabled = !isWorking) { onDismiss() }
    }

    val effectiveTitle = when {
        isSetupMode && isConfirmingSetup ->
            if (isArabic) "تأكيد الرقم السري للبنك" else "Confirm Bank PIN"
        isSetupMode ->
            title ?: if (isArabic) "إنشاء الرقم السري للبنك" else "Create Bank PIN"
        else ->
            title ?: if (isArabic) "أدخل الرقم السري للبنك" else "Enter Bank PIN"
    }

    val effectiveSubtitle = when {
        isSetupMode && isConfirmingSetup ->
            if (isArabic) "أعد إدخال نفس الأرقام للتأكيد" else "Re-enter the same digits to confirm"
        isSetupMode ->
            subtitle ?: if (isArabic) "اختر رقماً سرياً من $MIN_BANK_PIN_LENGTH إلى $MAX_BANK_PIN_LENGTH أرقام (0–9 فقط)"
            else "Choose a $MIN_BANK_PIN_LENGTH–$MAX_BANK_PIN_LENGTH digit PIN (0–9 only)"
        else ->
            subtitle ?: if (isArabic) "مطلوب للوصول إلى البيانات المالية وتأكيد العمليات"
            else "Required to unlock financial data and authorize operations"
    }

    val submitPin: () -> Unit = {
        if (!isWorking) {
            if (!isValidBankPin(enteredPin)) {
                errorMessage = if (isArabic) {
                    "أدخل من $MIN_BANK_PIN_LENGTH إلى $MAX_BANK_PIN_LENGTH أرقام."
                } else {
                    "Enter $MIN_BANK_PIN_LENGTH to $MAX_BANK_PIN_LENGTH digits."
                }
            } else if (isSetupMode) {
                if (!isConfirmingSetup) {
                    firstStepPin = enteredPin
                    enteredPin = ""
                    isConfirmingSetup = true
                    errorMessage = null
                } else if (enteredPin != firstStepPin) {
                    errorMessage = if (isArabic) {
                        "الرقم السري غير متطابق. حاول مرة أخرى."
                    } else {
                        "PIN does not match. Please try again."
                    }
                    enteredPin = ""
                    firstStepPin = null
                    isConfirmingSetup = false
                } else {
                    isWorking = true
                    errorMessage = null
                    val pinToSave = enteredPin
                    scope.launch {
                        onSetPin(pinToSave)
                            .onSuccess {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onSuccess()
                            }
                            .onFailure { err ->
                                errorMessage = err.message ?: if (isArabic) "تعذر حفظ الرقم السري." else "Could not save PIN."
                                enteredPin = ""
                            }
                        isWorking = false
                    }
                }
            } else {
                isWorking = true
                errorMessage = null
                val pinToCheck = enteredPin
                scope.launch {
                    onVerifyPin(pinToCheck)
                        .onSuccess { matched ->
                            if (matched) {
                                onSuccess()
                            } else {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                errorMessage = if (isArabic) {
                                    "الرقم السري غير صحيح. حاول مرة أخرى."
                                } else {
                                    "Incorrect PIN. Please try again."
                                }
                                enteredPin = ""
                            }
                        }
                        .onFailure { err ->
                            errorMessage = err.message ?: if (isArabic) "تعذر التحقق من الرقم السري." else "Verification failed."
                            enteredPin = ""
                        }
                    isWorking = false
                }
            }
        }
    }

    val appendDigit: (String) -> Unit = { digit ->
        if (!isWorking && enteredPin.length < MAX_BANK_PIN_LENGTH && digit.length == 1 && digit[0] in '0'..'9') {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            enteredPin += digit
            errorMessage = null
        }
    }

    val removeLastDigit: () -> Unit = {
        if (!isWorking && enteredPin.isNotEmpty()) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            enteredPin = enteredPin.dropLast(1)
            errorMessage = null
        }
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("numeric_pin_screen"),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar with optional close button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = if (isArabic) "حماية بنكية" else "BANK SECURITY",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                if (onDismiss != null) {
                    IconButton(
                        onClick = { if (!isWorking) onDismiss() },
                        modifier = Modifier.testTag("pin_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = s.cancel,
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(0.7f))

            // Lock Emblem & Heading
            Surface(
                modifier = Modifier.size(56.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = effectiveTitle,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = effectiveTitle,
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = effectiveSubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 320.dp),
            )

            Spacer(modifier = Modifier.height(28.dp))

            // Masked Circular PIN Dot Indicators (always LTR for numeric entry consistency)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testTag("pin_dots_row"),
                ) {
                    val dotsCount = maxOf(MIN_BANK_PIN_LENGTH, enteredPin.length).coerceAtMost(MAX_BANK_PIN_LENGTH)
                    for (i in 0 until dotsCount) {
                        val isFilled = i < enteredPin.length
                        val dotColor by animateColorAsState(
                            targetValue = when {
                                errorMessage != null && !isFilled -> ExpenseRed.copy(alpha = 0.25f)
                                isFilled -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                            animationSpec = tween(140),
                            label = "pin_dot_color",
                        )
                        val dotBorderColor = when {
                            errorMessage != null -> ExpenseRed
                            isFilled -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outline
                        }
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                                .border(1.5.dp, dotBorderColor, CircleShape),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Fixed-height feedback / error area to prevent keypad jump
            Box(
                modifier = Modifier
                    .height(40.dp)
                    .widthIn(max = 320.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    isWorking -> Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (isArabic) "جارٍ التحقق..." else "Verifying...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    errorMessage != null -> Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = ExpenseRed,
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.testTag("pin_error_text"),
                    )
                    isSetupMode && isConfirmingSetup -> TextButton(
                        onClick = {
                            enteredPin = ""
                            firstStepPin = null
                            isConfirmingSetup = false
                            errorMessage = null
                        },
                    ) {
                        Text(if (isArabic) "إعادة التعيين" else "Start Over")
                    }
                }
            }

            Spacer(modifier = Modifier.weight(0.5f))

            // Custom Numeric Keypad (Strictly LTR so 1-2-3 order is standard banking layout)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column(
                    modifier = Modifier.widthIn(max = 312.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val rows = listOf(
                        listOf("1", "2", "3"),
                        listOf("4", "5", "6"),
                        listOf("7", "8", "9"),
                    )
                    rows.forEach { rowDigits ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            rowDigits.forEach { digit ->
                                NumericKeyButton(
                                    label = digit,
                                    enabled = !isWorking && enteredPin.length < MAX_BANK_PIN_LENGTH,
                                    onClick = { appendDigit(digit) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("pin_key_$digit"),
                                )
                            }
                        }
                    }

                    // Bottom row: Biometric (or blank) | 0 | Backspace
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!isSetupMode && showBiometricButton && onBiometricClick != null) {
                            val bioIcon = if (biometricKind == BiometricHardwareKind.FACE) {
                                Icons.Rounded.Face
                            } else {
                                Icons.Rounded.Fingerprint
                            }
                            KeypadActionButton(
                                onClick = { if (!isWorking) onBiometricClick() },
                                enabled = !isWorking,
                                contentDescription = if (isArabic) "التحقق بالبصمة" else "Use biometrics",
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pin_biometric_button"),
                            ) {
                                Icon(
                                    imageVector = bioIcon,
                                    contentDescription = if (isArabic) "التحقق بالبصمة" else "Use biometrics",
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }

                        NumericKeyButton(
                            label = "0",
                            enabled = !isWorking && enteredPin.length < MAX_BANK_PIN_LENGTH,
                            onClick = { appendDigit("0") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pin_key_0"),
                        )

                        KeypadActionButton(
                            onClick = removeLastDigit,
                            enabled = !isWorking && enteredPin.isNotEmpty(),
                            contentDescription = if (isArabic) "حذف رقم" else "Backspace",
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pin_backspace_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                contentDescription = if (isArabic) "حذف رقم" else "Backspace",
                                tint = if (enteredPin.isNotEmpty()) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Primary Confirm Button
            val canConfirm = !isWorking && enteredPin.length >= MIN_BANK_PIN_LENGTH
            Surface(
                onClick = submitPin,
                enabled = canConfirm,
                shape = RoundedCornerShape(14.dp),
                color = if (canConfirm) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (canConfirm) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .widthIn(max = 312.dp)
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("pin_confirm_button"),
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = when {
                            isSetupMode && !isConfirmingSetup -> if (isArabic) "متابعة" else "Continue"
                            isSetupMode -> if (isArabic) "حفظ الرقم السري" else "Save Bank PIN"
                            else -> if (isArabic) "تأكيد" else "Confirm"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.35f))
        }
    }
}

@Composable
private fun NumericKeyButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = tween(90),
        label = "key_scale",
    )

    Surface(
        modifier = modifier
            .height(62.dp)
            .scale(scale)
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick,
            ),
        shape = RoundedCornerShape(14.dp),
        color = if (pressed) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (pressed) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            )
        }
    }
}

@Composable
private fun KeypadActionButton(
    onClick: () -> Unit,
    enabled: Boolean,
    contentDescription: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = tween(90),
        label = "action_key_scale",
    )

    Box(
        modifier = modifier
            .height(62.dp)
            .scale(scale)
            .clip(RoundedCornerShape(14.dp))
            .background(if (pressed) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * Legacy helper name kept temporarily so non-refactored call sites smoothly use the numeric-only PIN dialog.
 */
@Composable
fun MasterPaymentPasswordDialog(
    isSetupMode: Boolean,
    onDismiss: () -> Unit,
    onSetPassword: suspend (String) -> Result<Unit>,
    onVerifyPassword: suspend (String) -> Result<Boolean>,
    onSuccess: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
    showBiometricButton: Boolean = false,
    biometricKind: BiometricHardwareKind = BiometricHardwareKind.FINGERPRINT,
    onBiometricClick: (() -> Unit)? = null,
) {
    NumericPinDialog(
        isSetupMode = isSetupMode,
        title = title,
        subtitle = subtitle,
        onDismiss = onDismiss,
        onSetPin = onSetPassword,
        onVerifyPin = onVerifyPassword,
        onSuccess = onSuccess,
        showBiometricButton = showBiometricButton,
        biometricKind = biometricKind,
        onBiometricClick = onBiometricClick,
    )
}
