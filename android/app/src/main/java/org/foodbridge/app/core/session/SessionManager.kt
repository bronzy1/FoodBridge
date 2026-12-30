package org.foodbridge.app.core.session

import android.content.Context
import org.foodbridge.app.BuildConfig
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UserSession(
    val accessToken: String,
    val userId: String,
    val fullName: String,
    val role: String,
    val donorCategory: String? = null,
    val organizationId: String? = null,
    val organizationName: String? = null,
    val verificationStatus: String? = null,
    val isDemoOffline: Boolean = false,
    val individualRecipientProfileId: String? = null,
    val approximateArea: String? = null,
    val consentAccepted: Boolean = false,
    val isSimulated: Boolean = isDemoOffline
)

interface SessionStore {
    fun getString(key: String, default: String? = null): String?
    fun putString(key: String, value: String?)
    fun getBoolean(key: String, default: Boolean = false): Boolean
    fun putBoolean(key: String, value: Boolean)
    fun removeKeys(keys: List<String>)
}

class SharedPreferencesSessionStore(context: Context) : SessionStore {
    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences("foodbridge_session_prefs", Context.MODE_PRIVATE)

    override fun getString(key: String, default: String?): String? =
        prefs.getString(key, default)

    override fun putString(key: String, value: String?) {
        prefs.edit().apply {
            if (value == null) remove(key) else putString(key, value)
        }.apply()
    }

    override fun getBoolean(key: String, default: Boolean): Boolean =
        prefs.getBoolean(key, default)

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    override fun removeKeys(keys: List<String>) {
        prefs.edit().apply {
            keys.forEach { remove(it) }
        }.apply()
    }
}

class InMemorySessionStore : SessionStore {
    private val map = mutableMapOf<String, Any?>()

    override fun getString(key: String, default: String?): String? =
        (map[key] as? String) ?: default

    override fun putString(key: String, value: String?) {
        if (value == null) map.remove(key) else map[key] = value
    }

    override fun getBoolean(key: String, default: Boolean): Boolean =
        (map[key] as? Boolean) ?: default

    override fun putBoolean(key: String, value: Boolean) {
        map[key] = value
    }

    override fun removeKeys(keys: List<String>) {
        keys.forEach { map.remove(it) }
    }
}

