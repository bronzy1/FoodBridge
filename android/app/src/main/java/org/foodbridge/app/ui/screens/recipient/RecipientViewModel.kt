package org.foodbridge.app.ui.screens.recipient

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.foodbridge.app.core.network.ApiResult
import org.foodbridge.app.core.util.TimeUtils
import org.foodbridge.app.data.models.ClaimDto
import org.foodbridge.app.data.models.DistributionBatchDto
import org.foodbridge.app.data.models.DonationDto
import org.foodbridge.app.data.models.RankedOfferDto
import org.foodbridge.app.data.models.RecipientGroupDto
import org.foodbridge.app.data.models.SafetyFlagResponseDto
import org.foodbridge.app.data.repository.FoodBridgeRepository

interface RecipientGateway {
    suspend fun getRankedOffers(): ApiResult<List<RankedOfferDto>>
    suspend fun refreshMyClaims(): ApiResult<List<ClaimDto>>
    suspend fun getDonationDetail(donationId: String): ApiResult<DonationDto>
    suspend fun claimDonation(donationId: String, claimedPortions: Int, transportMode: String): ApiResult<ClaimDto>
    suspend fun verifyHandover(
        claimId: String,
        accepted: Boolean,
        rejectionReason: String?,
        temperatureReading: Double?,
        inspectorName: String
    ): ApiResult<ClaimDto>
    suspend fun reportDonationSafety(
        donationId: String,
        flagType: String,
        severity: String,
        description: String
    ): ApiResult<SafetyFlagResponseDto>
    suspend fun listRecipientGroups(): ApiResult<List<RecipientGroupDto>> = ApiResult.Success(emptyList())
    suspend fun listMyBatches(): ApiResult<List<DistributionBatchDto>> = ApiResult.Success(emptyList())
    suspend fun createDistributionBatch(
        allocationId: String,
        recipientGroupId: String,
        quantity: Double,
        portions: Int,
        notes: String?
    ): ApiResult<DistributionBatchDto> = ApiResult.HttpError(501, "Unimplemented")
    suspend fun confirmDistributionBatch(batchId: String): ApiResult<DistributionBatchDto> =
        ApiResult.HttpError(501, "Unimplemented")
    fun cachedOffers(): List<RankedOfferDto>
    fun cachedClaims(): List<ClaimDto>
    fun cachedDonationById(id: String): DonationDto?
}

object RepositoryRecipientGateway : RecipientGateway {
    override suspend fun getRankedOffers(): ApiResult<List<RankedOfferDto>> =
        FoodBridgeRepository.getRankedOffersResult()

    override suspend fun refreshMyClaims(): ApiResult<List<ClaimDto>> =
        FoodBridgeRepository.refreshMyClaimsResult()

    override suspend fun getDonationDetail(donationId: String): ApiResult<DonationDto> =
        FoodBridgeRepository.getDonationDetailResult(donationId)

    override suspend fun claimDonation(
        donationId: String,
        claimedPortions: Int,
        transportMode: String
    ): ApiResult<ClaimDto> =
        FoodBridgeRepository.claimDonationResult(donationId, claimedPortions, transportMode)

    override suspend fun verifyHandover(
        claimId: String,
        accepted: Boolean,
        rejectionReason: String?,
        temperatureReading: Double?,
        inspectorName: String
    ): ApiResult<ClaimDto> =
        FoodBridgeRepository.verifyHandoverResult(
            claimId = claimId,
            accepted = accepted,
            rejectionReason = rejectionReason,
            temperatureReading = temperatureReading,
            inspectorName = inspectorName
        )

    override suspend fun reportDonationSafety(
        donationId: String,
        flagType: String,
        severity: String,
        description: String
    ): ApiResult<SafetyFlagResponseDto> =
        FoodBridgeRepository.reportDonationSafetyResult(
            donationId = donationId,
            flagType = flagType,
            severity = severity,
            description = description
        )

    override suspend fun listRecipientGroups(): ApiResult<List<RecipientGroupDto>> =
        FoodBridgeRepository.listRecipientGroupsResult()

