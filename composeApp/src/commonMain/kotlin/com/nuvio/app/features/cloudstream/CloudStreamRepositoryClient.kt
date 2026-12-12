package com.nuvio.app.features.cloudstream

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.coroutines.CancellationException
import com.nuvio.app.features.addons.httpGetText

/**
 * CloudStream repository metadata format.
 *
 * Compatible with the repository and plugin-list structures used by
 * recloudstream/cloudstream at revision 4e4ab0848b455853c198e533392cbc7e491de469.
 * This layer only discovers repository metadata; it does not execute .cs3 code.
 */
@Serializable
data class CloudStreamRepositoryManifest(
    val iconUrl: String? = null,
    val name: String,
    val description: String? = null,
    val manifestVersion: Int,
    val pluginLists: List<String>,
)

@Serializable
data class CloudStreamPluginEntry(
    val url: String,
    val status: Int,
    val version: Int,
    val apiVersion: Int,
    val name: String,
    val internalName: String,
    val authors: List<String> = emptyList(),
    val description: String? = null,
    val repositoryUrl: String? = null,
    val tvTypes: List<String>? = null,
    val language: String? = null,
    val iconUrl: String? = null,
    val fileSize: Long? = null,
    val fileHash: String? = null,
)

data class CloudStreamPluginListing(
    val repositoryUrl: String,
    val repository: CloudStreamRepositoryManifest,
    val plugins: List<CloudStreamPluginEntry>,
)

sealed interface CloudStreamRepositoryResult {
    data class Success(val listing: CloudStreamPluginListing) : CloudStreamRepositoryResult
    data class Failure(val message: String) : CloudStreamRepositoryResult
}

/**
 * Reads CloudStream repository manifests and their plugin-list JSON documents.
 * URLs are fetched through Nuvio's existing bounded addon HTTP client.
 */
object CloudStreamRepositoryClient {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = false
    }

    suspend fun load(repositoryUrl: String): CloudStreamRepositoryResult {
        val normalizedUrl = repositoryUrl.trim()
        if (!normalizedUrl.startsWith("https://")) {
            return CloudStreamRepositoryResult.Failure("CloudStream repositories must use HTTPS.")
        }

        return try {
            val manifest = json.decodeFromString<CloudStreamRepositoryManifest>(
                httpGetText(normalizedUrl),
            )
            if (manifest.manifestVersion < 1 || manifest.pluginLists.isEmpty()) {
                return CloudStreamRepositoryResult.Failure(
                    "Repository manifest is missing a supported version or plugin list.",
                )
            }

            val entries = manifest.pluginLists.flatMap { listUrl ->
                require(listUrl.startsWith("https://")) {
                    "Plugin list URLs must use HTTPS."
                }
                json.decodeFromString<List<CloudStreamPluginEntry>>(httpGetText(listUrl))
            }.distinctBy { it.internalName }

            CloudStreamRepositoryResult.Success(
                CloudStreamPluginListing(
                    repositoryUrl = normalizedUrl,
                    repository = manifest,
                    plugins = entries,
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            CloudStreamRepositoryResult.Failure(
                error.message?.takeIf { it.isNotBlank() }
                    ?: "Unable to load CloudStream repository.",
            )
        }
    }
}
