package com.nuvio.app.features.cloudstream

import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.utils.DrmExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.sync.withLock

/**
 * Narrow host bridge for CloudStream providers.
 *
 * Providers are only exposed after their BasePlugin instance has loaded. Search
 * and extraction are invoked on the provider itself; callers can adapt returned
 * links to Nuvio's StreamItem without depending on CloudStream's application UI.
 */
object CloudStreamProviderBridge {
    private const val DEFAULT_PROVIDER_TIMEOUT_MS = 120_000L
    private const val MIN_PROVIDER_TIMEOUT_MS = 5_000L
    private const val MAX_PROVIDER_TIMEOUT_MS = 480_000L

    data class Provider(
        val id: String,
        val name: String,
        val mainUrl: String,
        val language: String,
        val supportedTypes: List<String>,
    )

    data class SearchHit(
        val providerId: String,
        val providerName: String,
        val result: SearchResponse,
    )

    data class ResolvedLink(
        val providerId: String,
        val providerName: String,
        val link: ExtractorLink,
    )

    data class ResolvedSubtitle(
        val providerId: String,
        val providerName: String,
        val subtitle: SubtitleFile,
    )

    private fun timeoutFor(api: MainAPI, requested: Long?): Long =
        (requested ?: DEFAULT_PROVIDER_TIMEOUT_MS).coerceIn(
            MIN_PROVIDER_TIMEOUT_MS,
            MAX_PROVIDER_TIMEOUT_MS,
        )

    private suspend fun providerSnapshot(): List<MainAPI> = APIHolder.allProviders.withLock { APIHolder.allProviders.toList() }

    /** Snapshot of providers registered by successfully loaded .cs3 plugins. */
    suspend fun providers(): List<Provider> = providerSnapshot()
        .filter { !it.sourcePlugin.isNullOrBlank() }
        .map { api ->
            Provider(
                id = api.sourcePlugin.orEmpty() + ":" + api.name,
                name = api.name,
                mainUrl = api.mainUrl,
                language = api.lang,
                supportedTypes = api.supportedTypes.map { it.name },
            )
        }
        .distinctBy { it.id }
        .sortedBy { it.name.lowercase() }

    /** Runs CloudStream's native provider search for each registered provider. */
    suspend fun search(query: String, providerIds: Set<String>? = null): List<SearchHit> {
        require(query.isNotBlank()) { "Search query must not be blank." }
        val providers = providerSnapshot().filter { api ->
            !api.sourcePlugin.isNullOrBlank() &&
                (providerIds == null || (api.sourcePlugin.orEmpty() + ":" + api.name) in providerIds)
        }
        val results = mutableListOf<SearchHit>()
        for (api in providers) {
            try {
                val providerResults = withTimeout(timeoutFor(api, api.searchTimeoutMs)) {
                    api.search(query).orEmpty()
                }
                providerResults.forEach { result ->
                    results += SearchHit(
                        providerId = api.sourcePlugin.orEmpty() + ":" + api.name,
                        providerName = api.name,
                        result = result,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // One provider failing must not prevent results from other providers.
            }
        }
        return results
    }

    /** Opens a selected search result and extracts playable links/subtitles. */
    suspend fun extract(
        providerId: String,
        url: String,
        isCasting: Boolean = false,
    ): Pair<List<ResolvedLink>, List<ResolvedSubtitle>> {
        require(url.isNotBlank()) { "Result URL must not be blank." }
        val api = providerSnapshot().firstOrNull {
            !it.sourcePlugin.isNullOrBlank() &&
                (it.sourcePlugin.orEmpty() + ":" + it.name) == providerId
        } ?: throw IllegalArgumentException("CloudStream provider is not loaded.")

        val links = mutableListOf<ResolvedLink>()
        val subtitles = mutableListOf<ResolvedSubtitle>()
        val succeeded = withTimeout(timeoutFor(api, api.loadLinksTimeoutMs)) {
            api.loadLinks(
                data = url,
                isCasting = isCasting,
                subtitleCallback = { subtitle ->
                    if (subtitle.url.isNotBlank()) {
                        subtitles += ResolvedSubtitle(providerId, api.name, subtitle)
                    }
                },
                callback = { link ->
                    // CloudStream DRM links require a license/key path that Nuvio's
                    // direct-stream model does not implement. Never pass them through.
                    if (link !is DrmExtractorLink && link.url.isNotBlank()) {
                        links += ResolvedLink(providerId, api.name, link)
                    }
                },
            )
        }
        if (!succeeded) return emptyList<ResolvedLink>() to emptyList()
        return links to subtitles
    }
}
