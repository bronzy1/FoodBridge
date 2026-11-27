package org.foodbridge.app.ui.screens.impact

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.foodbridge.app.core.network.ApiResult
import org.foodbridge.app.data.models.ImpactMetricsDto
import org.foodbridge.app.data.models.NotificationItemDto
import org.foodbridge.app.data.repository.FoodBridgeRepository

interface ImpactGateway {
    suspend fun getImpactMetrics(): ApiResult<ImpactMetricsDto>
    suspend fun listNotifications(): ApiResult<List<NotificationItemDto>>
    suspend fun markNotificationRead(id: String): ApiResult<NotificationItemDto>
    suspend fun markAllRead(): ApiResult<Unit>
    fun cachedImpact(): ImpactMetricsDto
    fun cachedNotifications(): List<NotificationItemDto>
}

object RepositoryImpactGateway : ImpactGateway {
    override suspend fun getImpactMetrics() = FoodBridgeRepository.refreshImpactMetricsResult()
    override suspend fun listNotifications() = FoodBridgeRepository.listNotificationsResult()
    override suspend fun markNotificationRead(id: String) = FoodBridgeRepository.markNotificationReadResult(id)
    override suspend fun markAllRead() = FoodBridgeRepository.markAllNotificationsReadResult()
    override fun cachedImpact() = FoodBridgeRepository.impactMetrics.value
    override fun cachedNotifications() = FoodBridgeRepository.notifications.value
}

data class ImpactUiState(
    val isLoading: Boolean = false,
    val isOffline: Boolean = false,
    val metrics: ImpactMetricsDto? = null,
    val notifications: List<NotificationItemDto> = emptyList(),
    val errorMessage: String? = null
)

class ImpactViewModel(
    private val gateway: ImpactGateway = RepositoryImpactGateway
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ImpactUiState(
            metrics = gateway.cachedImpact(),
            notifications = gateway.cachedNotifications()
        )
    )
    val uiState: StateFlow<ImpactUiState> = _uiState.asStateFlow()

    fun loadImpact() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = gateway.getImpactMetrics()) {
                is ApiResult.Success -> _uiState.update {
                    it.copy(isLoading = false, metrics = res.data, isOffline = false, errorMessage = null)
                }
                is ApiResult.HttpError -> _uiState.update {
                    it.copy(isLoading = false, errorMessage = res.detail)
                }
                is ApiResult.NetworkError -> _uiState.update {
                    it.copy(isLoading = false, metrics = gateway.cachedImpact(), isOffline = true)
                }
            }
        }
    }

    fun loadNotifications() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = gateway.listNotifications()) {
                is ApiResult.Success -> _uiState.update {
                    it.copy(isLoading = false, notifications = res.data, isOffline = false)
                }
                is ApiResult.HttpError -> _uiState.update {
                    it.copy(isLoading = false, errorMessage = res.detail)
                }
                is ApiResult.NetworkError -> _uiState.update {
                    it.copy(isLoading = false, notifications = gateway.cachedNotifications(), isOffline = true)
                }
            }
        }
    }

    fun markRead(id: String) {
        if (id.isBlank()) return
        viewModelScope.launch {
            when (val res = gateway.markNotificationRead(id)) {
                is ApiResult.Success -> _uiState.update { state ->
                    state.copy(notifications = state.notifications.map { if (it.id == id) res.data else it })
                }
                else -> Unit
            }
        }
    }

    fun markAllRead() {
        viewModelScope.launch {
            when (gateway.markAllRead()) {
                is ApiResult.Success -> _uiState.update { state ->
                    state.copy(notifications = state.notifications.map { it.copy(isRead = true) })
                }
                else -> Unit
            }
        }
    }
}
