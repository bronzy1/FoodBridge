package org.foodbridge.app.ui.screens.donor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.foodbridge.app.core.network.ApiResult
import org.foodbridge.app.data.models.AIDraftExtractionDto
import org.foodbridge.app.data.models.AllocationWithBatchesDto
import org.foodbridge.app.data.models.DonationDto
import org.foodbridge.app.data.models.ImpactMetricsDto
import org.foodbridge.app.data.models.PhotoUploadResponseDto
import org.foodbridge.app.data.models.TraceabilityEvent
import org.foodbridge.app.data.repository.FoodBridgeRepository

interface DonorGateway {
    suspend fun refreshDonations(): ApiResult<List<DonationDto>>
    suspend fun refreshImpact(): ApiResult<ImpactMetricsDto>
    suspend fun cancelDonation(donationId: String, reason: String): ApiResult<DonationDto>
    suspend fun getDonationDetail(donationId: String): ApiResult<DonationDto>
    suspend fun getDonationTraceability(donationId: String): ApiResult<List<TraceabilityEvent>>
    suspend fun getDonationAllocations(donationId: String): ApiResult<List<AllocationWithBatchesDto>> =
        ApiResult.Success(emptyList())
    fun isLocalPhotoUri(photoUrl: String): Boolean = FoodBridgeRepository.isLocalPhotoUri(photoUrl)
    suspend fun uploadDonationPhoto(localUri: String): ApiResult<PhotoUploadResponseDto> =
        ApiResult.HttpError(400, "Photo upload unavailable")
    suspend fun analyzePhotoDraft(photoUrl: String, notesHint: String): ApiResult<AIDraftExtractionDto>
    fun localAiDraftFallback(notesHint: String): AIDraftExtractionDto
    suspend fun createAndPublishDonation(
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
        foodSourceType: String = "COMMERCIAL_PREPARED",
        isUnopenedPackaged: Boolean? = null,
        packageExpiryDays: Int? = null,
        donorDropoffPossible: Boolean = false,
        latitude: Double = 8.5022,
        longitude: Double = 76.9522,
        allowedPathways: String = "BOTH"
    ): ApiResult<DonationDto>
    fun cachedDonations(): List<DonationDto>
    fun cachedImpact(): ImpactMetricsDto
}

object RepositoryDonorGateway : DonorGateway {
    override suspend fun refreshDonations(): ApiResult<List<DonationDto>> =
        FoodBridgeRepository.refreshDonationsResult()

    override suspend fun refreshImpact(): ApiResult<ImpactMetricsDto> =
        FoodBridgeRepository.refreshImpactMetricsResult()

    override suspend fun cancelDonation(donationId: String, reason: String): ApiResult<DonationDto> =
        FoodBridgeRepository.cancelDonationResult(donationId, reason)

    override suspend fun getDonationDetail(donationId: String): ApiResult<DonationDto> =
        FoodBridgeRepository.getDonationDetailResult(donationId)

    override suspend fun getDonationTraceability(donationId: String): ApiResult<List<TraceabilityEvent>> =
        FoodBridgeRepository.getDonationTraceabilityResult(donationId)

    override suspend fun getDonationAllocations(donationId: String): ApiResult<List<AllocationWithBatchesDto>> =
        FoodBridgeRepository.getDonationAllocationsResult(donationId)

    override fun isLocalPhotoUri(photoUrl: String): Boolean =
        FoodBridgeRepository.isLocalPhotoUri(photoUrl)

    override suspend fun uploadDonationPhoto(localUri: String): ApiResult<PhotoUploadResponseDto> =
        FoodBridgeRepository.uploadDonationPhotoResult(localUri)

    override suspend fun analyzePhotoDraft(photoUrl: String, notesHint: String): ApiResult<AIDraftExtractionDto> =
        FoodBridgeRepository.analyzePhotoDraftResult(photoUrl, notesHint)

