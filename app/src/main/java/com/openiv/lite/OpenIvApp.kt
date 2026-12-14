package com.openiv.lite

import android.app.Application
import com.openiv.lite.crypto.KeyStoreManager

class OpenIvApp : Application() {
    lateinit var keyStore: KeyStoreManager
        private set

    override fun onCreate() {
        super.onCreate()
        keyStore = KeyStoreManager(this)
        keyStore.loadFromDisk()
    }
}
