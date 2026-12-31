package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.formatNumberWestern
import com.example.data.media.ImageEncodingHelper
import com.example.data.model.UserProfile
import com.example.data.model.isValidUsernameFormat
import com.example.data.model.normalizeUsernameInput
import com.example.data.security.BiometricAuthHelper
import com.example.data.security.BiometricCapability
import com.example.data.security.BiometricHardwareKind
import com.example.ui.components.AvatarPresetPicker
import com.example.ui.components.NumericPinDialog
import com.example.ui.components.UserAvatarBadge
import com.example.ui.theme.ExpenseRed
import com.example.ui.theme.Gold600
import com.example.ui.theme.IncomeGreen
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(
    profile: UserProfile,
    userEmail: String,
    isDarkMode: Boolean,
    appLanguage: AppLanguage,
    hasMasterPassword: Boolean,
    biometricEnabled: Boolean,
    requireReauthForSensitiveOps: Boolean,
    isAdmin: Boolean,
    onToggleDarkMode: (Boolean) -> Unit,
    onToggleLanguage: (AppLanguage) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onToggleRequireReauth: (Boolean) -> Unit,
    onSetMasterPassword: suspend (String) -> Result<Unit>,
    onVerifyMasterPassword: suspend (String) -> Result<Boolean>,
    onSaveProfile: suspend (displayName: String, avatarPreset: Int) -> Result<Unit>,
    onUpdateProfilePhoto: suspend (avatarBase64: String?) -> Result<Unit> = { Result.success(Unit) },
    onCheckUsername: suspend (String) -> Result<Boolean> = { Result.success(false) },
    onChangeUsername: suspend (String) -> Result<String> = { Result.success(it) },
    onOpenMyCards: () -> Unit = {},
    onOpenMyDigitalId: () -> Unit = {},
    onOpenMyLands: () -> Unit = {},
    onOpenAdmin: () -> Unit,
    onSignOut: () -> Unit,
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val biometricCap = remember(context) { BiometricAuthHelper.checkCapability(context) }
    val biometricKind = remember(context) { BiometricAuthHelper.detectHardwareKind(context) }
    val isArabic = appLanguage == AppLanguage.AR
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var displayName by remember(profile.displayName) { mutableStateOf(profile.displayName) }
    var selectedPreset by remember(profile.avatarPreset) { mutableIntStateOf(profile.avatarPreset) }
    var isSaving by remember { mutableStateOf(false) }
    var isUploadingPhoto by remember { mutableStateOf(false) }
    var showPayPwDialog by remember { mutableStateOf(false) }
    var showUsernameDialog by remember { mutableStateOf(false) }

    // Zero-permission Android Photo Picker (Google Play policy compliant)
    val avatarPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            ImageEncodingHelper.encodeUriToBase64(context, uri)
                .onSuccess { b64 ->
                    isUploadingPhoto = true
                    scope.launch {
                        onUpdateProfilePhoto(b64)
                            .onSuccess {
                                snackbarHostState.showSnackbar(
                                    if (isArabic) "تم تحديث صورتك الشخصية" else "Profile photo updated"
                                )
                            }
                            .onFailure { err ->
                                snackbarHostState.showSnackbar(err.message ?: "Error")
                            }
                        isUploadingPhoto = false
                    }
                }
                .onFailure { err ->
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            err.message ?: if (isArabic) "تعذر قراءة الصورة" else "Could not load image"
                        )
                    }
                }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = s.navProfile,
                style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.fillMaxWidth(),
            )

            // Avatar + Photo Controls
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    UserAvatarBadge(
                        displayName = displayName.ifBlank { profile.displayName },
                        avatarPreset = selectedPreset,
                        photoUrl = profile.photoUrl,
                        avatarBase64 = profile.syncedAvatarBase64,
                        size = 96.dp,
                    )
                    if (isUploadingPhoto) {
                        CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        enabled = !isUploadingPhoto,
                        onClick = {
                            avatarPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("profile_pick_photo_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoCamera,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (isArabic) "تغيير الصورة" else "Change Photo")
                    }

                    if (profile.syncedAvatarBase64.isNotBlank()) {
                        OutlinedButton(
                            enabled = !isUploadingPhoto,
                            onClick = {
                                isUploadingPhoto = true
                                scope.launch {
                                    onUpdateProfilePhoto("")
                                        .onSuccess {
                                            snackbarHostState.showSnackbar(
                                                if (isArabic) "تم إزالة الصورة الشخصية" else "Profile photo removed"
                                            )
                                        }
                                        .onFailure { err ->
                                            snackbarHostState.showSnackbar(err.message ?: "Error")
                                        }
                                    isUploadingPhoto = false
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("profile_remove_photo_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = if (isArabic) "إزالة الصورة" else "Remove photo",
                                tint = ExpenseRed,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (isArabic) "إزالة" else "Remove", color = ExpenseRed)
                        }
                    }
                }

                // Username row with Copy + Change Username actions
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "@${profile.username}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    if (userEmail.isNotBlank()) {
                        Text(
                            text = userEmail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        Surface(
                            onClick = {
                                clipboard.setText(AnnotatedString("@${profile.username}"))
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (isArabic) "تم نسخ اسم المستخدم @${profile.username}" else "Copied @${profile.username}"
                                    )
                                }
                            },
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("profile_copy_username_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = if (isArabic) "نسخ المعرف" else "Copy",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }

                        Surface(
                            onClick = { showUsernameDialog = true },
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("profile_change_username_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurface)
                                Text(
                                    text = if (isArabic) "تغيير اليوزرنيم" else "Change @",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
            }

            // Quick Shortcuts Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ProfileQuickShortcut(
                    icon = Icons.Rounded.CreditCard,
                    label = if (isArabic) "بطاقاتي" else "My Cards",
                    onClick = onOpenMyCards,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("profile_shortcut_cards"),
                )
                ProfileQuickShortcut(
                    icon = Icons.Rounded.Badge,
                    label = if (isArabic) "هويتي" else "My ID",
                    onClick = onOpenMyDigitalId,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("profile_shortcut_id"),
                )
                ProfileQuickShortcut(
                    icon = Icons.Rounded.Landscape,
                    label = if (isArabic) "أراضيّ" else "My Lands",
                    onClick = onOpenMyLands,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("profile_shortcut_lands"),
                )
            }

            // Quiz Reward Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = Gold600, modifier = Modifier.size(32.dp))
                    Column {
                        Text(
                            text = if (isArabic) "اختبار المكافأة الترحيبي" else "Onboarding Reward Quiz",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "${profile.quizScore} / 10 • ${formatNumberWestern(profile.quizRewardPoints)} ${s.pts}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }

            // Language Switcher Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(s.languageTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        FilterChip(
                            selected = appLanguage == AppLanguage.AR,
                            onClick = { onToggleLanguage(AppLanguage.AR) },
                            label = { Text(s.arabicLabel) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("profile_lang_ar"),
                        )
                        FilterChip(
                            selected = appLanguage == AppLanguage.EN,
                            onClick = { onToggleLanguage(AppLanguage.EN) },
                            label = { Text(s.englishLabel) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("profile_lang_en"),
                        )
                    }
                }
            }

            // Security & Biometrics card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(s.securityBiometricsTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text(s.masterPayPasswordTitle, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = if (hasMasterPassword) s.active else s.setMasterPayPassword,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { showPayPwDialog = true },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("profile_master_password_button"),
                        ) {
                            Text(if (hasMasterPassword) s.changeMasterPayPassword else s.save)
                        }
                    }

                    if (biometricCap != BiometricCapability.NO_HARDWARE) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = if (biometricKind == BiometricHardwareKind.FACE) Icons.Rounded.Face else Icons.Rounded.Fingerprint,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Column {
                                    Text(
                                        text = BiometricAuthHelper.hardwareLabel(biometricKind, isArabic),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = when (biometricCap) {
                                            BiometricCapability.AVAILABLE -> s.biometricAvailable
                                            BiometricCapability.NONE_ENROLLED -> s.biometricNotEnrolled
                                            else -> s.biometricNoHardware
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Switch(
                                checked = biometricEnabled && biometricCap == BiometricCapability.AVAILABLE,
                                enabled = biometricCap == BiometricCapability.AVAILABLE,
                                onCheckedChange = onToggleBiometric,
                                modifier = Modifier.testTag("profile_biometric_switch"),
                            )
                        }

                        if (biometricCap == BiometricCapability.NONE_ENROLLED) {
                            OutlinedButton(
                                onClick = {
                                    runCatching { context.startActivity(BiometricAuthHelper.buildEnrollIntent()) }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                            ) {
                                Text(s.enrollBiometrics)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = s.requireAuthSensitiveOps,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = requireReauthForSensitiveOps,
                            onCheckedChange = onToggleRequireReauth,
                            modifier = Modifier.testTag("profile_reauth_switch"),
                        )
                    }
                }
            }

            // Edit profile card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = if (isArabic) "تعديل البيانات الظاهرة" else "Edit Profile",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it.take(60) },
                        label = { Text(s.fullNameLabel) },
                        leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_display_name_input"),
                        shape = RoundedCornerShape(14.dp),
                    )
                    AvatarPresetPicker(
                        selectedIndex = selectedPreset,
                        displayName = displayName,
                        onSelect = { selectedPreset = it },
                    )
                    Button(
                        onClick = {
                            isSaving = true
                            scope.launch {
                                onSaveProfile(displayName.trim(), selectedPreset)
                                    .onSuccess { snackbarHostState.showSnackbar(s.operationSuccess) }
                                    .onFailure { err -> snackbarHostState.showSnackbar(err.message ?: "Error") }
                                isSaving = false
                            }
                        },
                        enabled = !isSaving && displayName.trim().length >= 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("profile_save_button"),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp),
                            )
                        } else {
                            Icon(Icons.Rounded.Save, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text(s.save)
                        }
                    }
                }
            }

            // Dark mode switch
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(s.darkMode, style = MaterialTheme.typography.titleSmall)
                    }
                    Switch(
                        checked = isDarkMode,
                        onCheckedChange = onToggleDarkMode,
                        modifier = Modifier.testTag("profile_dark_mode_switch"),
                    )
                }
            }

            if (isAdmin) {
                Button(
                    onClick = onOpenAdmin,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("profile_open_admin_button"),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(s.adminHubTitle)
                }
            }

            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("profile_sign_out_button"),
                shape = RoundedCornerShape(16.dp),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(s.signOut)
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    if (showPayPwDialog) {
        NumericPinDialog(
            isSetupMode = true,
            title = if (hasMasterPassword) s.changeMasterPayPassword else s.setMasterPayPassword,
            onDismiss = { showPayPwDialog = false },
            onSetPin = onSetMasterPassword,
            onVerifyPin = onVerifyMasterPassword,
            onSuccess = {
                showPayPwDialog = false
                scope.launch { snackbarHostState.showSnackbar(s.masterPayPasswordSaved) }
            },
        )
    }

    if (showUsernameDialog) {
        ChangeUsernameDialog(
            currentUsername = profile.username,
            isArabic = isArabic,
            onCheckAvailability = onCheckUsername,
            onConfirmChange = onChangeUsername,
            onDismiss = { showUsernameDialog = false },
            onSuccess = { newUsername ->
                showUsernameDialog = false
                scope.launch {
                    snackbarHostState.showSnackbar(
                        if (isArabic) "تم تغيير اسم المستخدم إلى @$newUsername" else "Username changed to @$newUsername"
                    )
                }
            },
        )
    }
}