    override suspend fun listMyBatches(): ApiResult<List<DistributionBatchDto>> =
        FoodBridgeRepository.listMyDistributionBatchesResult()

    override suspend fun createDistributionBatch(
        allocationId: String,
        recipientGroupId: String,
        quantity: Double,
        portions: Int,
        notes: String?
    ): ApiResult<DistributionBatchDto> = FoodBridgeRepository.createDistributionBatchResult(
        allocationId = allocationId,
        recipientGroupId = recipientGroupId,
        quantity = quantity,
        portions = portions,
        notes = notes
    )

    override suspend fun confirmDistributionBatch(batchId: String): ApiResult<DistributionBatchDto> =
        FoodBridgeRepository.confirmDistributionBatchResult(batchId)

    override fun cachedOffers(): List<RankedOfferDto> =
        FoodBridgeRepository.rankedOffers.value

    override fun cachedClaims(): List<ClaimDto> =
        FoodBridgeRepository.myClaims.value

    override fun cachedDonationById(id: String): DonationDto? =
        FoodBridgeRepository.getDonationById(id)
}

data class RecipientUiState(
    val isLoadingClaims: Boolean = false,
    val isLoadingOffers: Boolean = false,
    val isLoadingDetail: Boolean = false,
    val isSubmittingClaim: Boolean = false,
    val isSubmittingHandover: Boolean = false,
    val isSubmittingReport: Boolean = false,
    val isOffline: Boolean = false,
    val myClaims: List<ClaimDto> = emptyList(),
    val rankedOffers: List<RankedOfferDto> = emptyList(),
    val selectedMapOfferId: String? = null,
    val selectedOffer: RankedOfferDto? = null,
    val selectedDonation: DonationDto? = null,
    val selectedClaim: ClaimDto? = null,
    val searchQuery: String = "",
    val filterVegOnly: Boolean = false,
    val filterUrgentOnly: Boolean = false,
    val filterFoodType: String = "ALL", // ALL, COOKED_MEALS, BAKERY, PACKAGED_DRY
    val filterPathway: String = "ALL", // ALL, ORGANIZATION, INDIVIDUAL, BOTH
    val filterDeadlineHours: Int? = null, // null = Any, 2 = <2h, 6 = <6h
    val claimsError: String? = null,
    val offersError: String? = null,
    val claimError: String? = null,
    val handoverError: String? = null,
    val reportError: String? = null,
    val createdClaim: ClaimDto? = null,
    val handoverCompletedClaim: ClaimDto? = null,
    val reportSuccessMessage: String? = null,
    val recipientGroups: List<RecipientGroupDto> = emptyList(),
    val distributionBatches: List<DistributionBatchDto> = emptyList(),
    val isSubmittingBatch: Boolean = false,
    val batchError: String? = null,
    val batchSuccessMessage: String? = null
) {
    val filteredOffers: List<RankedOfferDto>
        get() = rankedOffers.filter { offer ->
            val matchesSearch = searchQuery.isBlank() ||
                offer.donation.title.contains(searchQuery, ignoreCase = true) ||
                (offer.donation.donorOrgName ?: "").contains(searchQuery, ignoreCase = true) ||
                offer.donation.pickupAddress.contains(searchQuery, ignoreCase = true)
            val matchesVeg = !filterVegOnly || offer.donation.vegNonVeg.equals("VEG", ignoreCase = true)
            val hoursLeft = TimeUtils.hoursRemainingFromNow(offer.donation.consumeByTimestamp)
            val matchesUrgent = !filterUrgentOnly || hoursLeft < 2.0
            val matchesDeadline = filterDeadlineHours == null || hoursLeft <= filterDeadlineHours.toDouble()
            val matchesFoodType = filterFoodType == "ALL" ||
                offer.donation.foodCategory.equals(filterFoodType, ignoreCase = true) ||
                (filterFoodType == "BAKERY" && offer.donation.foodCategory.contains("BAKERY", ignoreCase = true)) ||
                (filterFoodType == "PACKAGED_DRY" && offer.donation.foodSourceType.equals("PACKAGED_UNOPENED", ignoreCase = true))
            val pathwayTag = when {
                offer.donation.additionalNotes?.contains("[Pathway: INDIVIDUAL]", ignoreCase = true) == true -> "INDIVIDUAL"
                offer.donation.additionalNotes?.contains("[Pathway: ORGANIZATION]", ignoreCase = true) == true -> "ORGANIZATION"
                else -> "BOTH"
            }
            val matchesPathway = filterPathway == "ALL" ||
                filterPathway == "BOTH" ||
                pathwayTag == "BOTH" ||
                pathwayTag == filterPathway
            matchesSearch && matchesVeg && matchesUrgent && matchesDeadline && matchesFoodType && matchesPathway
        }
}

