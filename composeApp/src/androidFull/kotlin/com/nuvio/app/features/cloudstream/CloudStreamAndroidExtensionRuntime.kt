package com.nuvio.app.features.cloudstream

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Resources
import com.lagradost.api.setContext
import com.lagradost.cloudstream3.CloudStreamApp
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.plugins.PluginData
import com.lagradost.cloudstream3.plugins.PluginManager
import java.lang.ref.WeakReference
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.APIHolder.removePluginMapping
import com.lagradost.cloudstream3.utils.extractorApis
import dalvik.system.DexClassLoader
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import kotlinx.coroutines.sync.withLock

/**
 * Android-side .cs3 installer and class loader.
 *
 * CloudStream's BasePlugin API must be present in the host class path. This
 * runtime deliberately checks that contract before invoking untrusted plugin
 * code, and never attempts to bypass Android's class-loader isolation.
 */
object CloudStreamAndroidExtensionRuntime {
    private const val MANIFEST_ENTRY = "manifest.json"
    private const val MAX_MANIFEST_BYTES = 256 * 1024

    private val loaded = ConcurrentHashMap<String, LoadedCloudStreamExtension>()

    data class InstalledExtension(
        val internalName: String,
        val pluginClassName: String,
        val version: Int,
        val file: File,
        val requiresResources: Boolean = false,
    )

    data class LoadedCloudStreamExtension(
        val installed: InstalledExtension,
        val classLoader: DexClassLoader,
        val pluginInstance: Any,
        var beforeUnloadCompleted: Boolean = false,
    )

    sealed interface Result {
        data class Success(val installed: InstalledExtension, val loaded: Boolean = false) : Result
        data class Failure(val message: String, val cause: Throwable? = null) : Result
    }

    /** Persist a verified extension atomically before it can be loaded. */
    @Synchronized
    fun install(context: Context, extension: VerifiedCloudStreamExtension): Result {
        val inspected = inspectArchive(extension.bytes)?.copy(internalName = extension.plugin.internalName)
            ?: return Result.Failure("The .cs3 archive does not contain a valid CloudStream manifest.")
        val root = File(context.filesDir, "cloudstream/extensions").apply { mkdirs() }
        val safeName = extension.plugin.internalName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        if (safeName.isBlank()) return Result.Failure("Extension internalName is invalid.")
        if (loaded.containsKey(safeName)) {
            when (val unloadResult = unload(extension.plugin.internalName)) {
                is Result.Success -> Unit
                is Result.Failure -> return Result.Failure(
                    "Cannot replace ${extension.plugin.internalName} while its current version is still active: ${unloadResult.message}",
                    unloadResult.cause,
                )
            }
        }
        val destination = File(root, "$safeName.cs3")
        val temporary = File(root, "$safeName.cs3.tmp")
        return try {
            temporary.writeBytes(extension.bytes)
            if (!temporary.renameTo(destination)) {
                // A previous install is deliberately read-only. Make the fallback
                // replacement writable before copying on filesystems where rename
                // cannot replace an existing destination.
                if (destination.exists()) {
                    check(destination.setWritable(true, true)) {
                        "Unable to replace the previous read-only extension."
                    }
                }
                temporary.copyTo(destination, overwrite = true)
                check(temporary.delete() || !temporary.exists()) {
                    "Unable to remove the temporary extension package."
                }
            }
            // Android 14+ requires dynamically loaded code to be immutable before DexClassLoader opens it.
            check(destination.setReadOnly()) { "Unable to mark the installed extension read-only." }
            val metadataFile = File(root, "$safeName.json")
            val metadataTemp = File(root, "$safeName.json.tmp")
            metadataTemp.writeText(JSONObject().put("internalName", extension.plugin.internalName).toString())
            if (!metadataTemp.renameTo(metadataFile)) {
                metadataTemp.copyTo(metadataFile, overwrite = true)
                metadataTemp.delete()
            }
            Result.Success(inspected.copy(internalName = extension.plugin.internalName, file = destination))
        } catch (error: Exception) {
            temporary.delete()
            Result.Failure("Unable to save CloudStream extension: ${error.message}", error)
        }
    }

