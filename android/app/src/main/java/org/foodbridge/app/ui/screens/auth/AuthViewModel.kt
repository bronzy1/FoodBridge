package org.foodbridge.app.ui.screens.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.foodbridge.app.core.network.ApiResult
import org.foodbridge.app.core.session.UserSession
import org.foodbridge.app.data.models.OrganizationDto
import org.foodbridge.app.data.models.TokenResponseDto
import org.foodbridge.app.data.models.VolunteerProfileDto
import org.foodbridge.app.data.repository.FoodBridgeRepository

interface AuthGateway {
    suspend fun login(phoneOrEmail: String, password: String): ApiResult<TokenResponseDto>
    suspend fun registerUser(
        fullName: String,
        phoneNumber: String,
        email: String?,
        password: String,
        role: String
    ): ApiResult<TokenResponseDto>
    suspend fun restoreAndVerifySession(): ApiResult<UserSession>
    suspend fun registerOrganization(payload: Map<String, Any>): ApiResult<OrganizationDto>
    suspend fun submitVerificationDocument(documentType: String, documentUrl: String): ApiResult<Map<String, Any>>
    suspend fun refreshMyOrganization(): ApiResult<OrganizationDto>
    suspend fun registerVolunteerProfile(
        vehicleType: String,
        maxCapacityKg: Double,
        serviceRadiusKm: Double,
        latitude: Double,
        longitude: Double,
        idDocumentType: String,
        idDocumentUrl: String
    ): ApiResult<VolunteerProfileDto> = ApiResult.HttpError(501, "Not configured")
    suspend fun refreshMyVolunteerProfile(): ApiResult<VolunteerProfileDto> = ApiResult.HttpError(404, "Not registered")
    fun enterDemoOfflineMode(role: String)
    fun logout()
}

object RepositoryAuthGateway : AuthGateway {
    override suspend fun login(phoneOrEmail: String, password: String): ApiResult<TokenResponseDto> =
        FoodBridgeRepository.login(phoneOrEmail, password)

    override suspend fun registerUser(
        fullName: String,
        phoneNumber: String,
        email: String?,
        password: String,
        role: String
    ): ApiResult<TokenResponseDto> =
        FoodBridgeRepository.registerUser(fullName, phoneNumber, email, password, role)

    override suspend fun restoreAndVerifySession(): ApiResult<UserSession> =
        FoodBridgeRepository.restoreAndVerifySession()

    override suspend fun registerOrganization(payload: Map<String, Any>): ApiResult<OrganizationDto> =
        FoodBridgeRepository.registerOrganization(payload)

    override suspend fun submitVerificationDocument(documentType: String, documentUrl: String): ApiResult<Map<String, Any>> =
        FoodBridgeRepository.submitVerificationDocument(documentType, documentUrl)

    override suspend fun refreshMyOrganization(): ApiResult<OrganizationDto> =
        FoodBridgeRepository.refreshMyOrganization()

    override suspend fun registerVolunteerProfile(
        vehicleType: String,
        maxCapacityKg: Double,
        serviceRadiusKm: Double,
        latitude: Double,
        longitude: Double,
        idDocumentType: String,
        idDocumentUrl: String
    ): ApiResult<VolunteerProfileDto> = FoodBridgeRepository.registerVolunteerProfileResult(
        vehicleType = vehicleType,
        maxCapacityKg = maxCapacityKg,
        serviceRadiusKm = serviceRadiusKm,
        latitude = latitude,
        longitude = longitude,
        idDocumentType = idDocumentType,
        idDocumentUrl = idDocumentUrl
    )

    override suspend fun refreshMyVolunteerProfile(): ApiResult<VolunteerProfileDto> =
        FoodBridgeRepository.getMyVolunteerProfileResult()

    override fun enterDemoOfflineMode(role: String) =
        FoodBridgeRepository.enterDemoOfflineMode(role)

    override fun logout() =
        FoodBridgeRepository.logout()
}

