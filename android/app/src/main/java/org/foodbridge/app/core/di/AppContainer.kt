package org.foodbridge.app.core.di

import android.content.Context
import android.os.Build
import androidx.room.Room
import org.foodbridge.app.core.database.CachedDonationDao
import org.foodbridge.app.core.database.CachedTaskDao
import org.foodbridge.app.core.database.FoodBridgeDatabase
import org.foodbridge.app.core.network.FoodBridgeApiService
import org.foodbridge.app.core.network.RetrofitClient
import org.foodbridge.app.core.session.SessionManager
import org.foodbridge.app.core.session.SharedPreferencesSessionStore
import org.foodbridge.app.data.repository.FoodBridgeRepository

class AppContainer(context: Context) {
    private val appContext: Context = context.applicationContext
    private val sessionStore = SharedPreferencesSessionStore(appContext)

    val sessionManager: SessionManager = SessionManager(
        store = sessionStore
    ).also { manager ->
        // On a physical device with no explicitly configured URL yet, prefer 127.0.0.1:8000 (adb reverse) over 10.0.2.2
        if (sessionStore.getString("api_base_url") == null && !isProbablyEmulator()) {
            manager.setBaseUrl("http://127.0.0.1:8000/")
        }
    }

    val database: FoodBridgeDatabase by lazy {
        Room.databaseBuilder(
            appContext,
            FoodBridgeDatabase::class.java,
            "foodbridge_cache.db"
        )
            .fallbackToDestructiveMigration()
            .build()
    }

    val cachedDonationDao: CachedDonationDao by lazy {
        database.cachedDonationDao()
    }

    val cachedTaskDao: CachedTaskDao by lazy {
        database.cachedTaskDao()
    }

    init {
        RetrofitClient.init(sessionManager)
        FoodBridgeRepository.attachAppContext(appContext)
        FoodBridgeRepository.attachCacheDaos(cachedDonationDao, cachedTaskDao)
    }

    val apiService: FoodBridgeApiService
        get() = RetrofitClient.apiService

    private fun isProbablyEmulator(): Boolean {
        val fp = Build.FINGERPRINT.orEmpty().lowercase()
        val model = Build.MODEL.orEmpty().lowercase()
        val hw = Build.HARDWARE.orEmpty().lowercase()
        val prod = Build.PRODUCT.orEmpty().lowercase()
        return fp.startsWith("generic") ||
            fp.startsWith("unknown") ||
            model.contains("emulator") ||
            model.contains("android sdk built for") ||
            hw.contains("goldfish") ||
            hw.contains("ranchu") ||
            prod.contains("sdk")
    }
}
