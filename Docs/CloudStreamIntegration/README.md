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
