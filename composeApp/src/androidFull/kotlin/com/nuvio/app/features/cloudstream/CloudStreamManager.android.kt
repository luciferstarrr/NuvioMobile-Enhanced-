package com.nuvio.app.features.cloudstream

import android.content.Context
import com.nuvio.app.features.streams.StreamItem

/**
 * Coordinates the complete provider-only CloudStream flow for the Full Android build:
 * repository discovery -> verified download -> persistent install -> plugin load ->
 * provider search -> link extraction -> Nuvio StreamItem conversion.
 *
 * This facade intentionally does not expose app-only CloudStream custom actions or DRM.
 */
object CloudStreamManager {
    sealed interface OperationResult {
        data class Success(val message: String) : OperationResult
        data class Failure(val message: String) : OperationResult
    }

    suspend fun loadRepository(repositoryUrl: String): CloudStreamRepositoryResult =
        CloudStreamRepositoryClient.load(repositoryUrl)

    fun installed(context: Context): List<CloudStreamAndroidExtensionRuntime.InstalledExtension> =
        CloudStreamAndroidExtensionRuntime.installed(context)

    suspend fun installAndLoad(
        context: Context,
        plugin: CloudStreamPluginEntry,
    ): OperationResult {
        val download = CloudStreamExtensionDownloader.download(plugin)
        if (download is CloudStreamDownloadResult.Failure) {
            return OperationResult.Failure(download.message)
        }
        val verified = (download as CloudStreamDownloadResult.Success).extension
        return when (val installed = CloudStreamAndroidExtensionRuntime.install(context, verified)) {
            is CloudStreamAndroidExtensionRuntime.Result.Failure -> OperationResult.Failure(installed.message)
            is CloudStreamAndroidExtensionRuntime.Result.Success -> {
                when (val loaded = CloudStreamAndroidExtensionRuntime.load(context, plugin.internalName)) {
                    is CloudStreamAndroidExtensionRuntime.Result.Success ->
                        OperationResult.Success("${plugin.name} installed and loaded.")
                    is CloudStreamAndroidExtensionRuntime.Result.Failure ->
                        OperationResult.Failure("Installed, but could not load ${plugin.name}: ${loaded.message}")
                }
            }
        }
    }

    fun load(context: Context, internalName: String): OperationResult =
        when (val result = CloudStreamAndroidExtensionRuntime.load(context, internalName)) {
            is CloudStreamAndroidExtensionRuntime.Result.Success ->
                OperationResult.Success("${result.installed.internalName} loaded.")
            is CloudStreamAndroidExtensionRuntime.Result.Failure -> OperationResult.Failure(result.message)
        }

    fun unload(internalName: String): OperationResult =
        when (val result = CloudStreamAndroidExtensionRuntime.unload(internalName)) {
            is CloudStreamAndroidExtensionRuntime.Result.Success ->
                OperationResult.Success("${result.installed.internalName} unloaded.")
            is CloudStreamAndroidExtensionRuntime.Result.Failure -> OperationResult.Failure(result.message)
        }

    fun remove(context: Context, internalName: String): OperationResult =
        if (CloudStreamAndroidExtensionRuntime.remove(context, internalName)) {
            OperationResult.Success("$internalName removed.")
        } else {
            OperationResult.Failure("Unable to remove all files for $internalName.")
        }

    suspend fun providers(): List<CloudStreamProviderBridge.Provider> =
        CloudStreamProviderBridge.providers()

    suspend fun search(query: String): List<CloudStreamProviderBridge.SearchHit> =
        CloudStreamProviderBridge.search(query)

    suspend fun extractStreams(
        hit: CloudStreamProviderBridge.SearchHit,
        isCasting: Boolean = false,
    ): List<StreamItem> {
        val (links, subtitles) = CloudStreamProviderBridge.extract(
            providerId = hit.providerId,
            url = hit.result.url,
            isCasting = isCasting,
        )
        return CloudStreamNuvioAdapter.toStreamItems(
            providerId = hit.providerId,
            providerName = hit.providerName,
            links = links,
            subtitles = subtitles,
        )
    }
}
