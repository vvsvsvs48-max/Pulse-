package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ActivityType
import com.example.model.PlatformSyncTarget
import com.example.model.UserProfile
import com.example.model.WorkoutRecord
import com.example.ui.UiState
import com.example.ui.components.HeartRateSparklineChart
import com.example.ui.components.HrZoneBreakdownBar
import com.example.ui.components.RoutePathCanvas
import com.example.ui.components.formatDistance
import com.example.ui.components.formatDuration
import com.example.ui.components.formatPace
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.HeartCrimson
import com.example.ui.theme.PulseOrange
import com.example.ui.theme.SkyRoute
import com.example.ui.theme.TelemetryNumberStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(
    workoutsState: UiState<List<WorkoutRecord>>,
    userProfile: UserProfile?,
    isStravaConnected: Boolean,
    isSyncingStrava: Boolean,
    onStartWorkoutClick: () -> Unit,
    onSyncToStrava: (WorkoutRecord) -> Unit,
    onShareExport: (WorkoutRecord, String, PlatformSyncTarget?) -> Unit,
    onDeleteWorkout: (String) -> Unit,
    onOpenSyncHub: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedFilter by remember { mutableStateOf<ActivityType?>(null) }
    var selectedWorkout by remember { mutableStateOf<WorkoutRecord?>(null) }

    val unit = userProfile?.preferredUnit ?: "km"
    val maxHr = (userProfile?.maxHr ?: 190L).toInt()

    Box(modifier = modifier.fillMaxSize()) {
        when (workoutsState) {
            is UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = PulseOrange)
                }
            }
            is UiState.Error -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Text(
                            text = workoutsState.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            }
            is UiState.Success -> {
                val allWorkouts = workoutsState.data
                val filtered = remember(allWorkouts, selectedFilter) {
                    if (selectedFilter == null) allWorkouts
                    else allWorkouts.filter { it.resolvedActivityType() == selectedFilter }
                }

                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 720.dp)
                        .align(Alignment.TopCenter)
                ) {
                    item {
                        WeeklySummaryHeroCard(
                            workouts = allWorkouts,
                            unit = unit,
                            isStravaConnected = isStravaConnected,
                            onStartWorkoutClick = onStartWorkoutClick,
                            onOpenSyncHub = onOpenSyncHub
                        )
                    }

                    item {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item {
                                FilterChip(
                                    selected = selectedFilter == null,
                                    onClick = { selectedFilter = null },
                                    label = { Text("All (${allWorkouts.size})") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = PulseOrange,
                                        selectedLabelColor = Color.White
                                    ),
                                    modifier = Modifier.testTag("filter_all")
                                )
                            }
                            items(ActivityType.entries) { type ->
                                FilterChip(
                                    selected = selectedFilter == type,
                                    onClick = {
                                        selectedFilter = if (selectedFilter == type) null else type
                                    },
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
                                    modifier = Modifier.testTag("filter_${type.name.lowercase()}")
                                )
                            }
                        }
                    }

                    if (filtered.isEmpty()) {
                        item {
                            EmptyFeedCard(onStartWorkoutClick = onStartWorkoutClick)
                        }
                    } else {
                        items(filtered, key = { it.id }) { workout ->
                            WorkoutFeedCard(
                                workout = workout,
                                unit = unit,
                                onClick = { selectedWorkout = workout }
                            )
                        }
                    }
                }
            }
        }
    }

    val activeDetail = selectedWorkout
    if (activeDetail != null) {
        BackHandler { selectedWorkout = null }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { selectedWorkout = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            WorkoutDetailSheetContent(
                workout = activeDetail,
                unit = unit,
                maxHr = maxHr,
                isStravaConnected = isStravaConnected,
                isSyncingStrava = isSyncingStrava,
                onSyncToStrava = { onSyncToStrava(activeDetail) },
                onShareExport = { format, target -> onShareExport(activeDetail, format, target) },
                onDelete = {
                    onDeleteWorkout(activeDetail.id)
                    selectedWorkout = null
                },
                onClose = { selectedWorkout = null }
            )
        }
    }
}

