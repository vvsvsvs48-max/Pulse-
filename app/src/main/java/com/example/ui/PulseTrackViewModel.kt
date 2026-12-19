package com.example.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ble.BleHeartRateManager
import com.example.data.export.CompanionAppStatus
import com.example.data.export.WorkoutExporter
import com.example.data.firebase.FitnessRepository
import com.example.data.location.GpsTrackingState
import com.example.data.location.LocationTrackingManager
import com.example.data.strava.StravaSession
import com.example.data.strava.StravaSyncRepository
import com.example.model.ActivityType
import com.example.model.BleConnectionStatus
import com.example.model.BleDiscoveredDevice
import com.example.model.LiveHeartRateState
import com.example.model.PairedWearable
import com.example.model.PlatformSyncTarget
import com.example.model.UserProfile
import com.example.model.WearableBrand
import com.example.model.WorkoutRecord
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToLong

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class RecordingPhase {
    IDLE,
    RECORDING,
    PAUSED
}

data class ActiveWorkoutState(
    val phase: RecordingPhase = RecordingPhase.IDLE,
    val activityType: ActivityType = ActivityType.RUN,
    val startedAtMillis: Long = 0L,
    val elapsedSeconds: Long = 0L,
    val hrSamples: List<Long> = emptyList(),
    val avgBpm: Int = 0,
    val maxBpm: Int = 0,
    val minBpm: Int = 0,
    val calories: Long = 0L
)

data class SyncBannerMessage(
    val text: String,
    val isError: Boolean = false
)

