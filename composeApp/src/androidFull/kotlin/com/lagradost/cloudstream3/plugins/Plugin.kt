/*
 * Minimal Android host API shim for CloudStream's Android Plugin entry point.
 *
 * Upstream CloudStream defines this class in its :app module; Nuvio currently
 * depends on the upstream :library module only. This shim deliberately exposes
 * only the Android lifecycle surface and does not fake app-only APIs.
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