    /** Load pluginClassName from the installed .cs3 and invoke BasePlugin.load(). */
    @Synchronized
    fun load(context: Context, internalName: String): Result {
        val safeName = internalName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val file = File(File(context.filesDir, "cloudstream/extensions"), "$safeName.cs3")
        if (!file.isFile) return Result.Failure("Extension is not installed.")
        val metadata = inspectArchive(file)?.copy(
            internalName = readInstalledInternalName(file) ?: safeName,
        ) ?: return Result.Failure("Extension manifest is invalid.")
        if (loaded.containsKey(safeName)) {
            return Result.Success(metadata, loaded = true)
        }
        var pluginPath: String? = null
        var pluginLoader: DexClassLoader? = null
        var pluginInstance: com.lagradost.cloudstream3.plugins.Plugin? = null
        return try {
            val pluginBase = runCatching { context.classLoader.loadClass("com.lagradost.cloudstream3.plugins.Plugin") }.getOrElse {
                return Result.Failure(
                    "CloudStream Android Plugin API is not packaged in this Nuvio build; the .cs3 loader cannot execute Android providers yet.",
                    it,
                )
            }
            pluginPath = file.absolutePath
            validateHostApi(pluginBase)
            val loader = DexClassLoader(
                file.absolutePath,
                File(context.codeCacheDir, "cloudstream/$safeName").apply { mkdirs() }.absolutePath,
                null,
                context.classLoader,
            )
            pluginLoader = loader
            val pluginClass = loader.loadClass(metadata.pluginClassName)
            if (!pluginBase.isAssignableFrom(pluginClass)) {
                return Result.Failure("Plugin class does not extend CloudStream Android Plugin.")
            }
            val instance = pluginClass.getDeclaredConstructor().newInstance() as com.lagradost.cloudstream3.plugins.Plugin
            pluginInstance = instance
            // Match CloudStream's PluginManager contract: assign the full package path
            // before load(), because BasePlugin registration tags providers with filename.
            instance.filename = file.absolutePath
            if (metadata.requiresResources) {
                val assets = AssetManager::class.java.getDeclaredConstructor().newInstance()
                AssetManager::class.java.getMethod("addAssetPath", String::class.java)
                    .invoke(assets, file.absolutePath)
                instance.resources = Resources(
                    assets,
                    context.resources.displayMetrics,
                    context.resources.configuration,
                )
            }
            // Match the upstream CloudStream host lifecycle: establish its application
            // context and loading identity before a provider registers itself.
            val identityContext = CloudStreamIdentityContext(context.applicationContext)
            CloudStreamApp.context = identityContext
            setContext(WeakReference(identityContext))
            PluginManager.currentlyLoading = metadata.internalName
            // Android .cs3 extensions override Plugin.load(Context).
            instance.load(identityContext)

            // CloudStream's app runtime initializes provider URL state and tracks plugin
            // ownership through PluginManager; loading only BasePlugin registrations is
            // insufficient for many real-world .cs3 packages.
            val registeredProviders = APIHolder.allProviders
                .filter { it.sourcePlugin == file.absolutePath }
                .distinct()
            require(registeredProviders.isNotEmpty()) {
                "Plugin loaded but registered no CloudStream providers."
            }
            registeredProviders.forEach(MainAPI::init)
            PluginManager.register(
                PluginData(
                    internalName = metadata.internalName,
                    url = "",
                    isOnline = true,
                    filePath = file.absolutePath,
                    version = metadata.version,
                ),
                instance,
            )
            val loadedExtension = LoadedCloudStreamExtension(metadata, loader, instance)
            loaded[safeName] = loadedExtension
            Result.Success(metadata, loaded = true)
        } catch (error: Throwable) {
            // A provider may have registered successfully before a later load() step
            // throws. Run the extension cleanup hook, then always clear host registries.
            val hookError = pluginInstance?.let { instance ->
                runCatching { instance.beforeUnload() }.exceptionOrNull()
            }
            val registryError = pluginPath?.let { path ->
                runCatching { unregisterPluginRegistrations(path) }.exceptionOrNull()
            }

            // Never lose the only reference to a class loader if cleanup itself fails.
            // Keeping it tracked blocks replacement/removal until cleanup can be retried.
            val retainedInstance = pluginInstance
            val retainedLoader = pluginLoader
            if (retainedInstance != null && retainedLoader != null &&
                (hookError != null || registryError != null)
            ) {
                loaded[safeName] = LoadedCloudStreamExtension(
                    installed = metadata,
                    classLoader = retainedLoader,
                    pluginInstance = retainedInstance,
                    beforeUnloadCompleted = hookError == null,
                )
            }

            val cleanupError = hookError ?: registryError
            val cleanupMessage = cleanupError?.let {
                " Cleanup is still pending; unload the extension before replacing or removing it."
            }.orEmpty()
            Result.Failure(
                "CloudStream plugin load failed: ${error.cause?.message ?: error.message}.$cleanupMessage",
                error,
            )
        } finally {
            PluginManager.currentlyLoading = null
        }
    }

