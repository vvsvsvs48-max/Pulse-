package com.example.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.model.RoutePoint
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class GpsTrackingState(
    val hasGpsFix: Boolean = false,
    val accuracyMeters: Float? = null,
    val currentSpeedMps: Float = 0f,
    val totalDistanceMeters: Double = 0.0,
    val elevationGainMeters: Double = 0.0,
    val routePoints: List<RoutePoint> = emptyList()
)

class LocationTrackingManager(context: Context) {

    private val appContext = context.applicationContext
    private val fusedClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(appContext)

    private val _gpsState = MutableStateFlow(GpsTrackingState())
    val gpsState: StateFlow<GpsTrackingState> = _gpsState.asStateFlow()

    private var lastAcceptedLocation: Location? = null
    private var lastElevation: Double? = null
    private var isCollectingPoints = false
    private var elapsedSecondsProvider: () -> Long = { 0L }

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun resetSession() {
        lastAcceptedLocation = null
        lastElevation = null
        _gpsState.value = GpsTrackingState()
    }

    @SuppressLint("MissingPermission")
    fun startTracking(elapsedProvider: () -> Long) {
        elapsedSecondsProvider = elapsedProvider
        isCollectingPoints = true
        if (!hasLocationPermission()) return

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L)
            .setMinUpdateIntervalMillis(1000L)
            .setMinUpdateDistanceMeters(2f)
            .build()

        fusedClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
    }

    fun pauseTracking() {
        isCollectingPoints = false
    }

    fun resumeTracking() {
        isCollectingPoints = true
    }

    fun stopTracking() {
        isCollectingPoints = false
        fusedClient.removeLocationUpdates(locationCallback)
    }

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            // Filter noisy low-accuracy fixes > 35m
            if (loc.hasAccuracy() && loc.accuracy > 35f) {
                _gpsState.update {
                    it.copy(
                        hasGpsFix = false,
                        accuracyMeters = loc.accuracy
                    )
                }
                return
            }

            if (!isCollectingPoints) {
                _gpsState.update {
                    it.copy(
                        hasGpsFix = true,
                        accuracyMeters = if (loc.hasAccuracy()) loc.accuracy else null
                    )
                }
                return
            }

            val prev = lastAcceptedLocation
            var addedDistance = 0.0
            if (prev != null) {
                val dist = haversineMeters(prev.latitude, prev.longitude, loc.latitude, loc.longitude)
                if (dist >= 1.5 && dist <= 150.0) {
                    addedDistance = dist
                    lastAcceptedLocation = loc
                }
            } else {
                lastAcceptedLocation = loc
            }

            var addedElevation = 0.0
            if (loc.hasAltitude()) {
                val prevEle = lastElevation
                if (prevEle != null) {
                    val diff = loc.altitude - prevEle
                    if (diff > 2.0 && diff < 50.0) {
                        addedElevation = diff
                        lastElevation = loc.altitude
                    } else if (diff < -2.0) {
                        lastElevation = loc.altitude
                    }
                } else {
                    lastElevation = loc.altitude
                }
            }

            val point = RoutePoint(
                lat = loc.latitude,
                lng = loc.longitude,
                ele = if (loc.hasAltitude()) loc.altitude else 0.0,
                sec = elapsedSecondsProvider()
            )

            _gpsState.update { state ->
                val shouldAppendPoint = state.routePoints.isEmpty() || addedDistance >= 1.5
                state.copy(
                    hasGpsFix = true,
                    accuracyMeters = if (loc.hasAccuracy()) loc.accuracy else null,
                    currentSpeedMps = if (loc.hasSpeed()) loc.speed else 0f,
                    totalDistanceMeters = state.totalDistanceMeters + addedDistance,
                    elevationGainMeters = state.elevationGainMeters + addedElevation,
                    routePoints = if (shouldAppendPoint) state.routePoints + point else state.routePoints
                )
            }
        }
    }

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }
}
