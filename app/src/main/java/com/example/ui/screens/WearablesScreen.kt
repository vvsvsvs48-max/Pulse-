package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ble.BleHeartRateManager
import com.example.model.BleConnectionStatus
import com.example.model.BleDiscoveredDevice
import com.example.model.LiveHeartRateState
import com.example.model.PairedWearable
import com.example.model.WearableBrand
import com.example.ui.UiState
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.HeartCrimson
import com.example.ui.theme.PulseOrange
import com.example.ui.theme.SkyRoute
import com.example.ui.theme.TelemetryNumberStyle

@Composable
fun WearablesScreen(
    bleManager: BleHeartRateManager,
    heartRateState: LiveHeartRateState,
    discoveredDevices: List<BleDiscoveredDevice>,
    wearablesState: UiState<List<PairedWearable>>,
    onConnectBle: (BleDiscoveredDevice) -> Unit,
    onConnectSaved: (PairedWearable) -> Unit,
    onDisconnectBle: () -> Unit,
    onDeleteSaved: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedBrandFilter by remember { mutableStateOf<WearableBrand?>(null) }
    var showGuide by remember { mutableStateOf(false) }

    val blePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            bleManager.startScan()
        }
    }

    val isScanning = heartRateState.status == BleConnectionStatus.SCANNING

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.TopCenter)
        ) {
            item {
                WearablesHeroBanner(
                    isScanning = isScanning,
                    onScanClick = {
                        if (isScanning) {
                            bleManager.stopScan()
                        } else if (bleManager.hasBlePermissions()) {
                            bleManager.startScan()
                        } else {
                            blePermissionLauncher.launch(bleManager.requiredPermissions())
                        }
                    }
                )
            }

            if (heartRateState.statusMessage != null) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (isScanning || heartRateState.status == BleConnectionStatus.CONNECTING) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = SkyRoute,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Bluetooth,
                                    contentDescription = null,
                                    tint = SkyRoute,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = heartRateState.statusMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            if (heartRateState.status == BleConnectionStatus.CONNECTED_STREAMING ||
                heartRateState.status == BleConnectionStatus.CONNECTING
            ) {
                item {
                    LiveConnectedSensorCard(
                        state = heartRateState,
                        onDisconnect = onDisconnectBle
                    )
                }
            }

            // Brand filter chips for GoBoult / boAt / HR Straps
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedBrandFilter == null,
                            onClick = { selectedBrandFilter = null },
                            label = { Text("All Wearables") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PulseOrange,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                    items(listOf(WearableBrand.GOBOULT, WearableBrand.BOAT, WearableBrand.BLE_HRM)) { brand ->
                        FilterChip(
                            selected = selectedBrandFilter == brand,
                            onClick = {
                                selectedBrandFilter = if (selectedBrandFilter == brand) null else brand
                            },
                            label = { Text(brand.displayName) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PulseOrange,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }

            // Discovered BLE Devices
            val filteredDiscovered = if (selectedBrandFilter == null) {
                discoveredDevices
            } else {
                discoveredDevices.filter { it.brand == selectedBrandFilter }
            }

            if (filteredDiscovered.isNotEmpty()) {
                item {
                    Text(
                        text = "NEARBY BLUETOOTH WEARABLES",
                        style = MaterialTheme.typography.labelSmall,
                        color = SkyRoute
                    )
                }
                items(filteredDiscovered, key = { it.address }) { device ->
                    DiscoveredDeviceCard(
                        device = device,
                        isConnected = heartRateState.connectedAddress == device.address &&
                            heartRateState.status == BleConnectionStatus.CONNECTED_STREAMING,
                        onConnect = { onConnectBle(device) }
                    )
                }
            }

            // Saved Wearables from Firestore
            item {
                Text(
                    text = "SAVED WEARABLES",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            when (wearablesState) {
                is UiState.Loading -> {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), color = PulseOrange)
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        Text(
                            text = wearablesState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                is UiState.Success -> {
                    val saved = if (selectedBrandFilter == null) {
                        wearablesState.data
                    } else {
                        wearablesState.data.filter { it.resolvedBrand() == selectedBrandFilter }
                    }
                    if (saved.isEmpty()) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "No saved sensors yet. Tap Scan Nearby Wearables above to pair your GoBoult watch, boAt wearable, or chest HR monitor.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        items(saved, key = { it.id }) { item ->
                            SavedWearableCard(
                                wearable = item,
                                isCurrentlyConnected = heartRateState.connectedAddress == item.macAddress &&
                                    heartRateState.status == BleConnectionStatus.CONNECTED_STREAMING,
                                onConnect = { onConnectSaved(item) },
                                onDelete = { onDeleteSaved(item.id) }
                            )
                        }
                    }
                }
            }

            // GoBoult & boAt Broadcast Setup Guide
            item {
                Surface(
                    onClick = { showGuide = !showGuide },
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth().testTag("wearable_setup_guide_button")
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Info, contentDescription = null, tint = PulseOrange, modifier = Modifier.size(20.dp))
                            Text(
                                text = "GoBoult & boAt Heart Rate Broadcast Guide",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (showGuide) {
                            Text(
                                text = "• GoBoult / GoBoult Fit watches: Open Watch Settings → Health / Heart Rate → enable 'Broadcast Heart Rate' (or start an Outdoor Run on the watch) so it advertises standard BLE GATT 0x180D.\n" +
                                    "• boAt / boAt Crest watches: Open boAt Crest → Device Settings → Heart Rate Broadcast / Continuous HR, then scan here.\n" +
                                    "• Chest Straps & Armbands (Polar, Coospo, Wahoo, Garmin): Wear moistened strap to wake BLE advertising and tap Scan.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                text = "Tap to view pairing steps for GoBoult Fit, boAt Crest, and BLE straps",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WearablesHeroBanner(
    isScanning: Boolean,
    onScanClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(190.dp)) {
            Image(
                painter = painterResource(id = R.drawable.img_wearables_banner),
                contentDescription = "Bluetooth wearables and heart rate sensors illustration",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x330B0E14), Color(0xEA0B0E14))
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "GoBoult, boAt & BLE Sensors",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White
                )
                Button(
                    onClick = onScanClick,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isScanning) HeartCrimson else PulseOrange,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("scan_ble_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.BluetoothSearching,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(if (isScanning) "Stop BLE Scan" else "Scan Nearby Wearables")
                }
            }
        }
    }
}

@Composable
private fun LiveConnectedSensorCard(
    state: LiveHeartRateState,
    onDisconnect: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = EmeraldLive.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, EmeraldLive.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.BluetoothConnected,
                        contentDescription = "Connected",
                        tint = EmeraldLive,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = state.connectedDeviceName ?: "Connected Sensor",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${state.connectedBrand?.displayName ?: "BLE"} • Live GATT 0x2A37",
                            style = MaterialTheme.typography.bodyMedium,
                            color = EmeraldLive
                        )
                    }
                }
                Text(
                    text = if (state.currentBpm > 0) "${state.currentBpm} BPM" else "-- BPM",
                    style = TelemetryNumberStyle.copy(fontSize = 22.sp),
                    color = HeartCrimson
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (state.batteryLevel in 0..100) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Filled.BatteryStd, contentDescription = "Battery", tint = EmeraldLive, modifier = Modifier.size(16.dp))
                            Text("${state.batteryLevel}%", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (state.lastRrIntervalMs != null) {
                        Text("RR ${state.lastRrIntervalMs} ms", style = MaterialTheme.typography.labelLarge, color = SkyRoute)
                    }
                }
                OutlinedButton(
                    onClick = onDisconnect,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(48.dp).testTag("disconnect_ble_button")
                ) {
                    Text("Disconnect")
                }
            }
        }
    }
}

