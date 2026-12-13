package com.nuvio.app.features.settings

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable

internal actual fun LazyListScope.pluginsSettingsContent(onPlayCloudStream: (com.nuvio.app.features.streams.StreamItem) -> Unit) = Unit

@Composable
internal actual fun PluginProviderTestScreen(
    onBack: () -> Unit,
    initialScraperId: String?,
) = Unit
