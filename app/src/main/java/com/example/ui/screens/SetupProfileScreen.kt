package com.example.ui.screens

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.isValidUsernameFormat
import com.example.data.model.normalizeUsernameInput
import com.example.ui.components.AvatarPresetPicker
import com.example.ui.components.UserAvatarBadge
import com.example.ui.theme.IncomeGreen
import kotlinx.coroutines.launch

@Composable
fun SetupProfileScreen(
    initialDisplayName: String,
    initialPhotoUrl: String,
    darkModeEnabled: Boolean,
    onCheckUsername: suspend (String) -> Result<Boolean>,
    onRegister: suspend (username: String, displayName: String, avatarPreset: Int, darkMode: Boolean) -> Result<Unit>,
    onSignOut: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var displayName by remember { mutableStateOf(initialDisplayName.take(40)) }
    var usernameInput by remember { mutableStateOf("") }
    var selectedPreset by remember { mutableIntStateOf(0) }
    var isSubmitting by remember { mutableStateOf(false) }
    var isChecking by remember { mutableStateOf(false) }
    var usernameStatus by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 540.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "إعداد حسابك الجديد",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "اختر اسماً ظاهراً وصورة واسم مستخدم فريد لا يتكرر لاستقبال وتحويل النقاط.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                UserAvatarBadge(
                    displayName = displayName.ifBlank { "م" },
                    avatarPreset = selectedPreset,
                    photoUrl = initialPhotoUrl,
                    size = 86.dp,
                )

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = "اختر لون الصورة الرمزية",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        AvatarPresetPicker(
                            selectedIndex = selectedPreset,
                            displayName = displayName,
                            onSelect = { selectedPreset = it },
                        )

                        OutlinedTextField(
                            value = displayName,
                            onValueChange = {
                                displayName = it.take(60)
                                errorMessage = null
                            },
                            label = { Text("الاسم الظاهر") },
                            leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("setup_display_name_input"),
                            shape = RoundedCornerShape(16.dp),
                        )

                        OutlinedTextField(
                            value = usernameInput,
                            onValueChange = { raw ->
                                usernameInput = raw.lowercase().filter { it.isLetterOrDigit() || it == '_' }.take(20)
                                usernameStatus = null
                                errorMessage = null
                            },
                            label = { Text("اسم المستخدم الفريد (بالإنجليزية)") },
                            placeholder = { Text("مثال: ahmed_2025") },
                            leadingIcon = { Icon(Icons.Rounded.AlternateEmail, contentDescription = null) },
                            singleLine = true,
                            supportingText = {
                                Text("من 3 إلى 20 حرفاً إنجليزياً صغيراً أو أرقاماً أو (_)")
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("setup_username_input"),
                            shape = RoundedCornerShape(16.dp),
                        )

                        val normalized = normalizeUsernameInput(usernameInput)
                        TextButton(
                            onClick = {
                                if (!isValidUsernameFormat(normalized)) {
                                    usernameStatus = false to "اسم المستخدم يجب أن يكون من 3 إلى 20 حرفاً إنجليزياً أو أرقاماً أو (_)."
                                    return@TextButton
                                }
                                isChecking = true
                                scope.launch {
                                    onCheckUsername(normalized)
                                        .onSuccess { available ->
                                            usernameStatus = if (available) {
                                                true to "اسم المستخدم متاح ويمكنك استخدامه"
                                            } else {
                                                false to "اسم المستخدم مستخدم بالفعل، اختر اسماً آخر"
                                            }
                                        }
                                        .onFailure { err ->
                                            usernameStatus = false to (err.message ?: "تعذر التحقق حالياً")
                                        }
                                    isChecking = false
                                }
                            },
                            enabled = !isChecking && normalized.isNotBlank(),
                            modifier = Modifier.testTag("check_username_button"),
                        ) {
                            if (isChecking) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.size(8.dp))
                            }
                            Text("تحقق من توفر اسم المستخدم")
                        }

                        usernameStatus?.let { (available, message) ->
                            Surface(
                                color = if (available) {
                                    IncomeGreen.copy(alpha = 0.14f)
                                } else {
                                    MaterialTheme.colorScheme.errorContainer
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = if (available) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (available) IncomeGreen else MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (available) IncomeGreen else MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }

                        errorMessage?.let { msg ->
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = msg,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }

                        Button(
                            onClick = {
                                val userClean = normalizeUsernameInput(usernameInput)
                                if (displayName.trim().length < 2) {
                                    errorMessage = "يرجى إدخال اسم ظاهر من حرفين على الأقل."
                                    return@Button
                                }
                                if (!isValidUsernameFormat(userClean)) {
                                    errorMessage = "اسم المستخدم يجب أن يكون من 3 إلى 20 حرفاً إنجليزياً صغيراً أو أرقاماً أو (_)."
                                    return@Button
                                }
                                errorMessage = null
                                isSubmitting = true
                                scope.launch {
                                    onRegister(userClean, displayName.trim(), selectedPreset, darkModeEnabled)
                                        .onFailure { err ->
                                            errorMessage = err.message ?: "تعذر إنشاء الحساب، حاول مرة أخرى."
                                        }
                                    isSubmitting = false
                                }
                            },
                            enabled = !isSubmitting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("register_account_button"),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            if (isSubmitting) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(22.dp),
                                )
                            } else {
                                Text(
                                    text = "إنشاء الحساب والمتابعة للاختبار",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }

                TextButton(
                    onClick = onSignOut,
                    modifier = Modifier.testTag("setup_sign_out_button"),
                ) {
                    Text("تبديل حساب Google")
                }
            }
        }
    }
}
