package org.foodbridge.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.foodbridge.app.core.network.ApiResult
import org.foodbridge.app.data.models.ClaimDto
import org.foodbridge.app.data.models.DistributionBatchDto
import org.foodbridge.app.data.models.DonationDto
import org.foodbridge.app.data.models.RecipientGroupDto
import org.foodbridge.app.data.models.VolunteerProfileDto
import org.foodbridge.app.data.models.VolunteerRankedOfferDto
import org.foodbridge.app.data.models.VolunteerTaskDto
import org.foodbridge.app.ui.screens.volunteer.VolunteerGateway
import org.foodbridge.app.ui.screens.volunteer.VolunteerViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VolunteerViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sampleProfile(verified: Boolean = true) = VolunteerProfileDto(
        id = "vp-1",
        userId = "u-vol",
        fullName = "Arjun Menon",
        phoneNumber = "+919847077777",
        vehicleType = "TWO_WHEELER",
        maxCarryingCapacityKg = 25.0,
        isAvailable = true,
        verificationStatus = if (verified) "VERIFIED" else "PENDING",
        createdAt = "2026-11-26T10:00:00Z"
    )

    private fun sampleTask(status: String = "AVAILABLE") = VolunteerTaskDto(
        taskId = "task-1",
        claimId = "claim-1",
        channelType = "DIRECT_VOLUNTEER",
        status = status,
        donationId = "don-1",
        donationTitle = "Appam & Stew",
        donorLabel = "Household Donor",
        portions = 10,
        claimedQuantity = 10.0,
        pickupAddress = "Panampilly Nagar",
        pickupLat = 9.96,
        pickupLon = 76.29,
        dropoffAddress = "Ernakulam South Kitchen",
        dropoffLat = 9.97,
        dropoffLon = 76.29,
        distanceKm = 2.0,
        estimatedMinutes = 16,
        consumeBy = "2026-11-26T15:00:00Z"
    )

    @Test
    fun unverifiedVolunteerSetsVerificationRequiredBanner() = runTest(testDispatcher) {
        val fake = object : VolunteerGateway {
            override suspend fun getMyProfile() = ApiResult.Success(sampleProfile(verified = false))
            override suspend fun setAvailability(isAvailable: Boolean) = ApiResult.Success(sampleProfile(false))
            override suspend fun getVolunteerOffers() = ApiResult.HttpError(403, "Verification required")
            override suspend fun listTasks() = ApiResult.HttpError(403, "Verification required")
            override suspend fun acceptTask(taskId: String) = ApiResult.Success(Unit)
            override suspend fun claimDirectOffer(donationId: String, portions: Int, groupId: String?) =
                ApiResult.HttpError(403, "Verification required")
            override suspend fun updateTaskStatus(taskId: String, targetStatus: String, notes: String?) = ApiResult.Success(Unit)
            override suspend fun listRecipientGroups() = ApiResult.Success(emptyList<RecipientGroupDto>())
            override suspend fun listMyBatches() = ApiResult.Success(emptyList<DistributionBatchDto>())
            override suspend fun createDistributionBatch(allocationId: String, groupId: String, quantity: Double, portions: Int, notes: String?) =
                ApiResult.HttpError(403, "Blocked")
            override suspend fun confirmDistributionBatch(batchId: String) = ApiResult.HttpError(403, "Blocked")
            override fun cachedTasks() = emptyList<VolunteerTaskDto>()
        }

        val vm = VolunteerViewModel(fake)
        vm.loadDashboard()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isVerificationRequired)
        assertTrue(vm.uiState.value.errorMessage!!.contains("PENDING"))
    }

    @Test
    fun duplicateTaskAccept409AndCapacityValidationWorkCleanly() = runTest(testDispatcher) {
        val fake = object : VolunteerGateway {
            var currentTasks = listOf(sampleTask("AVAILABLE"))
            override suspend fun getMyProfile() = ApiResult.Success(sampleProfile(verified = true))
            override suspend fun setAvailability(isAvailable: Boolean) = ApiResult.Success(sampleProfile(true).copy(isAvailable = isAvailable))
            override suspend fun getVolunteerOffers() = ApiResult.Success(
                listOf(
                    VolunteerRankedOfferDto(
                        donation = DonationDto(
                            id = "don-1", donorOrgId = null, donorOrgName = "Malabar",
                            title = "Sadhya", foodCategory = "COOKED_MEALS", vegNonVeg = "VEG",
                            totalQuantity = 30.0, availableQuantity = 30.0, claimedQuantity = 0.0,
                            unit = "PORTIONS", estimatedPortions = 30,
                            preparationTimestamp = "", consumeByTimestamp = "",
                            pickupStartTimestamp = "", pickupEndTimestamp = "",
                            storageConditionDeclared = "AMBIENT", allergensDeclared = emptyList(),
                            pickupAddress = "Kochi", latitude = 9.98, longitude = 76.28,
                            donorDropoffPossible = false, state = "AVAILABLE", rescueRound = 1,
                            safetyFlagCount = 0, humanListingConfirmed = true,
                            additionalNotes = null, photoUrls = emptyList(), createdAt = ""
                        ),
                        score = 0.9, distanceKm = 1.5, estimatedTransitMinutes = 15,
                        recommendedMaxPortions = 15, explanationText = "Close route"
                    )
                )
            )
            override suspend fun listTasks() = ApiResult.Success(currentTasks)
            override suspend fun acceptTask(taskId: String) = ApiResult.HttpError(409, "Already claimed")
            override suspend fun claimDirectOffer(donationId: String, portions: Int, groupId: String?) =
                ApiResult.Success(
                    ClaimDto(
                        id = "c-1", donationId = donationId, donationTitle = "Sadhya",
                        recipientOrgId = null, recipientOrgName = "Outreach", channelType = "DIRECT_VOLUNTEER",
                        claimedQuantity = portions.toDouble(), claimedPortions = portions,
                        claimStatus = "PICKUP_SCHEDULED", transportMode = "DIRECT_VOLUNTEER", createdAt = ""
                    )
                )
            override suspend fun updateTaskStatus(taskId: String, targetStatus: String, notes: String?) = ApiResult.Success(Unit)
            override suspend fun listRecipientGroups() = ApiResult.Success(emptyList<RecipientGroupDto>())
            override suspend fun listMyBatches() = ApiResult.Success(emptyList<DistributionBatchDto>())
            override suspend fun createDistributionBatch(allocationId: String, groupId: String, quantity: Double, portions: Int, notes: String?) =
                ApiResult.HttpError(400, "err")
            override suspend fun confirmDistributionBatch(batchId: String) = ApiResult.HttpError(400, "err")
            override fun cachedTasks() = emptyList<VolunteerTaskDto>()
        }

        val vm = VolunteerViewModel(fake)
        vm.loadDashboard()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isVerificationRequired)
        assertEquals(1, vm.uiState.value.matchedOffers.size)

        // Exceeding recommendedMaxPortions fails client-side
        vm.claimDirectOffer("don-1", portions = 25, maxAllowed = 15, groupId = null)
        assertTrue(vm.uiState.value.errorMessage!!.contains("between 1 and 15"))

        // Duplicate 409 accept sets clean conflict message
        vm.acceptTask("task-1")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.errorMessage!!.contains("another volunteer"))
    }
}
