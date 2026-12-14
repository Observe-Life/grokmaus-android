package com.grokmaus.android

import android.app.Application
import com.grokmaus.android.data.LocalStore
import com.grokmaus.android.data.MausApiClient
import com.grokmaus.android.data.MausRepository
import com.grokmaus.android.notify.MausNotifier
import com.grokmaus.android.voice.MausVoiceManager

class MausApplication : Application() {

    lateinit var store: LocalStore
        private set

    lateinit var apiClient: MausApiClient
        private set

    lateinit var notifier: MausNotifier
        private set

    lateinit var voiceManager: MausVoiceManager
        private set

    lateinit var repository: MausRepository
        private set

    override fun onCreate() {
        super.onCreate()
        store = LocalStore(this)
        apiClient = MausApiClient()
        notifier = MausNotifier(this)
        voiceManager = MausVoiceManager(this, apiClient)
        repository = MausRepository(this, store, apiClient, notifier, voiceManager)
    }
}
