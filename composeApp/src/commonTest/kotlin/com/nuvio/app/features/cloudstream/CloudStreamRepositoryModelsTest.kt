package com.nuvio.app.features.cloudstream

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CloudStreamRepositoryModelsTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `decodes repository manifest and plugin list`() {
        val repository = json.decodeFromString<CloudStreamRepositoryManifest>(
            """
            {
              "name": "Community",
              "manifestVersion": 1,
              "pluginLists": ["https://example.org/plugins.json"]
            }
            """.trimIndent(),
        )
        val plugins = json.decodeFromString<List<CloudStreamPluginEntry>>(
            """
            [{
              "url": "https://example.org/provider.cs3",
              "status": 1,
              "version": 4,
              "apiVersion": 1,
              "name": "Example Provider",
              "internalName": "ExampleProvider",
              "authors": ["Community"],
              "language": "en",
              "fileSize": 1024,
              "fileHash": "sha256-example"
            }]
            """.trimIndent(),
        )

        assertEquals("Community", repository.name)
        assertEquals(1, repository.manifestVersion)
        assertEquals("ExampleProvider", plugins.single().internalName)
        assertEquals(1024L, plugins.single().fileSize)
        assertNull(plugins.single().description)
    }

    @Test
    fun `ignores fields added by newer repository formats`() {
        val repository = json.decodeFromString<CloudStreamRepositoryManifest>(
            """
            {
              "name": "Future Repo",
              "manifestVersion": 1,
              "pluginLists": ["https://example.org/plugins.json"],
              "futureField": true
            }
            """.trimIndent(),
        )

        assertEquals("Future Repo", repository.name)
    }
}
