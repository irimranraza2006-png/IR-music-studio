package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Streaming
import retrofit2.http.Url

@JsonClass(generateAdapter = true)
data class HealthResponse(
    val status: String,
    val service: String,
    @Json(name = "demucs_installed") val demucsInstalled: Boolean = false,
    @Json(name = "ffmpeg_installed") val ffmpegInstalled: Boolean = false
)

@JsonClass(generateAdapter = true)
data class SeparateCreateResponse(
    @Json(name = "job_id") val jobId: String,
    val status: String,
    val progress: Int
)

@JsonClass(generateAdapter = true)
data class JobStatusResponse(
    @Json(name = "job_id") val jobId: String,
    val status: String,
    val progress: Int,
    val stage: String,
    @Json(name = "primary_ready") val primaryReady: Boolean = false,
    @Json(name = "secondary_ready") val secondaryReady: Boolean = false,
    val error: String? = null
)

interface StudioApiService {
    @GET
    suspend fun checkHealth(@Url fullUrl: String): HealthResponse

    @Multipart
    @POST
    suspend fun startSeparation(
        @Url fullUrl: String,
        @Header("Authorization") authHeader: String?,
        @Part file: MultipartBody.Part,
        @Part("mode") mode: RequestBody,
        @Part("model") model: RequestBody,
        @Part("export_format") exportFormat: RequestBody,
        @Part("bitrate_kbps") bitrateKbps: RequestBody
    ): SeparateCreateResponse

    @GET
    suspend fun getJobStatus(
        @Url fullUrl: String,
        @Header("Authorization") authHeader: String?
    ): JobStatusResponse

    @Streaming
    @GET
    suspend fun downloadFile(
        @Url fullUrl: String,
        @Header("Authorization") authHeader: String?
    ): Response<ResponseBody>
}