sealed class StartupDestination {
    data object Onboarding : StartupDestination()
    data class Authenticated(val role: String) : StartupDestination()
    data class VerificationPending(val role: String) : StartupDestination()
    data class OrgRegistrationNeeded(val role: String) : StartupDestination()
    data object VolunteerRegistrationNeeded : StartupDestination()
}

data class AuthUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null,
    val authenticatedRole: String? = null,
    val donorCategory: String? = null,
    val verificationStatus: String? = null,
    val organizationName: String? = null,
    val needsOrgRegistration: Boolean = false,
    val orgRegistrationCompleted: Boolean = false,
    val isDemoMode: Boolean = false
)

class AuthViewModel(
    private val gateway: AuthGateway = RepositoryAuthGateway
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, successMessage = null) }
    }

    fun resetNavigationFlags() {
        _uiState.update {
            it.copy(
                authenticatedRole = null,
                needsOrgRegistration = false,
                orgRegistrationCompleted = false
            )
        }
    }

    fun login(phoneOrEmail: String, password: String) {
        val trimmedId = phoneOrEmail.trim()
        if (trimmedId.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Please enter your phone number or email.") }
            return
        }
        if (password.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Please enter your password.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, successMessage = null) }
            when (val res = gateway.login(trimmedId, password)) {
                is ApiResult.Success -> {
                    val token = res.data
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            authenticatedRole = token.role.uppercase(),
                            donorCategory = token.donorCategory,
                            verificationStatus = token.verificationStatus,
                            organizationName = token.organizationName,
                            isDemoMode = false
                        )
                    }
                }
                is ApiResult.HttpError -> {
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = res.detail)
                    }
                }
                is ApiResult.NetworkError -> {
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = res.message)
                    }
                }
            }
        }
    }

    fun registerAccount(
        fullName: String,
        phoneNumber: String,
        email: String,
        password: String,
        role: String
    ) {
        val name = fullName.trim()
        val phone = phoneNumber.trim()
        val cleanEmail = email.trim().ifEmpty { null }
        when {
            name.length < 2 -> {
                _uiState.update { it.copy(errorMessage = "Please enter your full name (at least 2 characters).") }
                return
            }
            phone.length < 10 -> {
                _uiState.update { it.copy(errorMessage = "Please enter a valid phone number (e.g. +919847012345).") }
                return
            }
            cleanEmail != null && !cleanEmail.contains("@") -> {
                _uiState.update { it.copy(errorMessage = "Please enter a valid email address.") }
                return
            }
            password.length < 6 -> {
                _uiState.update { it.copy(errorMessage = "Password must be at least 6 characters.") }
                return
            }
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = gateway.registerUser(name, phone, cleanEmail, password, role)) {
                is ApiResult.Success -> {
                    val token = res.data
                    val normalizedRole = token.role.uppercase()
                    val resolvedCategory = token.donorCategory
                        ?: when (role.uppercase()) {
                            "INDIVIDUAL", "BUSINESS", "ORGANIZATION" -> role.uppercase()
                            "DONOR" -> "BUSINESS"
                            else -> null
                        }
                    val isIndividualRecipient = role.equals("INDIVIDUAL_RECIPIENT", ignoreCase = true)
                    val needsOrg = !isIndividualRecipient &&
                        (normalizedRole == "DONOR" || normalizedRole == "RECIPIENT" || normalizedRole == "VOLUNTEER")
                    val resolvedRole = if (isIndividualRecipient) "INDIVIDUAL_RECIPIENT" else normalizedRole
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            authenticatedRole = resolvedRole,
                            donorCategory = resolvedCategory,
                            needsOrgRegistration = needsOrg,
                            isDemoMode = false
                        )
                    }
                }
                is ApiResult.HttpError -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = res.detail) }
                }
                is ApiResult.NetworkError -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
                }
            }
        }
    }

    fun enterDemoMode(role: String) {
        gateway.enterDemoOfflineMode(role)
        _uiState.update {
            it.copy(
                isLoading = false,
                errorMessage = null,
                authenticatedRole = role.uppercase(),
                isDemoMode = true
            )
        }
    }

    suspend fun resolveStartupDestination(): StartupDestination {
        return when (val res = gateway.restoreAndVerifySession()) {
            is ApiResult.Success -> {
                val session = res.data
                val role = session.role.uppercase()
                if (session.isDemoOffline) {
                    StartupDestination.Authenticated(role)
                } else if (role == "VOLUNTEER") {
                    when (val volRes = gateway.refreshMyVolunteerProfile()) {
                        is ApiResult.Success -> {
                            if (volRes.data.verificationStatus == "VERIFIED") {
                                StartupDestination.Authenticated(role)
                            } else {
                                StartupDestination.VerificationPending(role)
                            }
                        }
                        is ApiResult.HttpError -> {
                            if (volRes.code == 404) StartupDestination.VolunteerRegistrationNeeded
                            else StartupDestination.Authenticated(role)
                        }
                        else -> StartupDestination.Authenticated(role)
                    }
                } else if ((role == "DONOR" || role == "RECIPIENT") && session.organizationId.isNullOrBlank()) {
                    StartupDestination.OrgRegistrationNeeded(role)
                } else if ((role == "DONOR" || role == "RECIPIENT") && session.verificationStatus == "PENDING") {
                    StartupDestination.VerificationPending(role)
                } else {
                    StartupDestination.Authenticated(role)
                }
            }
            else -> StartupDestination.Onboarding
        }
    }

    fun registerOrganization(
        role: String,
        orgName: String,
        orgType: String,
        address: String,
        phone: String,
        fssaiOrDarpan: String,
        hasColdStorage: Boolean,
        hasDeepFreeze: Boolean,
        acceptsNonVeg: Boolean,
        donorCategory: String = "BUSINESS",
        latitude: Double = 8.5022,
        longitude: Double = 76.9522
    ) {
        val normalizedRole = role.uppercase()
        if (normalizedRole == "INDIVIDUAL") {
            _uiState.update {
                it.copy(errorMessage = "Individual household accounts donate directly without organization or FSSAI registration.")
            }
            return
        }
        val isDonorOrg = normalizedRole == "DONOR" || normalizedRole == "BUSINESS" || normalizedRole == "ORGANIZATION"
        val resolvedDonorCategory = if (isDonorOrg) {
            if (donorCategory.uppercase() in setOf("BUSINESS", "ORGANIZATION")) donorCategory.uppercase()
            else if (normalizedRole == "ORGANIZATION") "ORGANIZATION"
            else "BUSINESS"
        } else null

        if (orgName.trim().length < 2) {
            _uiState.update { it.copy(errorMessage = "Please enter the official name of your business or organization.") }
            return
        }
        if (address.trim().length < 5) {
            _uiState.update { it.copy(errorMessage = "Please enter a complete physical address.") }
            return
        }
        if (phone.trim().length < 10) {
            _uiState.update { it.copy(errorMessage = "Please enter a valid contact phone number.") }
            return
        }
        val cleanedDigits = fssaiOrDarpan.filter { it.isDigit() }
        if (isDonorOrg) {
            if (cleanedDigits.length != 14) {
                _uiState.update {
                    it.copy(
                        errorMessage = "A valid 14-digit FSSAI Licence / Registration Number is required for Business and Organization food donors."
                    )
                }
                return
            }
        } else if (fssaiOrDarpan.trim().isEmpty()) {
            _uiState.update {
                it.copy(errorMessage = "Please enter your NGO Darpan ID or registration number.")
            }
            return
        }

        val payload = buildMap<String, Any> {
            put("name", orgName.trim())
            put("org_type", orgType)
            put("role_type", if (isDonorOrg) "DONOR" else "RECIPIENT")
            if (resolvedDonorCategory != null) {
                put("donor_category", resolvedDonorCategory)
            }
            put("address_line1", address.trim())
            put("city", "Thiruvananthapuram")
            put("state", "Kerala")
            put("pincode", "695034")
            put("latitude", latitude)
            put("longitude", longitude)
            put("contact_phone", phone.trim())
            if (isDonorOrg) {
                put("fssai_license_number", cleanedDigits)
            } else {
                put("darpan_registration_id", fssaiOrDarpan.trim())
            }
            if (!isDonorOrg) {
                put("has_cold_storage", hasColdStorage)
                put("has_deep_freeze", hasDeepFreeze)
                put("accepts_non_veg", acceptsNonVeg)
            }
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = gateway.registerOrganization(payload)) {
                is ApiResult.Success -> {
                    val docType = if (isDonorOrg) "FSSAI_CERTIFICATE" else "NGO_DARPAN_REGISTRATION"
                    gateway.submitVerificationDocument(
                        documentType = docType,
                        documentUrl = "https://storage.foodbridge.in/verifications/${res.data.id}.pdf"
                    )
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            orgRegistrationCompleted = true,
                            donorCategory = res.data.donorCategory ?: resolvedDonorCategory,
                            organizationName = res.data.name,
                            verificationStatus = res.data.verificationStatus
                        )
                    }
                }
                is ApiResult.HttpError -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = res.detail) }
                }
                is ApiResult.NetworkError -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
                }
            }
        }
    }

    fun registerVolunteerProfile(
        vehicleType: String,
        capacityText: String,
        radiusText: String,
        latitude: Double,
        longitude: Double,
        idDocumentType: String,
        idDocumentUrl: String
    ) {
        val capacityKg = capacityText.trim().toDoubleOrNull()
        val radiusKm = radiusText.trim().toDoubleOrNull()
        when {
            capacityKg == null || capacityKg <= 0.0 -> {
                _uiState.update { it.copy(errorMessage = "Enter a valid carrying capacity in kg (e.g. 20).") }
                return
            }
            radiusKm == null || radiusKm < 1.0 || radiusKm > 100.0 -> {
                _uiState.update { it.copy(errorMessage = "Enter a service radius between 1 and 100 km.") }
                return
            }
            idDocumentUrl.trim().length < 4 -> {
                _uiState.update { it.copy(errorMessage = "Provide your driving licence or government ID reference.") }
                return
            }
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (
                val res = gateway.registerVolunteerProfile(
                    vehicleType = vehicleType,
                    maxCapacityKg = capacityKg!!,
                    serviceRadiusKm = radiusKm!!,
                    latitude = latitude,
                    longitude = longitude,
                    idDocumentType = idDocumentType,
                    idDocumentUrl = idDocumentUrl.trim()
                )
            ) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            orgRegistrationCompleted = true,
                            organizationName = "${res.data.fullName} (Volunteer)",
                            verificationStatus = res.data.verificationStatus,
                            successMessage = "Volunteer profile submitted for safety review."
                        )
                    }
                }
                is ApiResult.HttpError -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = res.detail) }
                }
                is ApiResult.NetworkError -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
                }
            }
        }
    }

    fun refreshVerificationStatus() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val currentRole = (_uiState.value.authenticatedRole ?: "").uppercase()
            if (currentRole == "VOLUNTEER" || FoodBridgeRepository.volunteerProfile.value != null) {
                when (val volRes = gateway.refreshMyVolunteerProfile()) {
                    is ApiResult.Success -> {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                organizationName = "${volRes.data.fullName} (Volunteer)",
                                verificationStatus = volRes.data.verificationStatus,
                                successMessage = "Volunteer verification: ${volRes.data.verificationStatus}"
                            )
                        }
                        return@launch
                    }
                    else -> Unit
                }
            }
            when (val res = gateway.refreshMyOrganization()) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            organizationName = res.data.name,
                            verificationStatus = res.data.verificationStatus,
                            successMessage = "Verification status: ${res.data.verificationStatus}"
                        )
                    }
                }
                is ApiResult.HttpError -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = res.detail) }
                }
                is ApiResult.NetworkError -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
                }
            }
        }
    }

    fun logout() {
        gateway.logout()
        _uiState.value = AuthUiState()
    }
}
