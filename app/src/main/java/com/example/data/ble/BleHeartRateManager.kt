package com.example.data.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.model.BleConnectionStatus
import com.example.model.BleDiscoveredDevice
import com.example.model.LiveHeartRateState
import com.example.model.WearableBrand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

class BleHeartRateManager(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val bluetoothManager: BluetoothManager? =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private val _discoveredDevices = MutableStateFlow<List<BleDiscoveredDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<BleDiscoveredDevice>> = _discoveredDevices.asStateFlow()

    private val _heartRateState = MutableStateFlow(LiveHeartRateState())
    val heartRateState: StateFlow<LiveHeartRateState> = _heartRateState.asStateFlow()

    private var activeGatt: BluetoothGatt? = null
    private var scanJob: Job? = null
    private var isScanningInternal = false
    private val seenDevices = linkedMapOf<String, BleDiscoveredDevice>()

    fun isBleSupported(): Boolean =
        appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) &&
            bluetoothAdapter != null

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun hasBlePermissions(): Boolean = requiredPermissions().all { perm ->
        ContextCompat.checkSelfPermission(appContext, perm) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        if (!isBleSupported()) {
            _heartRateState.update {
                it.copy(
                    status = BleConnectionStatus.UNSUPPORTED,
                    statusMessage = "Bluetooth Low Energy hardware is not available on this device."
                )
            }
            return
        }
        if (!hasBlePermissions()) {
            _heartRateState.update {
                it.copy(
                    status = BleConnectionStatus.PERMISSION_REQUIRED,
                    statusMessage = "Grant Nearby Devices / Bluetooth permissions to scan for GoBoult, boAt, and BLE HR sensors."
                )
            }
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            _heartRateState.update {
                it.copy(
                    status = BleConnectionStatus.BLUETOOTH_DISABLED,
                    statusMessage = "Turn on Bluetooth to discover nearby wearables."
                )
            }
            return
        }

        val scanner: BluetoothLeScanner = adapter.bluetoothLeScanner ?: run {
            _heartRateState.update {
                it.copy(
                    status = BleConnectionStatus.ERROR,
                    statusMessage = "BLE scanner unavailable on this device."
                )
            }
            return
        }

        stopScanInternal(keepConnectedStatus = true)
        seenDevices.clear()
        _discoveredDevices.value = emptyList()

        // Also seed already-bonded Bluetooth devices whose name matches wearables / HRMs
        try {
            adapter.bondedDevices?.forEach { bonded ->
                val name = bonded.name ?: return@forEach
                val brand = WearableBrand.detectFromDeviceName(name)
                if (brand != WearableBrand.OTHER || name.contains("WATCH", ignoreCase = true) ||
                    name.contains("FIT", ignoreCase = true) || name.contains("BAND", ignoreCase = true)
                ) {
                    val item = BleDiscoveredDevice(
                        address = bonded.address,
                        name = name,
                        rssi = -55,
                        brand = brand,
                        hasHeartRateService = true
                    )
                    seenDevices[bonded.address] = item
                }
            }
            _discoveredDevices.value = seenDevices.values.toList()
        } catch (se: SecurityException) {
            Log.w(TAG, "Unable to read bonded devices: ${se.message}")
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        // Broad scan with no restrictive hardware filter so GoBoult / boAt watches that hide 0x180D until connected still appear
        try {
            isScanningInternal = true
            if (_heartRateState.value.status != BleConnectionStatus.CONNECTED_STREAMING) {
                _heartRateState.update {
                    it.copy(
                        status = BleConnectionStatus.SCANNING,
                        statusMessage = "Scanning for GoBoult, boAt & BLE Heart Rate monitors..."
                    )
                }
            }
            scanner.startScan(emptyList<ScanFilter>(), settings, scanCallback)
            scanJob = scope.launch {
                delay(SCAN_TIMEOUT_MS)
                stopScan()
            }
        } catch (se: SecurityException) {
            Log.e(TAG, "Bluetooth scan permission denied", se)
            isScanningInternal = false
            _heartRateState.update {
                it.copy(
                    status = BleConnectionStatus.PERMISSION_REQUIRED,
                    statusMessage = "Bluetooth scan permission is required."
                )
            }
        }
    }

    fun stopScan() {
        stopScanInternal(keepConnectedStatus = true)
    }

    @SuppressLint("MissingPermission")
    private fun stopScanInternal(keepConnectedStatus: Boolean) {
        scanJob?.cancel()
        scanJob = null
        if (isScanningInternal) {
            isScanningInternal = false
            try {
                if (hasBlePermissions()) {
                    bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed stopping BLE scan: ${e.message}")
            }
        }
        if (keepConnectedStatus && _heartRateState.value.status == BleConnectionStatus.SCANNING) {
            _heartRateState.update {
                it.copy(
                    status = BleConnectionStatus.DISCONNECTED,
                    statusMessage = if (seenDevices.isEmpty()) {
                        "No BLE heart rate sensors found nearby. Enable Heart Rate Broadcast on your GoBoult or boAt watch."
                    } else {
                        "Found ${seenDevices.size} nearby wearable(s). Tap to connect."
                    }
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun connectToDevice(address: String, fallbackName: String? = null) {
        if (!hasBlePermissions()) {
            _heartRateState.update {
                it.copy(
                    status = BleConnectionStatus.PERMISSION_REQUIRED,
                    statusMessage = "Grant Bluetooth permissions to connect."
                )
            }
            return
        }
        val adapter = bluetoothAdapter ?: return
        if (!adapter.isEnabled) {
            _heartRateState.update {
                it.copy(
                    status = BleConnectionStatus.BLUETOOTH_DISABLED,
                    statusMessage = "Enable Bluetooth first."
                )
            }
            return
        }

        stopScanInternal(keepConnectedStatus = false)
        disconnectInternal()

        try {
            val device: BluetoothDevice = adapter.getRemoteDevice(address)
            val resolvedName = device.name ?: fallbackName ?: "BLE Wearable"
            val brand = WearableBrand.detectFromDeviceName(resolvedName)
            _heartRateState.update {
                it.copy(
                    status = BleConnectionStatus.CONNECTING,
                    connectedAddress = address,
                    connectedDeviceName = resolvedName,
                    connectedBrand = brand,
                    currentBpm = 0,
                    batteryLevel = -1,
                    statusMessage = "Connecting to $resolvedName..."
                )
            }
            activeGatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                device.connectGatt(appContext, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            } else {
                device.connectGatt(appContext, false, gattCallback)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed connecting to $address", e)
            _heartRateState.update {
                it.copy(
                    status = BleConnectionStatus.ERROR,
                    statusMessage = "Connection failed: ${e.localizedMessage ?: "Unknown error"}"
                )
            }
        }
    }

    fun disconnect() {
        disconnectInternal()
        _heartRateState.value = LiveHeartRateState(
            status = BleConnectionStatus.DISCONNECTED,
            statusMessage = "Sensor disconnected"
        )
    }

    @SuppressLint("MissingPermission")
    private fun disconnectInternal() {
        try {
            activeGatt?.let { gatt ->
                if (hasBlePermissions()) {
                    gatt.disconnect()
                    gatt.close()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error closing GATT: ${e.message}")
        } finally {
            activeGatt = null
        }
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val name = try {
                result.scanRecord?.deviceName ?: device.name
            } catch (_: SecurityException) {
                null
            } ?: return // Filter unnamed ambient BLE noise unless it explicitly advertises Heart Rate Service

            val serviceUuids = result.scanRecord?.serviceUuids.orEmpty()
            val hasHrService = serviceUuids.any { it.uuid == HEART_RATE_SERVICE_UUID }
            val brand = WearableBrand.detectFromDeviceName(name)
            val isFitnessCandidate = hasHrService || brand != WearableBrand.OTHER ||
                name.contains("WATCH", ignoreCase = true) ||
                name.contains("BAND", ignoreCase = true) ||
                name.contains("FIT", ignoreCase = true) ||
                name.contains("RUN", ignoreCase = true) ||
                name.contains("SMART", ignoreCase = true)

            if (!isFitnessCandidate) return

            val entry = BleDiscoveredDevice(
                address = device.address,
                name = name,
                rssi = result.rssi,
                brand = brand,
                hasHeartRateService = hasHrService
            )
            seenDevices[device.address] = entry
            _discoveredDevices.value = seenDevices.values
                .sortedWith(compareByDescending<BleDiscoveredDevice> { it.hasHeartRateService }.thenByDescending { it.rssi })
        }

        override fun onScanFailed(errorCode: Int) {
            isScanningInternal = false
            _heartRateState.update {
                it.copy(
                    status = BleConnectionStatus.ERROR,
                    statusMessage = "BLE scan failed (code $errorCode)."
                )
            }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                Log.w(TAG, "GATT connection state error: $status")
                disconnectInternal()
                _heartRateState.update {
                    it.copy(
                        status = BleConnectionStatus.ERROR,
                        currentBpm = 0,
                        statusMessage = "GATT connection dropped (status $status). Ensure watch is awake and in range."
                    )
                }
                return
            }

            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    _heartRateState.update {
                        it.copy(statusMessage = "Discovering Heart Rate GATT profile...")
                    }
                    try {
                        gatt.discoverServices()
                    } catch (se: SecurityException) {
                        Log.e(TAG, "discoverServices permission error", se)
                    }
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    disconnectInternal()
                    _heartRateState.update {
                        it.copy(
                            status = BleConnectionStatus.DISCONNECTED,
                            currentBpm = 0,
                            statusMessage = "Wearable disconnected."
                        )
                    }
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _heartRateState.update {
                    it.copy(
                        status = BleConnectionStatus.ERROR,
                        statusMessage = "Service discovery failed (status $status)."
                    )
                }
                return
            }

            val hrService = gatt.getService(HEART_RATE_SERVICE_UUID)
            val hrChar = hrService?.getCharacteristic(HEART_RATE_MEASUREMENT_UUID)
            if (hrChar == null) {
                _heartRateState.update {
                    it.copy(
                        status = BleConnectionStatus.ERROR,
                        statusMessage = "Device connected, but Heart Rate Service (0x180D) is not active. Enable HR Broadcast on your GoBoult / boAt watch."
                    )
                }
                return
            }

            try {
                gatt.setCharacteristicNotification(hrChar, true)
                val cccd = hrChar.getDescriptor(CLIENT_CHARACTERISTIC_CONFIG_UUID)
                if (cccd != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    } else {
                        @Suppress("DEPRECATION")
                        cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        gatt.writeDescriptor(cccd)
                    }
                }
                _heartRateState.update {
                    it.copy(
                        status = BleConnectionStatus.CONNECTED_STREAMING,
                        statusMessage = "Subscribed to live Heart Rate notifications"
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed enabling HR notifications", e)
            }
        }

        @SuppressLint("MissingPermission")
        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            // After enabling HR notifications, attempt reading Battery Level (0x180F / 0x2A19)
            if (descriptor.uuid == CLIENT_CHARACTERISTIC_CONFIG_UUID) {
                val batteryChar = gatt.getService(BATTERY_SERVICE_UUID)?.getCharacteristic(BATTERY_LEVEL_UUID)
                if (batteryChar != null) {
                    try {
                        gatt.readCharacteristic(batteryChar)
                    } catch (_: SecurityException) {
                    }
                }
            }
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS && characteristic.uuid == BATTERY_LEVEL_UUID) {
                @Suppress("DEPRECATION")
                val bytes = characteristic.value ?: return
                if (bytes.isNotEmpty()) {
                    val battery = bytes[0].toInt() and 0xFF
                    _heartRateState.update { it.copy(batteryLevel = battery) }
                }
            }
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS && characteristic.uuid == BATTERY_LEVEL_UUID && value.isNotEmpty()) {
                val battery = value[0].toInt() and 0xFF
                _heartRateState.update { it.copy(batteryLevel = battery) }
            }
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (characteristic.uuid == HEART_RATE_MEASUREMENT_UUID) {
                @Suppress("DEPRECATION")
                val bytes = characteristic.value ?: return
                parseAndEmitHeartRate(bytes)
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (characteristic.uuid == HEART_RATE_MEASUREMENT_UUID) {
                parseAndEmitHeartRate(value)
            }
        }
    }

    /**
     * Parses Bluetooth SIG Heart Rate Measurement characteristic (0x2A37) payload.
     */
    internal fun parseAndEmitHeartRate(data: ByteArray) {
        if (data.size < 2) return
        val flags = data[0].toInt() and 0xFF
        val isUint16 = (flags and 0x01) != 0
        val contactSupported = (flags and 0x04) != 0
        val contactDetected = if (contactSupported) (flags and 0x02) != 0 else null
        val energyExpendedPresent = (flags and 0x08) != 0
        val rrPresent = (flags and 0x10) != 0

        var offset = 1
        val bpm = if (isUint16) {
            if (data.size < offset + 2) return
            val v = (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
            offset += 2
            v
        } else {
            val v = data[offset].toInt() and 0xFF
            offset += 1
            v
        }

        if (energyExpendedPresent) {
            offset += 2
        }

        var lastRrMs: Int? = null
        if (rrPresent && data.size >= offset + 2) {
            val rawRr = (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
            // Resolution is 1/1024 second
            lastRrMs = (rawRr * 1000) / 1024
        }

        _heartRateState.update { prev ->
            val updatedHistory = (prev.recentBpmHistory + bpm).takeLast(60)
            prev.copy(
                status = BleConnectionStatus.CONNECTED_STREAMING,
                currentBpm = bpm,
                sensorContactDetected = contactDetected,
                lastRrIntervalMs = lastRrMs ?: prev.lastRrIntervalMs,
                recentBpmHistory = updatedHistory
            )
        }
    }

    fun release() {
        stopScanInternal(keepConnectedStatus = false)
        disconnectInternal()
    }

    companion object {
        private const val TAG = "BleHeartRateManager"
        private const val SCAN_TIMEOUT_MS = 20_000L

        val HEART_RATE_SERVICE_UUID: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
        val HEART_RATE_MEASUREMENT_UUID: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
        val CLIENT_CHARACTERISTIC_CONFIG_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        val BATTERY_SERVICE_UUID: UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
        val BATTERY_LEVEL_UUID: UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
    }
}
