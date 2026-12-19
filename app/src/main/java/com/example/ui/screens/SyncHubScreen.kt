package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Launch
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.export.CompanionAppStatus
import com.example.data.strava.StravaSession
import com.example.model.PlatformSyncTarget
import com.example.model.UserProfile
import com.example.model.WorkoutRecord
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.HeartCrimson
import com.example.ui.theme.PulseOrange
import com.example.ui.theme.SkyRoute

@Composable
fun SyncHubScreen(
    stravaSession: StravaSession,
    isStravaConfigured: Boolean,
    isSyncingStrava: Boolean,
    companionApps: List<CompanionAppStatus>,
    latestWorkout: WorkoutRecord?,
    userProfile: UserProfile?,
    onConnectStrava: () -> Unit,
    onDisconnectStrava: () -> Unit,
    onToggleStravaAutoSync: (Boolean) -> Unit,
    onSyncLatestToStrava: (WorkoutRecord) -> Unit,
    onExportLatestWorkout: (WorkoutRecord, String, PlatformSyncTarget) -> Unit,
    onLaunchCompanion: (String) -> Unit,
    onOpenHealthConnect: () -> Unit,
    onSaveProfileZones: (String, Long, Long, String) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var nameInput by remember(userProfile?.displayName) { mutableStateOf(userProfile?.displayName ?: "Athlete") }
    var maxHrInput by remember(userProfile?.maxHr) { mutableStateOf((userProfile?.maxHr ?: 190L).toString()) }
    var restingHrInput by remember(userProfile?.restingHr) { mutableStateOf((userProfile?.restingHr ?: 62L).toString()) }
    var unitPref by remember(userProfile?.preferredUnit) { mutableStateOf(userProfile?.preferredUnit ?: "km") }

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
                StravaIntegrationCard(
                    session = stravaSession,
                    isConfigured = isStravaConfigured,
                    isSyncing = isSyncingStrava,
                    latestWorkout = latestWorkout,
                    onConnect = onConnectStrava,
                    onDisconnect = onDisconnectStrava,
                    onToggleAutoSync = onToggleStravaAutoSync,
                    onSyncLatest = {
                        latestWorkout?.let(onSyncLatestToStrava)
                    }
                )
            }

            item {
                Text(
                    text = "FITNESS PLATFORM & COMPANION SYNC",
                    style = MaterialTheme.typography.labelSmall,
                    color = SkyRoute
                )
            }

            items(companionApps.filter { it.target != PlatformSyncTarget.STRAVA }, key = { it.target.id }) { appStatus ->
                CompanionPlatformCard(
                    status = appStatus,
                    latestWorkout = latestWorkout,
                    onExportTcx = { workout ->
                        onExportLatestWorkout(workout, "tcx", appStatus.target)
                    },
                    onOpenApp = {
                        if (appStatus.target == PlatformSyncTarget.HEALTH_CONNECT) {
                            onOpenHealthConnect()
                        } else if (appStatus.packageName != null) {
                            onLaunchCompanion(appStatus.packageName)
                        }
                    }
                )
            }

            item {
                Text(
                    text = "ATHLETE PROFILE & HEART RATE ZONES",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = { nameInput = it.take(60) },
                            label = { Text("Athlete Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = restingHrInput,
                                onValueChange = { restingHrInput = it.filter(Char::isDigit).take(3) },
                                label = { Text("Resting HR") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = maxHrInput,
                                onValueChange = { maxHrInput = it.filter(Char::isDigit).take(3) },
                                label = { Text("Max HR") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { unitPref = "km" },
                                shape = RoundedCornerShape(12.dp),
                                colors = if (unitPref == "km") {
                                    ButtonDefaults.outlinedButtonColors(containerColor = PulseOrange.copy(alpha = 0.16f), contentColor = PulseOrange)
                                } else ButtonDefaults.outlinedButtonColors(),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Text("Kilometers (km)")
                            }
                            OutlinedButton(
                                onClick = { unitPref = "mi" },
                                shape = RoundedCornerShape(12.dp),
                                colors = if (unitPref == "mi") {
                                    ButtonDefaults.outlinedButtonColors(containerColor = PulseOrange.copy(alpha = 0.16f), contentColor = PulseOrange)
                                } else ButtonDefaults.outlinedButtonColors(),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Text("Miles (mi)")
                            }
                        }

                        Button(
                            onClick = {
                                val rHr = restingHrInput.toLongOrNull()?.coerceIn(30L, 120L) ?: 62L
                                val mHr = maxHrInput.toLongOrNull()?.coerceIn(100L, 230L) ?: 190L
                                onSaveProfileZones(nameInput, rHr, mHr, unitPref)
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SkyRoute, contentColor = Color(0xFF001F2E)),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_profile_zones_button")
                        ) {
                            Text("Save HR Zones & Preferences")
                        }

                        OutlinedButton(
                            onClick = onSignOut,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = HeartCrimson),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sign_out_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Sign Out")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StravaIntegrationCard(
    session: StravaSession,
    isConfigured: Boolean,
    isSyncing: Boolean,
    latestWorkout: WorkoutRecord?,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onToggleAutoSync: (Boolean) -> Unit,
    onSyncLatest: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, if (session.isConnected) EmeraldLive.copy(alpha = 0.5f) else PulseOrange.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(PulseOrange),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Sync, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                    Column {
                        Text(
                            text = "Strava API v3 & OAuth2",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (session.isConnected) "Connected as ${session.athleteName}" else "Auto-upload GPS routes & HR telemetry",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (session.isConnected) EmeraldLive else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (session.isConnected) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = "Connected", tint = EmeraldLive)
                }
            }

            if (!isConfigured && !session.isConnected) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Configure STRAVA_CLIENT_ID and STRAVA_CLIENT_SECRET in the AI Studio Secrets panel (Authorization Callback Domain: pulsetrack) to authorize live Strava uploads.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (session.isConnected) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Auto-sync after finishing workouts",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Switch(
                        checked = session.autoSyncEnabled,
                        onCheckedChange = onToggleAutoSync
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onSyncLatest,
                        enabled = latestWorkout != null && !isSyncing,
                        colors = ButtonDefaults.buttonColors(containerColor = PulseOrange, contentColor = Color.White),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("sync_latest_strava_button")
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                        } else {
                            Text(if (latestWorkout != null) "Sync Latest" else "No Workout")
                        }
                    }
                    OutlinedButton(
                        onClick = onDisconnect,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.height(48.dp).testTag("disconnect_strava_button")
                    ) {
                        Text("Disconnect")
                    }
                }
            } else {
                Button(
                    onClick = onConnect,
                    enabled = !isSyncing,
                    colors = ButtonDefaults.buttonColors(containerColor = PulseOrange, contentColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("connect_strava_button")
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Connecting Strava...")
                    } else {
                        Text("Connect with Strava OAuth")
                    }
                }
            }
        }
    }
}

@Composable
private fun CompanionPlatformCard(
    status: CompanionAppStatus,
    latestWorkout: WorkoutRecord?,
    onExportTcx: (WorkoutRecord) -> Unit,
    onOpenApp: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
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
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (status.target == PlatformSyncTarget.HEALTH_CONNECT) {
                            Icons.Filled.HealthAndSafety
                        } else {
                            Icons.Filled.Favorite
                        },
                        contentDescription = null,
                        tint = if (status.isInstalled) EmeraldLive else SkyRoute,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = status.target.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = status.target.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    color = if (status.isInstalled) EmeraldLive.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = if (status.isInstalled) "Installed" else "Get App",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (status.isInstalled) EmeraldLive else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (status.target != PlatformSyncTarget.HEALTH_CONNECT) {
                    OutlinedButton(
                        onClick = { latestWorkout?.let(onExportTcx) },
                        enabled = latestWorkout != null,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("export_to_${status.target.id.lowercase()}")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export TCX")
                    }
                }
                Button(
                    onClick = onOpenApp,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("open_${status.target.id.lowercase()}")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Launch, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (status.isInstalled) "Open App" else "Play Store")
                }
            }
        }
    }
}
