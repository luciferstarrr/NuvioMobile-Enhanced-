package com.nuvio.app.features.cloudstream

import com.nuvio.app.features.plugins.PluginRuntimeResult
import com.nuvio.app.features.plugins.PluginSubtitleResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CloudStreamStreamAdapterTest {
    @Test
    fun `maps resolved stream headers and subtitles to Nuvio player model`() {
        val stream = CloudStreamStreamAdapter.toStreamItem(
            result = PluginRuntimeResult(
                title = "Example Episode",
                name = "1080p WEB-DL",
                url = "https://cdn.example.org/video.m3u8",
                quality = "1080p",
                language = "Hindi",
                provider = "Example Provider",
                type = "HLS",
                headers = mapOf("Referer" to "https://example.org/"),
                subtitles = listOf(
                    PluginSubtitleResult(
                        url = "https://cdn.example.org/subtitle.vtt",
                        language = "Hindi",
                        name = "Hindi",
                        headers = mapOf("Authorization" to "Bearer test"),
                    ),
                ),
            ),
            providerId = "example-provider",
            providerName = "Example Provider",
        )

        requireNotNull(stream)
        assertEquals("https://cdn.example.org/video.m3u8", stream.url)
        assertEquals("cloudstream:example-provider", stream.addonId)
        assertEquals("Example Provider", stream.sourceName)
        assertEquals("https://example.org/", stream.behaviorHints.proxyHeaders?.request?.get("Referer"))
        assertEquals("Hindi", stream.externalSubtitles.single().language)
        assertEquals("Bearer test", stream.externalSubtitles.single().headers?.get("Authorization"))
    }

    @Test
    fun `rejects empty URLs and DRM-bearing results`() {
        assertNull(
            CloudStreamStreamAdapter.toStreamItem(
                PluginRuntimeResult(title = "Empty", url = " "),
                "provider",
                "Provider",
            ),
        )
        assertNull(
            CloudStreamStreamAdapter.toStreamItem(
                PluginRuntimeResult(
                    title = "DRM",
                    url = "https://cdn.example.org/locked.mpd",
                    clearKeys = "not-handled",
                ),
                "provider",
                "Provider",
            ),
        )
    }
}