    override fun localAiDraftFallback(notesHint: String): AIDraftExtractionDto =
        FoodBridgeRepository.localAiDraftFallback(notesHint)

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
    ): ApiResult<DonationDto> = FoodBridgeRepository.createAndPublishDonationResult(
        title = title,
        foodCategory = foodCategory,
        vegNonVeg = vegNonVeg,
        totalQuantity = totalQuantity,
        unit = unit,
        storageCondition = storageCondition,
        allergens = allergens,
        pickupAddress = pickupAddress,
        consumeByHours = consumeByHours,
        notes = notes,
        photoUrls = photoUrls,
        foodSourceType = foodSourceType,
        isUnopenedPackaged = isUnopenedPackaged,
        packageExpiryDays = packageExpiryDays,
        donorDropoffPossible = donorDropoffPossible,
        latitude = latitude,
        longitude = longitude,
        allowedPathways = allowedPathways
    )

    override fun cachedDonations(): List<DonationDto> =
        FoodBridgeRepository.donations.value

    override fun cachedImpact(): ImpactMetricsDto =
        FoodBridgeRepository.impactMetrics.value
}

data class DonorDashboardUiState(
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val donations: List<DonationDto> = emptyList(),
    val impactMetrics: ImpactMetricsDto? = null,
    val errorMessage: String? = null,
    val actionMessage: String? = null,
    val isOffline: Boolean = false,
    val isAnalyzingDraft: Boolean = false,
    val isUploadingPhoto: Boolean = false,
    val resolvedPhotoUrl: String? = null,
    val photoUploadWarning: String? = null,
    val aiExtraction: AIDraftExtractionDto? = null,
    val aiError: String? = null,
    val isPublishing: Boolean = false,
    val publishError: String? = null,
    val publishedDonation: DonationDto? = null,
    val isDetailLoading: Boolean = false,
    val detailError: String? = null,
    val selectedDonation: DonationDto? = null,
    val traceabilityEvents: List<TraceabilityEvent> = emptyList(),
    val allocations: List<AllocationWithBatchesDto> = emptyList()
)

