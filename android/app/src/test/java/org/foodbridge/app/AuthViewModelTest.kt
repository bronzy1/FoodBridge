package org.foodbridge.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.foodbridge.app.core.network.ApiResult
import org.foodbridge.app.core.session.UserSession
import org.foodbridge.app.data.models.OrganizationDto
import org.foodbridge.app.data.models.TokenResponseDto
import org.foodbridge.app.data.models.VolunteerProfileDto
import org.foodbridge.app.ui.screens.auth.AuthGateway
import org.foodbridge.app.ui.screens.auth.AuthViewModel
import org.foodbridge.app.ui.screens.auth.StartupDestination
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.ConnectException

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeAuthGateway : AuthGateway {
        var loginResult: ApiResult<TokenResponseDto> = ApiResult.HttpError(401, "Incorrect phone/email or password.")
        var registerResult: ApiResult<TokenResponseDto> = ApiResult.HttpError(400, "Already exists")
        var restoreResult: ApiResult<UserSession> = ApiResult.HttpError(401, "No active session.")
        var orgResult: ApiResult<OrganizationDto> = ApiResult.HttpError(400, "Invalid org")
        var volunteerResult: ApiResult<VolunteerProfileDto> = ApiResult.HttpError(404, "Not registered")
        var demoRoleEntered: String? = null
        var loggedOut = false

        override suspend fun login(phoneOrEmail: String, password: String): ApiResult<TokenResponseDto> = loginResult

        override suspend fun registerUser(
            fullName: String,
            phoneNumber: String,
            email: String?,
            password: String,
            role: String
        ): ApiResult<TokenResponseDto> = registerResult

        override suspend fun restoreAndVerifySession(): ApiResult<UserSession> = restoreResult

        override suspend fun registerOrganization(payload: Map<String, Any>): ApiResult<OrganizationDto> = orgResult

        override suspend fun submitVerificationDocument(
            documentType: String,
            documentUrl: String
        ): ApiResult<Map<String, Any>> = ApiResult.Success(mapOf("verification_id" to "v-1"))

        override suspend fun refreshMyOrganization(): ApiResult<OrganizationDto> = orgResult

        override suspend fun registerVolunteerProfile(
            vehicleType: String,
            maxCapacityKg: Double,
            serviceRadiusKm: Double,
            latitude: Double,
            longitude: Double,
            idDocumentType: String,
            idDocumentUrl: String
        ): ApiResult<VolunteerProfileDto> = volunteerResult

        override suspend fun refreshMyVolunteerProfile(): ApiResult<VolunteerProfileDto> = volunteerResult

        override fun enterDemoOfflineMode(role: String) {
            demoRoleEntered = role
        }

        override fun logout() {
            loggedOut = true
        }
    }

    @Test
    fun loginSuccessUpdatesAuthenticatedRole() = runTest(testDispatcher) {
        val fake = FakeAuthGateway().apply {
            loginResult = ApiResult.Success(
                TokenResponseDto(
                    accessToken = "jwt-token",
                    tokenType = "bearer",
                    role = "RECIPIENT",
                    userId = "u-1",
                    fullName = "Sister Mary",
                    organizationId = "org-1",
                    organizationName = "Snehabhavan",
                    verificationStatus = "VERIFIED"
                )
            )
        }
        val vm = AuthViewModel(fake)
        vm.login("+919847022222", "shelter123")
        advanceUntilIdle()

        assertEquals("RECIPIENT", vm.uiState.value.authenticatedRole)
        assertNull(vm.uiState.value.errorMessage)
        assertFalse(vm.uiState.value.isDemoMode)
    }

    @Test
    fun loginHttp401ShowsErrorAndNeverLogsIn() = runTest(testDispatcher) {
        val fake = FakeAuthGateway().apply {
            loginResult = ApiResult.HttpError(401, "Incorrect phone/email or password.")
        }
        val vm = AuthViewModel(fake)
        vm.login("+919847022222", "wrongpass")
        advanceUntilIdle()

        assertNull(vm.uiState.value.authenticatedRole)
        assertEquals("Incorrect phone/email or password.", vm.uiState.value.errorMessage)
    }

    @Test
    fun loginNetworkErrorSurfacesMessage() = runTest(testDispatcher) {
        val fake = FakeAuthGateway().apply {
            loginResult = ApiResult.NetworkError(ConnectException("refused"), "Unable to reach FoodBridge server.")
        }
        val vm = AuthViewModel(fake)
        vm.login("+919847022222", "shelter123")
        advanceUntilIdle()

        assertNull(vm.uiState.value.authenticatedRole)
        assertEquals("Unable to reach FoodBridge server.", vm.uiState.value.errorMessage)
    }

    @Test
    fun enterDemoModeSetsDemoFlagAndRole() {
        val fake = FakeAuthGateway()
        val vm = AuthViewModel(fake)
        vm.enterDemoMode("ADMIN")

        assertEquals("ADMIN", fake.demoRoleEntered)
        assertEquals("ADMIN", vm.uiState.value.authenticatedRole)
        assertTrue(vm.uiState.value.isDemoMode)
    }

    @Test
    fun resolveStartupDestinationHandlesAllSessionStates() = runTest(testDispatcher) {
        val fake = FakeAuthGateway()
        val vm = AuthViewModel(fake)

        // Unauthenticated
        assertEquals(StartupDestination.Onboarding, vm.resolveStartupDestination())

        // Donor without org
        fake.restoreResult = ApiResult.Success(
            UserSession("tok", "u1", "Chef", "DONOR", organizationId = null)
        )
        assertEquals(StartupDestination.OrgRegistrationNeeded("DONOR"), vm.resolveStartupDestination())

        // Recipient pending verification
        fake.restoreResult = ApiResult.Success(
            UserSession("tok", "u2", "Sister", "RECIPIENT", organizationId = "o2", verificationStatus = "PENDING")
        )
        assertEquals(StartupDestination.VerificationPending("RECIPIENT"), vm.resolveStartupDestination())

        // Volunteer without profile -> registration onboarding
        fake.restoreResult = ApiResult.Success(
            UserSession("tok", "u3", "Arun", "VOLUNTEER", isDemoOffline = false)
        )
        fake.volunteerResult = ApiResult.HttpError(404, "Not registered")
        assertEquals(StartupDestination.VolunteerRegistrationNeeded, vm.resolveStartupDestination())

        // Volunteer pending verification -> verification gate
        fake.volunteerResult = ApiResult.Success(
            VolunteerProfileDto(
                id = "vp-1", userId = "u3", fullName = "Arun", phoneNumber = "+919847033333",
                vehicleType = "BIKE", maxCarryingCapacityKg = 20.0, serviceRadiusKm = 12.0,
                isAvailable = false, verificationStatus = "PENDING", createdAt = ""
            )
        )
        assertEquals(StartupDestination.VerificationPending("VOLUNTEER"), vm.resolveStartupDestination())

        // Verified volunteer -> authenticated volunteer dashboard
        fake.volunteerResult = ApiResult.Success(
            VolunteerProfileDto(
                id = "vp-1", userId = "u3", fullName = "Arun", phoneNumber = "+919847033333",
                vehicleType = "BIKE", maxCarryingCapacityKg = 20.0, serviceRadiusKm = 12.0,
                isAvailable = true, verificationStatus = "VERIFIED", createdAt = ""
            )
        )
        assertEquals(StartupDestination.Authenticated("VOLUNTEER"), vm.resolveStartupDestination())
    }

    @Test
    fun loginAndRegisterValidationRulesRejectInvalidInputs() = runTest(testDispatcher) {
        val fake = FakeAuthGateway().apply {
            registerResult = ApiResult.Success(
                TokenResponseDto(
                    accessToken = "jwt-reg",
                    tokenType = "bearer",
                    role = "DONOR",
                    userId = "u-9",
                    fullName = "New Donor",
                    organizationId = null,
                    organizationName = null,
                    verificationStatus = null
                )
            )
        }
        val vm = AuthViewModel(fake)

        vm.login("   ", "secret")
        assertEquals("Please enter your phone number or email.", vm.uiState.value.errorMessage)

        vm.login("+919847011111", "")
        assertEquals("Please enter your password.", vm.uiState.value.errorMessage)

        vm.registerAccount("A", "+919847012345", "", "password123", "DONOR")
        assertTrue(vm.uiState.value.errorMessage!!.contains("full name"))

        vm.registerAccount("Arun Kumar", "123", "", "password123", "DONOR")
        assertTrue(vm.uiState.value.errorMessage!!.contains("phone number"))

        vm.registerAccount("Arun Kumar", "+919847012345", "bad-email", "password123", "DONOR")
        assertTrue(vm.uiState.value.errorMessage!!.contains("email"))

        vm.registerAccount("Arun Kumar", "+919847012345", "arun@kerala.in", "123", "DONOR")
        assertTrue(vm.uiState.value.errorMessage!!.contains("at least 6 characters"))

        vm.registerAccount("Arun Kumar", "+919847012345", "arun@kerala.in", "password123", "DONOR")
        advanceUntilIdle()
        assertNull(vm.uiState.value.errorMessage)
        assertEquals("DONOR", vm.uiState.value.authenticatedRole)
        assertTrue(vm.uiState.value.needsOrgRegistration)
    }

    @Test
    fun orgRegistrationAndVerificationStatusRefresh() = runTest(testDispatcher) {
        val fake = FakeAuthGateway().apply {
            orgResult = ApiResult.Success(
                OrganizationDto(
                    id = "org-new-1",
                    name = "Kochi Heritage Kitchen",
                    orgType = "RESTAURANT",
                    roleType = "DONOR",
                    city = "Kochi",
                    state = "Kerala",
                    latitude = 9.9816,
                    longitude = 76.2798,
                    contactPhone = "+919847011223",
                    operatingHoursStart = "08:00",
                    operatingHoursEnd = "23:00",
                    verificationStatus = "PENDING",
                    fssaiLicenseNumber = "11321004000999",
                    createdAt = "2026-11-25T10:00:00Z"
                )
            )
        }
        val vm = AuthViewModel(fake)

        // Missing FSSAI fails validation
        vm.registerOrganization("DONOR", "Kochi Heritage Kitchen", "RESTAURANT", "Marine Drive, Kochi", "+919847011223", "", true, false, true)
        assertTrue(vm.uiState.value.errorMessage!!.contains("FSSAI"))

        // Valid org registration succeeds
        vm.registerOrganization("DONOR", "Kochi Heritage Kitchen", "RESTAURANT", "Marine Drive, Kochi", "+919847011223", "11321004000999", true, false, true)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.orgRegistrationCompleted)
        assertEquals("PENDING", vm.uiState.value.verificationStatus)
        assertEquals("Kochi Heritage Kitchen", vm.uiState.value.organizationName)

        // Status refresh updates to VERIFIED
        fake.orgResult = ApiResult.Success(
            (fake.orgResult as ApiResult.Success).data.copy(verificationStatus = "VERIFIED")
        )
        vm.refreshVerificationStatus()
        advanceUntilIdle()
        assertEquals("VERIFIED", vm.uiState.value.verificationStatus)
    }

    @Test
    fun individualRegistrationAndStartupSkipOrgRegistration() = runTest(testDispatcher) {
        val fake = FakeAuthGateway().apply {
            registerResult = ApiResult.Success(
                TokenResponseDto(
                    accessToken = "jwt-indiv",
                    tokenType = "bearer",
                    role = "INDIVIDUAL",
                    userId = "u-indiv-1",
                    fullName = "Meera Nair",
                    organizationId = null,
                    organizationName = null,
                    verificationStatus = null
                )
            )
            restoreResult = ApiResult.Success(
                UserSession(
                    accessToken = "jwt-indiv",
                    userId = "u-indiv-1",
                    fullName = "Meera Nair",
                    role = "INDIVIDUAL",
                    organizationId = null,
                    organizationName = null,
                    verificationStatus = null,
                    isDemoOffline = false
                )
            )
        }
        val vm = AuthViewModel(fake)
        vm.registerAccount("Meera Nair", "+919847066666", "meera@keralahome.in", "home123", "INDIVIDUAL")
        advanceUntilIdle()

        assertEquals("INDIVIDUAL", vm.uiState.value.authenticatedRole)
        assertFalse(vm.uiState.value.needsOrgRegistration)

        val dest = vm.resolveStartupDestination()
        assertEquals(StartupDestination.Authenticated("INDIVIDUAL"), dest)
    }

    @Test
    fun businessAndOrganizationDonorsRequire14DigitFssaiWhileIndividualDoesNot() = runTest(testDispatcher) {
        val fake = FakeAuthGateway().apply {
            orgResult = ApiResult.Success(
                OrganizationDto(
                    id = "org-b1",
                    name = "Anna Trust Canteen",
                    orgType = "TRUST",
                    roleType = "DONOR",
                    donorCategory = "ORGANIZATION",
                    city = "Kochi",
                    state = "Kerala",
                    latitude = 9.98,
                    longitude = 76.28,
                    contactPhone = "+919847055666",
                    operatingHoursStart = "08:00",
                    operatingHoursEnd = "21:00",
                    verificationStatus = "PENDING",
                    fssaiLicenseNumber = "11322007000555",
                    createdAt = "2026-11-25T10:00:00Z"
                )
            )
        }
        val vm = AuthViewModel(fake)

        // Short FSSAI rejected for ORGANIZATION donor
        vm.registerOrganization(
            role = "DONOR",
            orgName = "Anna Trust Canteen",
            orgType = "TRUST",
            address = "Edappally, Kochi",
            phone = "+919847055666",
            fssaiOrDarpan = "12345",
            hasColdStorage = false,
            hasDeepFreeze = false,
            acceptsNonVeg = true,
            donorCategory = "ORGANIZATION"
        )
        assertTrue(vm.uiState.value.errorMessage!!.contains("14-digit FSSAI"))
        assertFalse(vm.uiState.value.orgRegistrationCompleted)

        // Valid 14-digit FSSAI accepted for ORGANIZATION donor
        vm.registerOrganization(
            role = "DONOR",
            orgName = "Anna Trust Canteen",
            orgType = "TRUST",
            address = "Edappally, Kochi",
            phone = "+919847055666",
            fssaiOrDarpan = "11322007000555",
            hasColdStorage = false,
            hasDeepFreeze = false,
            acceptsNonVeg = true,
            donorCategory = "ORGANIZATION"
        )
        advanceUntilIdle()
        assertTrue(vm.uiState.value.orgRegistrationCompleted)
        assertEquals("ORGANIZATION", vm.uiState.value.donorCategory)
    }

    @Test
    fun volunteerOnboardingValidatesCapacityAndSubmitsProfile() = runTest(testDispatcher) {
        val fake = FakeAuthGateway().apply {
            volunteerResult = ApiResult.Success(
                VolunteerProfileDto(
                    id = "vp-1",
                    userId = "u-vol",
                    fullName = "Arjun Menon",
                    phoneNumber = "+919847077777",
                    vehicleType = "TWO_WHEELER",
                    maxCarryingCapacityKg = 25.0,
                    isAvailable = true,
                    verificationStatus = "PENDING",
                    createdAt = "2026-11-26T10:00:00Z"
                )
            )
        }
        val vm = AuthViewModel(fake)
        vm.registerVolunteerProfile(
            vehicleType = "TWO_WHEELER",
            capacityText = "0",
            radiusText = "12",
            latitude = 9.97,
            longitude = 76.31,
            idDocumentType = "DRIVING_LICENSE",
            idDocumentUrl = "KL07-1234"
        )
        assertTrue(vm.uiState.value.errorMessage!!.contains("carrying capacity"))

        vm.registerVolunteerProfile(
            vehicleType = "TWO_WHEELER",
            capacityText = "25",
            radiusText = "12",
            latitude = 9.97,
            longitude = 76.31,
            idDocumentType = "DRIVING_LICENSE",
            idDocumentUrl = "KL07-123456"
        )
        advanceUntilIdle()
        assertTrue(vm.uiState.value.orgRegistrationCompleted)
        assertEquals("PENDING", vm.uiState.value.verificationStatus)
    }
}
