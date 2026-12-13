# CloudStream integration spike

## Product target

Nuvio Enhanced+ keeps the existing Nuvio branding, launcher artwork, catalogues, library, and player. CloudStream support is intended to be an in-app provider system, not a link to or launch of the standalone CloudStream app.

## Findings from the current source trees

- Nuvio already has a Stremio-style addon subsystem under `composeApp/src/commonMain/kotlin/com/nuvio/app/features/addons`. Its manifest, storage, networking, and UI are designed around remote JSON manifests and HTTP resources.
- Nuvio is Kotlin Multiplatform. The Android app is a separate target and the existing player is owned by Nuvio.
- CloudStream's current repository is a multi-module Android/JVM project (`:app`, `:shared`, `:library`, `:docs`, `:desktopApp`). Its provider extensions are downloaded as `.cs3` packages and loaded by Android's `PathClassLoader` through CloudStream's Android `PluginManager`.
- CloudStream's plugin manager depends on Android `Context`, app-level storage/preferences, provider registries, and CloudStream application lifecycle. It is not a standalone Kotlin Multiplatform library that can safely be added as a single Maven dependency.
- CloudStream has its own playback/UI stack. Nuvio should keep ownership of playback; a provider adapter must translate resolved CloudStream results into Nuvio's playback request model.

## Integration architecture

1. **Android runtime boundary:** isolate CloudStream's JVM/Android extension loader behind an Android-only interface. Do not import Android classes into Nuvio's common source sets.
2. **Repository and package manager:** implement add/remove/refresh repository, repository catalogue parsing, extension download, SHA-256 verification, version checks, enable/disable, and safe unload. Keep extension files in app-private storage; do not use broad external-storage paths.
3. **Provider bridge:** expose provider search and load operations through a narrow interface and map CloudStream provider results to Nuvio media/search models.
4. **Player bridge:** map a selected resolved URL, request headers, referer, quality label, and subtitles into Nuvio's existing playback pipeline. Never bypass DRM or provider access controls.
5. **Nuvio UI:** add a CloudStream section for repositories and installed extensions while retaining the current Nuvio Addons feature as a separate system.
6. **Verification:** build the Android Full debug variant, test repository parsing and package hash validation, install/uninstall an extension, search a title, resolve a stream, and hand it to the Nuvio player.

## Compatibility and security gates

- Pin a specific CloudStream source revision and record its licence/notices before importing source.
- Audit Gradle, Kotlin, Android Gradle Plugin, Compose, and Media3 version conflicts before including any CloudStream modules.
- Do not load arbitrary extension code without clear user consent. Treat provider packages and repository metadata as untrusted input.
- Preserve Nuvio's existing app ID and launcher assets unless a separate package identity is deliberately introduced.
- Support only provider extensions and streams the user is authorized to access. The integration does not provide DRM circumvention or copyrighted media.

## Current milestone

- [x] Create an isolated `feature/cloudstream-integration` branch from `enhanced`.
- [x] Change the Android launcher label to **Nuvio Enhanced+** without changing icon resources.
- [x] Inspect Nuvio's existing addon subsystem and CloudStream's extension loading model.
- [ ] Pin and import a compatible CloudStream runtime revision.
- [ ] Implement the Android runtime boundary and repository manager.
- [ ] Implement provider-to-Nuvio search and playback adapters.
- [ ] Add in-app repository/extension management UI and automated tests.
- [ ] Produce and test an installable APK.

This document is a technical spike, not a claim that CloudStream providers are already working in Nuvio Enhanced+.


## Source-level API audit (2026-12-13)

CloudStream source was inspected at upstream `recloudstream/cloudstream` master revision:

- Revision inspected: `4e4ab0848b455853c198e533392cbc7e491de469`.
- Android extension entry point: `com.lagradost.cloudstream3.plugins.Plugin`, which extends `BasePlugin` and receives Android `Context` in `load(context)`.
- Shared plugin registration API: `BasePlugin.registerMainAPI(MainAPI)` and `BasePlugin.registerExtractorAPI(ExtractorApi)`. These register into global CloudStream registries (`APIHolder.allProviders`, plugin mappings, and extractor registry).
- Android loader: `PluginManager` uses `dalvik.system.PathClassLoader`, reads `manifest.json` from the package, instantiates the declared plugin class, and maintains CloudStream-owned plugin/class-loader state.
- The primary low-level `loadPlugin(context, file, data)` function is `internal`, not a clean public library API. The higher-level manager also relies on CloudStream app globals, preferences, repository data types, activity/UI helpers, and lifecycle callbacks.

### Consequence for Nuvio

A thin dependency on CloudStream's `:library` module is insufficient: provider registration and extension loading live in CloudStream's Android app layer. A safe integration therefore needs a deliberately extracted/forked Android runtime module (or a controlled source inclusion that keeps the loader and its required app services together). Simply copying `PluginManager.kt` into Nuvio would be incomplete and unsafe because its dependencies and global registries must be migrated as a coherent unit.

