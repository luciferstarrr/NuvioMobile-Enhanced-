package com.nuvio.app.features.cloudstream

import android.content.Context
import com.lagradost.cloudstream3.actions.VideoClickAction
import com.lagradost.cloudstream3.actions.VideoClickActionHolder
import com.lagradost.cloudstream3.plugins.Plugin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudStreamAndroidHostApiTest {
    @Test
    fun androidPluginEntryPointAndProviderApiArePresent() {
        assertNotNull(Plugin::class.java.getMethod("load", Context::class.java))
        assertNotNull(Plugin::class.java.getMethod("registerVideoClickAction", VideoClickAction::class.java))
        assertNotNull(Plugin::class.java.getMethod("registerMainAPI", com.lagradost.cloudstream3.MainAPI::class.java))
        assertNotNull(Plugin::class.java.getMethod("registerExtractorAPI", com.lagradost.cloudstream3.utils.ExtractorApi::class.java))
        assertNotNull(Plugin::class.java.getMethod("beforeUnload"))
    }

    @Test
    fun customVideoActionRegistrationTracksOwningExtension() {
        val plugin = object : Plugin() {}
        plugin.filename = "/data/user/0/nuvio/files/cloudstream/extensions/sample.cs3"
        val action = VideoClickAction()

        plugin.registerVideoClickAction(action)

        assertEquals(plugin.filename, action.sourcePlugin)
        assertTrue(VideoClickActionHolder.allVideoClickActions.contains(action))
        VideoClickActionHolder.allVideoClickActions.remove(action)
    }
}