class DonorViewModel(
    private val gateway: DonorGateway = RepositoryDonorGateway
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        DonorDashboardUiState(
            donations = gateway.cachedDonations(),
            impactMetrics = gateway.cachedImpact()
        )
    )
    val uiState: StateFlow<DonorDashboardUiState> = _uiState.asStateFlow()

    fun loadDashboard(isRefresh: Boolean = false) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = !isRefresh && it.donations.isEmpty(),
                    isRefreshing = isRefresh,
                    errorMessage = null
                )
            }

            val donationsResult = gateway.refreshDonations()
            val impactResult = gateway.refreshImpact()

            when (donationsResult) {
                is ApiResult.Success -> {
                    val impact = (impactResult as? ApiResult.Success)?.data ?: _uiState.value.impactMetrics
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            donations = donationsResult.data,
                            impactMetrics = impact,
                            errorMessage = null,
                            isOffline = false
                        )
                    }
                }
                is ApiResult.HttpError -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = donationsResult.detail,
                            isOffline = false
                        )
                    }
                }
                is ApiResult.NetworkError -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            donations = gateway.cachedDonations(),
                            errorMessage = if (gateway.cachedDonations().isEmpty()) donationsResult.message else null,
                            isOffline = true
                        )
                    }
                }
            }
        }
    }

    fun cancelDonation(donationId: String, reason: String) {
        if (reason.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Please provide a reason for cancellation.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, errorMessage = null, actionMessage = null) }
            when (val res = gateway.cancelDonation(donationId, reason)) {
                is ApiResult.Success -> {
                    val updatedList = _uiState.value.donations.map {
                        if (it.id == res.data.id) res.data else it
                    }
                    _uiState.update {
                        it.copy(
                            isRefreshing = false,
                            donations = updatedList,
                            selectedDonation = if (it.selectedDonation?.id == res.data.id) res.data else it.selectedDonation,
                            actionMessage = "Donation cancelled successfully."
                        )
                    }
                    if (_uiState.value.selectedDonation?.id == res.data.id) {
                        val traceRes = gateway.getDonationTraceability(res.data.id)
                        if (traceRes is ApiResult.Success) {
                            _uiState.update { it.copy(traceabilityEvents = traceRes.data) }
                        }
                    }
                }
                is ApiResult.HttpError -> {
                    _uiState.update {
                        it.copy(isRefreshing = false, errorMessage = res.detail)
                    }
                }
                is ApiResult.NetworkError -> {
                    _uiState.update {
                        it.copy(isRefreshing = false, errorMessage = res.message, isOffline = true)
                    }
                }
            }
        }
    }

    fun analyzePhotoDraft(photoUrl: String, notesHint: String) {
        viewModelScope.launch {
            val needsUpload = gateway.isLocalPhotoUri(photoUrl)
            _uiState.update {
                it.copy(
                    isUploadingPhoto = needsUpload,
                    isAnalyzingDraft = true,
                    aiError = null,
                    photoUploadWarning = null,
                    aiExtraction = null,
                    resolvedPhotoUrl = photoUrl
                )
            }

            var targetPhotoUrl = photoUrl
            var uploadFailed = false
            if (needsUpload) {
                when (val uploadRes = gateway.uploadDonationPhoto(photoUrl)) {
                    is ApiResult.Success -> {
                        targetPhotoUrl = uploadRes.data.photoUrl
                        _uiState.update {
                            it.copy(
                                isUploadingPhoto = false,
                                resolvedPhotoUrl = targetPhotoUrl
                            )
                        }
                    }
                    is ApiResult.HttpError -> {
                        uploadFailed = true
                        targetPhotoUrl = ""
                        _uiState.update {
                            it.copy(
                                isUploadingPhoto = false,
                                resolvedPhotoUrl = null,
                                photoUploadWarning = uploadRes.detail
                            )
                        }
                    }
                    is ApiResult.NetworkError -> {
                        _uiState.update {
                            it.copy(
                                isUploadingPhoto = false,
                                isAnalyzingDraft = false,
                                resolvedPhotoUrl = null,
                                photoUploadWarning = uploadRes.message,
                                aiError = null,
                                aiExtraction = gateway.localAiDraftFallback(notesHint),
                                isOffline = true
                            )
                        }
                        return@launch
                    }
                }
            }

            when (val res = gateway.analyzePhotoDraft(targetPhotoUrl, notesHint)) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isUploadingPhoto = false,
                            isAnalyzingDraft = false,
                            aiExtraction = res.data,
                            aiError = null,
                            resolvedPhotoUrl = targetPhotoUrl.takeIf { url -> url.isNotBlank() }
                        )
                    }
                }
                is ApiResult.HttpError -> {
                    if (uploadFailed) {
                        _uiState.update {
                            it.copy(
                                isUploadingPhoto = false,
                                isAnalyzingDraft = false,
                                aiError = null,
                                aiExtraction = gateway.localAiDraftFallback(notesHint)
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isUploadingPhoto = false,
                                isAnalyzingDraft = false,
                                aiError = res.detail
                            )
                        }
                    }
                }
                is ApiResult.NetworkError -> {
                    if (uploadFailed) {
                        _uiState.update {
                            it.copy(
                                isUploadingPhoto = false,
                                isAnalyzingDraft = false,
                                aiError = null,
                                aiExtraction = gateway.localAiDraftFallback(notesHint),
                                isOffline = true
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isUploadingPhoto = false,
                                isAnalyzingDraft = false,
                                aiError = res.message,
                                isOffline = true
                            )
                        }
                    }
                }
            }
        }
    }

    fun applyOfflineAiFallback(notesHint: String) {
        _uiState.update {
            it.copy(
                isAnalyzingDraft = false,
                aiError = null,
                photoUploadWarning = null,
                aiExtraction = gateway.localAiDraftFallback(notesHint)
            )
        }
    }

    fun publishDonation(
        title: String,
        foodCategory: String,
        vegNonVeg: String,
        portionsText: String,
        unit: String,
        storageCondition: String,
        allergens: List<String>,
        pickupAddress: String,
        consumeByHours: Double,
        humanChecklistConfirmed: Boolean,
        safetyGuidelinesConfirmed: Boolean,
        notes: String = "Published via FoodBridge Android",
        photoUrls: List<String> = emptyList(),
        foodSourceType: String = "COMMERCIAL_PREPARED",
        isUnopenedPackaged: Boolean? = null,
        packageExpiryDays: Int? = null,
        donorDropoffPossible: Boolean = false,
        latitude: Double = 8.5022,
        longitude: Double = 76.9522,
        allowedPathways: String = "BOTH"
    ) {
        val qty = portionsText.trim().toDoubleOrNull()
        val normalizedSource = foodSourceType.trim().uppercase()
        when {
            title.trim().length < 3 -> {
                _uiState.update { it.copy(publishError = "Please enter a descriptive food title (at least 3 characters).") }
                return
            }
            qty == null || qty <= 0.0 -> {
                _uiState.update { it.copy(publishError = "Quantity must be greater than 0.") }
                return
            }
            consumeByHours < 0.5 -> {
                _uiState.update { it.copy(publishError = "Consume-by window must be at least 0.5 hours.") }
                return
            }
            pickupAddress.trim().length < 5 -> {
                _uiState.update { it.copy(publishError = "Please enter a complete pickup address or area.") }
                return
            }
            normalizedSource == "PACKAGED_UNOPENED" && isUnopenedPackaged != true -> {
                _uiState.update { it.copy(publishError = "Please confirm that packaged food is unopened and factory sealed.") }
                return
            }
            normalizedSource == "PACKAGED_UNOPENED" && (packageExpiryDays ?: 0) < 1 -> {
                _uiState.update { it.copy(publishError = "Packaged food must have a future best-before / expiry date (at least 1 day).") }
                return
            }
            !humanChecklistConfirmed || !safetyGuidelinesConfirmed -> {
                _uiState.update { it.copy(publishError = "Both human safety checklist confirmations are mandatory.") }
                return
            }
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isPublishing = true, publishError = null, publishedDonation = null) }
            when (
                val res = gateway.createAndPublishDonation(
                    title = title,
                    foodCategory = foodCategory,
                    vegNonVeg = vegNonVeg,
                    totalQuantity = qty!!,
                    unit = unit,
                    storageCondition = storageCondition,
                    allergens = allergens,
                    pickupAddress = pickupAddress,
                    consumeByHours = consumeByHours,
                    notes = notes,
                    photoUrls = photoUrls,
                    foodSourceType = normalizedSource,
                    isUnopenedPackaged = isUnopenedPackaged,
                    packageExpiryDays = packageExpiryDays,
                    donorDropoffPossible = donorDropoffPossible,
                    latitude = latitude,
                    longitude = longitude,
                    allowedPathways = allowedPathways
                )
            ) {
                is ApiResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            isPublishing = false,
                            publishedDonation = res.data,
                            donations = listOf(res.data) + state.donations.filterNot { it.id == res.data.id },
                            actionMessage = "Surplus food published successfully."
                        )
                    }
                }
                is ApiResult.HttpError -> {
                    _uiState.update { it.copy(isPublishing = false, publishError = res.detail) }
                }
                is ApiResult.NetworkError -> {
                    _uiState.update { it.copy(isPublishing = false, publishError = res.message, isOffline = true) }
                }
            }
        }
    }

    fun loadDonationDetail(donationId: String) {
        viewModelScope.launch {
            val cached = gateway.cachedDonations().find { it.id == donationId }
            _uiState.update {
                it.copy(
                    isDetailLoading = cached == null,
                    detailError = null,
                    selectedDonation = cached,
                    traceabilityEvents = emptyList(),
                    allocations = emptyList()
                )
            }
            val detailRes = gateway.getDonationDetail(donationId)
            val traceRes = gateway.getDonationTraceability(donationId)
            val allocRes = gateway.getDonationAllocations(donationId)

            when (detailRes) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isDetailLoading = false,
                            selectedDonation = detailRes.data,
                            traceabilityEvents = (traceRes as? ApiResult.Success)?.data ?: it.traceabilityEvents,
                            allocations = (allocRes as? ApiResult.Success)?.data ?: it.allocations,
                            detailError = null
                        )
                    }
                }
                is ApiResult.HttpError -> {
                    _uiState.update {
                        it.copy(
                            isDetailLoading = false,
                            detailError = if (it.selectedDonation == null) detailRes.detail else null
                        )
                    }
                }
                is ApiResult.NetworkError -> {
                    _uiState.update {
                        it.copy(
                            isDetailLoading = false,
                            isOffline = true,
                            detailError = if (it.selectedDonation == null) detailRes.message else null
                        )
                    }
                }
            }
        }
    }

    fun resetPublishedFlag() {
        _uiState.update { it.copy(publishedDonation = null, publishError = null) }
    }

    fun clearMessages() {
        _uiState.update {
            it.copy(
                errorMessage = null,
                actionMessage = null,
                publishError = null,
                aiError = null,
                photoUploadWarning = null
            )
        }
    }
}
