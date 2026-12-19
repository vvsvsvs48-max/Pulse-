package com.example.data.strava

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.browser.customtabs.CustomTabsIntent
import com.example.BuildConfig
import com.example.data.export.WorkoutExporter
import com.example.model.WorkoutRecord
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class StravaSyncRepository(
    context: Context,
    private val exporter: WorkoutExporter = WorkoutExporter(context)
) {
    private val appContext = context.applicationContext
    val tokenStore = StravaTokenStore(appContext)

    val sessionFlow: Flow<StravaSession> = tokenStore.sessionFlow

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor(
            HttpLoggingInterceptor().apply {
                level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
            }
        )
        .build()

    private val oauthService: StravaOAuthService = Retrofit.Builder()
        .baseUrl("https://www.strava.com/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(StravaOAuthService::class.java)

    private val apiService: StravaApiService = Retrofit.Builder()
        .baseUrl("https://www.strava.com/api/v3/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(StravaApiService::class.java)

    fun isStravaCredentialsConfigured(): Boolean {
        val id = BuildConfig.STRAVA_CLIENT_ID
        val secret = BuildConfig.STRAVA_CLIENT_SECRET
        return id.isNotBlank() &&
            !id.startsWith("YOUR_") &&
            secret.isNotBlank() &&
            !secret.startsWith("YOUR_")
    }

    fun launchStravaOAuth(activityContext: Context): Result<Unit> {
        if (!isStravaCredentialsConfigured()) {
            return Result.failure(
                IllegalStateException(
                    "Add STRAVA_CLIENT_ID and STRAVA_CLIENT_SECRET in the AI Studio Secrets panel to enable Strava OAuth."
                )
            )
        }
        val authUri = Uri.Builder()
            .scheme("https")
            .authority("www.strava.com")
            .appendPath("oauth")
            .appendPath("mobile")
            .appendPath("authorize")
            .appendQueryParameter("client_id", BuildConfig.STRAVA_CLIENT_ID)
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("approval_prompt", "auto")
            .appendQueryParameter("scope", "activity:write,activity:read_all,read")
            .build()

        return try {
            val customTabsIntent = CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
            customTabsIntent.launchUrl(activityContext, authUri)
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Failed opening Strava OAuth Custom Tab", e)
            Result.failure(e)
        }
    }

    suspend fun handleOAuthRedirect(uri: Uri): Result<StravaSession> {
        if (uri.scheme != "pulsetrack" || uri.host != "strava-callback") {
            return Result.failure(IllegalArgumentException("Unrecognized redirect URI"))
        }
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            return Result.failure(IllegalStateException("Strava authorization denied: $error"))
        }
        val code = uri.getQueryParameter("code")
            ?: return Result.failure(IllegalStateException("Missing Strava authorization code"))

        if (!isStravaCredentialsConfigured()) {
            return Result.failure(IllegalStateException("Strava client credentials missing"))
        }

        return try {
            val tokenResp = oauthService.exchangeCode(
                clientId = BuildConfig.STRAVA_CLIENT_ID,
                clientSecret = BuildConfig.STRAVA_CLIENT_SECRET,
                code = code
            )
            val athlete = tokenResp.athlete
                ?: apiService.getAuthenticatedAthlete("Bearer ${tokenResp.accessToken}")
            val athleteName = athlete.fullName()
            tokenStore.saveSession(
                accessToken = tokenResp.accessToken,
                refreshToken = tokenResp.refreshToken,
                expiresAtEpochSec = tokenResp.expiresAt,
                athleteId = athlete.id,
                athleteName = athleteName
            )
            Result.success(tokenStore.currentSession())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Strava token exchange failed", e)
            Result.failure(e)
        }
    }

    suspend fun disconnect() {
        tokenStore.clear()
    }

    suspend fun setAutoSync(enabled: Boolean) {
        tokenStore.setAutoSync(enabled)
    }

    suspend fun uploadWorkoutToStrava(workout: WorkoutRecord): Result<Long> {
        if (!isStravaCredentialsConfigured()) {
            return Result.failure(
                IllegalStateException(
                    "Strava API credentials are not configured. Set STRAVA_CLIENT_ID & STRAVA_CLIENT_SECRET in Secrets, or use TCX Export."
                )
            )
        }

        return try {
            val validToken = ensureValidAccessToken()
                ?: return Result.failure(IllegalStateException("Please connect your Strava account first."))
            val authHeader = "Bearer $validToken"
            val sportType = workout.resolvedActivityType().stravaType
            val deviceLabel = workout.deviceName ?: "PulseTrack BLE"
            val description = buildString {
                append("Recorded with PulseTrack")
                if (workout.avgHeartRate > 0) {
                    append(" • Avg HR: ${workout.avgHeartRate} bpm (Max ${workout.maxHeartRate} bpm)")
                }
                append(" • Sensor: $deviceLabel")
            }

            if (workout.routePoints.isNotEmpty() || workout.hrSamples.isNotEmpty()) {
                val tcxFile = exporter.writeExportFile(workout, "tcx")
                val filePart = MultipartBody.Part.createFormData(
                    "file",
                    tcxFile.name,
                    tcxFile.asRequestBody("application/vnd.garmin.tcx+xml".toMediaType())
                )
                val textPlain = "text/plain".toMediaType()
                var upload = apiService.uploadActivityFile(
                    bearerToken = authHeader,
                    file = filePart,
                    name = workout.title.toRequestBody(textPlain),
                    description = description.toRequestBody(textPlain),
                    sportType = sportType.toRequestBody(textPlain),
                    dataType = "tcx".toRequestBody(textPlain)
                )

                var attempts = 0
                while (upload.activityId == null && upload.error.isNullOrBlank() && attempts < 6) {
                    delay(1200L)
                    upload = apiService.getUploadStatus(authHeader, upload.id)
                    attempts++
                }
                if (!upload.error.isNullOrBlank()) {
                    return Result.failure(IllegalStateException("Strava upload error: ${upload.error}"))
                }
                Result.success(upload.activityId ?: upload.id)
            } else {
                val isoFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val startIso = isoFormatter.format(Date(workout.startedAtMillis.coerceAtLeast(1L)))
                val created = apiService.createActivity(
                    bearerToken = authHeader,
                    name = workout.title,
                    sportType = sportType,
                    startDateLocalIso = startIso,
                    elapsedTimeSeconds = workout.durationSeconds.toInt().coerceAtLeast(1),
                    description = description,
                    distanceMeters = workout.distanceMeters.toFloat()
                )
                Result.success(created.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Strava upload failed", e)
            Result.failure(e)
        }
    }

    private suspend fun ensureValidAccessToken(): String? {
        val current = tokenStore.currentSession()
        if (!current.isConnected) return null

        val nowEpochSec = System.currentTimeMillis() / 1000L
        if (current.expiresAtEpochSec > nowEpochSec + 120L) {
            return current.accessToken
        }

        val refreshed = oauthService.refreshToken(
            clientId = BuildConfig.STRAVA_CLIENT_ID,
            clientSecret = BuildConfig.STRAVA_CLIENT_SECRET,
            refreshToken = current.refreshToken
        )
        tokenStore.saveSession(
            accessToken = refreshed.accessToken,
            refreshToken = refreshed.refreshToken,
            expiresAtEpochSec = refreshed.expiresAt,
            athleteId = current.athleteId,
            athleteName = current.athleteName
        )
        return refreshed.accessToken
    }

    companion object {
        private const val TAG = "StravaSyncRepository"
        const val REDIRECT_URI = "pulsetrack://strava-callback"
    }
}
