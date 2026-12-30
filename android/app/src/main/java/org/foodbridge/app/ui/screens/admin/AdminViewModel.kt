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
        val cleanNotes = notes.trim()
        if (cleanNotes.length < 5) {
            _uiState.update { it.copy(errorMessage = "A logged reason (min 5 chars) is required before approving or rejecting.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null, actionMessage = null) }
            when (val res = gateway.reviewOrg(verifId, approved, cleanNotes)) {
                is ApiResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            isSubmitting = false,
                            orgQueue = state.orgQueue.filterNot { (it["verification_id"] ?: "") == verifId },
                            actionMessage = if (approved) "Organization approved (reason logged)." else "Organization rejected (reason logged)."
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
        val cleanNotes = notes.trim()
        if (cleanNotes.length < 5) {
            _uiState.update { it.copy(errorMessage = "A logged reason (min 5 chars) is required before verifying or declining.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null, actionMessage = null) }
            when (val res = gateway.reviewVolunteer(profileId, approved, cleanNotes)) {
                is ApiResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            isSubmitting = false,
                            volunteerQueue = state.volunteerQueue.filterNot { (it["profile_id"] ?: "") == profileId },
                            actionMessage = if (approved) "Volunteer verified (reason logged)." else "Volunteer application declined (reason logged)."
                        )
                    }
                    loadAll()
                }
                is ApiResult.HttpError -> _uiState.update { it.copy(isSubmitting = false, errorMessage = res.detail) }
                is ApiResult.NetworkError -> _uiState.update { it.copy(isSubmitting = false, errorMessage = res.message, isOffline = true) }
            }
        }
    }

    fun resolveSafetyFlag(flagId: String, notes: String, moderationAction: String = "RESOLVE") {
        val cleanNotes = notes.trim()
        if (cleanNotes.length < 5) {
            _uiState.update { it.copy(errorMessage = "A logged moderation reason (min 5 chars) is required.") }
            return
        }
        val actionTag = moderationAction.uppercase()
        val taggedNotes = when (actionTag) {
            "HIDE" -> "[HIDE_LISTING] $cleanNotes"
            "SUSPEND" -> "[SUSPEND_ACCOUNT] $cleanNotes"
            else -> "[RESOLVE] $cleanNotes"
        }
        val statusMsg = when (actionTag) {
            "HIDE" -> "Listing hidden and reason logged in audit trail."
            "SUSPEND" -> "Account suspension recorded with reason in audit trail."
            else -> "Safety incident resolved and reason logged in audit trail."
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null, actionMessage = null) }
            when (val res = gateway.resolveSafetyFlag(flagId, taggedNotes)) {
                is ApiResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            isSubmitting = false,
                            safetyFlags = state.safetyFlags.filterNot { (it["id"] ?: it["flag_id"] ?: "") == flagId },
                            actionMessage = statusMsg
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