@Composable
private fun DiscoveredDeviceCard(
    device: BleDiscoveredDevice,
    isConnected: Boolean,
    onConnect: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(SkyRoute.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (device.hasHeartRateService) Icons.Filled.Favorite else Icons.Filled.Watch,
                        contentDescription = null,
                        tint = if (device.hasHeartRateService) HeartCrimson else SkyRoute,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = device.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = device.brand.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            color = PulseOrange
                        )
                        Icon(
                            imageVector = Icons.Filled.SignalCellularAlt,
                            contentDescription = "Signal",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "${device.rssi} dBm",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Button(
                onClick = onConnect,
                enabled = !isConnected,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PulseOrange, contentColor = Color.White),
                modifier = Modifier.height(48.dp).testTag("connect_device_${device.address}")
            ) {
                Text(if (isConnected) "Active" else "Connect")
            }
        }
    }
}

@Composable
private fun SavedWearableCard(
    wearable: PairedWearable,
    isCurrentlyConnected: Boolean,
    onConnect: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = wearable.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${wearable.resolvedBrand().displayName} • Last HR: ${wearable.lastBpm} bpm",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(
                    onClick = onConnect,
                    enabled = !isCurrentlyConnected,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SkyRoute, contentColor = Color(0xFF001F2E)),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(if (isCurrentlyConnected) "Live" else "Connect")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove wearable", tint = HeartCrimson)
                }
            }
        }
    }
}
