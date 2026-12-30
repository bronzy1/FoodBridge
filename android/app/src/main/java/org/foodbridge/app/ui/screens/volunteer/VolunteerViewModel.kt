package org.foodbridge.app.ui.screens.volunteer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.foodbridge.app.core.network.ApiResult
import org.foodbridge.app.data.models.ClaimDto
import org.foodbridge.app.data.models.DistributionBatchDto
import org.foodbridge.app.data.models.RecipientGroupDto
import org.foodbridge.app.data.models.VolunteerProfileDto
import org.foodbridge.app.data.models.VolunteerRankedOfferDto
import org.foodbridge.app.data.models.VolunteerTaskDto
import org.foodbridge.app.data.repository.FoodBridgeRepository

interface VolunteerGateway {
    suspend fun getMyProfile(): ApiResult<VolunteerProfileDto>
    suspend fun setAvailability(isAvailable: Boolean): ApiResult<VolunteerProfileDto>
    suspend fun getVolunteerOffers(): ApiResult<List<VolunteerRankedOfferDto>>
    suspend fun listTasks(): ApiResult<List<VolunteerTaskDto>>
    suspend fun acceptTask(taskId: String): ApiResult<Unit>
    suspend fun claimDirectOffer(donationId: String, portions: Int, groupId: String?): ApiResult<ClaimDto>
    suspend fun updateTaskStatus(taskId: String, targetStatus: String, notes: String?): ApiResult<Unit>
    suspend fun listRecipientGroups(): ApiResult<List<RecipientGroupDto>>
    suspend fun listMyBatches(): ApiResult<List<DistributionBatchDto>>
    suspend fun createDistributionBatch(
        allocationId: String,
        groupId: String,
        quantity: Double,
        portions: Int,
        notes: String?
    ): ApiResult<DistributionBatchDto>
    suspend fun confirmDistributionBatch(batchId: String): ApiResult<DistributionBatchDto>
    fun cachedTasks(): List<VolunteerTaskDto>
}

object RepositoryVolunteerGateway : VolunteerGateway {
    override suspend fun getMyProfile(): ApiResult<VolunteerProfileDto> =
        FoodBridgeRepository.getMyVolunteerProfileResult()

    override suspend fun setAvailability(isAvailable: Boolean): ApiResult<VolunteerProfileDto> =
        FoodBridgeRepository.setVolunteerAvailabilityResult(isAvailable)

    override suspend fun getVolunteerOffers(): ApiResult<List<VolunteerRankedOfferDto>> =
        FoodBridgeRepository.getVolunteerOffersResult()

    override suspend fun listTasks(): ApiResult<List<VolunteerTaskDto>> =
        FoodBridgeRepository.listVolunteerTasksResult()

    override suspend fun acceptTask(taskId: String): ApiResult<Unit> =
        FoodBridgeRepository.acceptVolunteerTaskResult(taskId)

    override suspend fun claimDirectOffer(
        donationId: String,
        portions: Int,
        groupId: String?
    ): ApiResult<ClaimDto> = FoodBridgeRepository.createDirectVolunteerClaimResult(donationId, portions, groupId)

    override suspend fun updateTaskStatus(
        taskId: String,
        targetStatus: String,
        notes: String?
    ): ApiResult<Unit> = FoodBridgeRepository.updateVolunteerTaskStatusResult(taskId, targetStatus, notes)

    override suspend fun listRecipientGroups(): ApiResult<List<RecipientGroupDto>> =
        FoodBridgeRepository.listRecipientGroupsResult()

    override suspend fun listMyBatches(): ApiResult<List<DistributionBatchDto>> =
        FoodBridgeRepository.listMyDistributionBatchesResult()

    override suspend fun createDistributionBatch(
        allocationId: String,
        groupId: String,
        quantity: Double,
        portions: Int,
        notes: String?
    ): ApiResult<DistributionBatchDto> = FoodBridgeRepository.createDistributionBatchResult(
        allocationId = allocationId,
        recipientGroupId = groupId,
        quantity = quantity,
        portions = portions,
        notes = notes
    )

    override suspend fun confirmDistributionBatch(batchId: String): ApiResult<DistributionBatchDto> =
        FoodBridgeRepository.confirmDistributionBatchResult(batchId)

