package org.foodbridge.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.foodbridge.app.core.network.ApiResult
import org.foodbridge.app.data.models.ImpactMetricsDto
import org.foodbridge.app.data.models.NotificationItemDto
import org.foodbridge.app.ui.screens.impact.ImpactGateway
import org.foodbridge.app.ui.screens.impact.ImpactViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ImpactViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun impactViewModelLoadsConfirmedChannelMetricsAndMarksNotificationsRead() = runTest(testDispatcher) {
        val sampleImpact = ImpactMetricsDto(
            statusLabel = "SIMULATED DATA",
            totalKgRescued = 24.0,
            estimatedMealsRescued = 60,
            configuredKgPerMeal = 0.4,
            claimCompletionRatePercent = 80.0,
            medianClaimMinutes = 16.0,
            activeDonationsCount = 2,
            completedRescuesCount = 3,
            expiredDonationsCount = 0,
            rejectedDonationsCount = 0,
            participatingDonorsCount = 2,
            participatingRecipientsCount = 3,
            allocatedKg = 32.0,
            collectedKg = 28.0,
            deliveredKg = 24.0,
            confirmedKg = 24.0,
            confirmedMealsRescued = 60,
            directVolunteerConfirmedKg = 8.0,
            ngoConfirmedKg = 16.0
        )
        val n1 = NotificationItemDto(id = "n-1", timestamp = "2026-11-26T10:00:00Z", title = "Confirmed", message = "Batch ok", category = "GENERAL", isRead = false)
        val fake = object : ImpactGateway {
            override suspend fun getImpactMetrics() = ApiResult.Success(sampleImpact)
            override suspend fun listNotifications() = ApiResult.Success(listOf(n1))
            override suspend fun markNotificationRead(id: String) = ApiResult.Success(n1.copy(isRead = true))
            override suspend fun markAllRead() = ApiResult.Success(Unit)
            override fun cachedImpact() = sampleImpact
            override fun cachedNotifications() = emptyList<NotificationItemDto>()
        }

        val vm = ImpactViewModel(fake)
        vm.loadImpact()
        vm.loadNotifications()
        advanceUntilIdle()

        assertEquals(60, vm.uiState.value.metrics?.estimatedMealsRescued)
        assertEquals(8.0, vm.uiState.value.metrics?.directVolunteerConfirmedKg ?: 0.0, 0.001)
        assertEquals(1, vm.uiState.value.notifications.size)

        vm.markRead("n-1")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.notifications.first().isRead)
    }
}