    private fun validateHostApi(pluginBase: Class<*>) {
        val requiredMethods = listOf(
            "load" to arrayOf(Context::class.java),
            "registerMainAPI" to arrayOf(com.lagradost.cloudstream3.MainAPI::class.java),
        )
        requiredMethods.forEach { (name, parameters) ->
            require(pluginBase.methods.any { it.name == name && it.parameterTypes.contentEquals(parameters) }) {
                "CloudStream host API is incomplete: missing $name(${parameters.joinToString { it.simpleName }})."
            }
        }
        val basePlugin = pluginBase.superclass
        require(basePlugin != null && basePlugin.methods.any { it.name == "beforeUnload" && it.parameterTypes.isEmpty() }) {
            "CloudStream BasePlugin lifecycle API is unavailable."
        }
    }

    fun installed(context: Context): List<InstalledExtension> =
        File(context.filesDir, "cloudstream/extensions").listFiles { f -> f.isFile && f.extension == "cs3" }
            .orEmpty()
            .mapNotNull { file ->
                inspectArchive(file)?.copy(
                    internalName = readInstalledInternalName(file) ?: file.nameWithoutExtension,
                )
            }
            .sortedBy { it.internalName.lowercase() }

    @Synchronized
    fun unload(internalName: String): Result {
        val safeName = internalName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val extension = loaded[safeName]
            ?: return Result.Failure("Extension was not loaded.")
        val pluginPath = extension.installed.file.absolutePath
        val unloadError = if (extension.beforeUnloadCompleted) {
            null
        } else {
            runCatching {
                extension.pluginInstance.javaClass.methods
                    .firstOrNull { it.name == "beforeUnload" && it.parameterTypes.isEmpty() }
                    ?.invoke(extension.pluginInstance)
            }.exceptionOrNull().also { error ->
                if (error == null) extension.beforeUnloadCompleted = true
            }
        }

        // Always remove registry entries, even when an extension's cleanup hook throws.
        // If registry cleanup fails after beforeUnload() succeeds, remember that fact so
        // a retry does not invoke a potentially non-idempotent extension hook twice.
        val registryError = runCatching { unregisterPluginRegistrations(pluginPath) }.exceptionOrNull()

        val error = unloadError ?: registryError
        return if (error == null) {
            // Retain the loaded entry on cleanup failure so callers cannot replace or
            // delete a package while the old class loader may still be active.
            loaded.remove(safeName, extension)
            Result.Success(extension.installed, loaded = false)
        } else {
            Result.Failure("CloudStream plugin unload failed: ${error.cause?.message ?: error.message}", error)
        }
    }