class RecipientViewModel(
    private val gateway: RecipientGateway = RepositoryRecipientGateway
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        RecipientUiState(
            myClaims = gateway.cachedClaims(),
            rankedOffers = gateway.cachedOffers()
        )
    )
    val uiState: StateFlow<RecipientUiState> = _uiState.asStateFlow()

    fun loadDashboard() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingClaims = it.myClaims.isEmpty(),
                    claimsError = null
                )
            }
            when (val res = gateway.refreshMyClaims()) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoadingClaims = false,
                            myClaims = res.data,
                            claimsError = null,
                            isOffline = false
                        )
                    }
                }
                is ApiResult.HttpError -> {
                    _uiState.update {
                        it.copy(isLoadingClaims = false, claimsError = res.detail, isOffline = false)
                    }
                }
                is ApiResult.NetworkError -> {
                    _uiState.update {
                        it.copy(
                            isLoadingClaims = false,
                            myClaims = gateway.cachedClaims(),
                            claimsError = if (gateway.cachedClaims().isEmpty()) res.message else null,
                            isOffline = true
                        )
                    }
                }
            }
        }
    }

    fun loadRankedOffers(isRefresh: Boolean = false) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingOffers = !isRefresh && it.rankedOffers.isEmpty(),
                    offersError = null
                )
            }
            when (val res = gateway.getRankedOffers()) {
                is ApiResult.Success -> {
                    _uiState.update { state ->
                        val nextSelected = state.selectedMapOfferId?.takeIf { id ->
                            res.data.any { it.donation.id == id }
                        } ?: res.data.firstOrNull()?.donation?.id
                        state.copy(
                            isLoadingOffers = false,
                            rankedOffers = res.data,
                            selectedMapOfferId = nextSelected,
                            offersError = null,
                            isOffline = false
                        )
                    }
                }
                is ApiResult.HttpError -> {
                    _uiState.update {
                        it.copy(isLoadingOffers = false, offersError = res.detail, isOffline = false)
                    }
                }
                is ApiResult.NetworkError -> {
                    _uiState.update {
                        it.copy(
                            isLoadingOffers = false,
                            rankedOffers = gateway.cachedOffers(),
                            offersError = if (gateway.cachedOffers().isEmpty()) res.message else null,
                            isOffline = true
                        )
                    }
                }
            }
        }
    }

    fun selectMapOffer(donationId: String?) {
        _uiState.update { it.copy(selectedMapOfferId = donationId) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun toggleVegFilter() {
        _uiState.update { it.copy(filterVegOnly = !it.filterVegOnly) }
    }

    fun toggleUrgentFilter() {
        _uiState.update { it.copy(filterUrgentOnly = !it.filterUrgentOnly) }
    }

    fun setFoodTypeFilter(foodType: String) {
        _uiState.update { it.copy(filterFoodType = foodType.uppercase()) }
    }

    fun setPathwayFilter(pathway: String) {
        _uiState.update { it.copy(filterPathway = pathway.uppercase()) }
    }

    fun setDeadlineFilter(hours: Int?) {
        _uiState.update { it.copy(filterDeadlineHours = hours) }
    }

    fun loadOfferDetail(donationId: String) {
        val offerFromState = _uiState.value.rankedOffers.find { it.donation.id == donationId }
            ?: gateway.cachedOffers().find { it.donation.id == donationId }
        val cachedDonation = offerFromState?.donation ?: gateway.cachedDonationById(donationId)

        _uiState.update {
            it.copy(
                selectedOffer = offerFromState,
                selectedDonation = cachedDonation,
                isLoadingDetail = cachedDonation == null,
                offersError = null
            )
        }

        viewModelScope.launch {
            if (offerFromState == null) {
                val offersRes = gateway.getRankedOffers()
                if (offersRes is ApiResult.Success) {
                    val matched = offersRes.data.find { it.donation.id == donationId }
                    if (matched != null) {
                        _uiState.update {
                            it.copy(
                                isLoadingDetail = false,
                                rankedOffers = offersRes.data,
                                selectedOffer = matched,
                                selectedDonation = matched.donation
                            )
                        }
                        return@launch
                    }
                }
            }

            when (val detailRes = gateway.getDonationDetail(donationId)) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoadingDetail = false,
                            selectedDonation = detailRes.data
                        )
                    }
                }
                is ApiResult.HttpError -> {
                    _uiState.update {
                        it.copy(
                            isLoadingDetail = false,
                            offersError = if (it.selectedDonation == null) detailRes.detail else null
                        )
                    }
                }
                is ApiResult.NetworkError -> {
                    _uiState.update {
                        it.copy(
                            isLoadingDetail = false,
                            isOffline = true,
                            offersError = if (it.selectedDonation == null) detailRes.message else null
                        )
                    }
                }
            }
        }
    }

    fun loadClaimDetail(claimId: String) {
        val local = _uiState.value.myClaims.find { it.id == claimId }
            ?: gateway.cachedClaims().find { it.id == claimId }
        val localDonation = local?.let { gateway.cachedDonationById(it.donationId) }
        _uiState.update {
            it.copy(selectedClaim = local, selectedDonation = localDonation ?: it.selectedDonation)
        }

        viewModelScope.launch {
            val claimsRes = gateway.refreshMyClaims()
            if (claimsRes is ApiResult.Success) {
                val matched = claimsRes.data.find { it.id == claimId }
                val don = matched?.let { c ->
                    when (val dRes = gateway.getDonationDetail(c.donationId)) {
                        is ApiResult.Success -> dRes.data
                        else -> gateway.cachedDonationById(c.donationId)
                    }
                }
                _uiState.update {
                    it.copy(
                        myClaims = claimsRes.data,
                        selectedClaim = matched ?: it.selectedClaim,
                        selectedDonation = don ?: it.selectedDonation
                    )
                }
            }
        }
    }

    fun submitClaim(
        donationId: String,
        portions: Int,
        maxAvailable: Int,
        transportMode: String
    ) {
        when {
            portions <= 0 -> {
                _uiState.update { it.copy(claimError = "Claim quantity must be at least 1 portion.") }
                return
            }
            maxAvailable <= 0 -> {
                _uiState.update { it.copy(claimError = "No remaining portions available to claim.") }
                return
            }
            portions > maxAvailable -> {
                _uiState.update {
                    it.copy(claimError = "Requested $portions portions exceeds remaining $maxAvailable available.")
                }
                return
            }
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingClaim = true, claimError = null, createdClaim = null) }
            when (val res = gateway.claimDonation(donationId, portions, transportMode)) {
                is ApiResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            isSubmittingClaim = false,
                            createdClaim = res.data,
                            myClaims = listOf(res.data) + state.myClaims.filterNot { it.id == res.data.id },
                            claimError = null
                        )
                    }
                }
                is ApiResult.HttpError -> {
                    // On 409 Conflict or any error, refresh offers so remaining quantities update immediately
                    if (res.code == 409) {
                        val offersRes = gateway.getRankedOffers()
                        val detailRes = gateway.getDonationDetail(donationId)
                        _uiState.update { state ->
                            state.copy(
                                isSubmittingClaim = false,
                                claimError = res.detail,
                                rankedOffers = (offersRes as? ApiResult.Success)?.data ?: state.rankedOffers,
                                selectedDonation = (detailRes as? ApiResult.Success)?.data ?: state.selectedDonation
                            )
                        }
                    } else {
                        _uiState.update { it.copy(isSubmittingClaim = false, claimError = res.detail) }
                    }
                }
                is ApiResult.NetworkError -> {
                    _uiState.update {
                        it.copy(isSubmittingClaim = false, claimError = res.message, isOffline = true)
                    }
                }
            }
        }
    }

    fun submitHandoverVerification(
        claimId: String,
        accepted: Boolean,
        rejectionReason: String,
        temperatureText: String,
        inspectorName: String,
        sanitaryConfirmed: Boolean
    ) {
        val temp = temperatureText.trim().toDoubleOrNull()
        when {
            inspectorName.trim().length < 2 -> {
                _uiState.update { it.copy(handoverError = "Please enter the inspecting recipient's name.") }
                return
            }
            temp == null || temp < -25.0 || temp > 100.0 -> {
                _uiState.update { it.copy(handoverError = "Enter a valid food temperature between -25°C and 100°C.") }
                return
            }
            accepted && !sanitaryConfirmed -> {
                _uiState.update { it.copy(handoverError = "Confirm sensory & sanitary inspection before accepting.") }
                return
            }
            !accepted && rejectionReason.trim().length < 5 -> {
                _uiState.update { it.copy(handoverError = "A detailed rejection reason (min 5 chars) is mandatory.") }
                return
            }
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(isSubmittingHandover = true, handoverError = null, handoverCompletedClaim = null)
            }
            when (
                val res = gateway.verifyHandover(
                    claimId = claimId,
                    accepted = accepted,
                    rejectionReason = if (accepted) null else rejectionReason.trim(),
                    temperatureReading = temp,
                    inspectorName = inspectorName.trim()
                )
            ) {
                is ApiResult.Success -> {
                    val updated = res.data
                    _uiState.update { state ->
                        state.copy(
                            isSubmittingHandover = false,
                            handoverCompletedClaim = updated,
                            selectedClaim = updated,
                            myClaims = state.myClaims.map { if (it.id == updated.id) updated else it }
                        )
                    }
                }
                is ApiResult.HttpError -> {
                    _uiState.update { it.copy(isSubmittingHandover = false, handoverError = res.detail) }
                }
                is ApiResult.NetworkError -> {
                    _uiState.update {
                        it.copy(isSubmittingHandover = false, handoverError = res.message, isOffline = true)
                    }
                }
            }
        }
    }

    fun reportSafetyConcern(
        donationId: String,
        flagType: String = "FOOD_SAFETY_CONCERN",
        severity: String = "HIGH",
        description: String
    ) {
        val cleanDesc = description.trim()
        if (cleanDesc.length < 5) {
            _uiState.update { it.copy(reportError = "Please describe the safety concern (at least 5 characters).") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingReport = true, reportError = null, reportSuccessMessage = null) }
            when (val res = gateway.reportDonationSafety(donationId, flagType, severity, cleanDesc)) {
                is ApiResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            isSubmittingReport = false,
                            rankedOffers = state.rankedOffers.filterNot { it.donation.id == donationId },
                            selectedDonation = state.selectedDonation?.let {
                                if (it.id == donationId) it.copy(safetyFlagCount = res.data.safetyFlagCount) else it
                            },
                            reportSuccessMessage = "Safety concern reported. Admin notified and offer removed from active feed."
                        )
                    }
                }
                is ApiResult.HttpError -> {
                    _uiState.update { it.copy(isSubmittingReport = false, reportError = res.detail) }
                }
                is ApiResult.NetworkError -> {
                    _uiState.update { it.copy(isSubmittingReport = false, reportError = res.message, isOffline = true) }
                }
            }
        }
    }

    fun resetClaimFlags() {
        _uiState.update { it.copy(createdClaim = null, claimError = null) }
    }

    fun resetHandoverFlags() {
        _uiState.update { it.copy(handoverCompletedClaim = null, handoverError = null) }
    }

    fun resetReportFlags() {
        _uiState.update { it.copy(reportError = null, reportSuccessMessage = null) }
    }

    fun clearErrors() {
        _uiState.update {
            it.copy(
                claimsError = null,
                offersError = null,
                claimError = null,
                handoverError = null,
                reportError = null,
                batchError = null,
                batchSuccessMessage = null
            )
        }
    }

    fun loadBatchesAndGroups() {
        viewModelScope.launch {
            val gRes = gateway.listRecipientGroups()
            val bRes = gateway.listMyBatches()
            _uiState.update { state ->
                state.copy(
                    recipientGroups = (gRes as? ApiResult.Success)?.data ?: state.recipientGroups,
                    distributionBatches = (bRes as? ApiResult.Success)?.data ?: state.distributionBatches
                )
            }
        }
    }

    fun submitDistributionBatch(
        allocationId: String,
        recipientGroupId: String,
        quantityText: String,
        notes: String
    ) {
        val qty = quantityText.trim().toDoubleOrNull()
        val alloc = _uiState.value.myClaims.find { it.id == allocationId } ?: _uiState.value.selectedClaim
        val existingSum = _uiState.value.distributionBatches
            .filter { it.allocationId == allocationId && it.status != "CANCELLED" }
            .sumOf { it.quantityDistributed }
        val ceiling = alloc?.let {
            if (it.deliveredQuantity > 0) it.deliveredQuantity else it.claimedQuantity
        } ?: Double.MAX_VALUE

        when {
            recipientGroupId.isBlank() -> {
                _uiState.update { it.copy(batchError = "Please select a community group.") }
                return
            }
            qty == null || qty <= 0.0 -> {
                _uiState.update { it.copy(batchError = "Batch quantity must be greater than zero.") }
                return
            }
            existingSum + qty > ceiling + 0.0001 -> {
                val rem = (ceiling - existingSum).coerceAtLeast(0.0).toInt()
                _uiState.update { it.copy(batchError = "Batch quantity exceeds remaining unbatched portions ($rem left).") }
                return
            }
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingBatch = true, batchError = null, batchSuccessMessage = null) }
            when (
                val res = gateway.createDistributionBatch(
                    allocationId = allocationId,
                    recipientGroupId = recipientGroupId,
                    quantity = qty!!,
                    portions = qty.toInt().coerceAtLeast(1),
                    notes = notes
                )
            ) {
                is ApiResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            isSubmittingBatch = false,
                            distributionBatches = listOf(res.data) + state.distributionBatches,
                            batchSuccessMessage = "Distribution batch logged for community group."
                        )
                    }
                }
                is ApiResult.HttpError -> {
                    _uiState.update { it.copy(isSubmittingBatch = false, batchError = res.detail) }
                }
                is ApiResult.NetworkError -> {
                    _uiState.update { it.copy(isSubmittingBatch = false, batchError = res.message, isOffline = true) }
                }
            }
        }
    }

    fun confirmDistributionBatch(batchId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingBatch = true, batchError = null, batchSuccessMessage = null) }
            when (val res = gateway.confirmDistributionBatch(batchId)) {
                is ApiResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            isSubmittingBatch = false,
                            distributionBatches = state.distributionBatches.map { if (it.id == batchId) res.data else it },
                            batchSuccessMessage = "Batch confirmed and added to verified community impact."
                        )
                    }
                }
                is ApiResult.HttpError -> {
                    _uiState.update { it.copy(isSubmittingBatch = false, batchError = res.detail) }
                }
                is ApiResult.NetworkError -> {
                    _uiState.update { it.copy(isSubmittingBatch = false, batchError = res.message, isOffline = true) }
                }
            }
        }
    }
}