class PulseTrackViewModel(
    private val fitnessRepository: FitnessRepository,
    val bleManager: BleHeartRateManager,
    val locationManager: LocationTrackingManager,
    private val stravaRepository: StravaSyncRepository,
    private val workoutExporter: WorkoutExporter,
    val currentUserId: String,
    initialDisplayName: String
) : ViewModel() {

    val userProfile: StateFlow<UserProfile?> = fitnessRepository.observeUserProfile(currentUserId)
        .catch { error ->
            unwrapFirestoreCancellation(error)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = null
        )

    val workoutsState: StateFlow<UiState<List<WorkoutRecord>>> = fitnessRepository.observeWorkouts(currentUserId)
        .map<List<WorkoutRecord>, UiState<List<WorkoutRecord>>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreCancellation(error)
            emit(UiState.Error(root.localizedMessage ?: "Failed to load workouts"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val wearablesState: StateFlow<UiState<List<PairedWearable>>> = fitnessRepository.observeWearables(currentUserId)
        .map<List<PairedWearable>, UiState<List<PairedWearable>>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreCancellation(error)
            emit(UiState.Error(root.localizedMessage ?: "Failed to load wearables"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val heartRateState: StateFlow<LiveHeartRateState> = bleManager.heartRateState
    val discoveredDevices: StateFlow<List<BleDiscoveredDevice>> = bleManager.discoveredDevices
    val gpsState: StateFlow<GpsTrackingState> = locationManager.gpsState

    val stravaSession: StateFlow<StravaSession> = stravaRepository.sessionFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = StravaSession()
        )

    private val _activeWorkout = MutableStateFlow(ActiveWorkoutState())
    val activeWorkout: StateFlow<ActiveWorkoutState> = _activeWorkout.asStateFlow()

    private val _bannerMessage = MutableStateFlow<SyncBannerMessage?>(null)
    val bannerMessage: StateFlow<SyncBannerMessage?> = _bannerMessage.asStateFlow()

    private val _isSyncingStrava = MutableStateFlow(false)
    val isSyncingStrava: StateFlow<Boolean> = _isSyncingStrava.asStateFlow()

    private val _companionApps = MutableStateFlow<List<CompanionAppStatus>>(emptyList())
    val companionApps: StateFlow<List<CompanionAppStatus>> = _companionApps.asStateFlow()

    private val _lastSavedWorkoutId = MutableStateFlow<String?>(null)
    val lastSavedWorkoutId: StateFlow<String?> = _lastSavedWorkoutId.asStateFlow()

    private var timerJob: Job? = null
    private var lastPersistedDeviceMac: String? = null

    init {
        viewModelScope.launch {
            fitnessRepository.ensureUserProfile(currentUserId, initialDisplayName)
        }
        refreshCompanionApps()
        observeBleConnectionsForAutoSave()
    }

    private fun observeBleConnectionsForAutoSave() {
        viewModelScope.launch {
            bleManager.heartRateState.collect { hr ->
                if (hr.status == BleConnectionStatus.CONNECTED_STREAMING &&
                    !hr.connectedAddress.isNullOrBlank() &&
                    hr.currentBpm > 0 &&
                    lastPersistedDeviceMac != hr.connectedAddress
                ) {
                    lastPersistedDeviceMac = hr.connectedAddress
                    fitnessRepository.saveOrUpdateWearable(
                        userId = currentUserId,
                        name = hr.connectedDeviceName ?: "Heart Rate Monitor",
                        macAddress = hr.connectedAddress,
                        brand = hr.connectedBrand ?: WearableBrand.OTHER,
                        batteryLevel = hr.batteryLevel,
                        lastBpm = hr.currentBpm
                    )
                }
            }
        }
    }

    fun refreshCompanionApps() {
        _companionApps.value = workoutExporter.getCompanionStatuses()
    }

    fun clearBanner() {
        _bannerMessage.value = null
    }

    fun selectActivityType(type: ActivityType) {
        if (_activeWorkout.value.phase == RecordingPhase.IDLE) {
            _activeWorkout.update { it.copy(activityType = type) }
        }
    }

    fun startWorkout() {
        if (_activeWorkout.value.phase != RecordingPhase.IDLE) return
        locationManager.resetSession()
        val now = System.currentTimeMillis()
        _activeWorkout.update {
            ActiveWorkoutState(
                phase = RecordingPhase.RECORDING,
                activityType = it.activityType,
                startedAtMillis = now
            )
        }
        locationManager.startTracking { _activeWorkout.value.elapsedSeconds }
        startTimerLoop()
    }

    fun pauseWorkout() {
        if (_activeWorkout.value.phase != RecordingPhase.RECORDING) return
        _activeWorkout.update { it.copy(phase = RecordingPhase.PAUSED) }
        locationManager.pauseTracking()
        timerJob?.cancel()
        timerJob = null
    }

    fun resumeWorkout() {
        if (_activeWorkout.value.phase != RecordingPhase.PAUSED) return
        _activeWorkout.update { it.copy(phase = RecordingPhase.RECORDING) }
        locationManager.resumeTracking()
        startTimerLoop()
    }

    fun discardWorkout() {
        timerJob?.cancel()
        timerJob = null
        locationManager.stopTracking()
        locationManager.resetSession()
        _activeWorkout.update { ActiveWorkoutState(activityType = it.activityType) }
    }

    fun finishAndSaveWorkout(customTitle: String, syncToStravaNow: Boolean) {
        val snapshot = _activeWorkout.value
        val gpsSnapshot = gpsState.value
        val hrSnapshot = heartRateState.value

        timerJob?.cancel()
        timerJob = null
        locationManager.stopTracking()

        val title = customTitle.trim().ifBlank {
            "${snapshot.activityType.label} Workout"
        }

        val record = WorkoutRecord(
            userId = currentUserId,
            title = title,
            activityType = snapshot.activityType.name,
            durationSeconds = snapshot.elapsedSeconds.coerceAtLeast(1L),
            distanceMeters = gpsSnapshot.totalDistanceMeters,
            calories = snapshot.calories,
            avgHeartRate = snapshot.avgBpm.toLong(),
            maxHeartRate = snapshot.maxBpm.toLong(),
            minHeartRate = snapshot.minBpm.toLong(),
            elevationGainMeters = gpsSnapshot.elevationGainMeters,
            deviceName = hrSnapshot.connectedDeviceName,
            deviceBrand = hrSnapshot.connectedBrand?.name,
            hrSamples = snapshot.hrSamples,
            routePoints = gpsSnapshot.routePoints,
            startedAtMillis = snapshot.startedAtMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
        )

        _activeWorkout.update { ActiveWorkoutState(activityType = it.activityType) }
        locationManager.resetSession()

        viewModelScope.launch {
            val saveRes = fitnessRepository.saveWorkout(currentUserId, record)
            saveRes.onSuccess { workoutId ->
                _lastSavedWorkoutId.value = workoutId
                // Update wearable's latest BPM/battery in Firestore if connected
                if (!hrSnapshot.connectedAddress.isNullOrBlank()) {
                    fitnessRepository.saveOrUpdateWearable(
                        userId = currentUserId,
                        name = hrSnapshot.connectedDeviceName ?: "BLE Sensor",
                        macAddress = hrSnapshot.connectedAddress,
                        brand = hrSnapshot.connectedBrand ?: WearableBrand.OTHER,
                        batteryLevel = hrSnapshot.batteryLevel,
                        lastBpm = snapshot.avgBpm
                    )
                }

                val shouldSync = syncToStravaNow || (stravaSession.value.isConnected && stravaSession.value.autoSyncEnabled)
                if (shouldSync && stravaSession.value.isConnected) {
                    uploadWorkoutToStrava(record.copy(id = workoutId))
                } else {
                    _bannerMessage.value = SyncBannerMessage("Activity saved to your PulseTrack cloud log.")
                }
            }.onFailure { err ->
                _bannerMessage.value = SyncBannerMessage(
                    "Could not save workout: ${err.localizedMessage ?: "Unknown error"}",
                    isError = true
                )
            }
        }
    }

    fun clearLastSavedWorkoutId() {
        _lastSavedWorkoutId.value = null
    }

    private fun startTimerLoop() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                val bpm = heartRateState.value.currentBpm
                _activeWorkout.update { state ->
                    if (state.phase != RecordingPhase.RECORDING) return@update state
                    val nextElapsed = state.elapsedSeconds + 1L
                    val nextSamples = if (bpm > 0) state.hrSamples + bpm.toLong() else state.hrSamples
                    val avg = if (nextSamples.isNotEmpty()) nextSamples.average().toInt() else 0
                    val max = if (nextSamples.isNotEmpty()) nextSamples.max().toInt() else 0
                    val min = if (nextSamples.isNotEmpty()) nextSamples.min().toInt() else 0
                    val kcal = estimateCalories(nextElapsed, avg, state.activityType)
                    state.copy(
                        elapsedSeconds = nextElapsed,
                        hrSamples = nextSamples,
                        avgBpm = avg,
                        maxBpm = max,
                        minBpm = min,
                        calories = kcal
                    )
                }
            }
        }
    }

    private fun estimateCalories(elapsedSec: Long, avgBpm: Int, type: ActivityType): Long {
        val minutes = elapsedSec / 60.0
        val kcal = if (avgBpm in 50..230) {
            // Keytel HR-based calorie burn equation (70kg athletic baseline)
            ((minutes * (0.6309 * avgBpm + 0.1988 * 70.0 + 0.2017 * 28.0 - 55.0969)) / 4.184).coerceAtLeast(0.0)
        } else {
            minutes * (type.met * 3.5 * 70.0 / 200.0)
        }
        return kcal.roundToLong()
    }

    fun connectBleDevice(device: BleDiscoveredDevice) {
        bleManager.connectToDevice(device.address, device.name)
    }

    fun connectSavedWearable(wearable: PairedWearable) {
        bleManager.connectToDevice(wearable.macAddress, wearable.name)
    }

    fun removeSavedWearable(deviceId: String) {
        viewModelScope.launch {
            fitnessRepository.deleteWearable(currentUserId, deviceId)
        }
    }

    fun isStravaCredentialsConfigured(): Boolean = stravaRepository.isStravaCredentialsConfigured()

    fun launchStravaOAuth(context: Context) {
        val res = stravaRepository.launchStravaOAuth(context)
        res.onFailure { err ->
            _bannerMessage.value = SyncBannerMessage(
                err.localizedMessage ?: "Unable to start Strava OAuth",
                isError = true
            )
        }
    }

    fun handleStravaRedirect(uri: Uri) {
        viewModelScope.launch {
            _isSyncingStrava.value = true
            val res = stravaRepository.handleOAuthRedirect(uri)
            _isSyncingStrava.value = false
            res.onSuccess { session ->
                fitnessRepository.updateStravaConnection(
                    userId = currentUserId,
                    connected = true,
                    athleteName = session.athleteName,
                    athleteId = session.athleteId
                )
                _bannerMessage.value = SyncBannerMessage("Connected Strava as ${session.athleteName}")
            }.onFailure { err ->
                _bannerMessage.value = SyncBannerMessage(
                    err.localizedMessage ?: "Strava authentication failed",
                    isError = true
                )
            }
        }
    }

    fun disconnectStrava() {
        viewModelScope.launch {
            stravaRepository.disconnect()
            fitnessRepository.updateStravaConnection(currentUserId, false, null, null)
            _bannerMessage.value = SyncBannerMessage("Disconnected Strava account")
        }
    }

    fun setStravaAutoSync(enabled: Boolean) {
        viewModelScope.launch {
            stravaRepository.setAutoSync(enabled)
        }
    }

    fun uploadWorkoutToStrava(workout: WorkoutRecord) {
        viewModelScope.launch {
            _isSyncingStrava.value = true
            val res = stravaRepository.uploadWorkoutToStrava(workout)
            _isSyncingStrava.value = false
            res.onSuccess { stravaId ->
                val updatedPlatforms = (workout.syncedPlatforms + PlatformSyncTarget.STRAVA.id).distinct()
                if (workout.id.isNotBlank()) {
                    fitnessRepository.updateWorkoutSync(
                        userId = currentUserId,
                        workoutId = workout.id,
                        syncedPlatforms = updatedPlatforms,
                        stravaActivityId = stravaId
                    )
                }
                _bannerMessage.value = SyncBannerMessage("Synced \"${workout.title}\" to Strava (#$stravaId)")
            }.onFailure { err ->
                _bannerMessage.value = SyncBannerMessage(
                    err.localizedMessage ?: "Strava upload failed",
                    isError = true
                )
            }
        }
    }

    fun createExportShareIntent(
        workout: WorkoutRecord,
        format: String,
        target: PlatformSyncTarget? = null
    ): Intent {
        val targetPackage = when (target) {
            PlatformSyncTarget.STRAVA -> "com.strava"
            PlatformSyncTarget.ADIDAS_RUNNING -> "com.runtastic.android"
            PlatformSyncTarget.GOBOULT_FIT -> "com.boult.fit"
            PlatformSyncTarget.BOAT_CREST -> "com.coveiot.android.boatcrest"
            else -> null
        }
        if (target != null && workout.id.isNotBlank()) {
            viewModelScope.launch {
                val updated = (workout.syncedPlatforms + target.id).distinct()
                fitnessRepository.updateWorkoutSync(
                    userId = currentUserId,
                    workoutId = workout.id,
                    syncedPlatforms = updated,
                    stravaActivityId = workout.stravaActivityId
                )
            }
        }
        return workoutExporter.createShareIntent(workout, format, targetPackage)
    }

    fun launchCompanionApp(context: Context, packageName: String) {
        workoutExporter.launchCompanionAppOrStore(context, packageName)
    }

    fun openHealthConnect(context: Context) {
        workoutExporter.openHealthConnectSettings(context)
    }

    fun deleteWorkout(workoutId: String) {
        viewModelScope.launch {
            fitnessRepository.deleteWorkout(currentUserId, workoutId).onSuccess {
                _bannerMessage.value = SyncBannerMessage("Workout deleted")
            }
        }
    }

    fun updateProfileZones(displayName: String, restingHr: Long, maxHr: Long, unit: String) {
        viewModelScope.launch {
            fitnessRepository.updateProfileZones(currentUserId, displayName, restingHr, maxHr, unit)
                .onSuccess {
                    _bannerMessage.value = SyncBannerMessage("Athlete HR zones updated")
                }
                .onFailure { err ->
                    _bannerMessage.value = SyncBannerMessage(err.localizedMessage ?: "Update failed", isError = true)
                }
        }
    }

    suspend fun cleanupBeforeSignOut() {
        withContext(NonCancellable) {
            timerJob?.cancel()
            locationManager.stopTracking()
            bleManager.release()
        }
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
        locationManager.stopTracking()
        bleManager.release()
    }

    private fun unwrapFirestoreCancellation(error: Throwable): Throwable {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        return firestoreError ?: error
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