    private fun unregisterPluginRegistrations(pluginPath: String) {
        // A failure in one registry must not prevent cleanup of the others. Keep
        // attempting every independent registry so a retry only has to finish the
        // part that actually failed.
        val cleanupErrors = mutableListOf<Throwable>()

        APIHolder.apis
            .filter { it.sourcePlugin == pluginPath }
            .forEach { api ->
                runCatching { removePluginMapping(api) }
                    .exceptionOrNull()
                    ?.let(cleanupErrors::add)
            }

        runCatching {
            APIHolder.allProviders.withLock {
                APIHolder.allProviders.removeAll { it.sourcePlugin == pluginPath }
            }
        }.exceptionOrNull()?.let(cleanupErrors::add)

        runCatching {
            extractorApis.withLock {
                extractorApis.removeAll { it.sourcePlugin == pluginPath }
            }
        }.exceptionOrNull()?.let(cleanupErrors::add)

        runCatching { unregisterVideoClickActions(pluginPath) }
            .exceptionOrNull()
            ?.let(cleanupErrors::add)

        runCatching { PluginManager.unregister(pluginPath) }
            .exceptionOrNull()
            ?.let(cleanupErrors::add)

        if (cleanupErrors.isNotEmpty()) {
            throw IllegalStateException(
                "CloudStream registration cleanup failed in ${cleanupErrors.size} registry operation(s).",
                cleanupErrors.first(),
            )
        }
    }
    /** CloudStream stores click actions in its Android app module, so resolve this registry optionally. */
    private fun unregisterVideoClickActions(pluginPath: String) {
        val holder = runCatching {
            Class.forName("com.lagradost.cloudstream3.actions.VideoClickActionHolder")
        }.getOrNull() ?: return
        val instance = holder.getField("INSTANCE").get(null)
        val actions = holder.getMethod("getAllVideoClickActions").invoke(instance) as? MutableCollection<*>
            ?: return
        @Suppress("UNCHECKED_CAST")
        val mutableActions = actions as MutableCollection<Any>
        synchronized(mutableActions) {
            mutableActions.removeAll { action ->
                runCatching {
                    action.javaClass.methods.firstOrNull { it.name == "getSourcePlugin" }
                        ?.invoke(action) == pluginPath
                }.getOrDefault(false)
            }
        }
    }

    @Synchronized
    fun remove(context: Context, internalName: String): Boolean {
        val safeName = internalName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        // Never delete the package while its class loader may still be active.
        // If cleanup reports a failure, keep the installed file available for retry.
        if (loaded.containsKey(safeName)) {
            when (unload(internalName)) {
                is Result.Success -> Unit
                is Result.Failure -> return false
            }
        }
        val root = File(context.filesDir, "cloudstream/extensions")
        val extensionDeleted = File(root, "$safeName.cs3").let { !it.exists() || it.delete() }
        val metadataDeleted = File(root, "$safeName.json").let { !it.exists() || it.delete() }
        return extensionDeleted && metadataDeleted
    }

    private fun readInstalledInternalName(file: File): String? = runCatching {
        val metadata = File(file.parentFile, "${file.nameWithoutExtension}.json")
        JSONObject(metadata.readText()).optString("internalName").takeIf(String::isNotBlank)
    }.getOrNull()
    private fun inspectArchive(bytes: ByteArray): InstalledExtension? {
        val temp = File.createTempFile("nuvio-cs3-", ".zip")
        return try {
            temp.writeBytes(bytes)
            inspectArchive(temp)
        } finally {
            temp.delete()
        }
    }

    private fun inspectArchive(file: File): InstalledExtension? = runCatching {
        ZipFile(file).use { zip ->
            val entry = zip.getEntry(MANIFEST_ENTRY) ?: return null
            require(entry.size in 1..MAX_MANIFEST_BYTES.toLong()) { "Manifest too large" }
            val text = zip.getInputStream(entry).bufferedReader().use { it.readText() }
            require(text.toByteArray().size <= MAX_MANIFEST_BYTES) { "Manifest too large" }
            val json = JSONObject(text)
            val displayName = json.optString("name").takeIf(String::isNotBlank)
                ?: return null
            val pluginClass = json.optString("pluginClassName").takeIf(String::isNotBlank)
                ?: return null
            InstalledExtension(
                // CloudStream manifest.name is a display name, not the repository internalName.
                // The installed filename is keyed by the repository internalName.
                internalName = file.nameWithoutExtension,
                pluginClassName = pluginClass,
                version = json.optInt("version", 0),
                file = file,
                requiresResources = json.optBoolean("requiresResources", false),
            )
        }
    }.getOrNull()
}


/** CloudStream plugins expect the host package identity used by their upstream app runtime. */
private class CloudStreamIdentityContext(base: Context) : ContextWrapper(base) {
    override fun getPackageName(): String = CLOUDSTREAM_PACKAGE_NAME
    override fun getApplicationContext(): Context = this

    private companion object {
        const val CLOUDSTREAM_PACKAGE_NAME = "com.lagradost.cloudstream3"
    }
}