    override fun cachedTasks(): List<VolunteerTaskDto> = FoodBridgeRepository.volunteerTasks.value
}

data class VolunteerUiState(
    val isLoading: Boolean = false,
    val isSubmitting: Boolean = false,
    val isOffline: Boolean = false,
    val profile: VolunteerProfileDto? = null,
    val isVerificationRequired: Boolean = false,
    val matchedOffers: List<VolunteerRankedOfferDto> = emptyList(),
    val tasks: List<VolunteerTaskDto> = emptyList(),
    val recipientGroups: List<RecipientGroupDto> = emptyList(),
    val batches: List<DistributionBatchDto> = emptyList(),
    val errorMessage: String? = null,
    val actionMessage: String? = null
)

class VolunteerViewModel(
    private val gateway: VolunteerGateway = RepositoryVolunteerGateway
) : ViewModel() {

    private val _uiState = MutableStateFlow(VolunteerUiState(tasks = gateway.cachedTasks()))
    val uiState: StateFlow<VolunteerUiState> = _uiState.asStateFlow()

    fun loadDashboard(preserveErrorMessage: Boolean = false) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    errorMessage = if (preserveErrorMessage) it.errorMessage else null
                )
            }
            val profileRes = gateway.getMyProfile()
            val loadedProfile = (profileRes as? ApiResult.Success)?.data
            val isVerified = loadedProfile == null || loadedProfile.verificationStatus == "VERIFIED"

            val offersRes = gateway.getVolunteerOffers()
            val tasksRes = gateway.listTasks()
            val groupsRes = gateway.listRecipientGroups()
            val batchesRes = gateway.listMyBatches()

            val verifBlocked = (offersRes is ApiResult.HttpError && offersRes.code == 403) ||
                (tasksRes is ApiResult.HttpError && tasksRes.code == 403) ||
                (loadedProfile != null && !isVerified)

            val offline = offersRes is ApiResult.NetworkError || tasksRes is ApiResult.NetworkError
            _uiState.update { state ->
                state.copy(
                    isLoading = false,
                    isOffline = offline,
                    profile = loadedProfile ?: state.profile,
                    isVerificationRequired = verifBlocked,
                    matchedOffers = (offersRes as? ApiResult.Success)?.data ?: state.matchedOffers,
                    tasks = (tasksRes as? ApiResult.Success)?.data ?: gateway.cachedTasks(),
                    recipientGroups = (groupsRes as? ApiResult.Success)?.data ?: state.recipientGroups,
                    batches = (batchesRes as? ApiResult.Success)?.data ?: state.batches,
                    errorMessage = when {
                        preserveErrorMessage && state.errorMessage != null -> state.errorMessage
                        verifBlocked -> "Your volunteer verification is currently ${loadedProfile?.verificationStatus ?: "PENDING"}. Admin approval unlocks claiming and dispatch routes."
                        tasksRes is ApiResult.HttpError && tasksRes.code != 403 -> tasksRes.detail
                        else -> null
                    }
                )
            }
        }
    }

    fun toggleAvailability(available: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null, actionMessage = null) }
            when (val res = gateway.setAvailability(available)) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            profile = res.data,
                            actionMessage = if (res.data.isAvailable) "You are now Online for rescues." else "Status paused (Offline)."
                        )
                    }
                }
                is ApiResult.HttpError -> _uiState.update { it.copy(isSubmitting = false, errorMessage = res.detail) }
                is ApiResult.NetworkError -> _uiState.update { it.copy(isSubmitting = false, errorMessage = res.message, isOffline = true) }
            }
        }
    }

    fun acceptTask(taskId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null, actionMessage = null) }
            when (val res = gateway.acceptTask(taskId)) {
                is ApiResult.Success -> {
                    _uiState.update { it.copy(isSubmitting = false, actionMessage = "Delivery task accepted. Navigate to pickup.") }
                    loadDashboard()
                }
                is ApiResult.HttpError -> {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            errorMessage = if (res.code == 409) "This task was already accepted by another volunteer. Refreshing routes." else res.detail
                        )
                    }
                    if (res.code == 409) loadDashboard(preserveErrorMessage = true)
                }
                is ApiResult.NetworkError -> _uiState.update { it.copy(isSubmitting = false, errorMessage = res.message, isOffline = true) }
            }
        }
    }

    fun claimDirectOffer(donationId: String, portions: Int, maxAllowed: Int, groupId: String?) {
        if (portions !in 1..maxAllowed.coerceAtLeast(1)) {
            _uiState.update { it.copy(errorMessage = "Choose between 1 and $maxAllowed portions within available/carrying capacity.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null, actionMessage = null) }
            when (val res = gateway.claimDirectOffer(donationId, portions, groupId)) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            actionMessage = "Claimed $portions portions for direct community distribution."
                        )
                    }
                    loadDashboard()
                }
                is ApiResult.HttpError -> {
                    _uiState.update { it.copy(isSubmitting = false, errorMessage = res.detail) }
                    if (res.code == 409) loadDashboard(preserveErrorMessage = true)
                }
                is ApiResult.NetworkError -> _uiState.update { it.copy(isSubmitting = false, errorMessage = res.message, isOffline = true) }
            }
        }
    }

    fun advanceTaskStatus(taskId: String, targetStatus: String, notes: String? = null) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null, actionMessage = null) }
            when (val res = gateway.updateTaskStatus(taskId, targetStatus, notes)) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            actionMessage = "Task updated to ${targetStatus.replace('_', ' ')}."
                        )
                    }
                    loadDashboard()
                }
                is ApiResult.HttpError -> _uiState.update { it.copy(isSubmitting = false, errorMessage = res.detail) }
                is ApiResult.NetworkError -> _uiState.update { it.copy(isSubmitting = false, errorMessage = res.message, isOffline = true) }
            }
        }
    }

    fun reportDeliveryIssue(
        taskId: String,
        escalateAction: String, // "FAILED_ESCALATE" or "REASSIGN_REQUEST"
        reason: String,
        notes: String
    ) {
        val cleanReason = reason.trim()
        if (cleanReason.length < 3) {
            _uiState.update { it.copy(errorMessage = "Select or describe an issue reason before submitting.") }
            return
        }
        val targetStatus = if (escalateAction == "REASSIGN_REQUEST") "AVAILABLE" else "FAILED"
        val combinedNotes = buildString {
            append(if (escalateAction == "REASSIGN_REQUEST") "[REASSIGN_REQUEST]" else "[FAILED_ESCALATE]")
            append(" Reason: ").append(cleanReason)
            if (notes.isNotBlank()) append(" — ").append(notes.trim())
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null, actionMessage = null) }
            when (val res = gateway.updateTaskStatus(taskId, targetStatus, combinedNotes)) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            actionMessage = if (escalateAction == "REASSIGN_REQUEST") {
                                "Reassignment requested and logged with reason."
                            } else {
                                "Delivery marked failed and escalated to coordinator with logged reason."
                            }
                        )
                    }
                    loadDashboard()
                }
                is ApiResult.HttpError -> _uiState.update { it.copy(isSubmitting = false, errorMessage = res.detail) }
                is ApiResult.NetworkError -> _uiState.update { it.copy(isSubmitting = false, errorMessage = res.message, isOffline = true) }
            }
        }
    }

    fun logAndConfirmBatch(
        allocationId: String,
        groupId: String,
        quantity: Double,
        notes: String
    ) {
        if (groupId.isBlank() || quantity <= 0.0) {
            _uiState.update { it.copy(errorMessage = "Select a community outreach point and a positive portion count.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null, actionMessage = null) }
            when (
                val created = gateway.createDistributionBatch(
                    allocationId = allocationId,
                    groupId = groupId,
                    quantity = quantity,
                    portions = quantity.toInt().coerceAtLeast(1),
                    notes = notes
                )
            ) {
                is ApiResult.Success -> {
                    gateway.confirmDistributionBatch(created.data.id)
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            actionMessage = "Community distribution batch confirmed."
                        )
                    }
                    loadDashboard()
                }
                is ApiResult.HttpError -> _uiState.update { it.copy(isSubmitting = false, errorMessage = created.detail) }
                is ApiResult.NetworkError -> _uiState.update { it.copy(isSubmitting = false, errorMessage = created.message, isOffline = true) }
            }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, actionMessage = null) }
    }
}
