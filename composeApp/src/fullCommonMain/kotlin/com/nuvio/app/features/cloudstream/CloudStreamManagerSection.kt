package com.nuvio.app.features.cloudstream

import androidx.compose.runtime.Composable

@Composable
internal expect fun CloudStreamManagerSection(onPlayStream: (com.nuvio.app.features.streams.StreamItem) -> Unit)
