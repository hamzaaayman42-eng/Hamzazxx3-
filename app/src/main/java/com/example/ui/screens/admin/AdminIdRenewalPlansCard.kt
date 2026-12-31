package com.example.ui.screens.admin

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.localization.toWesternDigits
import com.example.data.model.IdDurationUnit
import com.example.data.model.IdRenewalPlan
import java.util.UUID

/**
 * Editable list of Digital ID self-renewal packages inside Admin Control Center Settings.
 * Admins can configure Arabic/English labels, duration value/unit, price (Virtual EGP), and active toggle.
 */
@Composable
fun AdminIdRenewalPlansCard(
    plans: List<IdRenewalPlan>,
    isArabic: Boolean,
    onPlansChange: (List<IdRenewalPlan>) -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Badge,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isArabic) "باقات تجديد الهوية الذاتي" else "Self-Service ID Renewal Plans",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (isArabic) {
                            "الأسعار والمدد المعروضة للمستخدمين عند التجديد من الكارت"
                        } else {
                            "Prices and durations shown to users renewing by card"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    enabled = plans.isNotEmpty(),
                    onClick = {
                        onPlansChange(
                            plans.map { plan ->
                                plan.copy(price = (plan.price.coerceAtLeast(1L) * 3L).coerceAtMost(100_000_000L))
                            }
                        )
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("admin_plans_multiply_x3_button"),
                ) {
                    Text(
                        text = if (isArabic) "ضرب الأسعار ×3" else "Multiply Prices ×3",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                OutlinedButton(
                    onClick = {
                        onPlansChange(com.example.data.model.DEFAULT_ID_RENEWAL_PLANS)
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("admin_plans_reset_defaults_button"),
                ) {
                    Text(
                        text = if (isArabic) "افتراضي (×3)" else "Defaults (×3)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            if (plans.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (isArabic) {
                            "لا توجد باقات مضافة حالياً. سيتم إيقاف التجديد الذاتي للمستخدمين حتى تضيف باقة."
                        } else {
                            "No plans configured. Self-renewal is paused until you add a plan."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }

            plans.forEachIndexed { index, plan ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (plan.active) 0.42f else 0.22f),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (plan.active) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_plan_card_$index"),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = if (isArabic) "باقة ${index + 1}" else "Plan ${index + 1}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (plan.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(
                                    checked = plan.active,
                                    onCheckedChange = { checked ->
                                        onPlansChange(plans.toMutableList().also { it[index] = plan.copy(active = checked) })
                                    },
                                    modifier = Modifier.testTag("admin_plan_active_switch_$index"),
                                )
                                IconButton(
                                    onClick = {
                                        onPlansChange(plans.toMutableList().also { it.removeAt(index) })
                                    },
                                    modifier = Modifier.testTag("admin_plan_delete_$index"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = if (isArabic) "حذف الباقة" else "Delete plan",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = plan.labelAr,
                                onValueChange = { value ->
                                    onPlansChange(plans.toMutableList().also { it[index] = plan.copy(labelAr = value.take(40)) })
                                },
                                label = { Text(if (isArabic) "الاسم (عربي)" else "Label (AR)") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_plan_label_ar_$index"),
                            )
                            OutlinedTextField(
                                value = plan.labelEn,
                                onValueChange = { value ->
                                    onPlansChange(plans.toMutableList().also { it[index] = plan.copy(labelEn = value.take(40)) })
                                },
                                label = { Text(if (isArabic) "الاسم (EN)" else "Label (EN)") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_plan_label_en_$index"),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = if (plan.durationValue > 0L) plan.durationValue.toString() else "",
                                onValueChange = { raw ->
                                    val digits = raw.toWesternDigits().filter { it.isDigit() }.take(5)
                                    val value = digits.toLongOrNull() ?: 0L
                                    onPlansChange(plans.toMutableList().also { it[index] = plan.copy(durationValue = value) })
                                },
                                label = { Text(if (isArabic) "المدة" else "Duration") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_plan_duration_$index"),
                            )
                            OutlinedTextField(
                                value = if (plan.price > 0L) plan.price.toString() else "",
                                onValueChange = { raw ->
                                    val digits = raw.toWesternDigits().filter { it.isDigit() }.take(9)
                                    val value = digits.toLongOrNull() ?: 0L
                                    onPlansChange(plans.toMutableList().also { it[index] = plan.copy(price = value) })
                                },
                                label = { Text(if (isArabic) "السعر (جنيه)" else "Fee (EGP)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_plan_price_$index"),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            IdDurationUnit.entries.forEach { unit ->
                                FilterChip(
                                    selected = plan.parsedUnit == unit,
                                    onClick = {
                                        onPlansChange(plans.toMutableList().also { it[index] = plan.copy(durationUnit = unit.name) })
                                    },
                                    label = { Text(unit.label(isArabic)) },
                                    modifier = Modifier.testTag("admin_plan_unit_${index}_${unit.name.lowercase()}"),
                                )
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                enabled = plans.size < 10,
                onClick = {
                    val newId = "plan_${UUID.randomUUID().toString().replace("-", "").take(8)}"
                    onPlansChange(
                        plans + IdRenewalPlan(
                            id = newId,
                            labelAr = "باقة جديدة",
                            labelEn = "New Plan",
                            durationValue = 7L,
                            durationUnit = IdDurationUnit.DAYS.name,
                            price = 100L,
                            active = true,
                            sortOrder = plans.size,
                        ),
                    )
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("admin_add_renewal_plan_button"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isArabic) "إضافة باقة تجديد (${plans.size}/10)" else "Add Renewal Plan (${plans.size}/10)",
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
