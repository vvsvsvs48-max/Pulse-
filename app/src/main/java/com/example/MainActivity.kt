package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.DynamicFeed
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ble.BleHeartRateManager
import com.example.data.export.WorkoutExporter
import com.example.data.firebase.FitnessRepository
import com.example.data.location.LocationTrackingManager
import com.example.data.strava.StravaSyncRepository
import com.example.model.BleConnectionStatus
import com.example.ui.PulseTrackViewModel
import com.example.ui.UiState
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.screens.FeedScreen
import com.example.ui.screens.RecordScreen
import com.example.ui.screens.SyncHubScreen
import com.example.ui.screens.WearablesScreen
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.HeartCrimson
import com.example.ui.theme.PulseOrange
import com.example.ui.theme.PulseTrackTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

enum class PulseTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    FEED("feed", R.string.tab_feed, Icons.Filled.DynamicFeed, Icons.Outlined.DynamicFeed),
    RECORD("record", R.string.tab_record, Icons.Filled.FiberManualRecord, Icons.Outlined.RadioButtonChecked),
    WEARABLES("wearables", R.string.tab_devices, Icons.Filled.BluetoothConnected, Icons.Outlined.Bluetooth),
    SYNC("sync", R.string.tab_sync, Icons.Filled.Sync, Icons.Outlined.Sync)
}

class MainActivity : ComponentActivity() {

