package com.heychats.data

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Shared download state used by both the ViewModel and the foreground service, so the notification
 * and the in-app progress bars always agree.
 */
object DownloadBus {

    val active = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())

    /** Set by the ViewModel so the notification can offer "Cancel all". */
    var onCancelAll: (() -> Unit)? = null

    fun publish(key: String, progress: DownloadProgress) {
        active.value = active.value + (key to progress)
    }

    fun clear(key: String) {
        active.value = active.value - key
    }

    fun clearAll() {
        active.value = emptyMap()
    }

    val isIdle: Boolean get() = active.value.isEmpty()
}
