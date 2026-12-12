package com.lagradost.cloudstream3.actions

import java.util.concurrent.CopyOnWriteArrayList

/**
 * Minimal host-side registry ABI for CloudStream Android extensions.
 * Nuvio currently records extension actions for lifecycle cleanup; it does not
 * execute CloudStream's app-specific action UI until the player bridge supports it.
 */
open class VideoClickAction {
    var sourcePlugin: String? = null
}

object VideoClickActionHolder {
    val allVideoClickActions: MutableList<VideoClickAction> = CopyOnWriteArrayList()
}
