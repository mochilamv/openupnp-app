package com.openupnp.app

import android.app.Application
import com.openupnp.app.data.NetworkInfoProvider
import com.openupnp.app.data.SafMediaIndexer
import com.openupnp.app.data.SettingsRepository
import com.openupnp.app.service.DlnaServerController

class DlnaApplication : Application() {
    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var networkInfoProvider: NetworkInfoProvider
        private set

    lateinit var mediaIndexer: SafMediaIndexer
        private set

    lateinit var serverController: DlnaServerController
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
        networkInfoProvider = NetworkInfoProvider(this)
        mediaIndexer = SafMediaIndexer(this)
        serverController = DlnaServerController(
            context = this,
            settingsRepository = settingsRepository,
            networkInfoProvider = networkInfoProvider,
            mediaIndexer = mediaIndexer,
        )
    }
}
