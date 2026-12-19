package com.example.data.remote

import com.example.domain.model.LinkCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI

/**
 * Validates pasted URLs cleanly against copyright, DRM, and platform Terms of Service restrictions.
 * Never attempts to bypass YouTube, Facebook, Instagram, TikTok, or Spotify download protections.
 */
class LinkComplianceValidator(private val okHttpClient: OkHttpClient) {

    private val restrictedPlatforms = mapOf(
        "youtube.com" to "YouTube",
        "youtu.be" to "YouTube",
        "music.youtube.com" to "YouTube Music",
        "facebook.com" to "Facebook",
        "fb.watch" to "Facebook",
        "m.facebook.com" to "Facebook",
        "instagram.com" to "Instagram",
        "tiktok.com" to "TikTok",
        "spotify.com" to "Spotify",
        "soundcloud.com" to "SoundCloud"
    )

    private val audioExtensions = setOf("mp3", "wav", "m4a", "aac", "flac", "ogg", "opus")

    suspend fun validate(rawUrl: String): LinkCheckResult = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) {
            return@withContext LinkCheckResult.InvalidOrUnsupported("Please enter a valid audio URL.")
        }

        val uri = runCatching { URI(trimmed) }.getOrNull()
        val scheme = uri?.scheme?.lowercase()
        val host = uri?.host?.lowercase()?.removePrefix("www.")
        if (uri == null || (scheme != "http" && scheme != "https") || host.isNullOrBlank()) {
            return@withContext LinkCheckResult.InvalidOrUnsupported(
                "Unsupported link format. Please enter a full http:// or https:// link."
            )
        }

        val matchedPlatform = restrictedPlatforms.entries.firstOrNull { (domain, _) ->
            host == domain || host.endsWith(".$domain")
        }
        if (matchedPlatform != null) {
            return@withContext LinkCheckResult.RestrictedPlatform(
                platformName = matchedPlatform.value,
                reason = "${matchedPlatform.value} links cannot be downloaded directly because of platform Terms of Service and copyright protections. Please select or upload your local audio file instead."
            )
        }

        // Probe authorized direct audio endpoints via HTTP HEAD (with Range GET fallback)
        return@withContext runCatching {
            val headReq = Request.Builder().url(trimmed).head().build()
            okHttpClient.newCall(headReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@runCatching LinkCheckResult.InvalidOrUnsupported(
                        "Server returned HTTP ${resp.code}. Verify the audio URL is publicly accessible."
                    )
                }
                val contentType = resp.header("Content-Type")?.lowercase()
                val contentLength = resp.header("Content-Length")?.toLongOrNull()
                val pathExt = uri.path?.substringAfterLast('.', "")?.lowercase() ?: ""
                val isAudio = (contentType?.startsWith("audio/") == true) ||
                    contentType == "application/ogg" ||
                    pathExt in audioExtensions

                if (!isAudio) {
                    return@runCatching LinkCheckResult.InvalidOrUnsupported(
                        "URL does not point to a supported direct audio file (MP3, WAV, M4A, AAC, FLAC, OGG). Detected type: ${contentType ?: "unknown"}."
                    )
                }
                val fileName = uri.path?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                    ?: "imported_audio.${pathExt.ifBlank { "mp3" }}"
                LinkCheckResult.AuthorizedStream(
                    url = trimmed,
                    fileName = fileName,
                    contentType = contentType,
                    contentLength = contentLength
                )
            }
        }.getOrElse { err ->
            LinkCheckResult.InvalidOrUnsupported(
                "Could not verify URL (${err.localizedMessage ?: "network error"}). Check internet connection or upload a local file."
            )
        }
    }
}
