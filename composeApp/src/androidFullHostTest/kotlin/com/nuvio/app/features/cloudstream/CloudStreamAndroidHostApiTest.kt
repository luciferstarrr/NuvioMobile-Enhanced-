package com.nuvio.app.features.cloudstream

import android.content.Context
import com.lagradost.cloudstream3.plugins.Plugin
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Test

class CloudStreamAndroidHostApiTest {
    @Test
    fun androidPluginEntryPointAndProviderApiArePresent() {
        assertNotNull(Plugin::class.java.getMethod("load", Context::class.java))
        assertNotNull(Plugin::class.java.getMethod("registerMainAPI", com.lagradost.cloudstream3.MainAPI::class.java))
        assertNotNull(Plugin::class.java.getMethod("registerExtractorAPI", com.lagradost.cloudstream3.utils.ExtractorApi::class.java))
        assertNotNull(Plugin::class.java.getMethod("beforeUnload"))
    }

    @Test
    fun appOnlyVideoActionApiIsNotAdvertisedAsCompatible() {
        assertFalse(Plugin::class.java.methods.any { it.name == "registerVideoClickAction" })
    }
}