    private var pendingStravaRedirectUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureStravaRedirect(intent)
        setContent {
            PulseTrackTheme {
                AppContent(
                    pendingStravaRedirectUri = pendingStravaRedirectUri,
                    onConsumeStravaRedirect = { pendingStravaRedirectUri = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureStravaRedirect(intent)
    }

    private fun captureStravaRedirect(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "pulsetrack" && data.host == "strava-callback") {
            pendingStravaRedirectUri = data
        }
    }
}

@Composable
fun AppContent(
    pendingStravaRedirectUri: Uri?,
    onConsumeStravaRedirect: () -> Unit
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        key(user.uid) {
            val viewModel: PulseTrackViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        val exporter = WorkoutExporter(app)
                        PulseTrackViewModel(
                            fitnessRepository = FitnessRepository(db),
                            bleManager = BleHeartRateManager(app),
                            locationManager = LocationTrackingManager(app),
                            stravaRepository = StravaSyncRepository(app, exporter),
                            workoutExporter = exporter,
                            currentUserId = user.uid,
                            initialDisplayName = user.displayName ?: "Athlete"
                        )
                    }
                }
            )
            PulseTrackScaffold(
                viewModel = viewModel,
                pendingStravaRedirectUri = pendingStravaRedirectUri,
                onConsumeStravaRedirect = onConsumeStravaRedirect
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PulseTrackScaffold(
    viewModel: PulseTrackViewModel,
    pendingStravaRedirectUri: Uri?,
    onConsumeStravaRedirect: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    var activeTab by remember { mutableStateOf(PulseTab.RECORD) }

    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val workoutsState by viewModel.workoutsState.collectAsStateWithLifecycle()
    val wearablesState by viewModel.wearablesState.collectAsStateWithLifecycle()
    val heartRateState by viewModel.heartRateState.collectAsStateWithLifecycle()
    val discoveredDevices by viewModel.discoveredDevices.collectAsStateWithLifecycle()
    val gpsState by viewModel.gpsState.collectAsStateWithLifecycle()
    val activeWorkout by viewModel.activeWorkout.collectAsStateWithLifecycle()
    val stravaSession by viewModel.stravaSession.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()
    val isSyncingStrava by viewModel.isSyncingStrava.collectAsStateWithLifecycle()
    val companionApps by viewModel.companionApps.collectAsStateWithLifecycle()
    val lastSavedWorkoutId by viewModel.lastSavedWorkoutId.collectAsStateWithLifecycle()

    LaunchedEffect(pendingStravaRedirectUri) {
        if (pendingStravaRedirectUri != null) {
            viewModel.handleStravaRedirect(pendingStravaRedirectUri)
            onConsumeStravaRedirect()
            activeTab = PulseTab.SYNC
        }
    }

    LaunchedEffect(bannerMessage) {
        val msg = bannerMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg.text)
        viewModel.clearBanner()
    }

    LaunchedEffect(lastSavedWorkoutId) {
        if (lastSavedWorkoutId != null) {
            activeTab = PulseTab.FEED
            viewModel.clearLastSavedWorkoutId()
        }
    }

    if (activeTab != PulseTab.FEED) {
        BackHandler {
            activeTab = PulseTab.FEED
        }
    }

    val workoutsList = (workoutsState as? UiState.Success)?.data.orEmpty()
    val latestWorkout = workoutsList.firstOrNull()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    actions = {
                        val isLiveHr = heartRateState.status == BleConnectionStatus.CONNECTED_STREAMING &&
                            heartRateState.currentBpm > 0
                        Surface(
                            onClick = { activeTab = PulseTab.WEARABLES },
                            color = if (isLiveHr) HeartCrimson.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.padding(end = 12.dp).testTag("topbar_hr_pill")
                        ) {
                            Text(
                                text = if (isLiveHr) "${heartRateState.currentBpm} BPM" else "BLE",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isLiveHr) HeartCrimson else EmeraldLive,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        PulseTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes),
                                        modifier = Modifier.size(22.dp)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = PulseOrange,
                                    selectedTextColor = PulseOrange,
                                    indicatorColor = PulseOrange.copy(alpha = 0.14f)
                                ),
                                modifier = Modifier.testTag("nav_tab_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        PulseTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("rail_tab_${tab.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    when (activeTab) {
                        PulseTab.FEED -> FeedScreen(
                            workoutsState = workoutsState,
                            userProfile = userProfile,
                            isStravaConnected = stravaSession.isConnected,
                            isSyncingStrava = isSyncingStrava,
                            onStartWorkoutClick = { activeTab = PulseTab.RECORD },
                            onSyncToStrava = { workout ->
                                if (stravaSession.isConnected) {
                                    viewModel.uploadWorkoutToStrava(workout)
                                } else {
                                    activeTab = PulseTab.SYNC
                                }
                            },
                            onShareExport = { workout, format, target ->
                                val shareIntent = viewModel.createExportShareIntent(workout, format, target)
                                context.startActivity(shareIntent)
                            },
                            onDeleteWorkout = viewModel::deleteWorkout,
                            onOpenSyncHub = { activeTab = PulseTab.SYNC }
                        )
                        PulseTab.RECORD -> RecordScreen(
                            activeWorkout = activeWorkout,
                            heartRateState = heartRateState,
                            gpsState = gpsState,
                            userProfile = userProfile,
                            isStravaConnected = stravaSession.isConnected,
                            hasLocationPermission = viewModel.locationManager.hasLocationPermission(),
                            onSelectActivityType = viewModel::selectActivityType,
                            onStartWorkout = viewModel::startWorkout,
                            onPauseWorkout = viewModel::pauseWorkout,
                            onResumeWorkout = viewModel::resumeWorkout,
                            onFinishWorkout = viewModel::finishAndSaveWorkout,
                            onDiscardWorkout = viewModel::discardWorkout,
                            onOpenWearablesTab = { activeTab = PulseTab.WEARABLES }
                        )
                        PulseTab.WEARABLES -> WearablesScreen(
                            bleManager = viewModel.bleManager,
                            heartRateState = heartRateState,
                            discoveredDevices = discoveredDevices,
                            wearablesState = wearablesState,
                            onConnectBle = viewModel::connectBleDevice,
                            onConnectSaved = viewModel::connectSavedWearable,
                            onDisconnectBle = { viewModel.bleManager.disconnect() },
                            onDeleteSaved = viewModel::removeSavedWearable
                        )
                        PulseTab.SYNC -> SyncHubScreen(
                            stravaSession = stravaSession,
                            isStravaConfigured = viewModel.isStravaCredentialsConfigured(),
                            isSyncingStrava = isSyncingStrava,
                            companionApps = companionApps,
                            latestWorkout = latestWorkout,
                            userProfile = userProfile,
                            onConnectStrava = { viewModel.launchStravaOAuth(context) },
                            onDisconnectStrava = viewModel::disconnectStrava,
                            onToggleStravaAutoSync = viewModel::setStravaAutoSync,
                            onSyncLatestToStrava = viewModel::uploadWorkoutToStrava,
                            onExportLatestWorkout = { workout, format, target ->
                                val shareIntent = viewModel.createExportShareIntent(workout, format, target)
                                context.startActivity(shareIntent)
                            },
                            onLaunchCompanion = { pkg -> viewModel.launchCompanionApp(context, pkg) },
                            onOpenHealthConnect = { viewModel.openHealthConnect(context) },
                            onSaveProfileZones = viewModel::updateProfileZones,
                            onSignOut = {
                                signOutUser(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    beforeFirebaseSignOut = { viewModel.cleanupBeforeSignOut() }
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}
