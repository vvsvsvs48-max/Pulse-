package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.model.ActivityType
import com.example.model.PairedWearable
import com.example.model.RoutePoint
import com.example.model.UserProfile
import com.example.model.WearableBrand
import com.example.model.WorkoutRecord
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FitnessRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val docRef = db.collection("users").document(uid)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toUserProfile()
                }
                .catch { error ->
                    logStreamError(error, OperationType.GET, docRef.path, uid)
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(userId: String, displayName: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val safeName = displayName.trim().ifBlank { "Athlete" }.take(60)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "restingHr" to 62L,
                    "maxHr" to 190L,
                    "preferredUnit" to "km",
                    "stravaConnected" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfileZones(
        userId: String,
        displayName: String,
        restingHr: Long,
        maxHr: Long,
        preferredUnit: String
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val safeName = displayName.trim().ifBlank { "Athlete" }.take(60)
            val safeUnit = if (preferredUnit == "mi") "mi" else "km"
            db.collection("users").document(uid).update(
                mapOf(
                    "displayName" to safeName,
                    "restingHr" to restingHr.coerceIn(30L, 120L),
                    "maxHr" to maxHr.coerceIn(100L, 230L),
                    "preferredUnit" to safeUnit,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateStravaConnection(
        userId: String,
        connected: Boolean,
        athleteName: String?,
        athleteId: Long?
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val docRef = db.collection("users").document(uid)
            val updateMap = mutableMapOf<String, Any>(
                "stravaConnected" to connected,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (connected && !athleteName.isNullOrBlank()) {
                updateMap["stravaAthleteName"] = athleteName.take(80)
            } else if (!connected) {
                updateMap["stravaAthleteName"] = FieldValue.delete()
            }
            if (connected && athleteId != null && athleteId >= 0L) {
                updateMap["stravaAthleteId"] = athleteId
            } else if (!connected) {
                updateMap["stravaAthleteId"] = FieldValue.delete()
            }
            docRef.update(updateMap).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeWorkouts(userId: String): Flow<List<WorkoutRecord>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$uid/workouts"
        emitAll(
            db.collection("users").document(uid).collection("workouts")
                .orderBy("startedAtMillis", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.map { doc -> doc.toWorkoutRecord() }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun saveWorkout(userId: String, workout: WorkoutRecord): Result<String> {
        var docPath = "users/$userId/workouts"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val docRef = db.collection("users").document(uid).collection("workouts").document()
            docPath = docRef.path

            val safeTitle = workout.title.trim().ifBlank { "Activity" }.take(100)
            val safeType = ActivityType.fromRaw(workout.activityType).name
            val boundedHr = downsampleLongs(workout.hrSamples, 600).map { it.coerceIn(0L, 250L) }
            val boundedRoute = downsampleRoutePoints(workout.routePoints, 500).map { it.toFirestoreMap() }
            val boundedPlatforms = workout.syncedPlatforms.distinct().take(10)

            val payload = buildMap<String, Any> {
                put("userId", uid)
                put("title", safeTitle)
                put("activityType", safeType)
                put("durationSeconds", workout.durationSeconds.coerceIn(0L, 864000L))
                put("distanceMeters", workout.distanceMeters.coerceIn(0.0, 1_000_000.0))
                put("calories", workout.calories.coerceIn(0L, 50000L))
                put("avgHeartRate", workout.avgHeartRate.coerceIn(0L, 250L))
                put("maxHeartRate", workout.maxHeartRate.coerceIn(0L, 250L))
                put("minHeartRate", workout.minHeartRate.coerceIn(0L, 250L))
                put("elevationGainMeters", workout.elevationGainMeters.coerceIn(0.0, 50000.0))
                workout.deviceName?.trim()?.takeIf { it.isNotEmpty() }?.let { put("deviceName", it.take(80)) }
                workout.deviceBrand?.trim()?.takeIf { it.isNotEmpty() }?.let { put("deviceBrand", it.take(32)) }
                put("hrSamples", boundedHr)
                put("routePoints", boundedRoute)
                workout.stravaActivityId?.takeIf { it >= 0L }?.let { put("stravaActivityId", it) }
                put("syncedPlatforms", boundedPlatforms)
                put("startedAtMillis", workout.startedAtMillis.coerceAtLeast(1L))
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateWorkoutSync(
        userId: String,
        workoutId: String,
        syncedPlatforms: List<String>,
        stravaActivityId: Long?
    ): Result<Unit> {
        val path = "users/$userId/workouts/$workoutId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(workoutId.isNotBlank()) { "Workout ID must not be blank" }
            val updateMap = mutableMapOf<String, Any>(
                "syncedPlatforms" to syncedPlatforms.distinct().take(10),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (stravaActivityId != null && stravaActivityId >= 0L) {
                updateMap["stravaActivityId"] = stravaActivityId
            }
            db.collection("users").document(uid)
                .collection("workouts").document(workoutId)
                .update(updateMap)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteWorkout(userId: String, workoutId: String): Result<Unit> {
        val path = "users/$userId/workouts/$workoutId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(workoutId.isNotBlank())
            db.collection("users").document(uid)
                .collection("workouts").document(workoutId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeWearables(userId: String): Flow<List<PairedWearable>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$uid/devices"
        emitAll(
            db.collection("users").document(uid).collection("devices")
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.map { doc -> doc.toPairedWearable() }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun saveOrUpdateWearable(
        userId: String,
        name: String,
        macAddress: String,
        brand: WearableBrand,
        batteryLevel: Int,
        lastBpm: Int,
        autoConnect: Boolean = true
    ): Result<Unit> {
        val sanitizedId = macAddress.replace(":", "_").replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
        val path = "users/$userId/devices/$sanitizedId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val docRef = db.collection("users").document(uid).collection("devices").document(sanitizedId)
            val existing = docRef.get().await()
            val safeName = name.trim().ifBlank { "BLE Heart Rate" }.take(80)
            val safeMac = macAddress.trim().ifBlank { sanitizedId }.take(32)
            val safeBattery = batteryLevel.toLong().coerceIn(-1L, 100L)
            val safeBpm = lastBpm.toLong().coerceIn(0L, 250L)

            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "name" to safeName,
                    "macAddress" to safeMac,
                    "brand" to brand.name,
                    "batteryLevel" to safeBattery,
                    "lastBpm" to safeBpm,
                    "autoConnect" to autoConnect,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "name" to safeName,
                        "brand" to brand.name,
                        "batteryLevel" to safeBattery,
                        "lastBpm" to safeBpm,
                        "autoConnect" to autoConnect,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteWearable(userId: String, deviceId: String): Result<Unit> {
        val path = "users/$userId/devices/$deviceId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(deviceId.isNotBlank())
            db.collection("users").document(uid)
                .collection("devices").document(deviceId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun logStreamError(error: Throwable, op: OperationType, path: String, expectedUid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }
}

private fun DocumentSnapshot.toUserProfile(): UserProfile {
    val data = data ?: emptyMap()
    return UserProfile(
        id = id,
        userId = data["userId"] as? String ?: id,
        displayName = data["displayName"] as? String ?: "Athlete",
        restingHr = (data["restingHr"] as? Number)?.toLong() ?: 62L,
        maxHr = (data["maxHr"] as? Number)?.toLong() ?: 190L,
        preferredUnit = data["preferredUnit"] as? String ?: "km",
        stravaConnected = data["stravaConnected"] as? Boolean ?: false,
        stravaAthleteName = data["stravaAthleteName"] as? String,
        stravaAthleteId = (data["stravaAthleteId"] as? Number)?.toLong(),
        createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
        updatedAt = getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    )
}

private fun DocumentSnapshot.toWorkoutRecord(): WorkoutRecord {
    val data = data ?: emptyMap()
    val rawHr = (data["hrSamples"] as? List<*>)?.mapNotNull { (it as? Number)?.toLong() } ?: emptyList()
    val rawPlatforms = (data["syncedPlatforms"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
    val rawRoute = (data["routePoints"] as? List<*>)?.mapNotNull { entry ->
        val map = entry as? Map<*, *> ?: return@mapNotNull null
        RoutePoint(
            lat = (map["lat"] as? Number)?.toDouble() ?: 0.0,
            lng = (map["lng"] as? Number)?.toDouble() ?: 0.0,
            ele = (map["ele"] as? Number)?.toDouble() ?: 0.0,
            sec = (map["sec"] as? Number)?.toLong() ?: 0L
        )
    } ?: emptyList()

    return WorkoutRecord(
        id = id,
        userId = data["userId"] as? String ?: "",
        title = data["title"] as? String ?: "Workout",
        activityType = ActivityType.fromRaw(data["activityType"] as? String).name,
        durationSeconds = (data["durationSeconds"] as? Number)?.toLong() ?: 0L,
        distanceMeters = (data["distanceMeters"] as? Number)?.toDouble() ?: 0.0,
        calories = (data["calories"] as? Number)?.toLong() ?: 0L,
        avgHeartRate = (data["avgHeartRate"] as? Number)?.toLong() ?: 0L,
        maxHeartRate = (data["maxHeartRate"] as? Number)?.toLong() ?: 0L,
        minHeartRate = (data["minHeartRate"] as? Number)?.toLong() ?: 0L,
        elevationGainMeters = (data["elevationGainMeters"] as? Number)?.toDouble() ?: 0.0,
        deviceName = data["deviceName"] as? String,
        deviceBrand = data["deviceBrand"] as? String,
        hrSamples = rawHr,
        routePoints = rawRoute,
        stravaActivityId = (data["stravaActivityId"] as? Number)?.toLong(),
        syncedPlatforms = rawPlatforms,
        startedAtMillis = (data["startedAtMillis"] as? Number)?.toLong() ?: 0L,
        createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
        updatedAt = getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    )
}

private fun DocumentSnapshot.toPairedWearable(): PairedWearable {
    val data = data ?: emptyMap()
    return PairedWearable(
        id = id,
        userId = data["userId"] as? String ?: "",
        name = data["name"] as? String ?: "Wearable",
        macAddress = data["macAddress"] as? String ?: "",
        brand = WearableBrand.fromRaw(data["brand"] as? String).name,
        batteryLevel = (data["batteryLevel"] as? Number)?.toLong() ?: -1L,
        lastBpm = (data["lastBpm"] as? Number)?.toLong() ?: 0L,
        autoConnect = data["autoConnect"] as? Boolean ?: true,
        createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
        updatedAt = getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    )
}

private fun downsampleLongs(items: List<Long>, maxCount: Int): List<Long> {
    if (items.size <= maxCount) return items
    val step = items.size.toDouble() / maxCount.toDouble()
    return List(maxCount) { idx -> items[(idx * step).toInt().coerceAtMost(items.lastIndex)] }
}

private fun downsampleRoutePoints(items: List<RoutePoint>, maxCount: Int): List<RoutePoint> {
    if (items.size <= maxCount) return items
    val step = items.size.toDouble() / maxCount.toDouble()
    return List(maxCount) { idx -> items[(idx * step).toInt().coerceAtMost(items.lastIndex)] }
}