### Nuvio playback mapping already available

Nuvio's `StreamItem` already supports direct media URLs, source labels, addon identity, subtitles (including request headers), and proxy/request headers through `StreamBehaviorHints`. This is a suitable target for a CloudStream provider adapter once the provider API returns a resolved stream. Keep the conversion at the Android boundary and pass the resulting `StreamItem` through the existing Nuvio stream/player pipeline; do not introduce a second player.

### Next implementation gate

Before adding runtime source files, compare the pinned CloudStream revision's Gradle plugin/Kotlin/AGP versions and required Android app dependencies against Nuvio's version catalog. Then extract only the minimum runtime services with their license headers and tests. Do not mark the runtime milestone complete until a real `.cs3` package can be installed, loaded, queried, unloaded, and its resolved stream played by Nuvio.


## Build-tool compatibility check

The pinned CloudStream revision and current Nuvio branch are not version-aligned:

| Component | Nuvio branch | CloudStream revision |
|---|---:|---:|
| Gradle wrapper | 9.8.2 | 9.4.1 |
| Android Gradle Plugin | 9.4.0 | 9.1.1 |
| Kotlin | 2.4.10 | 2.4.0 |
| Media3 | 1.8.0 | 1.9.3 |
| compileSdk | 37 | 37 |

These differences are a concrete blocker to importing CloudStream's complete `:app` module directly. Do not replace Nuvio's toolchain with CloudStream's versions just to make a wholesale import work. The preferred next step is to extract a minimal Android runtime module against Nuvio's toolchain, then adapt CloudStream loader/provider code behind that module. Each upstream dependency brought into the extracted runtime must be checked for binary/API compatibility and licence obligations.

The inspected upstream revision is recorded for reproducibility, but it is not yet declared compatible with Nuvio and has not been imported or built here.

## Android extension entry-point correction

Further source inspection confirmed that Android `.cs3` packages declare a class extending `com.lagradost.cloudstream3.plugins.Plugin`, not merely the shared `BasePlugin`. The Android class overrides `load(Context)` and delegates to the shared no-argument `load()` only when appropriate. Calling `BasePlugin.load()` directly skips the Android extension initialization hook.

