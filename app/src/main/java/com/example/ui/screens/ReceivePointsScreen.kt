package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.model.ProximitySession
import com.example.data.model.UserProfile
import com.example.proximity.BleProximityManager
import com.example.proximity.QrCodeHelper
import com.example.ui.theme.IncomeGreen
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceivePointsScreen(
    profile: UserProfile,
    onPublishSession: suspend (code: String, requestedAmount: Long, active: Boolean) -> Result<ProximitySession>,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val bleManager = remember(context) { BleProximityManager(context) }

    val sessionCode = remember { QrCodeHelper.generateProximityCode() }
    var requestedAmountText by remember { mutableStateOf("") }
    var bleBroadcasting by remember { mutableStateOf(false) }
    var bleStatusMessage by remember { mutableStateOf("اضغط \"تفعيل البث بالتقارب\" ليرى المرسل جهازك عبر البلوتوث.") }

    val parsedAmount = requestedAmountText.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
    val qrPayload = remember(profile.username, parsedAmount, sessionCode) {
        QrCodeHelper.buildPayPayload(profile.username, parsedAmount, sessionCode)
    }
    val qrBitmap = remember(qrPayload) { QrCodeHelper.generateQrBitmap(qrPayload, 560) }
    val compat = remember { bleManager.checkCompatibility() }

    val blePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.all { it }
        if (granted) {
            scope.launch {
                onPublishSession(sessionCode, parsedAmount, true)
                bleManager.startAdvertising(sessionCode) { active, message ->
                    bleBroadcasting = active
                    bleStatusMessage = message
                }
            }
        } else {
            bleStatusMessage = "تم رفض إذن البلوتوث — يمكنك دائماً استقبال النقاط عبر رمز QR أو الكود."
        }
    }

    LaunchedEffect(sessionCode, parsedAmount) {
        onPublishSession(sessionCode, parsedAmount, true)
    }

    DisposableEffect(Unit) {
        onDispose {
            bleManager.release()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("استقبال النقاط") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "رجوع")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .widthIn(max = 560.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = profile.displayName,
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(50),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "@${profile.username}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    // Crisp white container for QR code legibility in both Light & Dark modes
                    Box(
                        modifier = Modifier
                            .size(240.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color.White)
                            .padding(12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (qrBitmap != null) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "رمز QR لاستقبال النقاط",
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    // 6-char Proximity Code badge
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "كود التقارب المؤقت",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Text(
                                text = sessionCode,
                                style = MaterialTheme.typography.headlineLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    OutlinedTextField(
                        value = requestedAmountText,
                        onValueChange = { raw -> requestedAmountText = raw.filter { it.isDigit() }.take(7) },
                        label = { Text("تحديد مبلغ مطلوب (اختياري)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                clipboardManager.setText(AnnotatedString(profile.username))
                                scope.launch {
                                    snackbarHostState.showSnackbar("تم نسخ اسم المستخدم: @${profile.username}")
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("receive_copy_username_button"),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("نسخ اليوزر")
                        }
                        OutlinedButton(
                            onClick = {
                                clipboardManager.setText(AnnotatedString(sessionCode))
                                scope.launch {
                                    snackbarHostState.showSnackbar("تم نسخ كود التقارب: $sessionCode")
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("receive_copy_code_button"),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("نسخ الكود")
                        }
                    }
                }
            }

            // BLE Broadcast Control Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = if (bleBroadcasting) Icons.Rounded.BluetoothConnected else Icons.Rounded.Bluetooth,
                            contentDescription = null,
                            tint = if (bleBroadcasting) IncomeGreen else MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "البث بالتقارب (BLE)",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    Text(
                        text = bleStatusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Start,
                    )
                    Button(
                        onClick = {
                            if (bleBroadcasting) {
                                bleManager.stopAdvertising()
                                bleBroadcasting = false
                                bleStatusMessage = "تم إيقاف البث عبر BLE."
                            } else {
                                val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    arrayOf(
                                        Manifest.permission.BLUETOOTH_ADVERTISE,
                                        Manifest.permission.BLUETOOTH_CONNECT,
                                    )
                                } else {
                                    arrayOf(Manifest.permission.BLUETOOTH_ADMIN)
                                }
                                blePermissionLauncher.launch(perms)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("receive_ble_toggle_button"),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(if (bleBroadcasting) "إيقاف البث بالتقارب" else "تفعيل البث بالتقارب")
                    }
                    if (!compat.supportsAdvertising) {
                        Text(
                            text = "ملاحظة: بعض الأجهزة الصادرة بين 2014 و2017 تدعم استقبال إشارة BLE فقط ولا تدعم البث. رمز QR والكود يعملان على جميع الأجهزة.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }
        }
    }
}
