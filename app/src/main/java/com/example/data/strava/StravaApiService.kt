package com.example.data.strava

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path

@JsonClass(generateAdapter = true)
data class StravaAthleteDto(
    @Json(name = "id") val id: Long,
    @Json(name = "username") val username: String? = null,
    @Json(name = "firstname") val firstname: String? = null,
    @Json(name = "lastname") val lastname: String? = null
) {
    fun fullName(): String =
        listOfNotNull(firstname, lastname).joinToString(" ").trim()
            .ifBlank { username ?: "Strava Athlete #$id" }
}

@JsonClass(generateAdapter = true)
data class StravaTokenResponse(
    @Json(name = "token_type") val tokenType: String,
    @Json(name = "expires_at") val expiresAt: Long,
    @Json(name = "expires_in") val expiresIn: Long,
    @Json(name = "refresh_token") val refreshToken: String,
    @Json(name = "access_token") val accessToken: String,
    @Json(name = "athlete") val athlete: StravaAthleteDto? = null
)

@JsonClass(generateAdapter = true)
data class StravaActivityResponse(
    @Json(name = "id") val id: Long,
    @Json(name = "name") val name: String? = null,
    @Json(name = "type") val type: String? = null
)

@JsonClass(generateAdapter = true)
data class StravaUploadResponse(
    @Json(name = "id") val id: Long,
    @Json(name = "status") val status: String? = null,
    @Json(name = "error") val error: String? = null,
    @Json(name = "activity_id") val activityId: Long? = null
)

interface StravaOAuthService {
    @FormUrlEncoded
    @POST("oauth/token")
    suspend fun exchangeCode(
        @Field("client_id") clientId: String,
        @Field("client_secret") clientSecret: String,
        @Field("code") code: String,
        @Field("grant_type") grantType: String = "authorization_code"
    ): StravaTokenResponse

    @FormUrlEncoded
    @POST("oauth/token")
    suspend fun refreshToken(
        @Field("client_id") clientId: String,
        @Field("client_secret") clientSecret: String,
        @Field("refresh_token") refreshToken: String,
        @Field("grant_type") grantType: String = "refresh_token"
    ): StravaTokenResponse
}

interface StravaApiService {
    @GET("athlete")
    suspend fun getAuthenticatedAthlete(
        @Header("Authorization") bearerToken: String
    ): StravaAthleteDto

    @FormUrlEncoded
    @POST("activities")
    suspend fun createActivity(
        @Header("Authorization") bearerToken: String,
        @Field("name") name: String,
        @Field("sport_type") sportType: String,
        @Field("start_date_local") startDateLocalIso: String,
        @Field("elapsed_time") elapsedTimeSeconds: Int,
        @Field("description") description: String,
        @Field("distance") distanceMeters: Float
    ): StravaActivityResponse

    @Multipart
    @POST("uploads")
    suspend fun uploadActivityFile(
        @Header("Authorization") bearerToken: String,
        @Part file: MultipartBody.Part,
        @Part("name") name: RequestBody,
        @Part("description") description: RequestBody,
        @Part("sport_type") sportType: RequestBody,
        @Part("data_type") dataType: RequestBody
    ): StravaUploadResponse

    @GET("uploads/{uploadId}")
    suspend fun getUploadStatus(
        @Header("Authorization") bearerToken: String,
        @Path("uploadId") uploadId: Long
    ): StravaUploadResponse
}
