package org.foodbridge.app

import com.google.gson.Gson
import org.foodbridge.app.core.database.CachedDonationEntity
import org.foodbridge.app.core.database.CachedTaskEntity
import org.foodbridge.app.data.models.AIDraftExtractionDto
import org.foodbridge.app.data.models.AllocationWithBatchesDto
import org.foodbridge.app.data.models.ChannelSummaryDto
import org.foodbridge.app.data.models.DonationDto
import org.foodbridge.app.data.models.ImpactMetricsDto
import org.foodbridge.app.data.models.PhotoUploadResponseDto
import org.foodbridge.app.data.models.VolunteerRankedOfferDto
import org.foodbridge.app.data.models.VolunteerTaskDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DualChannelDtoAndCacheTest {

    private val gson = Gson()

    @Test
    fun gsonDeserializesVolunteerOfferAndAllocationBatches() {
        val volunteerOfferJson = """
            {
              "donation": {
                "id": "don-99",
                "donor_org_id": null,
                "donor_org_name": "Household Donor • Kochi",
                "donor_type": "INDIVIDUAL",
                "donor_category": "INDIVIDUAL",
                "food_source_type": "HOMEMADE",
                "is_location_masked": true,
                "title": "Appam & Stew",
                "food_category": "COOKED_MEALS",
                "veg_non_veg": "VEG",
                "total_quantity": 20.0,
                "available_quantity": 12.0,
                "claimed_quantity": 8.0,
                "unit": "PORTIONS",
                "estimated_portions": 20,
                "preparation_timestamp": "2026-11-26T10:00:00Z",
                "consume_by_timestamp": "2026-11-26T14:00:00Z",
                "pickup_start_timestamp": "2026-11-26T10:00:00Z",
                "pickup_end_timestamp": "2026-11-26T13:00:00Z",
                "storage_condition_declared": "AMBIENT",
                "allergens_declared": ["DAIRY"],
                "pickup_address": "Panampilly Nagar (Approximate)",
                "latitude": 9.96,
                "longitude": 76.29,
                "donor_dropoff_possible": false,
                "state": "PARTIALLY_CLAIMED",
                "rescue_round": 1,
                "safety_flag_count": 0,
                "human_listing_confirmed": true,
                "additional_notes": null,
                "photo_urls": [],
                "created_at": "2026-11-26T10:00:00Z"
              },
              "score": 0.91,
              "distance_km": 1.8,
              "estimated_transit_minutes": 15,
              "recommended_max_portions": 12,
              "explanation_text": "Recommended for direct distribution",
              "factor_breakdown": {"time_feasibility": 0.95},
              "effective_weights": {"time_feasibility": 0.30}
            }
        """.trimIndent()

        val offer = gson.fromJson(volunteerOfferJson, VolunteerRankedOfferDto::class.java)
        assertEquals("don-99", offer.donation.id)
        assertNull(offer.donation.donorOrgId)
        assertTrue(offer.donation.isLocationMasked)
        assertEquals(12, offer.recommendedMaxPortions)
        assertEquals(0.95, offer.factorBreakdown["time_feasibility"] ?: 0.0, 0.001)

        val allocJson = """
            {
              "id": "alloc-1",
              "donation_id": "don-99",
              "channel_type": "DIRECT_VOLUNTEER",
              "claim_status": "DISTRIBUTED",
              "volunteer_user_id": "vol-1",
              "volunteer_name": "Arjun Menon",
              "claimed_quantity": 8.0,
              "collected_quantity": 8.0,
              "delivered_quantity": 8.0,
              "confirmed_quantity": 8.0,
              "claimed_portions": 8,
              "transport_mode": "DIRECT_VOLUNTEER",
              "batches": [
                {
                  "id": "batch-1",
                  "allocation_id": "alloc-1",
                  "recipient_group_id": "grp-1",
                  "recipient_group_name": "Ernakulam South Community Kitchen",
                  "quantity_distributed": 8.0,
                  "estimated_portions": 8,
                  "status": "CONFIRMED"
                }
              ]
            }
        """.trimIndent()
        val alloc = gson.fromJson(allocJson, AllocationWithBatchesDto::class.java)
        assertEquals("DIRECT_VOLUNTEER", alloc.channelType)
        assertEquals(8.0, alloc.confirmedQuantity, 0.001)
        assertEquals(1, alloc.batches.size)
        assertEquals("CONFIRMED", alloc.batches[0].status)
    }

    @Test
    fun gsonDeserializesConfirmedImpactAndChannelSummary() {
        val impactJson = """
            {
              "status_label": "SIMULATED DATA",
              "total_kg_rescued": 24.0,
              "estimated_meals_rescued": 60,
              "configured_kg_per_meal": 0.4,
              "claim_completion_rate_percent": 75.0,
              "median_claim_minutes": 18.5,
              "active_donations_count": 2,
              "completed_rescues_count": 3,
              "expired_donations_count": 0,
              "rejected_donations_count": 0,
              "participating_donors_count": 2,
              "participating_recipients_count": 4,
              "allocated_kg": 40.0,
              "collected_kg": 32.0,
              "delivered_kg": 28.0,
              "confirmed_kg": 24.0,
              "confirmed_meals_rescued": 60,
              "direct_volunteer_confirmed_kg": 8.0,
              "ngo_confirmed_kg": 16.0
            }
        """.trimIndent()
        val impact = gson.fromJson(impactJson, ImpactMetricsDto::class.java)
        assertEquals(24.0, impact.confirmedKg, 0.001)
        assertEquals(8.0, impact.directVolunteerConfirmedKg, 0.001)
        assertEquals(16.0, impact.ngoConfirmedKg, 0.001)

        val summaryJson = """
            {
              "direct_volunteer": {"allocations_count": 2, "allocated_quantity": 20.0, "collected_quantity": 20.0, "delivered_quantity": 10.0, "confirmed_quantity": 10.0},
              "ngo_distribution": {"allocations_count": 3, "allocated_quantity": 100.0, "collected_quantity": 80.0, "delivered_quantity": 80.0, "confirmed_quantity": 40.0},
              "verified_volunteers_count": 4,
              "pending_volunteers_count": 1,
              "verified_ngos_count": 5,
              "pending_ngos_count": 2
            }
        """.trimIndent()
        val summary = gson.fromJson(summaryJson, ChannelSummaryDto::class.java)
        assertEquals(4, summary.verifiedVolunteersCount)
        assertEquals(40.0, summary.ngoDistribution.confirmedQuantity, 0.001)
    }

    @Test
    fun roomEntityRoundTripPreservesFullHybridDonationAndTaskFields() {
        val don = DonationDto(
            id = "don-room-1",
            donorOrgId = null,
            donorOrgName = "Household Donor • Panampilly Nagar",
            donorType = "INDIVIDUAL",
            donorCategory = "INDIVIDUAL",
            foodSourceType = "HOMEMADE",
            isUnopenedPackaged = null,
            packageExpiryDate = null,
            donorDisplayLabel = "Household Donor • Panampilly Nagar",
            isLocationMasked = true,
            complianceNotice = "Platform note",
            title = "Puttu & Kadala",
            foodCategory = "COOKED_MEALS",
            vegNonVeg = "VEG",
            totalQuantity = 16.0,
            availableQuantity = 8.0,
            claimedQuantity = 8.0,
            unit = "PORTIONS",
            estimatedPortions = 16,
            preparationTimestamp = "2026-11-26T08:00:00Z",
            consumeByTimestamp = "2026-11-26T12:00:00Z",
            pickupStartTimestamp = "2026-11-26T08:30:00Z",
            pickupEndTimestamp = "2026-11-26T11:30:00Z",
            storageConditionDeclared = "AMBIENT",
            allergensDeclared = listOf("DAIRY", "GLUTEN"),
            pickupAddress = "Panampilly Nagar, Kochi",
            latitude = 9.9635,
            longitude = 76.2940,
            donorDropoffPossible = true,
            state = "PARTIALLY_CLAIMED",
            rescueRound = 1,
            safetyFlagCount = 0,
            humanListingConfirmed = true,
            additionalNotes = "Warm pots",
            photoUrls = listOf("https://storage.foodbridge.in/puttu.jpg"),
            createdAt = "2026-11-26T08:00:00Z"
        )
        val restoredDon = CachedDonationEntity.fromDto(don).toDto()
        assertEquals(don.id, restoredDon.id)
        assertEquals(don.donorCategory, restoredDon.donorCategory)
        assertEquals(don.allergensDeclared, restoredDon.allergensDeclared)
        assertEquals(don.latitude, restoredDon.latitude, 0.0001)
        assertEquals(don.photoUrls, restoredDon.photoUrls)

        val task = VolunteerTaskDto(
            taskId = "task-room-1",
            claimId = "claim-room-1",
            channelType = "DIRECT_VOLUNTEER",
            status = "COLLECTED",
            donationId = "don-room-1",
            donationTitle = "Puttu & Kadala",
            donorLabel = "Household Donor",
            foodSourceType = "HOMEMADE",
            portions = 8,
            claimedQuantity = 8.0,
            collectedQuantity = 8.0,
            deliveredQuantity = 0.0,
            confirmedQuantity = 0.0,
            pickupAddress = "Panampilly Nagar",
            pickupLat = 9.9635,
            pickupLon = 76.2940,
            dropoffAddress = "Ernakulam South Community Kitchen",
            dropoffLat = 9.9692,
            dropoffLon = 76.2904,
            distanceKm = 2.1,
            estimatedMinutes = 16,
            consumeBy = "2026-11-26T12:00:00Z"
        )
        val restoredTask = CachedTaskEntity.fromDto(task).toDto()
        assertEquals(task.taskId, restoredTask.taskId)
        assertEquals(task.channelType, restoredTask.channelType)
        assertEquals(8.0, restoredTask.collectedQuantity, 0.001)
    }

    @Test
    fun gsonDeserializesPhotoUploadAndGeminiVisionExtraction() {
        val uploadJson = """
            {
              "photo_url": "/uploads/donations/0a1b2c3d.jpg",
              "file_name": "0a1b2c3d.jpg",
              "mime_type": "image/jpeg",
              "file_size_bytes": 123456
            }
        """.trimIndent()
        val upload = gson.fromJson(uploadJson, PhotoUploadResponseDto::class.java)
        assertEquals("/uploads/donations/0a1b2c3d.jpg", upload.photoUrl)
        assertEquals("image/jpeg", upload.mimeType)
        assertEquals(123456L, upload.fileSizeBytes)

        val aiJson = """
            {
              "food_name": "Kerala Sadhya",
              "suggested_category": "COOKED_MEALS",
              "suggested_veg_non_veg": "VEG",
              "suggested_quantity": 60.0,
              "suggested_unit": "PORTIONS",
              "suggested_portions": 60,
              "advisory_notes": "Keep hot",
              "disclaimer": "AI provides draft extraction only. Human donor verification required.",
              "extraction_source": "GEMINI_VISION_ASSISTED"
            }
        """.trimIndent()
        val ai = gson.fromJson(aiJson, AIDraftExtractionDto::class.java)
        assertEquals("GEMINI_VISION_ASSISTED", ai.extractionSource)
        assertEquals(60, ai.suggestedPortions)
    }
}
