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
import org.foodbridge.app.data.models.RankedOfferDto
import org.foodbridge.app.data.models.RecipientGroupDto
import org.foodbridge.app.data.models.SafetyFlagResponseDto
import org.foodbridge.app.ui.screens.recipient.RecipientGateway
import org.foodbridge.app.ui.screens.recipient.RecipientViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.ConnectException

@OptIn(ExperimentalCoroutinesApi::class)
class RecipientViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sampleOffer(
        id: String,
        title: String,
        vegNonVeg: String = "VEG",
        available: Double = 60.0,
        hoursFromNow: Double = 3.0
    ): RankedOfferDto {
        val consumeIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.format(java.util.Date(System.currentTimeMillis() + (hoursFromNow * 3600 * 1000).toLong()))

        val don = DonationDto(
            id = id,
            donorOrgId = "org-d1",
            donorOrgName = "Malabar Spice",
            title = title,
            foodCategory = "COOKED_MEALS",
            vegNonVeg = vegNonVeg,
            totalQuantity = 100.0,
            availableQuantity = available,
            claimedQuantity = 100.0 - available,
            unit = "PORTIONS",
            estimatedPortions = 100,
            preparationTimestamp = "2026-11-25T10:00:00Z",
            consumeByTimestamp = consumeIso,
            pickupStartTimestamp = "2026-11-25T10:00:00Z",
            pickupEndTimestamp = consumeIso,
            storageConditionDeclared = "HEATED_WARMER",
            allergensDeclared = listOf("DAIRY"),
            pickupAddress = "Marine Drive, Kochi",
            latitude = 9.9816,
            longitude = 76.2798,
            donorDropoffPossible = false,
            state = "AVAILABLE",
            rescueRound = 1,
            safetyFlagCount = 0,
            humanListingConfirmed = true,
            additionalNotes = null,
            photoUrls = emptyList(),
            createdAt = "2026-11-25T10:00:00Z"
        )
        return RankedOfferDto(
            donation = don,
            score = 0.87,
            rescueRound = 1,
            distanceKm = 2.3,
            estimatedTransitMinutes = 20,
            explanationText = "Recommended for Snehabhavan",
            factorBreakdown = mapOf("time_feasibility" to 0.9, "unmet_demand" to 0.85),
            effectiveWeights = mapOf("time_feasibility" to 0.25, "unmet_demand" to 0.20)
        )
    }

    private fun sampleClaim(id: String = "claim-1", status: String = "CLAIMED") = ClaimDto(
        id = id,
        donationId = "don-1",
        donationTitle = "Kerala Veg Biryani",
        recipientOrgId = "org-r1",
        recipientOrgName = "Snehabhavan",
        claimedQuantity = 40.0,
        claimedPortions = 40,
        claimStatus = status,
        transportMode = "RECIPIENT_PICKUP",
        estimatedPickupTime = "2026-11-25T12:00:00Z",
        pickupVerifiedAt = null,
        handoverVerifiedAt = null,
        handoverAccepted = null,
        rejectionReason = null,
        createdAt = "2026-11-25T10:30:00Z"
    )

    private class FakeRecipientGateway : RecipientGateway {
        var offersResult: ApiResult<List<RankedOfferDto>> = ApiResult.Success(emptyList())
        var claimsResult: ApiResult<List<ClaimDto>> = ApiResult.Success(emptyList())
        var detailResult: ApiResult<DonationDto> = ApiResult.HttpError(404, "Not found")
        var claimResult: ApiResult<ClaimDto> = ApiResult.HttpError(409, "Exceeds available")
        var handoverResult: ApiResult<ClaimDto> = ApiResult.HttpError(400, "Invalid handover")
        var reportResult: ApiResult<SafetyFlagResponseDto> = ApiResult.HttpError(400, "Report error")
        var cachedOffersList: List<RankedOfferDto> = emptyList()
        var cachedClaimsList: List<ClaimDto> = emptyList()

        override suspend fun getRankedOffers(): ApiResult<List<RankedOfferDto>> = offersResult
        override suspend fun refreshMyClaims(): ApiResult<List<ClaimDto>> = claimsResult
        override suspend fun getDonationDetail(donationId: String): ApiResult<DonationDto> = detailResult
        override suspend fun claimDonation(donationId: String, claimedPortions: Int, transportMode: String): ApiResult<ClaimDto> = claimResult
        override suspend fun verifyHandover(
            claimId: String,
            accepted: Boolean,
            rejectionReason: String?,
            temperatureReading: Double?,
            inspectorName: String
        ): ApiResult<ClaimDto> = handoverResult

        override suspend fun reportDonationSafety(
            donationId: String,
            flagType: String,
            severity: String,
            description: String
        ): ApiResult<SafetyFlagResponseDto> = reportResult

        override fun cachedOffers(): List<RankedOfferDto> = cachedOffersList
        override fun cachedClaims(): List<ClaimDto> = cachedClaimsList
        override fun cachedDonationById(id: String): DonationDto? =
            cachedOffersList.find { it.donation.id == id }?.donation
    }

    @Test
    fun loadDashboardAndRankedOffersWithFiltering() = runTest(testDispatcher) {
        val vegUrgent = sampleOffer("don-1", "Kerala Sadhya", "VEG", 50.0, hoursFromNow = 1.2)
        val nonVegLater = sampleOffer("don-2", "Chicken Biryani", "NON_VEG", 80.0, hoursFromNow = 4.0)

        val fake = FakeRecipientGateway().apply {
            claimsResult = ApiResult.Success(listOf(sampleClaim("c-1")))
            offersResult = ApiResult.Success(listOf(vegUrgent, nonVegLater))
        }
        val vm = RecipientViewModel(fake)
        vm.loadDashboard()
        vm.loadRankedOffers()
        advanceUntilIdle()

        assertEquals(1, vm.uiState.value.myClaims.size)
        assertEquals(2, vm.uiState.value.filteredOffers.size)

        vm.toggleVegFilter()
        assertEquals(1, vm.uiState.value.filteredOffers.size)
        assertEquals("don-1", vm.uiState.value.filteredOffers.first().donation.id)

        vm.toggleVegFilter()
        vm.updateSearchQuery("Chicken")
        assertEquals(1, vm.uiState.value.filteredOffers.size)
        assertEquals("don-2", vm.uiState.value.filteredOffers.first().donation.id)

        vm.updateSearchQuery("")
        vm.toggleUrgentFilter()
        assertEquals(1, vm.uiState.value.filteredOffers.size)
        assertEquals("don-1", vm.uiState.value.filteredOffers.first().donation.id)
    }

    @Test
    fun networkFailureSetsOfflineAndFallsBackToCachedClaims() = runTest(testDispatcher) {
        val fake = FakeRecipientGateway().apply {
            cachedClaimsList = listOf(sampleClaim("cached-1"))
            claimsResult = ApiResult.NetworkError(ConnectException("refused"), "Server unreachable")
        }
        val vm = RecipientViewModel(fake)
        vm.loadDashboard()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isOffline)
        assertNull(vm.uiState.value.claimsError)
        assertEquals("cached-1", vm.uiState.value.myClaims.first().id)
    }

    @Test
    fun partialClaimValidationAnd409ConflictHandling() = runTest(testDispatcher) {
        val refreshedOffer = sampleOffer("don-1", "Biryani", available = 0.0)
        val fake = FakeRecipientGateway().apply {
            offersResult = ApiResult.Success(listOf(refreshedOffer))
            detailResult = ApiResult.Success(refreshedOffer.donation)
            claimResult = ApiResult.HttpError(409, "Requested quantity (15.0) exceeds remaining available quantity (0.0).")
        }
        val vm = RecipientViewModel(fake)

        // Client-side boundary check
        vm.submitClaim("don-1", portions = 50, maxAvailable = 25, transportMode = "RECIPIENT_PICKUP")
        assertTrue(vm.uiState.value.claimError!!.contains("exceeds remaining 25"))

        // Server 409 Conflict refreshes offers and displays exact server detail
        vm.submitClaim("don-1", portions = 15, maxAvailable = 25, transportMode = "RECIPIENT_PICKUP")
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isSubmittingClaim)
        assertTrue(vm.uiState.value.claimError!!.contains("exceeds remaining available"))
        assertEquals(0.0, vm.uiState.value.selectedDonation?.availableQuantity ?: -1.0, 0.01)

        // Valid claim succeeds
        fake.claimResult = ApiResult.Success(sampleClaim("c-new"))
        vm.submitClaim("don-1", portions = 10, maxAvailable = 10, transportMode = "RECIPIENT_PICKUP")
        advanceUntilIdle()
        assertEquals("c-new", vm.uiState.value.createdClaim?.id)
        assertNull(vm.uiState.value.claimError)
    }

    @Test
    fun handoverVerificationValidationAndSubmission() = runTest(testDispatcher) {
        val delivered = sampleClaim("c-1", status = "DELIVERED").copy(handoverAccepted = true)
        val fake = FakeRecipientGateway().apply {
            handoverResult = ApiResult.Success(delivered)
        }
        val vm = RecipientViewModel(fake)

        // Rejection without reason blocked client-side
        vm.submitHandoverVerification("c-1", accepted = false, rejectionReason = "bad", temperatureText = "45.0", inspectorName = "Sister Mary", sanitaryConfirmed = false)
        assertTrue(vm.uiState.value.handoverError!!.contains("rejection reason"))

        // Invalid temperature blocked
        vm.submitHandoverVerification("c-1", accepted = true, rejectionReason = "", temperatureText = "999", inspectorName = "Sister Mary", sanitaryConfirmed = true)
        assertTrue(vm.uiState.value.handoverError!!.contains("temperature"))

        // Valid acceptance succeeds
        vm.submitHandoverVerification("c-1", accepted = true, rejectionReason = "", temperatureText = "68.5", inspectorName = "Sister Mary", sanitaryConfirmed = true)
        advanceUntilIdle()
        assertEquals("DELIVERED", vm.uiState.value.handoverCompletedClaim?.claimStatus)
        assertNull(vm.uiState.value.handoverError)
    }

    @Test
    fun reportSafetyConcernValidatesAndRemovesOfferFromFeed() = runTest(testDispatcher) {
        val homeOffer = sampleOffer("don-home-1", "Homemade Appam", "VEG", available = 12.0).let {
            it.copy(
                donation = it.donation.copy(
                    donorOrgId = null,
                    donorOrgName = "Household Donor • Panampilly Nagar, Kochi",
                    donorType = "INDIVIDUAL",
                    foodSourceType = "HOMEMADE",
                    donorDisplayLabel = "Household Donor • Panampilly Nagar, Kochi"
                )
            )
        }
        val fake = FakeRecipientGateway().apply {
            offersResult = ApiResult.Success(listOf(homeOffer))
            reportResult = ApiResult.Success(
                SafetyFlagResponseDto(
                    id = "flag-1",
                    donationId = "don-home-1",
                    flagType = "TEMPERATURE_CONCERN",
                    severity = "HIGH",
                    description = "Container arrived lukewarm",
                    isResolved = false,
                    safetyFlagCount = 1,
                    createdAt = "2026-11-25T11:00:00Z"
                )
            )
        }
        val vm = RecipientViewModel(fake)
        vm.loadRankedOffers()
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.rankedOffers.size)

        // Short description fails client validation
        vm.reportSafetyConcern("don-home-1", "TEMPERATURE_CONCERN", "HIGH", "bad")
        assertTrue(vm.uiState.value.reportError!!.contains("at least 5 characters"))

        // Valid safety report removes flagged listing from active offers
        vm.reportSafetyConcern("don-home-1", "TEMPERATURE_CONCERN", "HIGH", "Container arrived lukewarm")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.rankedOffers.isEmpty())
        assertTrue(vm.uiState.value.reportSuccessMessage!!.contains("removed from active feed"))
    }

    @Test
    fun loadRankedOffersAutoSelectsFirstPinAndSupportsMapSelection() = runTest(testDispatcher) {
        val offerA = sampleOffer("don-map-a", "Hot Sadhya Meals", vegNonVeg = "VEG")
        val offerB = sampleOffer("don-map-b", "Biryani Portions", vegNonVeg = "NON_VEG")
        val fake = FakeRecipientGateway().apply {
            offersResult = ApiResult.Success(listOf(offerA, offerB))
        }
        val vm = RecipientViewModel(fake)
        vm.loadRankedOffers()
        advanceUntilIdle()

        assertEquals("don-map-a", vm.uiState.value.selectedMapOfferId)

        vm.selectMapOffer("don-map-b")
        assertEquals("don-map-b", vm.uiState.value.selectedMapOfferId)

        vm.toggleVegFilter()
        assertEquals(1, vm.uiState.value.filteredOffers.size)
        assertEquals("don-map-a", vm.uiState.value.filteredOffers.first().donation.id)
    }

    @Test
    fun batchWorkflowValidatesRemainingQuantityAndConfirms() = runTest(testDispatcher) {
        val deliveredClaim = ClaimDto(
            id = "c-batch-1",
            donationId = "don-1",
            donationTitle = "Sadhya",
            recipientOrgId = "org-r1",
            recipientOrgName = "Snehabhavan",
            claimedQuantity = 20.0,
            claimedPortions = 20,
            collectedQuantity = 20.0,
            deliveredQuantity = 20.0,
            confirmedQuantity = 0.0,
            claimStatus = "DELIVERED",
            transportMode = "RECIPIENT_PICKUP",
            createdAt = "2026-11-26T10:00:00Z"
        )
        val createdBatch = DistributionBatchDto(
            id = "batch-1",
            allocationId = "c-batch-1",
            recipientGroupId = "grp-1",
            recipientGroupName = "Kaloor Outreach",
            quantityDistributed = 15.0,
            estimatedPortions = 15,
            status = "DISTRIBUTED"
        )
        val fake = object : RecipientGateway {
            val base = FakeRecipientGateway()
            override suspend fun getRankedOffers() = base.getRankedOffers()
            override suspend fun refreshMyClaims() = ApiResult.Success(listOf(deliveredClaim))
            override suspend fun getDonationDetail(donationId: String) = base.getDonationDetail(donationId)
            override suspend fun claimDonation(donationId: String, claimedPortions: Int, transportMode: String) =
                base.claimDonation(donationId, claimedPortions, transportMode)
            override suspend fun verifyHandover(claimId: String, accepted: Boolean, rejectionReason: String?, temperatureReading: Double?, inspectorName: String) =
                base.verifyHandover(claimId, accepted, rejectionReason, temperatureReading, inspectorName)
            override suspend fun reportDonationSafety(donationId: String, flagType: String, severity: String, description: String) =
                base.reportDonationSafety(donationId, flagType, severity, description)
            override suspend fun listRecipientGroups() = ApiResult.Success(
                listOf(RecipientGroupDto("grp-1", "Kaloor Outreach", "Kaloor, Kochi", "COMMUNITY_KITCHEN", approximateHeadcount = 30, latitude = 9.99, longitude = 76.29))
            )
            override suspend fun createDistributionBatch(allocationId: String, recipientGroupId: String, quantity: Double, portions: Int, notes: String?) =
                ApiResult.Success(createdBatch)
            override suspend fun confirmDistributionBatch(batchId: String) =
                ApiResult.Success(createdBatch.copy(status = "CONFIRMED"))
            override fun cachedOffers() = emptyList<RankedOfferDto>()
            override fun cachedClaims() = listOf(deliveredClaim)
            override fun cachedDonationById(id: String) = null
        }

        val vm = RecipientViewModel(fake)
        vm.loadDashboard()
        vm.loadBatchesAndGroups()
        advanceUntilIdle()

        // Over-allocation (> 20) blocked client-side
        vm.submitDistributionBatch("c-batch-1", "grp-1", "25", "Too much")
        assertTrue(vm.uiState.value.batchError!!.contains("exceeds remaining"))

        // Valid 15-portion batch created & confirmed
        vm.submitDistributionBatch("c-batch-1", "grp-1", "15", "Evening serving")
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.distributionBatches.size)
        assertEquals("DISTRIBUTED", vm.uiState.value.distributionBatches.first().status)

        vm.confirmDistributionBatch("batch-1")
        advanceUntilIdle()
        assertEquals("CONFIRMED", vm.uiState.value.distributionBatches.first().status)
    }
}
