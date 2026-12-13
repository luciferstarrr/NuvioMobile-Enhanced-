package com.nuvio.app.features.cloudstream

import com.nuvio.app.features.addons.httpRequestRaw
import kotlinx.coroutines.CancellationException

/** Maximum accepted extension archive size (64 MiB). */
const val CLOUDSTREAM_MAX_EXTENSION_BYTES = 64 * 1024 * 1024

data class VerifiedCloudStreamExtension(
    val plugin: CloudStreamPluginEntry,
    val bytes: ByteArray,
    val sha256: String,
)

sealed interface CloudStreamDownloadResult {
    data class Success(val extension: VerifiedCloudStreamExtension) : CloudStreamDownloadResult
    data class Failure(val message: String) : CloudStreamDownloadResult
}

/**
 * Downloads a repository-listed extension with a strict size cap and optional
 * repository SHA-256 verification. This does not execute extension code.
 */
object CloudStreamExtensionDownloader {
    suspend fun download(plugin: CloudStreamPluginEntry): CloudStreamDownloadResult {
        if (!plugin.url.startsWith("https://")) {
            return CloudStreamDownloadResult.Failure("Extension downloads must use HTTPS.")
        }
        if (plugin.status == 0) {
            return CloudStreamDownloadResult.Failure("This extension is marked unavailable by its repository.")
        }
        if (plugin.fileSize != null && plugin.fileSize > CLOUDSTREAM_MAX_EXTENSION_BYTES) {
            return CloudStreamDownloadResult.Failure("Extension exceeds the 64 MiB safety limit.")
        }

        return try {
            val response = httpRequestRaw(
                method = "GET",
                url = plugin.url,
                headers = mapOf("Accept" to "application/octet-stream"),
                body = "",
                maxResponseBodyBytes = CLOUDSTREAM_MAX_EXTENSION_BYTES,
            )
            if (response.status !in 200..299) {
                return CloudStreamDownloadResult.Failure("Download failed with HTTP ${response.status}.")
            }
            val bytes = response.bodyBytes
            if (bytes.isEmpty()) return CloudStreamDownloadResult.Failure("Downloaded extension is empty.")
            if (!bytes.isCloudStreamArchive()) {
                return CloudStreamDownloadResult.Failure("Downloaded file is not a valid ZIP-based .cs3 archive.")
            }
            if (bytes.size >= CLOUDSTREAM_MAX_EXTENSION_BYTES) {
                return CloudStreamDownloadResult.Failure("Extension reached the 64 MiB safety limit.")
            }
            if (plugin.fileSize != null && plugin.fileSize != bytes.size.toLong()) {
                return CloudStreamDownloadResult.Failure("Downloaded extension size does not match repository metadata.")
            }
            val digest = cloudStreamSha256(bytes)
            val expected = plugin.fileHash?.removePrefix("sha256-")?.lowercase()
            if (!expected.isNullOrBlank() && !digest.equals(expected, ignoreCase = true)) {
                return CloudStreamDownloadResult.Failure("Extension SHA-256 verification failed.")
            }
            CloudStreamDownloadResult.Success(
                VerifiedCloudStreamExtension(plugin, bytes, "sha256-$digest"),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            CloudStreamDownloadResult.Failure(
                error.message?.takeIf(String::isNotBlank) ?: "Unable to download extension.",
            )
        }
    }
}

internal expect fun cloudStreamSha256(bytes: ByteArray): String


/** CloudStream .cs3 packages are ZIP/JAR archives. */
internal fun ByteArray.isCloudStreamArchive(): Boolean =
    size >= 4 &&
        this[0] == 0x50.toByte() &&
        this[1] == 0x4b.toByte() &&
        this[2] == 0x03.toByte() &&
        this[3] == 0x04.toByte()
