package com.example.ui.screens.admin

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.toWesternDigits
import com.example.data.media.ImageEncodingHelper
import com.example.data.model.DigitalId
import com.example.data.model.IdDurationUnit
import com.example.data.model.UserProfile
import com.example.data.model.normalizeUsernameInput
import com.example.ui.components.DigitalIdCardView
import com.example.ui.theme.ExpenseRed
import kotlinx.coroutines.launch

@Composable
fun AdminDigitalIdSection(
    users: List<UserProfile>,
    digitalIds: List<DigitalId>,
    onIssueId: suspend (UserProfile, String, String, Long, IdDurationUnit, String, String?) -> Result<DigitalId>,
    onRenewId: suspend (DigitalId, Long, IdDurationUnit) -> Result<String>,
    onUpdateIdPhoto: suspend (DigitalId, String) -> Result<Unit>,
    onToggleIdStatus: suspend (DigitalId, Boolean) -> Result<Unit>,
    onEditId: suspend (DigitalId, String, String, String, String?, Boolean) -> Result<Unit> = { _, _, _, _, _, _ -> Result.success(Unit) },
    onDeleteId: suspend (DigitalId) -> Result<Unit> = { Result.success(Unit) },
    onFetchIdPhoto: suspend (String) -> String? = { null },
    onMessage: (String) -> Unit,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var usernameQuery by remember { mutableStateOf("") }
    var matchedUser by remember { mutableStateOf<UserProfile?>(null) }
    var fullName by remember { mutableStateOf("") }
    var extraDetails by remember { mutableStateOf("") }
    var durationValue by remember { mutableStateOf("30") }
    var durationUnit by remember { mutableStateOf(IdDurationUnit.DAYS) }
    var customId by remember { mutableStateOf("") }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var photoBase64 by remember { mutableStateOf<String?>(null) }
    var issuing by remember { mutableStateOf(false) }

    // Renewal dialog state
    var renewTargetId by remember { mutableStateOf<DigitalId?>(null) }
    var renewDuration by remember { mutableStateOf("30") }
    var renewUnit by remember { mutableStateOf(IdDurationUnit.DAYS) }

    // Edit & Delete dialog states
    var editTargetId by remember { mutableStateOf<DigitalId?>(null) }
    var deleteTargetId by remember { mutableStateOf<DigitalId?>(null) }

    // Photo update target (quick replace from card row)
    var photoUpdateTarget by remember { mutableStateOf<DigitalId?>(null) }

    // Zero-permission Android Photo Picker (Google Play policy compliant)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            ImageEncodingHelper.encodeUriToBase64(context, uri)
                .onSuccess { b64 ->
                    val existing = photoUpdateTarget
                    if (existing != null) {
                        photoUpdateTarget = null
                        scope.launch {
                            onUpdateIdPhoto(existing, b64)
                                .onSuccess { onMessage(s.operationSuccess) }
                                .onFailure { onMessage(it.message ?: "Error") }
                        }
                    } else {
                        photoBase64 = b64
                        previewBitmap = ImageEncodingHelper.decodeBase64ToBitmap(b64)
                    }
                }
                .onFailure { onMessage(it.message ?: "Image error") }
        } else {
            photoUpdateTarget = null
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            val b64 = ImageEncodingHelper.encodeBitmapToBase64(bitmap)
            photoBase64 = b64
            previewBitmap = ImageEncodingHelper.decodeBase64ToBitmap(b64)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) cameraLauncher.launch(null)
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(s.adminIssueId, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(s.idPhotoAutoSyncedNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = usernameQuery,
                        onValueChange = { usernameQuery = it },
                        label = { Text(s.lookupByUsername) },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("admin_id_username_input"),
                    )
                    Button(
                        onClick = {
                            val norm = normalizeUsernameInput(usernameQuery)
                            val found = users.firstOrNull { it.username.equals(norm, ignoreCase = true) }
                            matchedUser = found
                            if (found != null) {
                                if (fullName.isBlank()) fullName = found.displayName
                            } else {
                                onMessage(s.noData)
                            }
                        },
                        modifier = Modifier.height(56.dp),
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null)
                    }
                }

                val target = matchedUser
                if (target != null) {
                    Text(
                        text = "${target.displayName} (@${target.username})",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            val bmp = previewBitmap
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(Icons.Filled.Person, contentDescription = null)
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                            OutlinedButton(
                                onClick = {
                                    photoUpdateTarget = null
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(s.pickPhoto)
                            }
                            OutlinedButton(
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context, Manifest.permission.CAMERA
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) cameraLauncher.launch(null)
                                    else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(s.capturePhoto)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it },
                        label = { Text(s.fullNameLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = extraDetails,
                        onValueChange = { extraDetails = it },
                        label = { Text(s.detailsLabel) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = customId,
                        onValueChange = { customId = it.toWesternDigits().filter { ch -> ch.isDigit() }.take(4) },
                        label = { Text(s.customFourDigitOptional) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Text(s.durationLabel, style = MaterialTheme.typography.labelLarge)
                    OutlinedTextField(
                        value = durationValue,
                        onValueChange = { durationValue = it.toWesternDigits().filter { ch -> ch.isDigit() }.take(5) },
                        label = { Text(s.durationLabel) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IdDurationUnit.entries.forEach { unit ->
                            FilterChip(
                                selected = durationUnit == unit,
                                onClick = { durationUnit = unit },
                                label = { Text(unit.label(isArabic)) },
                            )
                        }
                    }

                    Button(
                        enabled = !issuing && fullName.trim().length >= 2 && (durationValue.toLongOrNull() ?: 0L) >= 1L,
                        onClick = {
                            val dur = durationValue.toLongOrNull() ?: 1L
                            scope.launch {
                                issuing = true
                                onIssueId(target, fullName, extraDetails, dur, durationUnit, customId, photoBase64)
                                    .onSuccess { issued ->
                                        onMessage("${s.operationSuccess} — ID: ${issued.idNumber}")
                                        customId = ""
                                        extraDetails = ""
                                        photoBase64 = null
                                        previewBitmap = null
                                    }
                                    .onFailure { onMessage(it.message ?: "Error") }
                                issuing = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("admin_issue_id_button"),
                    ) {
                        if (issuing) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text(s.issueIdButton)
                    }
                }
            }
        }

        Text("${s.digitalIdTitle} (${digitalIds.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        digitalIds.forEach { id ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DigitalIdCardView(digitalId = id, photoBase64 = null)
                val isSuspended = id.status == "SUSPENDED"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            editTargetId = id
                        },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("admin_edit_id_${id.idNumber}"),
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isArabic) "تعديل" else "Edit", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            renewTargetId = id
                            renewDuration = "30"
                            renewUnit = IdDurationUnit.DAYS
                        },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("admin_renew_id_${id.idNumber}"),
                    ) {
                        Text(s.renewId, maxLines = 1)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            photoUpdateTarget = id
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Text(s.pickPhoto, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                onToggleIdStatus(id, !isSuspended)
                                    .onSuccess { onMessage(s.operationSuccess) }
                                    .onFailure { onMessage(it.message ?: "Error") }
                            }
                        },
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Text(if (isSuspended) s.restoreIdButton else s.suspendIdButton, maxLines = 1)
                    }
                }
                OutlinedButton(
                    onClick = { deleteTargetId = id },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ExpenseRed),
                    border = BorderStroke(1.dp, ExpenseRed.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("admin_delete_id_${id.idNumber}"),
                ) {
                    Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isArabic) "حذف الهوية نهائياً" else "Delete ID Permanently")
                }
            }
        }
    }

    val rt = renewTargetId
    if (rt != null) {
        AlertDialog(
            onDismissRequest = { renewTargetId = null },
            title = { Text("${s.renewId} — ${rt.idNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(s.renewedAutoActiveMsg, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = renewDuration,
                        onValueChange = { renewDuration = it.toWesternDigits().filter { c -> c.isDigit() }.take(5) },
                        label = { Text(s.durationLabel) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IdDurationUnit.entries.forEach { unit ->
                            FilterChip(
                                selected = renewUnit == unit,
                                onClick = { renewUnit = unit },
                                label = { Text(unit.label(isArabic)) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = (renewDuration.toLongOrNull() ?: 0L) >= 1L,
                    onClick = {
                        val dur = renewDuration.toLongOrNull() ?: 1L
                        scope.launch {
                            onRenewId(rt, dur, renewUnit)
                                .onSuccess { newExp -> onMessage("${s.operationSuccess} → $newExp") }
                                .onFailure { onMessage(it.message ?: "Error") }
                            renewTargetId = null
                        }
                    },
                ) { Text(s.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { renewTargetId = null }) { Text(s.cancel) }
            },
        )
    }

    val editTarget = editTargetId
    if (editTarget != null) {
        AdminEditDigitalIdDialog(
            digitalId = editTarget,
            isArabic = isArabic,
            onFetchPhoto = onFetchIdPhoto,
            onSave = { name, details, status, newPhoto, removePhoto ->
                onEditId(editTarget, name, details, status, newPhoto, removePhoto)
            },
            onDismiss = { editTargetId = null },
            onMessage = { msg ->
                editTargetId = null
                onMessage(msg)
            },
        )
    }

    val delTarget = deleteTargetId
    if (delTarget != null) {
        AlertDialog(
            onDismissRequest = { deleteTargetId = null },
            title = {
                Text(
                    text = if (isArabic) "حذف الهوية نهائياً؟" else "Delete ID Permanently?",
                    color = ExpenseRed,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Text(
                    if (isArabic) {
                        "سيتم حذف الهوية رقم ${delTarget.idNumber} (${delTarget.fullName}) وصورتها ودليلها من كل مكان ولا يمكن استرجاعها."
                    } else {
                        "Digital ID ${delTarget.idNumber} (${delTarget.fullName}), its photo, and directory entry will be permanently deleted."
                    }
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ExpenseRed,
                        contentColor = Color.White,
                    ),
                    onClick = {
                        scope.launch {
                            onDeleteId(delTarget)
                                .onSuccess { onMessage(if (isArabic) "تم حذف الهوية نهائياً" else "ID permanently deleted") }
                                .onFailure { onMessage(it.message ?: "Error") }
                            deleteTargetId = null
                        }
                    },
                    modifier = Modifier.testTag("admin_confirm_delete_id_button"),
                ) {
                    Text(if (isArabic) "حذف نهائي" else "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargetId = null }) { Text(s.cancel) }
            },
        )
    }
}

@Composable
private fun AdminEditDigitalIdDialog(
    digitalId: DigitalId,
    isArabic: Boolean,
    onFetchPhoto: suspend (String) -> String?,
    onSave: suspend (fullName: String, extraDetails: String, status: String, newPhotoBase64: String?, removePhoto: Boolean) -> Result<Unit>,
    onDismiss: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var fullName by remember(digitalId.idNumber) { mutableStateOf(digitalId.fullName) }
    var extraDetails by remember(digitalId.idNumber) { mutableStateOf(digitalId.extraDetails) }
    var status by remember(digitalId.idNumber) { mutableStateOf(digitalId.status.ifBlank { "ACTIVE" }) }
    var existingPhotoBitmap by remember(digitalId.idNumber) { mutableStateOf<Bitmap?>(null) }
    var newPhotoBase64 by remember(digitalId.idNumber) { mutableStateOf<String?>(null) }
    var removePhoto by remember(digitalId.idNumber) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(digitalId.idNumber, digitalId.hasPhoto) {
        if (digitalId.hasPhoto) {
            val b64 = onFetchPhoto(digitalId.idNumber)
            if (!b64.isNullOrBlank()) {
                existingPhotoBitmap = ImageEncodingHelper.decodeBase64ToBitmap(b64)
            }
        }
    }

    val editPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            ImageEncodingHelper.encodeUriToBase64(context, uri)
                .onSuccess { b64 ->
                    newPhotoBase64 = b64
                    removePhoto = false
                    existingPhotoBitmap = ImageEncodingHelper.decodeBase64ToBitmap(b64)
                }
        }
    }

    val editCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            val b64 = ImageEncodingHelper.encodeBitmapToBase64(bitmap)
            newPhotoBase64 = b64
            removePhoto = false
            existingPhotoBitmap = ImageEncodingHelper.decodeBase64ToBitmap(b64)
        }
    }

    val editCameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) editCameraLauncher.launch(null)
    }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = if (isArabic) "تعديل الهوية — ${digitalId.idNumber}" else "Edit Digital ID — ${digitalId.idNumber}",
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        val bmp = if (removePhoto) null else existingPhotoBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(Icons.Filled.Person, contentDescription = null)
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                editPhotoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isArabic) "اختيار صورة" else "Gallery", maxLines = 1)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context, Manifest.permission.CAMERA
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) editCameraLauncher.launch(null)
                                    else editCameraPermLauncher.launch(Manifest.permission.CAMERA)
                                },
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) {
                                Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            if ((digitalId.hasPhoto || newPhotoBase64 != null) && !removePhoto) {
                                OutlinedButton(
                                    onClick = {
                                        newPhotoBase64 = null
                                        removePhoto = true
                                    },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ExpenseRed),
                                    modifier = Modifier.weight(1f).height(48.dp),
                                ) {
                                    Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it.take(80) },
                    label = { Text(if (isArabic) "الاسم الكامل" else "Full Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("admin_edit_id_name_input"),
                )

                OutlinedTextField(
                    value = extraDetails,
                    onValueChange = { extraDetails = it.take(300) },
                    label = { Text(if (isArabic) "بيانات إضافية" else "Extra Details") },
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("admin_edit_id_details_input"),
                )

                Text(
                    text = if (isArabic) "حالة الهوية" else "ID Status",
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = status == "ACTIVE",
                        onClick = { status = "ACTIVE" },
                        label = { Text(if (isArabic) "نشطة" else "Active") },
                    )
                    FilterChip(
                        selected = status == "SUSPENDED",
                        onClick = { status = "SUSPENDED" },
                        label = { Text(if (isArabic) "موقوفة" else "Suspended") },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !saving && fullName.trim().length >= 2,
                onClick = {
                    saving = true
                    scope.launch {
                        onSave(fullName.trim(), extraDetails.trim(), status, newPhotoBase64, removePhoto)
                            .onSuccess {
                                onMessage(if (isArabic) "تم تعديل بطاقة الهوية بنجاح" else "Digital ID updated")
                            }
                            .onFailure { err ->
                                onMessage(err.message ?: "Error")
                            }
                        saving = false
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("admin_save_edit_id_button"),
            ) {
                if (saving) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(if (isArabic) "حفظ التعديلات" else "Save Changes")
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
