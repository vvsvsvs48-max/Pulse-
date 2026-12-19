package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.location.GpsTrackingState
import com.example.model.ActivityType
import com.example.model.BleConnectionStatus
import com.example.model.LiveHeartRateState
import com.example.model.UserProfile
import com.example.ui.ActiveWorkoutState
import com.example.ui.RecordingPhase
import com.example.ui.components.HeartRatePulseRing
import com.example.ui.components.HeartRateSparklineChart
import com.example.ui.components.RoutePathCanvas
import com.example.ui.components.formatDistance
import com.example.ui.components.formatDuration
import com.example.ui.components.formatPace
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.HeartCrimson
import com.example.ui.theme.PulseOrange
import com.example.ui.theme.SkyRoute
import com.example.ui.theme.TelemetryNumberStyle

@Composable
fun RecordScreen(
    activeWorkout: ActiveWorkoutState,
    heartRateState: LiveHeartRateState,
    gpsState: GpsTrackingState,
    userProfile: UserProfile?,
    isStravaConnected: Boolean,
    hasLocationPermission: Boolean,
    onSelectActivityType: (ActivityType) -> Unit,
    onStartWorkout: () -> Unit,
    onPauseWorkout: () -> Unit,
    onResumeWorkout: () -> Unit,
    onFinishWorkout: (String, Boolean) -> Unit,
    onDiscardWorkout: () -> Unit,
    onOpenWearablesTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val unit = userProfile?.preferredUnit ?: "km"
    val maxHr = (userProfile?.maxHr ?: 190L).toInt()
    var showFinishDialog by remember { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        onStartWorkout()
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .widthIn(max = 700.dp)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Activity Sport Selector + Sensor/GPS Status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActivityType.entries.forEach { type ->
                    FilterChip(
                        selected = activeWorkout.activityType == type,
                        onClick = { onSelectActivityType(type) },
                        enabled = activeWorkout.phase == RecordingPhase.IDLE,
                        label = { Text(type.label) },
                        leadingIcon = {
                            Icon(
                                imageVector = activityIcon(type),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PulseOrange,
                            selectedLabelColor = Color.White,
                            selectedLeadingIconColor = Color.White
                        ),
                        modifier = Modifier.testTag("sport_chip_${type.name.lowercase()}")
                    )
                }
            }

            // Sensor + GPS quick bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val bleConnected = heartRateState.status == BleConnectionStatus.CONNECTED_STREAMING
                Surface(
                    onClick = onOpenWearablesTab,
                    color = if (bleConnected) EmeraldLive.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (bleConnected) EmeraldLive.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline),
                    modifier = Modifier.weight(1f).testTag("record_wearable_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (bleConnected) Icons.Filled.BluetoothConnected else Icons.Filled.Bluetooth,
                            contentDescription = "BLE Heart Rate Wearable",
                            tint = if (bleConnected) EmeraldLive else SkyRoute,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = heartRateState.connectedDeviceName ?: "Connect GoBoult / boAt",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (gpsState.hasGpsFix) Icons.Filled.GpsFixed else Icons.Filled.GpsOff,
                            contentDescription = "GPS Signal",
                            tint = if (gpsState.hasGpsFix) EmeraldLive else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (gpsState.hasGpsFix) "GPS OK" else "GPS Wait",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Live Heart Rate Pulse Ring
            HeartRatePulseRing(
                bpm = heartRateState.currentBpm,
                maxHr = maxHr,
                isStreaming = heartRateState.status == BleConnectionStatus.CONNECTED_STREAMING,
                deviceName = heartRateState.connectedDeviceName,
                batteryLevel = heartRateState.batteryLevel
            )

            // 2x2 Telemetry Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TelemetryTile(
                    label = "ELAPSED TIME",
                    value = formatDuration(activeWorkout.elapsedSeconds),
                    accent = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                TelemetryTile(
                    label = "DISTANCE",
                    value = formatDistance(gpsState.totalDistanceMeters, unit),
                    accent = SkyRoute,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TelemetryTile(
                    label = "AVG PACE",
                    value = formatPace(activeWorkout.elapsedSeconds, gpsState.totalDistanceMeters, unit),
                    accent = PulseOrange,
                    modifier = Modifier.weight(1f)
                )
                TelemetryTile(
                    label = if (activeWorkout.avgBpm > 0) "AVG / MAX HR" else "CALORIES",
                    value = if (activeWorkout.avgBpm > 0) "${activeWorkout.avgBpm} / ${activeWorkout.maxBpm}" else "${activeWorkout.calories} kcal",
                    accent = HeartCrimson,
                    modifier = Modifier.weight(1f)
                )
            }

            // Live HR Sparkline
            HeartRateSparklineChart(
                samples = heartRateState.recentBpmHistory,
                maxHr = maxHr
            )

            // Live GPS Route Trail
            RoutePathCanvas(
                routePoints = gpsState.routePoints,
                modifier = Modifier.fillMaxWidth().height(130.dp)
            )

            // Recording Action Controls
            when (activeWorkout.phase) {
                RecordingPhase.IDLE -> {
                    Button(
                        onClick = {
                            if (hasLocationPermission) {
                                onStartWorkout()
                            } else {
                                locationPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PulseOrange, contentColor = Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("start_workout_button")
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Start ${activeWorkout.activityType.label}", style = MaterialTheme.typography.titleMedium)
                    }
                }
                RecordingPhase.RECORDING -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = onPauseWorkout,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f).height(54.dp).testTag("pause_workout_button")
                        ) {
                            Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pause")
                        }
                        Button(
                            onClick = { showFinishDialog = true },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldLive, contentColor = Color(0xFF042216)),
                            modifier = Modifier.weight(1f).height(54.dp).testTag("finish_workout_button")
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Finish")
                        }
                    }
                }
                RecordingPhase.PAUSED -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDiscardWorkout,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = HeartCrimson),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f).height(54.dp).testTag("discard_workout_button")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Discard")
                        }
                        Button(
                            onClick = onResumeWorkout,
                            colors = ButtonDefaults.buttonColors(containerColor = PulseOrange, contentColor = Color.White),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f).height(54.dp).testTag("resume_workout_button")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Resume")
                        }
                        Button(
                            onClick = { showFinishDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldLive, contentColor = Color(0xFF042216)),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f).height(54.dp).testTag("save_workout_button")
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save")
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    if (showFinishDialog) {
        BackHandler { showFinishDialog = false }
        var titleInput by remember { mutableStateOf("${activeWorkout.activityType.label} Session") }
        var syncStrava by remember { mutableStateOf(isStravaConnected) }

        AlertDialog(
            onDismissRequest = { showFinishDialog = false },
            title = { Text("Save Activity") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it.take(100) },
                        label = { Text("Activity Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("workout_title_input")
                    )
                    Text(
                        text = "Duration: ${formatDuration(activeWorkout.elapsedSeconds)} • Distance: ${formatDistance(gpsState.totalDistanceMeters, unit)}" +
                            if (activeWorkout.avgBpm > 0) " • Avg HR: ${activeWorkout.avgBpm} bpm" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isStravaConnected) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Checkbox(
                                checked = syncStrava,
                                onCheckedChange = { syncStrava = it }
                            )
                            Text("Upload route & HR to Strava automatically", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFinishDialog = false
                        onFinishWorkout(titleInput, syncStrava)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PulseOrange, contentColor = Color.White),
                    modifier = Modifier.testTag("confirm_save_workout_button")
                ) {
                    Text("Save Activity")
                }
            },
            dismissButton = {
                TextButton(onClick = { showFinishDialog = false }) {
                    Text("Keep Recording")
                }
            }
        )
    }
}

@Composable
private fun TelemetryTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = TelemetryNumberStyle.copy(fontSize = 21.sp),
                color = accent
            )
        }
    }
}
