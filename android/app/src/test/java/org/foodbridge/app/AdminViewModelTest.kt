package org.foodbridge.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.foodbridge.app.core.network.ApiResult
import org.foodbridge.app.data.models.ChannelMetricsBreakdownDto
import org.foodbridge.app.data.models.ChannelSummaryDto
import org.foodbridge.app.ui.screens.admin.AdminGateway
import org.foodbridge.app.ui.screens.admin.AdminViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AdminViewModelTest {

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
    fun adminLoadsDualChannelSummaryAndValidatesDeclineNotes() = runTest(testDispatcher) {
        val fake = object : AdminGateway {
            override suspend fun getChannelSummary() = ApiResult.Success(
                ChannelSummaryDto(
                    directVolunteer = ChannelMetricsBreakdownDto(2, 20.0, 20.0, 10.0, 10.0),
                    ngoDistribution = ChannelMetricsBreakdownDto(3, 100.0, 40.0, 40.0, 40.0),
                    verifiedVolunteersCount = 3,
                    pendingVolunteersCount = 1,
                    verifiedNgosCount = 4,
                    pendingNgosCount = 1
                )
            )
            override suspend fun getOrgQueue() = ApiResult.Success(listOf(mapOf("verification_id" to "v-1", "organization_name" to "Test NGO")))
            override suspend fun reviewOrg(verifId: String, approved: Boolean, notes: String) = ApiResult.Success(Unit)
            override suspend fun getVolunteerQueue() = ApiResult.Success(listOf(mapOf("profile_id" to "vp-1", "full_name" to "Lakshmi")))
            override suspend fun reviewVolunteer(profileId: String, approved: Boolean, notes: String) = ApiResult.Success(Unit)
            override suspend fun getSafetyFlags() = ApiResult.Success(listOf(mapOf("id" to "sf-1", "is_resolved" to false)))
            override suspend fun resolveSafetyFlag(flagId: String, notes: String) = ApiResult.Success(Unit)
            override suspend fun getAuditLogs() = ApiResult.Success(listOf(mapOf("id" to "a-1", "action" to "PUBLISHED")))
        }

        val vm = AdminViewModel(fake)
        vm.loadAll()
        advanceUntilIdle()

        assertEquals(10.0, vm.uiState.value.channelSummary.directVolunteer.confirmedQuantity, 0.001)
        assertEquals(40.0, vm.uiState.value.channelSummary.ngoDistribution.confirmedQuantity, 0.001)
        assertEquals(1, vm.uiState.value.volunteerQueue.size)

        // Declining without logged reason rejected (FR-24)
        vm.reviewVolunteer("vp-1", approved = false, notes = "no")
        assertTrue(vm.uiState.value.errorMessage!!.contains("logged reason"))

        // Short resolution note rejected
        vm.resolveSafetyFlag("sf-1", "ok")
        assertTrue(vm.uiState.value.errorMessage!!.contains("min 5 chars"))
    }
}
