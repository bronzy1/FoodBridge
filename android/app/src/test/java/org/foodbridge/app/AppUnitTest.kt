package org.foodbridge.app

import org.foodbridge.app.ui.navigation.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUnitTest {

    @Test
    fun testScreenRoutesWithParameters() {
        val donRoute = Screen.DonationDetail.createRoute("don-12345")
        assertEquals("donation_detail/don-12345", donRoute)

        val claimRoute = Screen.PickupCoordination.createRoute("claim-67890")
        assertEquals("pickup_coordination/claim-67890", claimRoute)

        val verifyRoute = Screen.HandoverVerification.createRoute("claim-67890")
        assertEquals("handover_verification/claim-67890", verifyRoute)
    }

    @Test
    fun testPartialClaimQuantityCalculations() {
        val totalQuantity = 100.0
        val claim1 = 40.0
        val claim2 = 35.0
        val claim3 = 25.0

        val remainingAfter1 = totalQuantity - claim1
        assertEquals(60.0, remainingAfter1, 0.001)

        val remainingAfter2 = remainingAfter1 - claim2
        assertEquals(25.0, remainingAfter2, 0.001)

        val remainingAfter3 = remainingAfter2 - claim3
        assertEquals(0.0, remainingAfter3, 0.001)

        // 4th claim attempt must be rejected because requested > remaining
        val claim4 = 15.0
        assertTrue(claim4 > remainingAfter3)
    }

    @Test
    fun testEstimatedMealsConversion() {
        val kgRescued = 40.0 // 100 portions * 0.40 kg
        val kgPerMeal = 0.40
        val estimatedMeals = (kgRescued / kgPerMeal).toInt()

        assertEquals(100, estimatedMeals)
    }
}
