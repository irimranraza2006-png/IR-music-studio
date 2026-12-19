package com.example.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.domain.model.ProcessingTool
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

class CloudAudioRepository(private val context: Context) {

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val api: StudioApiService = Retrofit.Builder()
        .baseUrl("https://localhost/") // Overridden per request via @Url
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(StudioApiService::class.java)

    val linkValidator = LinkComplianceValidator(okHttpClient)

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    suspend fun testHealth(baseUrl: String): Result<HealthResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = baseUrl.trim().trimEnd('/')
            require(clean.startsWith("http://") || clean.startsWith("https://")) {
                "Server URL must start with http:// or https://"
            }
            api.checkHealth("$clean/api/v1/health")
        }
    }

    suspend fun downloadAuthorizedAudio(
        url: String,
        targetFile: File,
        onProgress: (Int) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).build()
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("Download failed with HTTP ${response.code}")
            }
            val body = response.body ?: error("Empty response body")
            val totalBytes = body.contentLength()
            body.byteStream().use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buf = ByteArray(16384)
                    var downloaded = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        if (totalBytes > 0) {
                            onProgress(((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100))
                        }
                    }
                }
            }
        }
        onProgress(100)
        targetFile
    }

    suspend fun processViaCloudServer(
        baseUrl: String,
        apiKey: String,
        sourceFile: File,
        tool: ProcessingTool,
        outputDir: File,
        onProgress: suspend (Int, String) -> Unit
    ): Pair<File, File?> = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trim().trimEnd('/')
        val auth = apiKey.trim().takeIf { it.isNotEmpty() }?.let { "Bearer $it" }

        onProgress(5, "Uploading audio to Cloud AI...")
        val reqFile = sourceFile.asRequestBody("audio/*".toMediaTypeOrNull())
        val multipart = MultipartBody.Part.createFormData("file", sourceFile.name, reqFile)

        val created = api.startSeparation(
            fullUrl = "$cleanBase/api/v1/separate",
            authHeader = auth,
            file = multipart,
            mode = tool.id.toRequestBody("text/plain".toMediaTypeOrNull()),
            model = "htdemucs".toRequestBody("text/plain".toMediaTypeOrNull()),
            exportFormat = "wav".toRequestBody("text/plain".toMediaTypeOrNull()),
            bitrateKbps = "320".toRequestBody("text/plain".toMediaTypeOrNull())
        )

        var status: JobStatusResponse
        while (true) {
            coroutineContext.ensureActive()
            delay(1000L)
            status = api.getJobStatus("$cleanBase/api/v1/jobs/${created.jobId}", auth)
            onProgress(status.progress.coerceIn(5, 95), status.stage)
            if (status.status == "completed") break
            if (status.status == "failed") {
                error(status.error ?: "Cloud AI job failed")
            }
        }

        if (!outputDir.exists()) outputDir.mkdirs()
        val stamp = System.currentTimeMillis()
        val primaryOut = File(outputDir, "cloud_${tool.id}_primary_$stamp.wav")
        downloadFileToDisk("$cleanBase/api/v1/jobs/${created.jobId}/download/primary", auth, primaryOut)

        val secondaryOut = if (status.secondaryReady) {
            val sec = File(outputDir, "cloud_${tool.id}_secondary_$stamp.wav")
            downloadFileToDisk("$cleanBase/api/v1/jobs/${created.jobId}/download/secondary", auth, sec)
            sec
        } else null

        onProgress(100, "Cloud Processing Complete")
        primaryOut to secondaryOut
    }

    private suspend fun downloadFileToDisk(url: String, auth: String?, dst: File) {
        val resp = api.downloadFile(url, auth)
        if (!resp.isSuccessful) error("Failed to download stem (${resp.code()})")
        val body = resp.body() ?: error("Empty stem download")
        body.byteStream().use { input ->
            FileOutputStream(dst).use { out ->
                input.copyTo(out, bufferSize = 32768)
            }
        }
    }
}
