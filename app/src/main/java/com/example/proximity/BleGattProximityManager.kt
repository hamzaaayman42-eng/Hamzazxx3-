package com.example.proximity

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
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
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.util.Log
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class BleEngineError {
    UNSUPPORTED,
    BLUETOOTH_OFF,
    PERMISSION_DENIED,
    ADVERTISE_FAILED,
    SCAN_FAILED,
    CONNECT_FAILED,
    WRITE_FAILED,
}

sealed interface BleEngineStatus {
    data object Idle : BleEngineStatus
    data object Advertising : BleEngineStatus
    data object Scanning : BleEngineStatus
    data class DeviceNear(val rssiDbm: Int, val approxDistanceCm: Int) : BleEngineStatus
    data object Connecting : BleEngineStatus
    data class Connected(val identity: BleIdentityPayload) : BleEngineStatus
    data class Error(val error: BleEngineError, val detail: String = "") : BleEngineStatus
}

/**
 * Fully offline-capable BLE GATT manager for automatic ~0.5 m proximity transfers.
 *
 * Receiver runs a connectable GATT server advertising [SERVICE_UUID] with:
 * - [IDENTITY_CHAR_UUID] (READ): UTF-8 JSON [BleIdentityPayload]
 * - [RECEIPT_CHAR_UUID] (WRITE): UTF-8 JSON [BleTransferReceipt]
 *
 * Sender scans with LOW_LATENCY filtered by [SERVICE_UUID], smooths RSSI via [RssiProximityTracker],
 * auto-connects once the peer is within ~0.5 m (50 cm), reads identity, and writes the receipt on
 * a single-tap confirmation — zero transfer codes, QR codes, links, or internet required.
 */
