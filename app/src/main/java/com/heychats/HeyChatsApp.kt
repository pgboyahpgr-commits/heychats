package com.heychats

import android.app.Application
import com.heychats.data.AppStore

class HeyChatsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppStore.init(this)
    }
}