@Composable
private fun ProfileQuickShortcut(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ChangeUsernameDialog(
    currentUsername: String,
    isArabic: Boolean,
    onCheckAvailability: suspend (String) -> Result<Boolean>,
    onConfirmChange: suspend (String) -> Result<String>,
    onDismiss: () -> Unit,
    onSuccess: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var availabilityMsg by remember { mutableStateOf<String?>(null) }
    var isAvailable by remember { mutableStateOf<Boolean?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val normalized = remember(input) { normalizeUsernameInput(input) }
    val formatValid = remember(normalized) { isValidUsernameFormat(normalized) && normalized != currentUsername }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = if (isArabic) "تغيير اسم المستخدم" else "Change Username",
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isArabic) "اسمك الحالي: @$currentUsername\nاختر اسماً من 3–20 حرفاً إنجليزياً صغيراً أو أرقاماً أو (_)"
                    else "Current: @$currentUsername\nChoose 3–20 lowercase letters, numbers, or (_)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it.lowercase().filter { ch -> ch in 'a'..'z' || ch in '0'..'9' || ch == '_' || ch == '@' }.take(21)
                        isAvailable = null
                        availabilityMsg = null
                        errorMsg = null
                    },
                    label = { Text(if (isArabic) "اسم المستخدم الجديد" else "New username") },
                    leadingIcon = { Icon(Icons.Rounded.AlternateEmail, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("change_username_input"),
                )
                OutlinedButton(
                    enabled = formatValid && !checking && !saving,
                    onClick = {
                        checking = true
                        availabilityMsg = null
                        errorMsg = null
                        scope.launch {
                            onCheckAvailability(normalized)
                                .onSuccess { free ->
                                    isAvailable = free
                                    availabilityMsg = if (free) {
                                        if (isArabic) "متاح ✓" else "Available ✓"
                                    } else {
                                        if (isArabic) "مستخدم بالفعل" else "Already taken"
                                    }
                                }
                                .onFailure { err ->
                                    isAvailable = false
                                    errorMsg = err.message
                                }
                            checking = false
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("check_username_availability_button"),
                ) {
                    if (checking) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text(if (isArabic) "تحقق من التوفر" else "Check Availability")
                    }
                }
                if (availabilityMsg != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (isAvailable == true) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = IncomeGreen, modifier = Modifier.size(16.dp))
                        }
                        Text(
                            text = availabilityMsg.orEmpty(),
                            color = if (isAvailable == true) IncomeGreen else ExpenseRed,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                if (errorMsg != null) {
                    Text(
                        text = errorMsg.orEmpty(),
                        color = ExpenseRed,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = formatValid && isAvailable == true && !saving,
                onClick = {
                    saving = true
                    errorMsg = null
                    scope.launch {
                        onConfirmChange(normalized)
                            .onSuccess { updated -> onSuccess(updated) }
                            .onFailure { err ->
                                errorMsg = err.message ?: "Error"
                                isAvailable = false
                            }
                        saving = false
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("confirm_change_username_button"),
            ) {
                if (saving) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(if (isArabic) "حفظ التغيير" else "Save")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) {
                Text(if (isArabic) "إلغاء" else "Cancel")
            }
        },
    )
}
