package com.nuvio.app.features.cloudstream

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.NuvioPrimaryButton
import com.nuvio.app.core.ui.NuvioSectionLabel
import com.nuvio.app.core.ui.NuvioSurfaceCard
import kotlinx.coroutines.launch

@Composable
internal actual fun CloudStreamManagerSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var repositoryUrl by remember { mutableStateOf("") }
    var listing by remember { mutableStateOf<CloudStreamPluginListing?>(null) }
    var installed by remember { mutableStateOf(CloudStreamManager.installed(context)) }
    var providers by remember { mutableStateOf<List<CloudStreamProviderBridge.Provider>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun refreshInstalled() { installed = CloudStreamManager.installed(context) }

    NuvioSectionLabel("CloudStream 3 extensions")
    NuvioSurfaceCard {
        Text(
            "Install provider-only .cs3 extensions from a CloudStream repository. Extensions run as code inside the app; install only repositories you trust.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = repositoryUrl,
            onValueChange = { repositoryUrl = it; status = null },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Repository manifest URL") },
            placeholder = { Text("https://example.com/repo.json") },
        )
        Spacer(Modifier.height(10.dp))
        NuvioPrimaryButton(
            text = if (busy) "Loading…" else "Load repository",
            enabled = repositoryUrl.startsWith("https://") && !busy,
            onClick = {
                busy = true
                status = null
                scope.launch {
                    when (val result = CloudStreamManager.loadRepository(repositoryUrl.trim())) {
                        is CloudStreamRepositoryResult.Success -> { listing = result.listing; status = "${result.listing.plugins.size} extensions found in ${result.listing.repository.name}." }
                        is CloudStreamRepositoryResult.Failure -> status = result.message
                    }
                    busy = false
                }
            },
        )
        status?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    listing?.let { repo ->
        NuvioSectionLabel("Available extensions · ${repo.repository.name}")
        repo.plugins.forEach { plugin ->
            NuvioSurfaceCard {
                Text(plugin.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(plugin.description.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NuvioPrimaryButton(
                        text = "Install & load",
                        enabled = !busy && plugin.status != 0,
                        onClick = {
                            busy = true
                            scope.launch {
                                status = when (val result = CloudStreamManager.installAndLoad(context, plugin)) {
                                    is CloudStreamManager.OperationResult.Success -> result.message
                                    is CloudStreamManager.OperationResult.Failure -> result.message
                                }
                                refreshInstalled()
                                providers = CloudStreamManager.providers()
                                busy = false
                            }
                        },
                    )
                }
                Text("v${plugin.version} · API ${plugin.apiVersion} · ${plugin.language ?: "language n/a"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    NuvioSectionLabel("Installed CloudStream extensions · ${installed.size}")
    if (installed.isEmpty()) {
        NuvioSurfaceCard { Text("No .cs3 extensions installed yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
    } else {
        installed.forEach { extension ->
            NuvioSurfaceCard {
                Text(extension.internalName, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text("Version ${extension.version}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NuvioPrimaryButton(
                        text = "Load",
                        enabled = !busy,
                        onClick = {
                            busy = true
                            scope.launch {
                                status = when (val result = CloudStreamManager.load(context, extension.internalName)) {
                                    is CloudStreamManager.OperationResult.Success -> result.message
                                    is CloudStreamManager.OperationResult.Failure -> result.message
                                }
                                providers = CloudStreamManager.providers()
                                busy = false
                            }
                        },
                    )
                    NuvioPrimaryButton(
                        text = "Unload",
                        enabled = !busy,
                        onClick = {
                            status = when (val result = CloudStreamManager.unload(extension.internalName)) {
                                is CloudStreamManager.OperationResult.Success -> result.message
                                is CloudStreamManager.OperationResult.Failure -> result.message
                            }
                            providers = CloudStreamManager.providers()
                        },
                    )
                    NuvioPrimaryButton(
                        text = "Remove",
                        enabled = !busy,
                        onClick = {
                            status = when (val result = CloudStreamManager.remove(context, extension.internalName)) {
                                is CloudStreamManager.OperationResult.Success -> result.message
                                is CloudStreamManager.OperationResult.Failure -> result.message
                            }
                            refreshInstalled()
                            providers = CloudStreamManager.providers()
                        },
                    )
                }
            }
        }
    }

    NuvioSectionLabel("Loaded CloudStream providers · ${providers.size}")
    NuvioSurfaceCard {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Search providers") },
        )
        Spacer(Modifier.height(8.dp))
        NuvioPrimaryButton(
            text = "Search providers",
            enabled = searchQuery.isNotBlank() && !busy,
            onClick = {
                busy = true
                scope.launch {
                    val hits = CloudStreamManager.search(searchQuery.trim())
                    status = "${hits.size} results returned across loaded CloudStream providers."
                    busy = false
                }
            },
        )
        providers.forEach { provider ->
            Spacer(Modifier.height(8.dp))
            Text(provider.name, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text("${provider.language} · ${provider.supportedTypes.joinToString()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
