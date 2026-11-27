package org.foodbridge.app

import android.app.Application
import org.foodbridge.app.core.di.AppContainer
import org.osmdroid.config.Configuration
import java.io.File

class FoodBridgeApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        Configuration.getInstance().apply {
            userAgentValue = packageName
            osmdroidBasePath = File(cacheDir, "osmdroid")
            osmdroidTileCache = File(cacheDir, "osmdroid/tiles")
        }
        container = AppContainer(this)
    }

    companion object {
        @Volatile
        var instance: FoodBridgeApp? = null
            private set
    }
}
