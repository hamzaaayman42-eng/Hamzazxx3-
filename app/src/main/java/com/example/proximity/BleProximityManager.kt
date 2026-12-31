package com.example.proximity

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.ParcelUuid
import android.util.Log
import java.nio.charset.StandardCharsets
import java.util.UUID

data class BleCompatibilityReport(
    val hasBleHardware: Boolean,
    val isBluetoothEnabled: Boolean,
    val supportsScanning: Boolean,
    val supportsAdvertising: Boolean,
)

data class DiscoveredBleDevice(
    val code: String,
    val rssi: Int,
    val lastSeenMs: Long,
) {
    val proximityLabelAr: String
        get() = when {
            rssi >= -55 -> "قريب جداً"
            rssi >= -72 -> "قريب"
            else -> "متوسط المسافة"
        }
}

class BleProximityManager(context: Context) {
    private val appContext = context.applicationContext
    private val bluetoothManager: BluetoothManager? =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    private var advertiser: BluetoothLeAdvertiser? = null
    private var advertiseCallback: AdvertiseCallback? = null
    private var scanner: BluetoothLeScanner? = null
    private var scanCallback: ScanCallback? = null

    val serviceUuid: ParcelUuid = ParcelUuid(UUID.fromString(SERVICE_UUID_STRING))

    fun checkCompatibility(): BleCompatibilityReport {
        val hasBle = appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
        val adapter = bluetoothAdapter
        val btOn = adapter?.isEnabled == true
        val canScan = hasBle && btOn && adapter?.bluetoothLeScanner != null
        val canAdvertise = hasBle && btOn &&
            adapter?.isMultipleAdvertisementSupported == true &&
            adapter.bluetoothLeAdvertiser != null
        return BleCompatibilityReport(
            hasBleHardware = hasBle,
            isBluetoothEnabled = btOn,
            supportsScanning = canScan,
            supportsAdvertising = canAdvertise,
        )
    }

