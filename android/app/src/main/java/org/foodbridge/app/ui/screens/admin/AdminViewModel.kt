package org.foodbridge.app.ui.screens.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.foodbridge.app.core.network.ApiResult
import org.foodbridge.app.data.models.ChannelSummaryDto
import org.foodbridge.app.data.repository.FoodBridgeRepository

interface AdminGateway {
    suspend fun getChannelSummary(): ApiResult<ChannelSummaryDto>
    suspend fun getOrgQueue(): ApiResult<List<Map<String, Any>>>
    suspend fun reviewOrg(verifId: String, approved: Boolean, notes: String): ApiResult<Unit>
    suspend fun getVolunteerQueue(): ApiResult<List<Map<String, Any>>>
    suspend fun reviewVolunteer(profileId: String, approved: Boolean, notes: String): ApiResult<Unit>
    suspend fun getSafetyFlags(): ApiResult<List<Map<String, Any>>>
    suspend fun resolveSafetyFlag(flagId: String, notes: String): ApiResult<Unit>
    suspend fun getAuditLogs(): ApiResult<List<Map<String, Any>>>
}

object RepositoryAdminGateway : AdminGateway {
    override suspend fun getChannelSummary() = FoodBridgeRepository.getAdminChannelSummaryResult()
    override suspend fun getOrgQueue() = FoodBridgeRepository.getAdminVerificationQueueResult()
    override suspend fun reviewOrg(verifId: String, approved: Boolean, notes: String) =
        FoodBridgeRepository.reviewOrganizationVerificationResult(verifId, approved, notes)
    override suspend fun getVolunteerQueue() = FoodBridgeRepository.getAdminVolunteerQueueResult()
    override suspend fun reviewVolunteer(profileId: String, approved: Boolean, notes: String) =
        FoodBridgeRepository.reviewVolunteerVerificationResult(profileId, approved, notes)
    override suspend fun getSafetyFlags() = FoodBridgeRepository.listSafetyFlagsResult()
    override suspend fun resolveSafetyFlag(flagId: String, notes: String) =
        FoodBridgeRepository.resolveSafetyFlagResult(flagId, notes)
    override suspend fun getAuditLogs() = FoodBridgeRepository.listAuditLogsResult()
}

data class AdminUiState(
    val isLoading: Boolean = false,
    val isSubmitting: Boolean = false,
    val isOffline: Boolean = false,
    val channelSummary: ChannelSummaryDto = ChannelSummaryDto(),
    val orgQueue: List<Map<String, Any>> = emptyList(),
    val volunteerQueue: List<Map<String, Any>> = emptyList(),
    val safetyFlags: List<Map<String, Any>> = emptyList(),
    val auditLogs: List<Map<String, Any>> = emptyList(),
    val errorMessage: String? = null,
    val actionMessage: String? = null
)

class AdminViewModel(
    private val gateway: AdminGateway = RepositoryAdminGateway
) : ViewModel() {

    private val _uiState = MutableStateFlow(AdminUiState())
    val uiState: StateFlow<AdminUiState> = _uiState.asStateFlow()

    fun loadAll() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val sumRes = gateway.getChannelSummary()
            val orgRes = gateway.getOrgQueue()
            val volRes = gateway.getVolunteerQueue()
            val flagsRes = gateway.getSafetyFlags()
            val logsRes = gateway.getAuditLogs()

            val offline = listOf(sumRes, orgRes, volRes, flagsRes, logsRes).any { it is ApiResult.NetworkError }
            _uiState.update { state ->
                state.copy(
                    isLoading = false,
                    isOffline = offline,
                    channelSummary = (sumRes as? ApiResult.Success)?.data ?: state.channelSummary,
                    orgQueue = (orgRes as? ApiResult.Success)?.data ?: state.orgQueue,
                    volunteerQueue = (volRes as? ApiResult.Success)?.data ?: state.volunteerQueue,
                    safetyFlags = (flagsRes as? ApiResult.Success)?.data ?: state.safetyFlags,
                    auditLogs = (logsRes as? ApiResult.Success)?.data ?: state.auditLogs,
                    errorMessage = (sumRes as? ApiResult.HttpError)?.detail
                )
            }
        }
    }

    fun reviewOrganization(verifId: String, approved: Boolean, notes: String) {
        if (!approved && notes.trim().length < 3) {
            _uiState.update { it.copy(errorMessage = "Provide reviewer notes when declining an organization.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null, actionMessage = null) }
            when (val res = gateway.reviewOrg(verifId, approved, notes.ifBlank { "Verified by Admin" })) {
                is ApiResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            isSubmitting = false,
                            orgQueue = state.orgQueue.filterNot { (it["verification_id"] ?: "") == verifId },
                            actionMessage = if (approved) "Organization approved." else "Organization rejected."
                        )
                    }
                    loadAll()
                }
                is ApiResult.HttpError -> _uiState.update { it.copy(isSubmitting = false, errorMessage = res.detail) }
                is ApiResult.NetworkError -> _uiState.update { it.copy(isSubmitting = false, errorMessage = res.message, isOffline = true) }
            }
        }
    }

    fun reviewVolunteer(profileId: String, approved: Boolean, notes: String) {
        if (!approved && notes.trim().length < 3) {
            _uiState.update { it.copy(errorMessage = "Provide reviewer notes when declining a volunteer.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null, actionMessage = null) }
            when (val res = gateway.reviewVolunteer(profileId, approved, notes.ifBlank { "ID verified by Admin" })) {
                is ApiResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            isSubmitting = false,
                            volunteerQueue = state.volunteerQueue.filterNot { (it["profile_id"] ?: "") == profileId },
                            actionMessage = if (approved) "Volunteer verified." else "Volunteer application declined."
                        )
                    }
                    loadAll()
                }
                is ApiResult.HttpError -> _uiState.update { it.copy(isSubmitting = false, errorMessage = res.detail) }
                is ApiResult.NetworkError -> _uiState.update { it.copy(isSubmitting = false, errorMessage = res.message, isOffline = true) }
            }
        }
    }

    fun resolveSafetyFlag(flagId: String, notes: String) {
        if (notes.trim().length < 5) {
            _uiState.update { it.copy(errorMessage = "Resolution notes must describe corrective action (min 5 chars).") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null, actionMessage = null) }
            when (val res = gateway.resolveSafetyFlag(flagId, notes.trim())) {
                is ApiResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            isSubmitting = false,
                            safetyFlags = state.safetyFlags.filterNot { (it["id"] ?: it["flag_id"] ?: "") == flagId },
                            actionMessage = "Safety incident resolved."
                        )
                    }
                    loadAll()
                }
                is ApiResult.HttpError -> _uiState.update { it.copy(isSubmitting = false, errorMessage = res.detail) }
                is ApiResult.NetworkError -> _uiState.update { it.copy(isSubmitting = false, errorMessage = res.message, isOffline = true) }
            }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, actionMessage = null) }
    }
}
