/*
 * Minimal Android host API shim for CloudStream's Android Plugin entry point.
 *
 * Upstream CloudStream defines this class in its :app module; Nuvio currently
 * depends on the upstream :library module only. Keep this ABI-compatible subset
 * isolated to androidFull. App-only APIs (custom video click actions/settings UI)
 * are intentionally not emulated here.
 */
package com.lagradost.cloudstream3.plugins

import android.content.Context
import android.content.res.Resources

abstract class Plugin : BasePlugin() {
    @Throws(Throwable::class)
    open fun load(context: Context) {
        load()
    }

    var resources: Resources? = null

    var openSettings: ((context: Context) -> Unit)? = null
}
