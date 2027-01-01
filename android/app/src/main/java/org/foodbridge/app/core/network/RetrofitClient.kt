package org.foodbridge.app.core.network

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import org.foodbridge.app.core.session.SessionManager
import org.foodbridge.app.core.session.UserSession
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object RetrofitClient {

    @Volatile
    private var _sessionManager: SessionManager = SessionManager()

    private val _sessionExpiredEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val sessionExpiredEvents: SharedFlow<Unit> = _sessionExpiredEvents.asSharedFlow()

    val sessionManager: SessionManager
        get() = _sessionManager

    fun init(manager: SessionManager) {
        _sessionManager = manager
        _apiService = null
    }

    var baseUrl: String
        get() = _sessionManager.getBaseUrl()
        set(value) {
            val normalized = SessionManager.normalizeBaseUrl(value)
            if (_sessionManager.getBaseUrl() != normalized) {
                _sessionManager.setBaseUrl(normalized)
                _apiService = null // Invalidate cached instance
            }
        }

    var authToken: String?
        get() = _sessionManager.currentSession?.accessToken
        set(value) {
            val current = _sessionManager.currentSession
            if (value.isNullOrBlank()) {
                _sessionManager.clearSession()
            } else if (current != null) {
                _sessionManager.saveSession(current.copy(accessToken = value))
            } else {
                _sessionManager.saveSession(
                    UserSession(
                        accessToken = value,
                        userId = "",
                        fullName = "",
                        role = "DONOR"
                    )
                )
            }
        }

    var userRole: String
        get() = _sessionManager.currentSession?.role ?: "DONOR"
        set(value) {
            val current = _sessionManager.currentSession ?: UserSession(
                accessToken = "",
                userId = "",
                fullName = "",
                role = value
            )
            _sessionManager.saveSession(current.copy(role = value))
        }

    var currentUserName: String
        get() = _sessionManager.currentSession?.fullName.orEmpty()
        set(value) {
            val current = _sessionManager.currentSession ?: return
            _sessionManager.saveSession(current.copy(fullName = value))
        }

    var currentOrgName: String
        get() = _sessionManager.currentSession?.organizationName.orEmpty()
        set(value) {
            val current = _sessionManager.currentSession ?: return
            _sessionManager.saveSession(current.copy(organizationName = value))
        }

    var currentUserId: String
        get() = _sessionManager.currentSession?.userId.orEmpty()
        set(value) {
            val current = _sessionManager.currentSession ?: return
            _sessionManager.saveSession(current.copy(userId = value))
        }

    var currentOrgId: String
        get() = _sessionManager.currentSession?.organizationId.orEmpty()
        set(value) {
            val current = _sessionManager.currentSession ?: return
            _sessionManager.saveSession(current.copy(organizationId = value))
        }

    private val authInterceptor = Interceptor { chain ->
        val originalRequest = chain.request()
        val requestBuilder = originalRequest.newBuilder()
        val token = _sessionManager.currentSession?.accessToken
        if (!token.isNullOrBlank()) {
            requestBuilder.addHeader("Authorization", "Bearer $token")
        }
        val isMultipart = originalRequest.body?.contentType()?.type.equals("multipart", ignoreCase = true)
        if (!isMultipart && originalRequest.header("Content-Type") == null) {
            requestBuilder.addHeader("Content-Type", "application/json")
        }
        requestBuilder.addHeader("Accept", "application/json")
        chain.proceed(requestBuilder.build())
    }

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BASIC
    }

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .addInterceptor(loggingInterceptor)
            // Long timeouts tolerate a cold start of the free hosted backend.
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    fun resolveMediaUrl(photoUrl: String): String {
        val trimmed = photoUrl.trim()
        if (trimmed.isEmpty()) return trimmed
        if (
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("content://", ignoreCase = true) ||
            trimmed.startsWith("file://", ignoreCase = true) ||
            trimmed.startsWith("/storage/", ignoreCase = true) ||
            trimmed.startsWith("/data/", ignoreCase = true) ||
            trimmed.startsWith("/sdcard/", ignoreCase = true)
        ) {
            return trimmed
        }
        val normalizedBase = baseUrl.trimEnd('/')
        val normalizedPath = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
        return "$normalizedBase$normalizedPath"
    }

    @Volatile
    private var _apiService: FoodBridgeApiService? = null

    val apiService: FoodBridgeApiService
        get() {
            return _apiService ?: synchronized(this) {
                _apiService ?: Retrofit.Builder()
                    .baseUrl(baseUrl)
                    .client(okHttpClient)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build()
                    .create(FoodBridgeApiService::class.java).also {
                        _apiService = it
                    }
            }
        }

    suspend fun <T> execute(
        handleUnauthorized: Boolean = true,
        call: suspend (FoodBridgeApiService) -> Response<T>
    ): ApiResult<T> {
        return safeApiCall(
            onUnauthorized = if (handleUnauthorized) {
                {
                    if (_sessionManager.isAuthenticated && _sessionManager.currentSession?.isDemoOffline == false) {
                        _sessionManager.clearSession()
                        _sessionExpiredEvents.tryEmit(Unit)
                    }
                }
            } else null
        ) {
            call(apiService)
        }
    }

    suspend fun checkBackendConnection(): Boolean {
        return try {
            val response = apiService.getProfile()
            // Even a 401 or 200 means backend is reachable
            response.isSuccessful || response.code() in 400..499
        } catch (e: Exception) {
            false
        }
    }
}
