package com.nuvio.app.features.cloudstream

import com.nuvio.app.features.plugins.PluginRuntimeResult
import com.nuvio.app.features.streams.StreamBehaviorHints
import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.features.streams.StreamProxyHeaders
import com.nuvio.app.features.streams.StreamSubtitle

/**
 * Converts a resolved CloudStream provider result into Nuvio's existing player model.
 *
 * DRM-bearing results are deliberately rejected: this bridge does not implement
 * license acquisition, key handling, or DRM circumvention.
 */
object CloudStreamStreamAdapter {
    fun toStreamItem(
        result: PluginRuntimeResult,
        providerId: String,
        providerName: String,
    ): StreamItem? {
        val mediaUrl = result.url.trim()
        if (mediaUrl.isEmpty() || result.clearKeys?.isNotBlank() == true) return null

        val resolvedProviderName = result.provider
            ?.takeIf(String::isNotBlank)
            ?: providerName

        val subtitles = result.subtitles.orEmpty()
            .filter { it.url.isNotBlank() && it.language.isNotBlank() }
            .map { subtitle ->
                StreamSubtitle(
                    url = subtitle.url,
                    language = subtitle.language,
                    name = subtitle.name,
                    headers = subtitle.headers,
                )
            }

        val description = listOfNotNull(
            result.quality?.takeIf(String::isNotBlank),
            result.size?.takeIf(String::isNotBlank),
            result.language?.takeIf(String::isNotBlank),
        ).joinToString(" • ").ifBlank { null }

        return StreamItem(
            name = result.name?.takeIf(String::isNotBlank)
                ?: result.title.takeIf(String::isNotBlank),
            title = result.title,
            description = description,
            url = mediaUrl,
            sourceName = resolvedProviderName,
            addonName = "CloudStream · $resolvedProviderName",
            addonId = "cloudstream:$providerId",
            streamType = result.type,
            behaviorHints = StreamBehaviorHints(
                proxyHeaders = StreamProxyHeaders(
                    request = result.headers,
                ),
            ),
            externalSubtitles = subtitles,
        )
    }
}