class BleGattProximityManager(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val bluetoothManager: BluetoothManager? =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    private val rssiTracker = RssiProximityTracker()
    private val preparedWriteBuffers = ConcurrentHashMap<String, ByteArrayOutputStream>()

    private var advertiser: BluetoothLeAdvertiser? = null
    private var advertiseCallback: AdvertiseCallback? = null
    private var gattServer: BluetoothGattServer? = null
    private var currentIdentityBytes: ByteArray = ByteArray(0)
    private var onReceiptReceivedCallback: ((BleTransferReceipt) -> Unit)? = null

    private var scanner: BluetoothLeScanner? = null
    private var scanCallback: ScanCallback? = null
    private var gattClient: BluetoothGatt? = null
    private var connectedAddress: String? = null
    private var currentSenderUserId: String = ""
    private var connectingInFlight = false
    private var connectedIdentity: BleIdentityPayload? = null
    private var pendingReceiptWriteCallback: ((Boolean, String) -> Unit)? = null
    private var onSenderStatusCallback: ((BleEngineStatus) -> Unit)? = null
    private var onReceiverStatusCallback: ((BleEngineStatus) -> Unit)? = null
    private var onPeerDiscoveredCallback: ((BleIdentityPayload) -> Unit)? = null
    private val rejectedSelfAddresses = ConcurrentHashMap.newKeySet<String>()
    private var lastConnectAttemptMs = 0L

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
    fun startReceiver(
        identity: BleIdentityPayload,
        onStatus: (BleEngineStatus) -> Unit,
        onReceiptReceived: (BleTransferReceipt) -> Unit,
    ) {
        release()
        onReceiverStatusCallback = onStatus
        onReceiptReceivedCallback = onReceiptReceived
        currentIdentityBytes = identity.toJsonBytes()

        val compat = checkCompatibility()
        if (!compat.hasBleHardware) {
            post { onStatus(BleEngineStatus.Error(BleEngineError.UNSUPPORTED)) }
            return
        }
        if (!compat.isBluetoothEnabled) {
            post { onStatus(BleEngineStatus.Error(BleEngineError.BLUETOOTH_OFF)) }
            return
        }

        val manager = bluetoothManager ?: run {
            post { onStatus(BleEngineStatus.Error(BleEngineError.UNSUPPORTED)) }
            return
        }

        try {
            val server = manager.openGattServer(appContext, gattServerCallback)
            if (server == null) {
                post { onStatus(BleEngineStatus.Error(BleEngineError.ADVERTISE_FAILED, "GATT server unavailable")) }
                return
            }
            gattServer = server

            val service = BluetoothGattService(SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
            val identityChar = BluetoothGattCharacteristic(
                IDENTITY_CHAR_UUID,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ,
            )
            val receiptChar = BluetoothGattCharacteristic(
                RECEIPT_CHAR_UUID,
                BluetoothGattCharacteristic.PROPERTY_WRITE,
                BluetoothGattCharacteristic.PERMISSION_WRITE,
            )
            service.addCharacteristic(identityChar)
            service.addCharacteristic(receiptChar)
            server.addService(service)

            val bleAdvertiser = bluetoothAdapter?.bluetoothLeAdvertiser
            if (bleAdvertiser == null) {
                post { onStatus(BleEngineStatus.Error(BleEngineError.UNSUPPORTED, "BLE advertising unsupported")) }
                return
            }
            advertiser = bleAdvertiser

            val settings = AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                .setConnectable(true)
                .setTimeout(0)
                .build()

            val data = AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false)
                .addServiceUuid(ParcelUuid(SERVICE_UUID))
                .build()

            val callback = object : AdvertiseCallback() {
                override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                    post { onReceiverStatusCallback?.invoke(BleEngineStatus.Advertising) }
                }

                override fun onStartFailure(errorCode: Int) {
                    Log.w(TAG, "BLE advertise failed: $errorCode")
                    post {
                        onReceiverStatusCallback?.invoke(
                            BleEngineStatus.Error(BleEngineError.ADVERTISE_FAILED, "code=$errorCode")
                        )
                    }
                }
            }
            advertiseCallback = callback
            bleAdvertiser.startAdvertising(settings, data, callback)
        } catch (se: SecurityException) {
            post { onStatus(BleEngineStatus.Error(BleEngineError.PERMISSION_DENIED)) }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start BLE receiver", e)
            post { onStatus(BleEngineStatus.Error(BleEngineError.ADVERTISE_FAILED, e.message.orEmpty())) }
        }
    }

    /** Updates the receiver's identity payload (e.g., when user switches Wallet <-> Card target). */
    fun updateReceiverIdentity(identity: BleIdentityPayload) {
        currentIdentityBytes = identity.toJsonBytes()
    }

    @SuppressLint("MissingPermission")
    fun startSenderScan(
        myUserId: String,
        onStatus: (BleEngineStatus) -> Unit,
        onPeerDiscovered: (BleIdentityPayload) -> Unit,
    ) {
        release()
        currentSenderUserId = myUserId
        onSenderStatusCallback = onStatus
        onPeerDiscoveredCallback = onPeerDiscovered
        rssiTracker.clear()
        rejectedSelfAddresses.clear()
        connectedIdentity = null
        connectingInFlight = false

        val compat = checkCompatibility()
        if (!compat.hasBleHardware) {
            post { onStatus(BleEngineStatus.Error(BleEngineError.UNSUPPORTED)) }
            return
        }
        if (!compat.isBluetoothEnabled) {
            post { onStatus(BleEngineStatus.Error(BleEngineError.BLUETOOTH_OFF)) }
            return
        }

        val bleScanner = bluetoothAdapter?.bluetoothLeScanner
        if (bleScanner == null) {
            post { onStatus(BleEngineStatus.Error(BleEngineError.UNSUPPORTED)) }
            return
        }
        scanner = bleScanner

        val filter = ScanFilter.Builder()
            .setServiceUuid(ParcelUuid(SERVICE_UUID))
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
            .setReportDelay(0L)
            .build()

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                val device = result?.device ?: return
                val address = device.address ?: return
                if (address in rejectedSelfAddresses) return
                if (connectedIdentity != null || connectingInFlight) return

                val rssi = result.rssi
                val now = System.currentTimeMillis()
                val avgRssi = rssiTracker.recordSample(address, rssi, now)
                val approxCm = RssiProximityTracker.estimateDistanceCm(avgRssi)

                if (avgRssi >= RssiProximityTracker.RSSI_THRESHOLD_HALF_METER_DBM) {
                    if (now - lastConnectAttemptMs < CONNECT_RETRY_COOLDOWN_MS) return
                    lastConnectAttemptMs = now
                    connectingInFlight = true
                    post { onSenderStatusCallback?.invoke(BleEngineStatus.Connecting) }
                    connectToPeer(device, rssi)
                } else {
                    post {
                        onSenderStatusCallback?.invoke(
                            BleEngineStatus.DeviceNear(rssiDbm = avgRssi.toInt(), approxDistanceCm = approxCm)
                        )
                    }
                }
            }

            override fun onScanFailed(errorCode: Int) {
                Log.w(TAG, "BLE scan failed: $errorCode")
                post {
                    onSenderStatusCallback?.invoke(
                        BleEngineStatus.Error(BleEngineError.SCAN_FAILED, "code=$errorCode")
                    )
                }
            }
        }
        scanCallback = callback
        try {
            bleScanner.startScan(listOf(filter), settings, callback)
            post { onStatus(BleEngineStatus.Scanning) }
        } catch (se: SecurityException) {
            post { onStatus(BleEngineStatus.Error(BleEngineError.PERMISSION_DENIED)) }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start BLE scan", e)
            post { onStatus(BleEngineStatus.Error(BleEngineError.SCAN_FAILED, e.message.orEmpty())) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectToPeer(device: BluetoothDevice, lastRssi: Int) {
        try {
            stopScanningOnly()
            connectedAddress = device.address
            gattClient?.close()
            gattClient = device.connectGatt(
                appContext,
                false,
                buildClientCallback(lastRssi),
                BluetoothDevice.TRANSPORT_LE,
            )
        } catch (se: SecurityException) {
            connectingInFlight = false
            post { onSenderStatusCallback?.invoke(BleEngineStatus.Error(BleEngineError.PERMISSION_DENIED)) }
        } catch (e: Exception) {
            connectingInFlight = false
            post {
                onSenderStatusCallback?.invoke(
                    BleEngineStatus.Error(BleEngineError.CONNECT_FAILED, e.message.orEmpty())
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun sendReceipt(
        receipt: BleTransferReceipt,
        onComplete: (Boolean, String) -> Unit,
    ) {
        val gatt = gattClient
        val service = gatt?.getService(SERVICE_UUID)
        val char = service?.getCharacteristic(RECEIPT_CHAR_UUID)
        if (gatt == null || char == null) {
            post { onComplete(false, "BLE_DISCONNECTED") }
            return
        }
        val payload = receipt.toJsonBytes()
        pendingReceiptWriteCallback = onComplete
        try {
            val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeCharacteristic(
                    char,
                    payload,
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT,
                ) == BluetoothGatt.GATT_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                run {
                    char.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    char.value = payload
                    gatt.writeCharacteristic(char)
                }
            }
            if (!started) {
                pendingReceiptWriteCallback = null
                post { onComplete(false, "WRITE_START_FAILED") }
            }
        } catch (se: SecurityException) {
            pendingReceiptWriteCallback = null
            post { onComplete(false, "PERMISSION_DENIED") }
        } catch (e: Exception) {
            pendingReceiptWriteCallback = null
            post { onComplete(false, e.message.orEmpty()) }
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnectAndRescan() {
        val cb = onSenderStatusCallback
        val peerCb = onPeerDiscoveredCallback
        val uid = currentSenderUserId
        closeClientOnly()
        connectedIdentity = null
        connectingInFlight = false
        if (cb != null && peerCb != null && uid.isNotBlank()) {
            startSenderScan(uid, cb, peerCb)
        }
    }

    private fun buildClientCallback(initialRssi: Int): BluetoothGattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                Log.w(TAG, "GATT connection error: status=$status")
                handleClientDrop()
                return
            }
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    val requested = gatt.requestMtu(TARGET_MTU)
                    if (!requested) {
                        gatt.discoverServices()
                    }
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (pendingReceiptWriteCallback != null) {
                        val cb = pendingReceiptWriteCallback
                        pendingReceiptWriteCallback = null
                        post { cb?.invoke(false, "BLE_DISCONNECTED") }
                    }
                    handleClientDrop()
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            gatt.discoverServices()
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                handleClientDrop()
                return
            }
            val identityChar = gatt.getService(SERVICE_UUID)?.getCharacteristic(IDENTITY_CHAR_UUID)
            if (identityChar == null) {
                handleClientDrop()
                return
            }
            gatt.readCharacteristic(identityChar)
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int,
        ) {
            handleIdentityRead(gatt, characteristic, value, status)
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            @Suppress("DEPRECATION")
            handleIdentityRead(gatt, characteristic, characteristic.value ?: ByteArray(0), status)
        }

        private fun handleIdentityRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int,
        ) {
            if (characteristic.uuid != IDENTITY_CHAR_UUID || status != BluetoothGatt.GATT_SUCCESS) {
                handleClientDrop()
                return
            }
            val parsed = BleIdentityPayload.fromJsonBytes(value, initialRssi)
            if (parsed == null || parsed.userId == currentSenderUserId) {
                gatt.device?.address?.let { rejectedSelfAddresses.add(it) }
                handleClientDrop()
                return
            }
            connectingInFlight = false
            connectedIdentity = parsed
            post {
                onSenderStatusCallback?.invoke(BleEngineStatus.Connected(parsed))
                onPeerDiscoveredCallback?.invoke(parsed)
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (characteristic.uuid != RECEIPT_CHAR_UUID) return
            val cb = pendingReceiptWriteCallback
            pendingReceiptWriteCallback = null
            if (status == BluetoothGatt.GATT_SUCCESS) {
                post { cb?.invoke(true, "") }
            } else {
                post { cb?.invoke(false, "GATT_WRITE_STATUS_$status") }
            }
        }
    }

    private fun handleClientDrop() {
        connectingInFlight = false
        connectedIdentity = null
        val cb = onSenderStatusCallback
        val peerCb = onPeerDiscoveredCallback
        val uid = currentSenderUserId
        closeClientOnly()
        if (cb != null && peerCb != null && uid.isNotBlank()) {
            postDelayed(600L) {
                if (connectedIdentity == null && !connectingInFlight && onSenderStatusCallback != null) {
                    startSenderScan(uid, cb, peerCb)
                }
            }
        }
    }

    private val gattServerCallback = object : BluetoothGattServerCallback() {
        @SuppressLint("MissingPermission")
        override fun onCharacteristicReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            characteristic: BluetoothGattCharacteristic,
        ) {
            val server = gattServer ?: return
            if (characteristic.uuid != IDENTITY_CHAR_UUID) {
                server.sendResponse(device, requestId, BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED, 0, null)
                return
            }
            val bytes = currentIdentityBytes
            if (offset >= bytes.size) {
                server.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, ByteArray(0))
                return
            }
            val slice = bytes.copyOfRange(offset, bytes.size)
            server.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, slice)
        }

        @SuppressLint("MissingPermission")
        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?,
        ) {
            val server = gattServer ?: return
            if (characteristic.uuid != RECEIPT_CHAR_UUID || value == null) {
                if (responseNeeded) {
                    server.sendResponse(device, requestId, BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED, 0, null)
                }
                return
            }
            if (preparedWrite) {
                val stream = preparedWriteBuffers.getOrPut(device.address) { ByteArrayOutputStream() }
                if (offset == 0) stream.reset()
                stream.write(value)
                if (responseNeeded) {
                    server.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
                }
                return
            }
            val parsed = BleTransferReceipt.fromJsonBytes(value)
            if (responseNeeded) {
                val code = if (parsed != null) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_INVALID_ATTRIBUTE_LENGTH
                server.sendResponse(device, requestId, code, 0, value)
            }
            if (parsed != null) {
                post { onReceiptReceivedCallback?.invoke(parsed) }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onExecuteWrite(device: BluetoothDevice, requestId: Int, execute: Boolean) {
            val server = gattServer ?: return
            val stream = preparedWriteBuffers.remove(device.address)
            if (!execute || stream == null) {
                server.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
                return
            }
            val parsed = BleTransferReceipt.fromJsonBytes(stream.toByteArray())
            server.sendResponse(
                device,
                requestId,
                if (parsed != null) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_INVALID_ATTRIBUTE_LENGTH,
                0,
                null,
            )
            if (parsed != null) {
                post { onReceiptReceivedCallback?.invoke(parsed) }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopScanningOnly() {
        scanCallback?.let { cb ->
            runCatching { scanner?.stopScan(cb) }
        }
        scanCallback = null
        scanner = null
    }

    @SuppressLint("MissingPermission")
    private fun closeClientOnly() {
        runCatching { gattClient?.disconnect() }
        runCatching { gattClient?.close() }
        gattClient = null
        connectedAddress = null
    }

    @SuppressLint("MissingPermission")
    fun release() {
        mainHandler.removeCallbacksAndMessages(null)
        onSenderStatusCallback = null
        onReceiverStatusCallback = null
        onPeerDiscoveredCallback = null
        onReceiptReceivedCallback = null
        pendingReceiptWriteCallback = null
        connectingInFlight = false
        connectedIdentity = null
        preparedWriteBuffers.clear()
        rssiTracker.clear()

        stopScanningOnly()
        closeClientOnly()

        advertiseCallback?.let { cb ->
            runCatching { advertiser?.stopAdvertising(cb) }
        }
        advertiseCallback = null
        advertiser = null

        runCatching { gattServer?.clearServices() }
        runCatching { gattServer?.close() }
        gattServer = null
    }

    private fun post(block: () -> Unit) {
        mainHandler.post(block)
    }

    private fun postDelayed(delayMs: Long, block: () -> Unit) {
        mainHandler.postDelayed(block, delayMs)
    }

    companion object {
        private const val TAG = "BleGattProximity"
        private const val TARGET_MTU = 512
        private const val CONNECT_RETRY_COOLDOWN_MS = 1_500L

        val SERVICE_UUID: UUID = UUID.fromString("0000EA99-0000-1000-8000-00805F9B34FB")
        val IDENTITY_CHAR_UUID: UUID = UUID.fromString("0000EA9A-0000-1000-8000-00805F9B34FB")
        val RECEIPT_CHAR_UUID: UUID = UUID.fromString("0000EA9B-0000-1000-8000-00805F9B34FB")
    }
}
