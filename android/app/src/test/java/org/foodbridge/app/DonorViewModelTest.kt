package org.foodbridge.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.foodbridge.app.core.network.ApiResult
import org.foodbridge.app.core.network.RetrofitClient
import org.foodbridge.app.data.models.AIDraftExtractionDto
import org.foodbridge.app.data.models.AllocationWithBatchesDto
import org.foodbridge.app.data.models.DistributionBatchDto
import org.foodbridge.app.data.models.DonationDto
import org.foodbridge.app.data.models.ImpactMetricsDto
import org.foodbridge.app.data.models.PhotoUploadResponseDto
import org.foodbridge.app.data.models.TraceabilityEvent
import org.foodbridge.app.data.repository.FoodBridgeRepository
import org.foodbridge.app.data.repository.PhotoUploadPayload
import org.foodbridge.app.ui.screens.donor.DonorGateway
import org.foodbridge.app.ui.screens.donor.DonorViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.ConnectException

@OptIn(ExperimentalCoroutinesApi::class)
class DonorViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sampleDonation(id: String = "don-1", state: String = "AVAILABLE") = DonationDto(
        id = id,
        donorOrgId = "org-1",
        donorOrgName = "Grand Malabar Spice",
        title = "Kerala Sadhya",
        foodCategory = "COOKED_MEALS",
        vegNonVeg = "VEG",
        totalQuantity = 100.0,
        availableQuantity = 100.0,
        claimedQuantity = 0.0,
        unit = "PORTIONS",
        estimatedPortions = 100,
        preparationTimestamp = "2026-11-25T10:00:00Z",
        consumeByTimestamp = "2026-11-25T15:00:00Z",
        pickupStartTimestamp = "2026-11-25T10:30:00Z",
        pickupEndTimestamp = "2026-11-25T14:00:00Z",
        storageConditionDeclared = "HEATED_WARMER",
        allergensDeclared = listOf("DAIRY"),
        pickupAddress = "Marine Drive, Kochi",
        latitude = 9.9816,
        longitude = 76.2798,
        donorDropoffPossible = false,
        state = state,
        rescueRound = 1,
        safetyFlagCount = 0,
        humanListingConfirmed = true,
        additionalNotes = null,
        photoUrls = emptyList(),
        createdAt = "2026-11-25T10:00:00Z"
    )

    private class FakeDonorGateway(
        var donationsResult: ApiResult<List<DonationDto>>,
        var impactResult: ApiResult<ImpactMetricsDto> = ApiResult.HttpError(500, "err"),
        var cancelResult: ApiResult<DonationDto> = ApiResult.HttpError(400, "err"),
        var uploadResult: ApiResult<PhotoUploadResponseDto> = ApiResult.Success(
            PhotoUploadResponseDto(
                photoUrl = "/uploads/donations/test-photo.jpg",
                fileName = "test-photo.jpg",
                mimeType = "image/jpeg",
                fileSizeBytes = 1024L
            )
        ),
        var aiResult: ApiResult<AIDraftExtractionDto> = ApiResult.HttpError(503, "AI offline"),
        var publishResult: ApiResult<DonationDto> = ApiResult.HttpError(400, "Not allowed"),
        var detailResult: ApiResult<DonationDto> = ApiResult.HttpError(404, "Not found"),
        var traceResult: ApiResult<List<TraceabilityEvent>> = ApiResult.Success(emptyList()),
        var allocResult: ApiResult<List<AllocationWithBatchesDto>> = ApiResult.Success(emptyList()),
        var cached: List<DonationDto> = emptyList()
    ) : DonorGateway {
        var lastLatitude: Double? = null
        var lastLongitude: Double? = null
        var lastPickupAddress: String? = null
        var uploadCalls = 0
        var lastUploadedLocalUri: String? = null
        var analyzeCalls = 0
        var lastAnalyzedPhotoUrl: String? = null
        override suspend fun refreshDonations(): ApiResult<List<DonationDto>> = donationsResult
        override suspend fun refreshImpact(): ApiResult<ImpactMetricsDto> = impactResult
        override suspend fun cancelDonation(donationId: String, reason: String): ApiResult<DonationDto> = cancelResult
        override suspend fun getDonationDetail(donationId: String): ApiResult<DonationDto> = detailResult
        override suspend fun getDonationTraceability(donationId: String): ApiResult<List<TraceabilityEvent>> = traceResult
        override suspend fun getDonationAllocations(donationId: String): ApiResult<List<AllocationWithBatchesDto>> = allocResult
        override suspend fun uploadDonationPhoto(localUri: String): ApiResult<PhotoUploadResponseDto> {
            uploadCalls += 1
            lastUploadedLocalUri = localUri
            return uploadResult
        }
        override suspend fun analyzePhotoDraft(photoUrl: String, notesHint: String): ApiResult<AIDraftExtractionDto> {
            analyzeCalls += 1
            lastAnalyzedPhotoUrl = photoUrl
            return aiResult
        }
        override fun localAiDraftFallback(notesHint: String): AIDraftExtractionDto = AIDraftExtractionDto(
            foodName = "Fallback Biryani",
            suggestedCategory = "COOKED_MEALS",
            suggestedVegNonVeg = "VEG",
            suggestedQuantity = 50.0,
            suggestedUnit = "PORTIONS",
            suggestedPortions = 50,
            advisoryNotes = "Fallback",
            disclaimer = "AI advisory only"
        )
        override suspend fun createAndPublishDonation(
            title: String,
            foodCategory: String,
            vegNonVeg: String,
            totalQuantity: Double,
            unit: String,
            storageCondition: String,
            allergens: List<String>,
            pickupAddress: String,
            consumeByHours: Double,
            notes: String,
            photoUrls: List<String>,
            foodSourceType: String,
            isUnopenedPackaged: Boolean?,
            packageExpiryDays: Int?,
            donorDropoffPossible: Boolean,
            latitude: Double,
            longitude: Double,
            allowedPathways: String
        ): ApiResult<DonationDto> {
            lastLatitude = latitude
            lastLongitude = longitude
            lastPickupAddress = pickupAddress
            return publishResult
        }
        override fun cachedDonations(): List<DonationDto> = cached
        override fun cachedImpact(): ImpactMetricsDto = ImpactMetricsDto(
            statusLabel = "TEST",
            totalKgRescued = 40.0,
            estimatedMealsRescued = 100,
            configuredKgPerMeal = 0.4,
            claimCompletionRatePercent = 95.0,
            medianClaimMinutes = 12.0,
            activeDonationsCount = 1,
            completedRescuesCount = 2,
            expiredDonationsCount = 0,
            rejectedDonationsCount = 0,
            participatingDonorsCount = 1,
            participatingRecipientsCount = 2
        )
    }

    @Test
    fun loadDashboardSuccessPopulatesDonations() = runTest(testDispatcher) {
        val don = sampleDonation()
        val fake = FakeDonorGateway(
            donationsResult = ApiResult.Success(listOf(don))
        )
        val vm = DonorViewModel(fake)
        vm.loadDashboard()
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.isOffline)
        assertNull(vm.uiState.value.errorMessage)
        assertEquals(1, vm.uiState.value.donations.size)
        assertEquals("don-1", vm.uiState.value.donations.first().id)
    }

    @Test
    fun loadDashboardNetworkErrorFallsBackToCacheWithOfflineFlag() = runTest(testDispatcher) {
        val cachedDon = sampleDonation("don-cached")
        val fake = FakeDonorGateway(
            donationsResult = ApiResult.NetworkError(ConnectException("offline"), "Server unreachable"),
            cached = listOf(cachedDon)
        )
        val vm = DonorViewModel(fake)
        vm.loadDashboard()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isOffline)
        assertNull(vm.uiState.value.errorMessage)
        assertEquals("don-cached", vm.uiState.value.donations.first().id)
    }

    @Test
    fun cancelDonationUpdatesListAndHandlesError() = runTest(testDispatcher) {
        val don = sampleDonation("don-1", "AVAILABLE")
        val fake = FakeDonorGateway(
            donationsResult = ApiResult.Success(listOf(don)),
            cancelResult = ApiResult.Success(don.copy(state = "CANCELLED"))
        )
        val vm = DonorViewModel(fake)
        vm.loadDashboard()
        advanceUntilIdle()

        vm.cancelDonation("don-1", "Consumed internally")
        advanceUntilIdle()

        assertEquals("CANCELLED", vm.uiState.value.donations.first().state)
        assertEquals("Donation cancelled successfully.", vm.uiState.value.actionMessage)

        fake.cancelResult = ApiResult.HttpError(400, "Cannot cancel delivered donation")
        vm.cancelDonation("don-1", "Test")
        advanceUntilIdle()
        assertEquals("Cannot cancel delivered donation", vm.uiState.value.errorMessage)
    }

    @Test
    fun aiDraftAndPublishValidationWorkCorrectly() = runTest(testDispatcher) {
        val published = sampleDonation("don-new", "AVAILABLE")
        val fake = FakeDonorGateway(
            donationsResult = ApiResult.Success(emptyList()),
            aiResult = ApiResult.Success(
                AIDraftExtractionDto(
                    foodName = "Kerala Sadhya",
                    suggestedCategory = "COOKED_MEALS",
                    suggestedVegNonVeg = "VEG",
                    suggestedQuantity = 100.0,
                    suggestedUnit = "PORTIONS",
                    suggestedPortions = 100,
                    advisoryNotes = "Hot holding",
                    disclaimer = "AI advisory only"
                )
            ),
            publishResult = ApiResult.Success(published)
        )
        val vm = DonorViewModel(fake)

        vm.analyzePhotoDraft("https://example.com/food.jpg", "Sadhya")
        advanceUntilIdle()
        assertEquals("Kerala Sadhya", vm.uiState.value.aiExtraction?.foodName)

        // Missing safety checklist fails validation
        vm.publishDonation(
            title = "Kerala Sadhya",
            foodCategory = "COOKED_MEALS",
            vegNonVeg = "VEG",
            portionsText = "100",
            unit = "PORTIONS",
            storageCondition = "HEATED_WARMER",
            allergens = listOf("DAIRY"),
            pickupAddress = "Marine Drive, Kochi",
            consumeByHours = 3.5,
            humanChecklistConfirmed = false,
            safetyGuidelinesConfirmed = true
        )
        assertTrue(vm.uiState.value.publishError!!.contains("mandatory"))
        assertNull(vm.uiState.value.publishedDonation)

        // Valid publish succeeds
        vm.publishDonation(
            title = "Kerala Sadhya",
            foodCategory = "COOKED_MEALS",
            vegNonVeg = "VEG",
            portionsText = "100",
            unit = "PORTIONS",
            storageCondition = "HEATED_WARMER",
            allergens = listOf("DAIRY"),
            pickupAddress = "Marine Drive, Kochi",
            consumeByHours = 3.5,
            humanChecklistConfirmed = true,
            safetyGuidelinesConfirmed = true
        )
        advanceUntilIdle()
        assertEquals("don-new", vm.uiState.value.publishedDonation?.id)
        assertEquals("don-new", vm.uiState.value.donations.first().id)
    }

    @Test
    fun loadDonationDetailParsesTraceabilityAndUpdatesSelected() = runTest(testDispatcher) {
        val don = sampleDonation("don-42", "AVAILABLE")
        val event = TraceabilityEvent.fromMap(
            mapOf(
                "timestamp" to "2026-11-25T10:05:00Z",
                "event" to "DONATION_PUBLISHED",
                "actor_id" to "u-1",
                "human_confirmed" to true
            )
        )
        assertEquals("DONATION_PUBLISHED", event.event)
        assertTrue(event.summary.contains("human confirmed: true"))

        val fake = FakeDonorGateway(
            donationsResult = ApiResult.Success(listOf(don)),
            detailResult = ApiResult.Success(don),
            traceResult = ApiResult.Success(listOf(event))
        )
        val vm = DonorViewModel(fake)
        vm.loadDonationDetail("don-42")
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isDetailLoading)
        assertNull(vm.uiState.value.detailError)
        assertEquals("don-42", vm.uiState.value.selectedDonation?.id)
        assertEquals(1, vm.uiState.value.traceabilityEvents.size)
    }

    @Test
    fun packagedFoodValidationAndHomemadeIndividualPublishWork() = runTest(testDispatcher) {
        val homemadeDonation = sampleDonation("don-home-1", "AVAILABLE").copy(
            donorOrgId = null,
            donorOrgName = "Household Donor • Kochi",
            donorType = "INDIVIDUAL",
            foodSourceType = "HOMEMADE",
            donorDisplayLabel = "Household Donor • Kochi"
        )
        val fake = FakeDonorGateway(
            donationsResult = ApiResult.Success(emptyList()),
            publishResult = ApiResult.Success(homemadeDonation)
        )
        val vm = DonorViewModel(fake)

        // Packaged without unopened confirmation fails
        vm.publishDonation(
            title = "Packaged Whole Wheat Biscuits",
            foodCategory = "PACKAGED_DRY",
            vegNonVeg = "VEG",
            portionsText = "15",
            unit = "PACKS",
            storageCondition = "AMBIENT",
            allergens = listOf("GLUTEN"),
            pickupAddress = "Panampilly Nagar, Kochi",
            consumeByHours = 24.0,
            humanChecklistConfirmed = true,
            safetyGuidelinesConfirmed = true,
            foodSourceType = "PACKAGED_UNOPENED",
            isUnopenedPackaged = false,
            packageExpiryDays = 14
        )
        assertTrue(vm.uiState.value.publishError!!.contains("unopened"))
        assertNull(vm.uiState.value.publishedDonation)

        // Packaged without future expiry days fails
        vm.publishDonation(
            title = "Packaged Whole Wheat Biscuits",
            foodCategory = "PACKAGED_DRY",
            vegNonVeg = "VEG",
            portionsText = "15",
            unit = "PACKS",
            storageCondition = "AMBIENT",
            allergens = listOf("GLUTEN"),
            pickupAddress = "Panampilly Nagar, Kochi",
            consumeByHours = 24.0,
            humanChecklistConfirmed = true,
            safetyGuidelinesConfirmed = true,
            foodSourceType = "PACKAGED_UNOPENED",
            isUnopenedPackaged = true,
            packageExpiryDays = 0
        )
        assertTrue(vm.uiState.value.publishError!!.contains("expiry"))

        // Homemade household donation succeeds cleanly
        vm.publishDonation(
            title = "Homemade Appam & Stew",
            foodCategory = "COOKED_MEALS",
            vegNonVeg = "VEG",
            portionsText = "12",
            unit = "PORTIONS",
            storageCondition = "AMBIENT",
            allergens = emptyList(),
            pickupAddress = "Panampilly Nagar, Kochi",
            consumeByHours = 4.0,
            humanChecklistConfirmed = true,
            safetyGuidelinesConfirmed = true,
            foodSourceType = "HOMEMADE",
            donorDropoffPossible = true
        )
        advanceUntilIdle()
        assertEquals("don-home-1", vm.uiState.value.publishedDonation?.id)
        assertEquals("INDIVIDUAL", vm.uiState.value.publishedDonation?.donorType)
        assertEquals("Homemade", vm.uiState.value.publishedDonation?.foodSourceDisplayLabel())
    }

    @Test
    fun publishDonationPreservesPickedMapCoordinatesAndAddress() = runTest(testDispatcher) {
        val fake = FakeDonorGateway(
            donationsResult = ApiResult.Success(emptyList()),
            publishResult = ApiResult.Success(
                sampleDonation(id = "don-map-1").copy(
                    pickupAddress = "Kakkanad Infopark Phase 1, Kochi",
                    latitude = 10.0159,
                    longitude = 76.3419,
                    donorCategory = "ORGANIZATION"
                )
            )
        )
        val vm = DonorViewModel(fake)
        vm.publishDonation(
            title = "College Fest Surplus Sadhya",
            foodCategory = "COOKED_MEALS",
            vegNonVeg = "VEG",
            portionsText = "80",
            unit = "PORTIONS",
            storageCondition = "HEATED_WARMER",
            allergens = emptyList(),
            pickupAddress = "Kakkanad Infopark Phase 1, Kochi",
            consumeByHours = 3.0,
            humanChecklistConfirmed = true,
            safetyGuidelinesConfirmed = true,
            latitude = 10.0159,
            longitude = 76.3419
        )
        advanceUntilIdle()

        assertEquals(10.0159, fake.lastLatitude ?: 0.0, 0.0001)
        assertEquals(76.3419, fake.lastLongitude ?: 0.0, 0.0001)
        assertEquals("Kakkanad Infopark Phase 1, Kochi", fake.lastPickupAddress)
        assertEquals("ORGANIZATION", vm.uiState.value.publishedDonation?.donorCategory)
    }

    @Test
    fun loadDonationDetailPopulatesDualChannelAllocationsAndBatches() = runTest(testDispatcher) {
        val alloc = AllocationWithBatchesDto(
            id = "alloc-1",
            donationId = "don-1",
            channelType = "DIRECT_VOLUNTEER",
            claimStatus = "DISTRIBUTED",
            volunteerUserId = "vol-1",
            volunteerName = "Arjun Menon",
            claimedQuantity = 10.0,
            collectedQuantity = 10.0,
            deliveredQuantity = 10.0,
            confirmedQuantity = 10.0,
            claimedPortions = 10,
            transportMode = "DIRECT_VOLUNTEER",
            batches = listOf(
                DistributionBatchDto(
                    id = "b-1",
                    allocationId = "alloc-1",
                    recipientGroupId = "grp-1",
                    recipientGroupName = "Vyttila Outreach",
                    quantityDistributed = 10.0,
                    estimatedPortions = 10,
                    status = "CONFIRMED"
                )
            )
        )
        val fake = FakeDonorGateway(
            donationsResult = ApiResult.Success(listOf(sampleDonation())),
            detailResult = ApiResult.Success(sampleDonation()),
            allocResult = ApiResult.Success(listOf(alloc))
        )
        val vm = DonorViewModel(fake)
        vm.loadDonationDetail("don-1")
        advanceUntilIdle()

        assertEquals(1, vm.uiState.value.allocations.size)
        assertEquals("DIRECT_VOLUNTEER", vm.uiState.value.allocations.first().channelType)
        assertEquals(10.0, vm.uiState.value.allocations.first().confirmedQuantity, 0.001)
    }

    @Test
    fun localPhotoUriUploadsBeforeAiDraftAndResolvesServerUrl() = runTest(testDispatcher) {
        val fake = FakeDonorGateway(
            donationsResult = ApiResult.Success(emptyList()),
            uploadResult = ApiResult.Success(
                PhotoUploadResponseDto(
                    photoUrl = "/uploads/donations/abc123.jpg",
                    fileName = "abc123.jpg",
                    mimeType = "image/jpeg",
                    fileSizeBytes = 4096L
                )
            ),
            aiResult = ApiResult.Success(
                AIDraftExtractionDto(
                    foodName = "Appam & Vegetable Stew",
                    suggestedCategory = "COOKED_MEALS",
                    suggestedVegNonVeg = "VEG",
                    suggestedQuantity = 25.0,
                    suggestedUnit = "PORTIONS",
                    suggestedPortions = 25,
                    advisoryNotes = "Packed cleanly",
                    disclaimer = "AI advisory only",
                    extractionSource = "GEMINI_VISION_ASSISTED"
                )
            )
        )
        val vm = DonorViewModel(fake)

        vm.analyzePhotoDraft("content://media/external/images/media/42", "Appam")
        advanceUntilIdle()

        assertEquals(1, fake.uploadCalls)
        assertEquals("content://media/external/images/media/42", fake.lastUploadedLocalUri)
        assertEquals(1, fake.analyzeCalls)
        assertEquals("/uploads/donations/abc123.jpg", fake.lastAnalyzedPhotoUrl)
        assertEquals("/uploads/donations/abc123.jpg", vm.uiState.value.resolvedPhotoUrl)
        assertEquals("GEMINI_VISION_ASSISTED", vm.uiState.value.aiExtraction?.extractionSource)
        assertFalse(vm.uiState.value.isUploadingPhoto)
        assertFalse(vm.uiState.value.isAnalyzingDraft)
        assertNull(vm.uiState.value.aiError)
    }

    @Test
    fun photoUploadHttpErrorFallsBackGracefullyToNotesHintAndLocalDraft() = runTest(testDispatcher) {
        val fakeWithRemoteNotes = FakeDonorGateway(
            donationsResult = ApiResult.Success(emptyList()),
            uploadResult = ApiResult.HttpError(413, "Image file exceeds maximum allowed size of 10 MB."),
            aiResult = ApiResult.Success(
                AIDraftExtractionDto(
                    foodName = "Kerala Sadhya Surplus",
                    suggestedCategory = "COOKED_MEALS",
                    suggestedVegNonVeg = "VEG",
                    suggestedQuantity = 80.0,
                    suggestedUnit = "PORTIONS",
                    suggestedPortions = 80,
                    advisoryNotes = "Hot warmer holding",
                    disclaimer = "AI advisory only",
                    extractionSource = "LOCAL_FOOD_DETECTOR"
                )
            )
        )
        val vmNotes = DonorViewModel(fakeWithRemoteNotes)

        vmNotes.analyzePhotoDraft("file:///data/user/0/org.foodbridge.app/cache/food_capture.jpg", "Sadhya")
        advanceUntilIdle()

        assertEquals(1, fakeWithRemoteNotes.uploadCalls)
        assertEquals(1, fakeWithRemoteNotes.analyzeCalls)
        assertEquals("", fakeWithRemoteNotes.lastAnalyzedPhotoUrl)
        assertFalse(vmNotes.uiState.value.isUploadingPhoto)
        assertFalse(vmNotes.uiState.value.isAnalyzingDraft)
        assertNull(vmNotes.uiState.value.aiError)
        assertEquals("Image file exceeds maximum allowed size of 10 MB.", vmNotes.uiState.value.photoUploadWarning)
        assertEquals("Kerala Sadhya Surplus", vmNotes.uiState.value.aiExtraction?.foodName)

        // When both upload and remote ai-draft fail, fall back to localAiDraftFallback without blocking
        val fakeBothFail = FakeDonorGateway(
            donationsResult = ApiResult.Success(emptyList()),
            uploadResult = ApiResult.HttpError(500, "Upload service error"),
            aiResult = ApiResult.HttpError(503, "AI offline")
        )
        val vmLocalFallback = DonorViewModel(fakeBothFail)
        vmLocalFallback.analyzePhotoDraft("/storage/emulated/0/DCIM/food.jpg", "Biryani")
        advanceUntilIdle()

        assertEquals(1, fakeBothFail.uploadCalls)
        assertEquals(1, fakeBothFail.analyzeCalls)
        assertNull(vmLocalFallback.uiState.value.aiError)
        assertEquals("Fallback Biryani", vmLocalFallback.uiState.value.aiExtraction?.foodName)
        assertEquals("Upload service error", vmLocalFallback.uiState.value.photoUploadWarning)
    }

    @Test
    fun photoUploadNetworkErrorFallsBackToLocalDraft() = runTest(testDispatcher) {
        val fake = FakeDonorGateway(
            donationsResult = ApiResult.Success(emptyList()),
            uploadResult = ApiResult.NetworkError(ConnectException("offline"), "Server unreachable")
        )
        val vm = DonorViewModel(fake)

        vm.analyzePhotoDraft("content://media/external/images/media/99", "Sadhya")
        advanceUntilIdle()

        assertEquals(1, fake.uploadCalls)
        assertEquals(0, fake.analyzeCalls)
        assertTrue(vm.uiState.value.isOffline)
        assertFalse(vm.uiState.value.isUploadingPhoto)
        assertFalse(vm.uiState.value.isAnalyzingDraft)
        assertNull(vm.uiState.value.aiError)
        assertNull(vm.uiState.value.resolvedPhotoUrl)
        assertEquals("Server unreachable", vm.uiState.value.photoUploadWarning)
        assertEquals("Fallback Biryani", vm.uiState.value.aiExtraction?.foodName)
    }

    @Test
    fun remotePresetUrlSkipsUploadAndResolvesMediaUrlsCorrectly() = runTest(testDispatcher) {
        val fake = FakeDonorGateway(
            donationsResult = ApiResult.Success(emptyList()),
            aiResult = ApiResult.Success(
                AIDraftExtractionDto(
                    foodName = "Vegetable Biryani",
                    suggestedCategory = "COOKED_MEALS",
                    suggestedVegNonVeg = "VEG",
                    suggestedQuantity = 100.0,
                    suggestedUnit = "PORTIONS",
                    suggestedPortions = 100,
                    advisoryNotes = "Hot warmer",
                    disclaimer = "AI advisory only"
                )
            )
        )
        val vm = DonorViewModel(fake)

        vm.analyzePhotoDraft("https://storage.foodbridge.in/demo/kerala-biryani.jpg", "Biryani")
        advanceUntilIdle()

        assertEquals(0, fake.uploadCalls)
        assertEquals(1, fake.analyzeCalls)
        assertEquals("https://storage.foodbridge.in/demo/kerala-biryani.jpg", fake.lastAnalyzedPhotoUrl)

        assertTrue(FoodBridgeRepository.isLocalPhotoUri("content://media/1"))
        assertTrue(FoodBridgeRepository.isLocalPhotoUri("file:///cache/cap.jpg"))
        assertTrue(FoodBridgeRepository.isLocalPhotoUri("/storage/emulated/0/Pictures/food.jpg"))
        assertTrue(FoodBridgeRepository.isLocalPhotoUri("/data/user/0/org.foodbridge.app/cache/cap.jpg"))
        assertFalse(FoodBridgeRepository.isLocalPhotoUri("/uploads/donations/abc.jpg"))
        assertFalse(FoodBridgeRepository.isLocalPhotoUri("https://storage.foodbridge.in/demo/a.jpg"))

        assertEquals("image/jpeg", FoodBridgeRepository.detectSupportedImageMime(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
        assertEquals("image/png", FoodBridgeRepository.detectSupportedImageMime(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)))
        assertNull(FoodBridgeRepository.detectSupportedImageMime(byteArrayOf(0x00, 0x01, 0x02, 0x03)))

        val part = FoodBridgeRepository.buildPhotoMultipartPart(
            PhotoUploadPayload("food.jpg", "image/jpeg", byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()))
        )
        assertTrue(part.headers?.get("Content-Disposition")?.contains("name=\"file\"") == true)

        RetrofitClient.baseUrl = "http://127.0.0.1:8000/"
        assertEquals(
            "http://127.0.0.1:8000/uploads/donations/abc.jpg",
            RetrofitClient.resolveMediaUrl("/uploads/donations/abc.jpg")
        )
        assertEquals(
            "https://storage.foodbridge.in/demo/a.jpg",
            RetrofitClient.resolveMediaUrl("https://storage.foodbridge.in/demo/a.jpg")
        )
    }
}
