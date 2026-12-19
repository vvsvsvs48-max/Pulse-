package com.example.data.strava

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.stravaDataStore by preferencesDataStore(name = "strava_oauth_store")

data class StravaSession(
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAtEpochSec: Long = 0L,
    val athleteId: Long = 0L,
    val athleteName: String = "",
    val autoSyncEnabled: Boolean = true
) {
    val isConnected: Boolean
        get() = accessToken.isNotBlank() && refreshToken.isNotBlank()
}

class StravaTokenStore(context: Context) {
    private val appContext = context.applicationContext

    val sessionFlow: Flow<StravaSession> = appContext.stravaDataStore.data.map { prefs ->
        StravaSession(
            accessToken = prefs[KEY_ACCESS_TOKEN] ?: "",
            refreshToken = prefs[KEY_REFRESH_TOKEN] ?: "",
            expiresAtEpochSec = prefs[KEY_EXPIRES_AT] ?: 0L,
            athleteId = prefs[KEY_ATHLETE_ID] ?: 0L,
            athleteName = prefs[KEY_ATHLETE_NAME] ?: "",
            autoSyncEnabled = prefs[KEY_AUTO_SYNC] ?: true
        )
    }

    suspend fun currentSession(): StravaSession = sessionFlow.first()

    suspend fun saveSession(
        accessToken: String,
        refreshToken: String,
        expiresAtEpochSec: Long,
        athleteId: Long,
        athleteName: String
    ) {
        appContext.stravaDataStore.edit { prefs ->
            prefs[KEY_ACCESS_TOKEN] = accessToken
            prefs[KEY_REFRESH_TOKEN] = refreshToken
            prefs[KEY_EXPIRES_AT] = expiresAtEpochSec
            prefs[KEY_ATHLETE_ID] = athleteId
            prefs[KEY_ATHLETE_NAME] = athleteName
        }
    }

    suspend fun setAutoSync(enabled: Boolean) {
        appContext.stravaDataStore.edit { prefs ->
            prefs[KEY_AUTO_SYNC] = enabled
        }
    }

    suspend fun clear() {
        appContext.stravaDataStore.edit { prefs ->
            prefs.remove(KEY_ACCESS_TOKEN)
            prefs.remove(KEY_REFRESH_TOKEN)
            prefs.remove(KEY_EXPIRES_AT)
            prefs.remove(KEY_ATHLETE_ID)
            prefs.remove(KEY_ATHLETE_NAME)
        }
    }

    private companion object {
        val KEY_ACCESS_TOKEN = stringPreferencesKey("access_token")
        val KEY_REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val KEY_EXPIRES_AT = longPreferencesKey("expires_at")
        val KEY_ATHLETE_ID = longPreferencesKey("athlete_id")
        val KEY_ATHLETE_NAME = stringPreferencesKey("athlete_name")
        val KEY_AUTO_SYNC = booleanPreferencesKey("auto_sync")
    }
}
