package com.example.ui.screens.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.toWesternDigits
import com.example.data.model.IdRenewalPlan
import com.example.data.model.SystemSettings
import com.example.ui.components.NumericPinDialog
import kotlinx.coroutines.launch

@Composable
fun AdminSettingsSection(
    currentSettings: SystemSettings,
    onSaveSettings: suspend (
        requireReauthForSensitiveOps: Boolean,
        allowBiometricUnlock: Boolean,
        contactlessMaxAmount: Long,
        fineHourlyPenalty: Long,
        noticeAr: String,
        noticeEn: String,
        idRenewalPlans: List<IdRenewalPlan>,
    ) -> Result<Unit>,
    onSetAdminPin: (suspend (String) -> Result<Unit>)? = null,
    onVerifyAdminPin: (suspend (String) -> Result<Boolean>)? = null,
    onFullSystemWipe: (suspend (Boolean, Boolean, Boolean, Boolean, Boolean, Boolean, Boolean) -> Result<Int>)? = null,
    onMessage: (String) -> Unit,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val scope = rememberCoroutineScope()

    var requireReauth by remember(currentSettings) { mutableStateOf(currentSettings.requireReauthForSensitiveOps) }
    var allowBiometrics by remember(currentSettings) { mutableStateOf(currentSettings.allowBiometricUnlock) }
    var maxAmountText by remember(currentSettings) { mutableStateOf(currentSettings.contactlessMaxAmount.toString()) }
    var finePenaltyText by remember(currentSettings) { mutableStateOf(currentSettings.fineHourlyPenalty.coerceAtLeast(1L).toString()) }
    var noticeAr by remember(currentSettings) { mutableStateOf(currentSettings.virtualCurrencyNoticeAr) }
    var noticeEn by remember(currentSettings) { mutableStateOf(currentSettings.virtualCurrencyNoticeEn) }
    var renewalPlans by remember(currentSettings) { mutableStateOf(currentSettings.effectiveRenewalPlans()) }
    var saving by remember { mutableStateOf(false) }
    var showChangeAdminPinDialog by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(s.adminSettingsTab, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(s.requireAuthSensitiveOps, modifier = Modifier.weight(1f))
                    Switch(checked = requireReauth, onCheckedChange = { requireReauth = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(s.enableBiometricUnlock, modifier = Modifier.weight(1f))
                    Switch(checked = allowBiometrics, onCheckedChange = { allowBiometrics = it })
                }

                OutlinedTextField(
                    value = maxAmountText,
                    onValueChange = { maxAmountText = it.toWesternDigits().filter { c -> c.isDigit() }.take(9) },
                    label = { Text("${s.amountLabel} (Max Contactless)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = finePenaltyText,
                    onValueChange = { finePenaltyText = it.toWesternDigits().filter { c -> c.isDigit() }.take(7) },
                    label = {
                        Text(
                            if (isArabic) "زيادة الغرامة كل ساعة تأخير (جنيه)"
                            else "Fine Late Penalty per Hour (EGP)"
                        )
                    },
                    supportingText = {
                        Text(
                            if (isArabic) "الافتراضي 100 جنيه لكل ساعة بعد مرور ساعة من اعتماد الغرامة"
                            else "Default: 100 EGP added every hour after the 1-hour deadline"
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_fine_hourly_penalty_input"),
                )

                OutlinedTextField(
                    value = noticeAr,
                    onValueChange = { noticeAr = it.take(240) },
                    label = { Text("Arabic Virtual Disclaimer") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = noticeEn,
                    onValueChange = { noticeEn = it.take(240) },
                    label = { Text("English Virtual Disclaimer") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (onSetAdminPin != null && onVerifyAdminPin != null) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    OutlinedButton(
                        onClick = { showChangeAdminPinDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("admin_change_pin_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isArabic) "تغيير الرقم السري لمركز التحكم" else "Change Admin PIN",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        AdminIdRenewalPlansCard(
            plans = renewalPlans,
            isArabic = isArabic,
            onPlansChange = { renewalPlans = it },
        )

        Button(
            enabled = !saving,
            onClick = {
                val invalidPlan = renewalPlans.firstOrNull {
                    it.price <= 0L || it.durationValue <= 0L || (it.labelAr.isBlank() && it.labelEn.isBlank())
                }
                if (invalidPlan != null) {
                    onMessage(
                        if (isArabic) "تأكد من إدخال اسم ومدة وسعر صحيح لكل باقة تجديد"
                        else "Ensure every renewal plan has a label, positive duration, and positive fee"
                    )
                    return@Button
                }
                val maxAmt = (maxAmountText.toLongOrNull() ?: 100_000L).coerceAtLeast(1L)
                val finePenalty = (finePenaltyText.toLongOrNull() ?: 100L).coerceIn(1L, 1_000_000L)
                scope.launch {
                    saving = true
                    onSaveSettings(requireReauth, allowBiometrics, maxAmt, finePenalty, noticeAr.trim(), noticeEn.trim(), renewalPlans)
                        .onSuccess { onMessage(s.operationSuccess) }
                        .onFailure { onMessage(it.message ?: "Error") }
                    saving = false
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("admin_save_settings_button"),
        ) {
            if (saving) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            else Text(s.save)
        }

        if (onFullSystemWipe != null) {
            AdminSystemResetCard(
                isArabic = isArabic,
                onFullSystemWipe = onFullSystemWipe,
                onMessage = onMessage,
            )
        }
    }

    if (showChangeAdminPinDialog && onSetAdminPin != null && onVerifyAdminPin != null) {
        NumericPinDialog(
            isSetupMode = true,
            title = if (isArabic) "تغيير الرقم السري لمركز التحكم" else "Change Admin PIN",
            subtitle = if (isArabic) "أدخل رقماً سرياً جديداً (4 إلى 8 أرقام)" else "Choose a new 4–8 digit Admin PIN",
            onDismiss = { showChangeAdminPinDialog = false },
            onSetPin = onSetAdminPin,
            onVerifyPin = onVerifyAdminPin,
            onSuccess = {
                showChangeAdminPinDialog = false
                onMessage(if (isArabic) "تم تحديث الرقم السري لمركز التحكم" else "Admin PIN updated")
            },
        )
    }
}