@Composable
private fun WeeklySummaryHeroCard(
    workouts: List<WorkoutRecord>,
    unit: String,
    isStravaConnected: Boolean,
    onStartWorkoutClick: () -> Unit,
    onOpenSyncHub: () -> Unit
) {
    val weekCutoff = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
    val weekly = workouts.filter { it.startedAtMillis >= weekCutoff }
    val totalDistance = weekly.sumOf { it.distanceMeters }
    val avgHrList = weekly.map { it.avgHeartRate }.filter { it > 0L }
    val weeklyAvgHr = if (avgHrList.isNotEmpty()) avgHrList.average().toInt() else 0

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "7-DAY TELEMETRY",
                        style = MaterialTheme.typography.labelSmall,
                        color = PulseOrange
                    )
                    Text(
                        text = "${weekly.size} Recorded Sessions",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Surface(
                    onClick = onOpenSyncHub,
                    color = if (isStravaConnected) EmeraldLive.copy(alpha = 0.16f) else PulseOrange.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.testTag("strava_status_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Sync,
                            contentDescription = "Strava sync status",
                            tint = if (isStravaConnected) EmeraldLive else PulseOrange,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isStravaConnected) "Strava Linked" else "Link Strava",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isStravaConnected) EmeraldLive else PulseOrange
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SummaryStat("DISTANCE", formatDistance(totalDistance, unit), SkyRoute)
                SummaryStat("AVG HEART RATE", if (weeklyAvgHr > 0) "$weeklyAvgHr bpm" else "-- bpm", HeartCrimson)
                SummaryStat("ACTIVE TIME", formatDuration(weekly.sumOf { it.durationSeconds }), EmeraldLive)
            }

            Button(
                onClick = onStartWorkoutClick,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PulseOrange, contentColor = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("feed_quick_record_button")
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Record Live Activity", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun SummaryStat(label: String, value: String, accent: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = TelemetryNumberStyle.copy(fontSize = 18.sp),
            color = accent
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkoutFeedCard(
    workout: WorkoutRecord,
    unit: String,
    onClick: () -> Unit
) {
    val type = workout.resolvedActivityType()
    val dateText = remember(workout.startedAtMillis) {
        SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()).format(Date(workout.startedAtMillis))
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("workout_card_${workout.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(PulseOrange.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = activityIcon(type),
                            contentDescription = type.label,
                            tint = PulseOrange,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = workout.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = dateText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (!workout.deviceName.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BluetoothConnected,
                                contentDescription = "BLE sensor",
                                tint = SkyRoute,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = workout.deviceName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            if (workout.routePoints.size >= 2) {
                RoutePathCanvas(
                    routePoints = workout.routePoints,
                    modifier = Modifier.fillMaxWidth().height(110.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricColumn("DISTANCE", formatDistance(workout.distanceMeters, unit))
                MetricColumn("TIME", formatDuration(workout.durationSeconds))
                MetricColumn(
                    "AVG HR",
                    if (workout.avgHeartRate > 0) "${workout.avgHeartRate} bpm" else "--",
                    HeartCrimson
                )
                MetricColumn("KCAL", "${workout.calories}")
            }

            if (workout.syncedPlatforms.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    workout.syncedPlatforms.forEach { platform ->
                        Surface(
                            color = EmeraldLive.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                text = "Synced • ${platform.replace('_', ' ')}",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldLive,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricColumn(
    label: String,
    value: String,
    accent: Color = MaterialTheme.colorScheme.onSurface
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = TelemetryNumberStyle.copy(fontSize = 15.sp),
            color = accent
        )
    }
}

@Composable
private fun EmptyFeedCard(onStartWorkoutClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(PulseOrange.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Favorite,
                    contentDescription = null,
                    tint = HeartCrimson,
                    modifier = Modifier.size(28.dp)
                )
            }
            Text(
                text = "No Workouts Recorded Yet",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Pair your GoBoult, boAt, or BLE heart rate monitor and record your first run or ride to sync with Strava & companion apps.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onStartWorkoutClick,
                colors = ButtonDefaults.buttonColors(containerColor = PulseOrange, contentColor = Color.White),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.height(48.dp).testTag("empty_start_workout_button")
            ) {
                Text("Start First Workout")
            }
        }
    }
}

@Composable
private fun WorkoutDetailSheetContent(
    workout: WorkoutRecord,
    unit: String,
    maxHr: Int,
    isStravaConnected: Boolean,
    isSyncingStrava: Boolean,
    onSyncToStrava: () -> Unit,
    onShareExport: (String, PlatformSyncTarget?) -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = workout.resolvedActivityType().label.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = PulseOrange
                )
                Text(
                    text = workout.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(onClick = onClose, modifier = Modifier.testTag("close_detail_button")) {
                Icon(Icons.Filled.Close, contentDescription = "Close details")
            }
        }

        RoutePathCanvas(
            routePoints = workout.routePoints,
            modifier = Modifier.fillMaxWidth().height(160.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MetricColumn("DISTANCE", formatDistance(workout.distanceMeters, unit))
            MetricColumn("DURATION", formatDuration(workout.durationSeconds))
            MetricColumn("PACE", formatPace(workout.durationSeconds, workout.distanceMeters, unit))
            MetricColumn("ELEVATION", "${workout.elevationGainMeters.toInt()} m")
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MetricColumn("AVG HR", if (workout.avgHeartRate > 0) "${workout.avgHeartRate} bpm" else "--", HeartCrimson)
            MetricColumn("MAX HR", if (workout.maxHeartRate > 0) "${workout.maxHeartRate} bpm" else "--", PulseOrange)
            MetricColumn("MIN HR", if (workout.minHeartRate > 0) "${workout.minHeartRate} bpm" else "--", SkyRoute)
            MetricColumn("CALORIES", "${workout.calories} kcal", EmeraldLive)
        }

        if (workout.hrSamples.isNotEmpty()) {
            Text(
                text = "Heart Rate Telemetry & Zones",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            HeartRateSparklineChart(
                samples = workout.hrSamples.map { it.toInt() },
                maxHr = maxHr
            )
            HrZoneBreakdownBar(
                hrSamples = workout.hrSamples,
                maxHr = maxHr
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onSyncToStrava,
                enabled = !isSyncingStrava,
                colors = ButtonDefaults.buttonColors(containerColor = PulseOrange, contentColor = Color.White),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("detail_sync_strava_button")
            ) {
                if (isSyncingStrava) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Uploading to Strava...")
                } else {
                    Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (workout.stravaActivityId != null) "Re-Sync to Strava (#${workout.stravaActivityId})"
                        else if (isStravaConnected) "Upload TCX to Strava"
                        else "Sync to Strava"
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { onShareExport("tcx", PlatformSyncTarget.ADIDAS_RUNNING) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("export_tcx_button")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("TCX (HR+GPS)")
                }
                OutlinedButton(
                    onClick = { onShareExport("gpx", null) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("export_gpx_button")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("GPX Route")
                }
            }

            OutlinedButton(
                onClick = onDelete,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = HeartCrimson),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("delete_workout_button")
            ) {
                Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Delete Activity")
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

fun activityIcon(type: ActivityType): ImageVector = when (type) {
    ActivityType.RUN -> Icons.AutoMirrored.Filled.DirectionsRun
    ActivityType.RIDE -> Icons.Filled.DirectionsBike
    ActivityType.WALK -> Icons.AutoMirrored.Filled.DirectionsWalk
    ActivityType.HIIT -> Icons.Filled.FitnessCenter
}
