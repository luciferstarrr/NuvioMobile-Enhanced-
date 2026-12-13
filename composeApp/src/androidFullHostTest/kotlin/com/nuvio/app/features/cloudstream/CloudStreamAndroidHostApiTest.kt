package com.nuvio.app.features.cloudstream

import android.content.Context
import com.lagradost.cloudstream3.CloudStreamApp
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.Plugin
import com.lagradost.cloudstream3.plugins.PluginManager
import com.lagradost.cloudstream3.utils.ExtractorApi
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudStreamAndroidHostApiTest {
    @Test
    fun upstreamAndroidPluginAndProviderRuntimeArePresent() {
        assertTrue(BasePlugin::class.java.isAssignableFrom(Plugin::class.java))
        assertNotNull(Plugin::class.java.getMethod("load", Context::class.java))
        assertNotNull(BasePlugin::class.java.getMethod("registerMainAPI", MainAPI::class.java))
        assertNotNull(BasePlugin::class.java.getMethod("registerExtractorAPI", ExtractorApi::class.java))
        assertNotNull(BasePlugin::class.java.getMethod("beforeUnload"))
        assertNotNull(PluginManager::class.java)
        assertNotNull(CloudStreamApp::class.java)
    }
}
