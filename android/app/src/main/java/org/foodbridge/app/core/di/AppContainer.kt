package org.foodbridge.app.core.di

import android.content.Context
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
    )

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

}