The loader now:
- Resolves the Android `Plugin` entry-point class by name at runtime (rather than adding a compile-time import from CloudStream's app module).
- Requires the extension class to extend that Android entry point.
- Invokes `load(Context)` with Nuvio's application context.
- Serializes load/unload lifecycle operations and avoids loading an already-loaded extension twice.
- Removes provider/extractor registry entries even if an extension's `beforeUnload()` hook throws.

**Important unresolved host blocker:** the pinned dependency currently added to Nuvio is CloudStream's `:library`, while `Plugin` and `PluginManager` live in CloudStream's Android `:app` module. Therefore the runtime entry-point class is not yet guaranteed to be packaged. The loader will report a clear failure if it is absent; this change does not pretend that a working Android host runtime has been completed. The next engineering task is to extract a minimal, licence-compliant Android plugin host from the pinned CloudStream revision, including required app services, without importing CloudStream's entire app/toolchain.
## Minimal Android Plugin API host shim

Nuvio now includes a small Android-only compatibility shim at `composeApp/src/androidFull/kotlin/com/lagradost/cloudstream3/plugins/Plugin.kt`. It supplies the upstream Android `Plugin` entry point (`load(Context)`) and its `resources` / `openSettings` properties on top of the pinned library's `BasePlugin`. This allows extensions that use the standard provider registration APIs to resolve the Android plugin superclass without linking CloudStream's full application module.

This is intentionally a **limited host API**, not a claim of full CloudStream app compatibility. App-only extension features such as `registerVideoClickAction`, CloudStream UI/settings integration, and app-global services are not yet supplied. The loader also now attaches extension resources when `requiresResources` is set and cleans up the optional app click-action registry reflectively if that registry exists in the host.

The Android runtime and its shim are scoped to `androidFull` rather than shared `androidMain`, because the CloudStream library dependency is intentionally added only to the Full distribution. This prevents the regular Play Store distribution from acquiring CloudStream compile-time dependencies.


### Additional host hardening (latest)

- The loader validates the Android `Plugin.load(Context)` and `BasePlugin` provider registration/lifecycle surface before executing extension code.
- A failed extension load now unregisters any providers/extractors partially registered before the exception.
- Installed `.cs3` code is marked read-only before it is passed to `DexClassLoader`, following Android 14+ dynamic-code-loading requirements.
- A minimal `VideoClickAction` / `VideoClickActionHolder` ABI is supplied so extensions can register actions and the runtime can remove them on unload. Nuvio currently records these actions only; execution in the Nuvio player remains out of scope until the action UI/player bridge is implemented.

These measures improve the host API for standard provider extensions, but they do not establish compatibility with every CloudStream extension. A real Gradle build and real `.cs3` smoke test are still required.


### Extension replacement safety correction

The Android installer now handles filesystems where `renameTo()` cannot replace an existing read-only `.cs3` package: it explicitly restores owner write permission on the prior package before the fallback copy, verifies temporary-file cleanup, and marks the replacement read-only again before it can be loaded. This is an installer hardening change only; it does not change the compatibility or verification status above.

### Custom video action compatibility boundary

The `VideoClickAction` shim is intentionally only a registration/ownership placeholder. It is not the upstream abstract action hierarchy: Nuvio does not yet provide CloudStream's app-only `ResultEpisode`, `LinkLoadingResult`, activity helpers, or action dispatcher. Extensions whose initialization depends on those app-only action APIs are not considered supported, even if they can register a placeholder action. Nuvio must not present those actions as executable until the complete compatible action contract and player/UI dispatch path are implemented.


### Corrected app-only action shim decision

A source-level ABI review found that CloudStream's upstream `VideoClickAction` is an abstract app-layer API with abstract `name`, `shouldShow`, and suspend `runAction` members, plus player/UI types that are not part of Nuvio's current host surface. The earlier placeholder class did not implement that contract and could falsely imply extension compatibility. It has therefore been removed, along with `Plugin.registerVideoClickAction` from the shim. The supported target for this milestone is now explicitly **provider-only extensions** using `registerMainAPI` / `registerExtractorAPI`; extensions requiring CloudStream app-only custom actions or settings UI are unsupported until those real host services are ported. Host API tests now assert this boundary rather than testing a fake action registry.


### Full Android provider manager facade

`CloudStreamManager` now provides a single Full-Android orchestration API for repository loading, verified `.cs3` download, install-and-load, installed-package listing, explicit load/unload/remove, provider discovery, provider search, and extraction into Nuvio `StreamItem` objects. The facade delegates to the existing bounded HTTPS downloader, archive installer, lifecycle-aware runtime, provider bridge, and stream adapter; it does not bypass those checks. A package that installs successfully but fails to load remains installed and returns an explicit partial-success error so the user can retry or remove it. This is a callable integration layer, not yet a finished settings screen or proof of successful playback. Build and real extension smoke tests remain required.


### Settings UI wiring (initial management surface)

The Full distribution's existing Plugins settings page now includes a CloudStream 3 section. On Android Full it supports entering an HTTPS repository manifest URL, listing repository extensions, installing and loading a selected `.cs3`, listing installed packages, explicit load/unload/remove actions, and viewing loaded provider names/languages/types. The shared Full settings page calls a platform expect/actual composable: Android Full provides the manager UI, while iOS Full intentionally renders no CloudStream UI because `.cs3` execution is Android-only. This is an initial management surface; provider search currently reports result counts and does not yet present selectable results or launch playback. No build or playback verification is claimed.


### Search and extraction UI update

The Android Full management section now renders native CloudStream search hits (provider, result title and result URL). A selected hit can be passed to the existing provider bridge `loadLinks` path; extracted links are adapted to Nuvio `StreamItem` values and displayed with quality/language/subtitle metadata and a copy-URL action. Provider snapshots refresh when the section opens. This completes visible search-result selection and extraction inspection, but the settings section does not yet navigate to `PlayerRoute`; direct Nuvio player launch remains a separate integration task. No APK build or playback test has been verified.


### Nuvio player handoff update

Extracted CloudStream `StreamItem` entries now expose a **Play in Nuvio** action. The callback is propagated from the Android Full settings surface through the existing Plugins settings page to `MainAppContent`, which creates a standard `PlayerLaunch` carrying the direct URL, request headers, external subtitles, stream type, provider identity, and stream model, then navigates to the existing `PlayerRoute`. This reuses Nuvio's player rather than adding a second playback engine. The current handoff is direct-stream only; DRM-bearing CloudStream links remain filtered, and no successful runtime playback/build has yet been verified.


The player callback is now wired end-to-end: the Android Full CloudStream section emits the selected `StreamItem`; the Full settings platform implementation passes it through `PluginsSettingsScreen`; and `MainAppContent` builds a `PlayerLaunch` and navigates to `PlayerRoute`. Store/App Store platform implementations keep the callback contract but do not expose CloudStream execution. This source wiring is committed, but compilation and device playback remain unverified.


### Coroutine safety follow-up

The Android Full settings UI now performs provider-registry refreshes after unload/remove actions inside the existing Compose coroutine scope. This avoids invoking the suspend provider snapshot API from synchronous click callbacks. The code is committed, but a successful Gradle compile is still required to validate the integration as a whole.
