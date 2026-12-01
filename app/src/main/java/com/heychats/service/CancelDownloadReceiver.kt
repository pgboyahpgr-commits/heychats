package com.heychats.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.heychats.data.DownloadBus

/** Handles the "Cancel" action on the download notification. */
class CancelDownloadReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        DownloadBus.onCancelAll?.invoke()
    }
}