class SessionManager(
    private val store: SessionStore = InMemorySessionStore()
) {
    private val _session = MutableStateFlow(loadSession())
    val session: StateFlow<UserSession?> = _session.asStateFlow()

    private val _baseUrl = MutableStateFlow(
        normalizeBaseUrl(store.getString(KEY_BASE_URL) ?: DEFAULT_BASE_URL)
    )
    val baseUrl: StateFlow<String> = _baseUrl.asStateFlow()

    private val _themeMode = MutableStateFlow(
        store.getString(KEY_THEME_MODE) ?: THEME_SYSTEM
    )
    val themeMode: StateFlow<String> = _themeMode.asStateFlow()

    private val _reducedMotionEnabled = MutableStateFlow(
        store.getBoolean(KEY_REDUCED_MOTION, false)
    )
    val reducedMotionEnabled: StateFlow<Boolean> = _reducedMotionEnabled.asStateFlow()

    val currentSession: UserSession?
        get() = _session.value

    val isAuthenticated: Boolean
        get() = !_session.value?.accessToken.isNullOrBlank()

    fun saveSession(session: UserSession) {
        store.putString(KEY_TOKEN, session.accessToken)
        store.putString(KEY_USER_ID, session.userId)
        store.putString(KEY_FULL_NAME, session.fullName)
        store.putString(KEY_ROLE, session.role)
        store.putString(KEY_DONOR_CATEGORY, session.donorCategory)
        store.putString(KEY_ORG_ID, session.organizationId)
        store.putString(KEY_ORG_NAME, session.organizationName)
        store.putString(KEY_VERIFICATION_STATUS, session.verificationStatus)
        store.putBoolean(KEY_IS_DEMO, session.isDemoOffline)
        store.putString(KEY_INDIV_RECIP_PROFILE_ID, session.individualRecipientProfileId)
        store.putString(KEY_APPROX_AREA, session.approximateArea)
        store.putBoolean(KEY_CONSENT_ACCEPTED, session.consentAccepted)
        store.putBoolean(KEY_IS_SIMULATED, session.isSimulated)
        _session.value = session
    }

    fun updateOrganization(
        organizationId: String?,
        organizationName: String?,
        verificationStatus: String?
    ) {
        val current = _session.value ?: return
        val updated = current.copy(
            organizationId = organizationId,
            organizationName = organizationName,
            verificationStatus = verificationStatus
        )
        saveSession(updated)
    }

    fun clearSession() {
        store.removeKeys(SESSION_KEYS)
        _session.value = null
    }

    fun setBaseUrl(url: String) {
        val normalized = normalizeBaseUrl(url)
        store.putString(KEY_BASE_URL, normalized)
        _baseUrl.value = normalized
    }

    fun getBaseUrl(): String = _baseUrl.value

    fun setThemeMode(mode: String) {
        val normalized = when (mode.uppercase()) {
            THEME_LIGHT -> THEME_LIGHT
            THEME_DARK -> THEME_DARK
            else -> THEME_SYSTEM
        }
        store.putString(KEY_THEME_MODE, normalized)
        _themeMode.value = normalized
    }

    fun setReducedMotionEnabled(enabled: Boolean) {
        store.putBoolean(KEY_REDUCED_MOTION, enabled)
        _reducedMotionEnabled.value = enabled
    }

    private fun loadSession(): UserSession? {
        val token = store.getString(KEY_TOKEN) ?: return null
        if (token.isBlank()) return null
        return UserSession(
            accessToken = token,
            userId = store.getString(KEY_USER_ID).orEmpty(),
            fullName = store.getString(KEY_FULL_NAME).orEmpty(),
            role = store.getString(KEY_ROLE) ?: "DONOR",
            donorCategory = store.getString(KEY_DONOR_CATEGORY),
            organizationId = store.getString(KEY_ORG_ID),
            organizationName = store.getString(KEY_ORG_NAME),
            verificationStatus = store.getString(KEY_VERIFICATION_STATUS),
            isDemoOffline = store.getBoolean(KEY_IS_DEMO, false),
            individualRecipientProfileId = store.getString(KEY_INDIV_RECIP_PROFILE_ID),
            approximateArea = store.getString(KEY_APPROX_AREA),
            consentAccepted = store.getBoolean(KEY_CONSENT_ACCEPTED, false),
            isSimulated = store.getBoolean(KEY_IS_SIMULATED, store.getBoolean(KEY_IS_DEMO, false))
        )
    }

    companion object {
        val DEFAULT_BASE_URL: String = normalizeBaseUrl(BuildConfig.API_BASE_URL)
        const val THEME_SYSTEM = "SYSTEM"
        const val THEME_LIGHT = "LIGHT"
        const val THEME_DARK = "DARK"

        private const val KEY_TOKEN = "access_token"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_FULL_NAME = "full_name"
        private const val KEY_ROLE = "role"
        private const val KEY_DONOR_CATEGORY = "donor_category"
        private const val KEY_ORG_ID = "organization_id"
        private const val KEY_ORG_NAME = "organization_name"
        private const val KEY_VERIFICATION_STATUS = "verification_status"
        private const val KEY_IS_DEMO = "is_demo_offline"
        private const val KEY_INDIV_RECIP_PROFILE_ID = "individual_recipient_profile_id"
        private const val KEY_APPROX_AREA = "approximate_area"
        private const val KEY_CONSENT_ACCEPTED = "consent_accepted"
        private const val KEY_IS_SIMULATED = "is_simulated"
        private const val KEY_BASE_URL = "api_base_url"
        private const val KEY_THEME_MODE = "ui_theme_mode"
        private const val KEY_REDUCED_MOTION = "ui_reduced_motion"

        private val SESSION_KEYS = listOf(
            KEY_TOKEN,
            KEY_USER_ID,
            KEY_FULL_NAME,
            KEY_ROLE,
            KEY_DONOR_CATEGORY,
            KEY_ORG_ID,
            KEY_ORG_NAME,
            KEY_VERIFICATION_STATUS,
            KEY_IS_DEMO,
            KEY_INDIV_RECIP_PROFILE_ID,
            KEY_APPROX_AREA,
            KEY_CONSENT_ACCEPTED,
            KEY_IS_SIMULATED
        )

        fun normalizeBaseUrl(raw: String): String {
            val trimmed = raw.trim().ifEmpty { DEFAULT_BASE_URL }
            return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
        }
    }
}
