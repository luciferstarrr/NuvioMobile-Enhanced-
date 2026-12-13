package com.nuvio.app.features.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nuvio.app.features.plugins.PluginProviderTestPage
import com.nuvio.app.features.plugins.PluginsSettingsPageContent

internal actual fun LazyListScope.pluginsSettingsContent(onPlayCloudStream: (com.nuvio.app.features.streams.StreamItem) -> Unit) {
    item {
        PluginsSettingsPageContent(
            modifier = Modifier.fillMaxWidth(),
            onPlayCloudStream = onPlayCloudStream,
        )
    }
}

@Composable
internal actual fun PluginProviderTestScreen(
    onBack: () -> Unit,
    initialScraperId: String?,
) {
    PluginProviderTestPage(
        onBack = onBack,
        initialScraperId = initialScraperId,
    )
}