    @SuppressLint("MissingPermission")
    fun startAdvertising(
        code: String,
        onStatus: (Boolean, String) -> Unit,
    ) {
        stopAdvertising()
        val compat = checkCompatibility()
        if (!compat.hasBleHardware) {
            onStatus(false, "هاتفك لا يدعم تقنية BLE — استخدم رمز QR أو الكود.")
            return
        }
        if (!compat.isBluetoothEnabled) {
            onStatus(false, "يرجى تفعيل البلوتوث أولاً للبث بالتقارب.")
            return
        }
        if (!compat.supportsAdvertising) {
            onStatus(false, "جهازك يدعم المسح فقط ولا يدعم البث عبر BLE — استخدم رمز QR للمستلم.")
            return
        }
        val cleanCode = code.trim().uppercase().take(6)
        if (cleanCode.length != 6) {
            onStatus(false, "كود الجلسة غير صالح.")
            return
        }

        try {
            advertiser = bluetoothAdapter?.bluetoothLeAdvertiser
            val settings = AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                .setConnectable(false)
                .build()

            // Legacy 31-byte packet safe payload: 128-bit UUID + 6-byte ASCII session code
            val data = AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false)
                .addServiceUuid(serviceUuid)
                .addServiceData(serviceUuid, cleanCode.toByteArray(StandardCharsets.US_ASCII))
                .build()

            val callback = object : AdvertiseCallback() {
                override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                    onStatus(true, "جارٍ البث عبر BLE — قرّب هاتف المرسل الآن")
                }

                override fun onStartFailure(errorCode: Int) {
                    Log.w(TAG, "BLE advertise failed with code $errorCode")
                    onStatus(false, "تعذر تشغيل بث BLE على هذا الجهاز (رمز $errorCode). استخدم رمز QR.")
                }
            }
            advertiseCallback = callback
            advertiser?.startAdvertising(settings, data, callback)
        } catch (e: Exception) {
            Log.w(TAG, "BLE advertise exception", e)
            onStatus(false, "تعذر بدء بث BLE، يمكنك استخدام رمز QR كبديل فوري.")
        }
    }

    @SuppressLint("MissingPermission")
    fun stopAdvertising() {
        try {
            advertiseCallback?.let { advertiser?.stopAdvertising(it) }
        } catch (_: Exception) {
        } finally {
            advertiseCallback = null
        }
    }

    @SuppressLint("MissingPermission")
    fun startScanning(
        onDeviceFound: (DiscoveredBleDevice) -> Unit,
        onStatus: (Boolean, String) -> Unit,
    ) {
        stopScanning()
        val compat = checkCompatibility()
        if (!compat.hasBleHardware) {
            onStatus(false, "هاتفك لا يدعم BLE — يمكنك مسح رمز QR أو إدخال الكود.")
            return
        }
        if (!compat.isBluetoothEnabled) {
            onStatus(false, "يرجى تفعيل البلوتوث للبحث عن الهواتف القريبة.")
            return
        }
        val leScanner = bluetoothAdapter?.bluetoothLeScanner
        if (leScanner == null) {
            onStatus(false, "ماسح BLE غير متاح حالياً.")
            return
        }

        try {
            scanner = leScanner
            val filter = ScanFilter.Builder()
                .setServiceUuid(serviceUuid)
                .build()
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()

            val callback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult?) {
                    result ?: return
                    val bytes = result.scanRecord?.getServiceData(serviceUuid) ?: return
                    val code = String(bytes, StandardCharsets.US_ASCII).trim().uppercase()
                    if (code.matches(Regex("^[A-Z0-9]{6}$"))) {
                        onDeviceFound(
                            DiscoveredBleDevice(
                                code = code,
                                rssi = result.rssi,
                                lastSeenMs = System.currentTimeMillis(),
                            )
                        )
                    }
                }

                override fun onScanFailed(errorCode: Int) {
                    Log.w(TAG, "BLE scan failed with code $errorCode")
                    onStatus(false, "تعذر البحث عبر BLE (رمز $errorCode). استخدم مسح QR.")
                }
            }
            scanCallback = callback
            leScanner.startScan(listOf(filter), settings, callback)
            onStatus(true, "جارٍ البحث عن أجهزة قريبة عبر BLE...")
        } catch (e: Exception) {
            Log.w(TAG, "BLE scan exception", e)
            onStatus(false, "تعذر تشغيل بحث BLE، استخدم رمز QR.")
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScanning() {
        try {
            scanCallback?.let { scanner?.stopScan(it) }
        } catch (_: Exception) {
        } finally {
            scanCallback = null
        }
    }

    @SuppressLint("MissingPermission")
    fun startContactlessAdvertising(
        token: String,
        onStatus: (Boolean, String) -> Unit,
    ) {
        stopAdvertising()
        val compat = checkCompatibility()
        if (!compat.hasBleHardware || !compat.isBluetoothEnabled || !compat.supportsAdvertising) {
            onStatus(false, "BLE unavailable")
            return
        }
        val cleanToken = token.trim().uppercase().take(6)
        if (cleanToken.length != 6) {
            onStatus(false, "Invalid token")
            return
        }
        try {
            advertiser = bluetoothAdapter?.bluetoothLeAdvertiser
            val settings = AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
                .setConnectable(false)
                .build()
            val data = AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false)
                .addServiceUuid(contactlessUuid)
                .addServiceData(contactlessUuid, cleanToken.toByteArray(StandardCharsets.US_ASCII))
                .build()
            val callback = object : AdvertiseCallback() {
                override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                    onStatus(true, "BLE_ACTIVE")
                }

                override fun onStartFailure(errorCode: Int) {
                    Log.w(TAG, "Contactless BLE advertise failed code=$errorCode")
                    onStatus(false, "BLE_ERR_$errorCode")
                }
            }
            advertiseCallback = callback
            advertiser?.startAdvertising(settings, data, callback)
        } catch (e: Exception) {
            Log.w(TAG, "Contactless BLE advertise exception", e)
            onStatus(false, "BLE_ERR")
        }
    }

    @SuppressLint("MissingPermission")
    fun startContactlessScanning(
        onTokenFound: (String, Int) -> Unit,
        onStatus: (Boolean, String) -> Unit,
    ) {
        stopScanning()
        val compat = checkCompatibility()
        if (!compat.hasBleHardware || !compat.isBluetoothEnabled) {
            onStatus(false, "BLE unavailable")
            return
        }
        val leScanner = bluetoothAdapter?.bluetoothLeScanner
        if (leScanner == null) {
            onStatus(false, "BLE scanner unavailable")
            return
        }
        try {
            scanner = leScanner
            val filter = ScanFilter.Builder()
                .setServiceUuid(contactlessUuid)
                .build()
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            val callback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult?) {
                    result ?: return
                    val bytes = result.scanRecord?.getServiceData(contactlessUuid) ?: return
                    val token = String(bytes, StandardCharsets.US_ASCII).trim().uppercase()
                    if (token.matches(Regex("^[A-Z0-9]{6}$"))) {
                        onTokenFound(token, result.rssi)
                    }
                }

                override fun onScanFailed(errorCode: Int) {
                    Log.w(TAG, "Contactless BLE scan failed code=$errorCode")
                    onStatus(false, "BLE_ERR_$errorCode")
                }
            }
            scanCallback = callback
            leScanner.startScan(listOf(filter), settings, callback)
            onStatus(true, "BLE_SCANNING")
        } catch (e: Exception) {
            Log.w(TAG, "Contactless BLE scan exception", e)
            onStatus(false, "BLE_ERR")
        }
    }

    private val contactlessUuid: ParcelUuid = ParcelUuid(UUID.fromString(CONTACTLESS_UUID_STRING))

    fun release() {
        stopAdvertising()
        stopScanning()
    }

    companion object {
        private const val TAG = "BleProximity"
        private const val SERVICE_UUID_STRING = "0000EA77-0000-1000-8000-00805F9B34FB"
        private const val CONTACTLESS_UUID_STRING = "0000EA88-0000-1000-8000-00805F9B34FB"
    }
}
