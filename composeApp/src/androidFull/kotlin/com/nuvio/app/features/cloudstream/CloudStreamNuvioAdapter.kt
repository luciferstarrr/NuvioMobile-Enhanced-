package com.nuvio.app.features.cloudstream

import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.nuvio.app.features.plugins.PluginRuntimeResult
import com.nuvio.app.features.plugins.PluginSubtitleResult
import com.nuvio.app.features.streams.StreamItem

/**
 * Converts CloudStream-native extraction callbacks into Nuvio's established
 * stream model. This is kept in androidFull because CloudStream is Android-only.
 */
object CloudStreamNuvioAdapter {
    fun toStreamItems(
        providerId: String,
        providerName: String,
        links: List<CloudStreamProviderBridge.ResolvedLink>,
        subtitles: List<CloudStreamProviderBridge.ResolvedSubtitle>,
    ): List<StreamItem> {
        val subtitleResults = subtitles.mapNotNull { resolved ->
            val subtitle = resolved.subtitle
            if (subtitle.url.isBlank() || subtitle.lang.isBlank()) {
                null
            } else {
                PluginSubtitleResult(
                    url = subtitle.url,
                    language = subtitle.lang,
                    name = subtitle.lang,
                    headers = subtitle.headers,
                )
            }
        }

        return links.mapNotNull { resolved ->
            val link = resolved.link
            if (link.url.isBlank()) return@mapNotNull null

            val headers = buildMap {
                putAll(link.headers)
                if (link.referer.isNotBlank()) put("Referer", link.referer)
            }.ifEmpty { null }

            val streamType = when (link.type) {
                ExtractorLinkType.M3U8 -> "hls"
                ExtractorLinkType.DASH -> "dash"
                else -> null
            }

            val runtimeResult = PluginRuntimeResult(
                title = link.name.ifBlank { link.source.ifBlank { providerName } },
                name = link.source.ifBlank { providerName },
                url = link.url,
                quality = link.quality.takeIf { it > 0 }?.let { "${it}p" },
                language = resolved.providerName,
                provider = resolved.providerName,
                type = streamType,
                headers = headers,
                subtitles = subtitleResults,
            )
            CloudStreamStreamAdapter.toStreamItem(
                result = runtimeResult,
                providerId = providerId,
                providerName = resolved.providerName,
            )
        }
    }
}
