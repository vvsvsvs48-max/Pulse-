package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

enum class ActivityType(val label: String, val stravaType: String, val tcxSport: String, val met: Double) {
    RUN("Run", "Run", "Running", 9.8),
    RIDE("Ride", "Ride", "Biking", 7.5),
    WALK("Walk", "Walk", "Other", 3.8),
    HIIT("HIIT", "Workout", "Other", 8.5);

    companion object {
        fun fromRaw(raw: String?): ActivityType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: RUN
    }
}

enum class WearableBrand(val displayName: String, val companionAppName: String) {
    GOBOULT("GoBoult", "GoBoult Fit"),
    BOAT("boAt", "boAt Crest"),
    BLE_HRM("HR Strap", "BLE Heart Rate"),
    OTHER("Wearable", "Health Connect");

    companion object {
        fun fromRaw(raw: String?): WearableBrand =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OTHER

        fun detectFromDeviceName(deviceName: String?): WearableBrand {
            val upper = deviceName?.uppercase() ?: return OTHER
            return when {
                upper.contains("BOULT") || upper.contains("GOBOULT") || upper.contains("DRIFT") ||
                    upper.contains("ROVER") || upper.contains("CROWN") || upper.contains("STRIKER") ||
                    upper.contains("COSMIC") || upper.contains("STERLING") -> GOBOULT
                upper.contains("BOAT") || upper.contains("STORM") || upper.contains("XTEND") ||
                    upper.contains("WAVE") || upper.contains("LUNAR") || upper.contains("ENIGMA") ||
                    upper.contains("ULTIMA") || upper.contains("FLASH") || upper.contains("PRIMIA") -> BOAT
                upper.contains("POLAR") || upper.contains("GARMIN") || upper.contains("WAHOO") ||
                    upper.contains("COOSPO") || upper.contains("MAGENE") || upper.contains("HRM") ||
                    upper.contains("HEART") || upper.contains("PULSE") -> BLE_HRM
                else -> OTHER
            }
        }
    }
}

enum class HeartRateZone(val zoneNumber: Int, val title: String, val minRatio: Float, val maxRatio: Float) {
    REST(0, "Resting", 0f, 0.50f),
    ZONE_1(1, "Warm Up", 0.50f, 0.60f),
    ZONE_2(2, "Fat Burn", 0.60f, 0.70f),
    ZONE_3(3, "Aerobic", 0.70f, 0.80f),
    ZONE_4(4, "Threshold", 0.80f, 0.90f),
    ZONE_5(5, "Peak", 0.90f, 1.20f);

    companion object {
        fun forBpm(bpm: Int, maxHr: Int): HeartRateZone {
            if (bpm <= 0 || maxHr <= 0) return REST
            val ratio = bpm.toFloat() / maxHr.toFloat()
            return entries.firstOrNull { ratio >= it.minRatio && ratio < it.maxRatio } ?: ZONE_5
        }
    }
}

enum class PlatformSyncTarget(val id: String, val title: String, val subtitle: String) {
    STRAVA("STRAVA", "Strava", "OAuth2 API v3 + TCX Route & HR Upload"),
    ADIDAS_RUNNING("ADIDAS_RUNNING", "Adidas Running", "Export TCX/GPX & Health Connect Sync"),
    GOBOULT_FIT("GOBOULT_FIT", "GoBoult Fit", "GoBoult BLE HR Bridge & Activity Export"),
    BOAT_CREST("BOAT_CREST", "boAt Crest", "boAt BLE HR Bridge & Activity Export"),
    HEALTH_CONNECT("HEALTH_CONNECT", "Health Connect", "Android System Fitness Hub")
}

@Keep
@IgnoreExtraProperties
data class RoutePoint(
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val ele: Double = 0.0,
    val sec: Long = 0L
) {
    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "lat" to lat,
        "lng" to lng,
        "ele" to ele,
        "sec" to sec
    )
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Athlete",
    val restingHr: Long = 62L,
    val maxHr: Long = 190L,
    val preferredUnit: String = "km",
    val stravaConnected: Boolean = false,
    val stravaAthleteName: String? = null,
    val stravaAthleteId: Long? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WorkoutRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "Morning Run",
    val activityType: String = ActivityType.RUN.name,
    val durationSeconds: Long = 0L,
    val distanceMeters: Double = 0.0,
    val calories: Long = 0L,
    val avgHeartRate: Long = 0L,
    val maxHeartRate: Long = 0L,
    val minHeartRate: Long = 0L,
    val elevationGainMeters: Double = 0.0,
    val deviceName: String? = null,
    val deviceBrand: String? = null,
    val hrSamples: List<Long> = emptyList(),
    val routePoints: List<RoutePoint> = emptyList(),
    val stravaActivityId: Long? = null,
    val syncedPlatforms: List<String> = emptyList(),
    val startedAtMillis: Long = 0L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun resolvedActivityType(): ActivityType = ActivityType.fromRaw(activityType)
    fun resolvedBrand(): WearableBrand? = deviceBrand?.let { WearableBrand.fromRaw(it) }
}

@Keep
@IgnoreExtraProperties
data class PairedWearable(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val macAddress: String = "",
    val brand: String = WearableBrand.OTHER.name,
    val batteryLevel: Long = -1L,
    val lastBpm: Long = 0L,
    val autoConnect: Boolean = true,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun resolvedBrand(): WearableBrand = WearableBrand.fromRaw(brand)
}

data class BleDiscoveredDevice(
    val address: String,
    val name: String,
    val rssi: Int,
    val brand: WearableBrand,
    val hasHeartRateService: Boolean
)

enum class BleConnectionStatus {
    DISCONNECTED,
    SCANNING,
    CONNECTING,
    CONNECTED_STREAMING,
    BLUETOOTH_DISABLED,
    PERMISSION_REQUIRED,
    UNSUPPORTED,
    ERROR
}

data class LiveHeartRateState(
    val status: BleConnectionStatus = BleConnectionStatus.DISCONNECTED,
    val connectedAddress: String? = null,
    val connectedDeviceName: String? = null,
    val connectedBrand: WearableBrand? = null,
    val currentBpm: Int = 0,
    val sensorContactDetected: Boolean? = null,
    val batteryLevel: Int = -1,
    val lastRrIntervalMs: Int? = null,
    val recentBpmHistory: List<Int> = emptyList(),
    val statusMessage: String? = null
)
