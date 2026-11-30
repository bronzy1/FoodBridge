package org.foodbridge.app.data.models

import com.google.gson.annotations.SerializedName

data class TokenResponseDto(
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("token_type") val tokenType: String,
    @SerializedName("role") val role: String,
    @SerializedName("user_id") val userId: String,
    @SerializedName("full_name") val fullName: String,
    @SerializedName("donor_category") val donorCategory: String? = null,
    @SerializedName("organization_id") val organizationId: String?,
    @SerializedName("organization_name") val organizationName: String?,
    @SerializedName("verification_status") val verificationStatus: String?
)

data class UserProfileDto(
    @SerializedName("id") val id: String,
    @SerializedName("phone_number") val phoneNumber: String,
    @SerializedName("email") val email: String?,
    @SerializedName("full_name") val fullName: String,
    @SerializedName("role") val role: String,
    @SerializedName("donor_category") val donorCategory: String? = null,
    @SerializedName("is_active") val isActive: Boolean,
    @SerializedName("created_at") val createdAt: String
)

data class OrganizationDto(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String,
    @SerializedName("org_type") val orgType: String,
    @SerializedName("role_type") val roleType: String,
    @SerializedName("donor_category") val donorCategory: String? = null,
    @SerializedName("city") val city: String,
    @SerializedName("state") val state: String,
    @SerializedName("latitude") val latitude: Double,
    @SerializedName("longitude") val longitude: Double,
    @SerializedName("contact_phone") val contactPhone: String,
    @SerializedName("operating_hours_start") val operatingHoursStart: String?,
    @SerializedName("operating_hours_end") val operatingHoursEnd: String?,
    @SerializedName("verification_status") val verificationStatus: String,
    @SerializedName("fssai_license_number") val fssaiLicenseNumber: String?,
    @SerializedName("compliance_notice") val complianceNotice: String? = null,
    @SerializedName("created_at") val createdAt: String
)

data class DonationDto(
    @SerializedName("id") val id: String,
    @SerializedName("donor_org_id") val donorOrgId: String? = null,
    @SerializedName("donor_org_name") val donorOrgName: String?,
    @SerializedName("donor_type") val donorType: String = "DONOR",
    @SerializedName("donor_category") val donorCategory: String = "BUSINESS",
    @SerializedName("food_source_type") val foodSourceType: String = "COMMERCIAL_PREPARED",
    @SerializedName("is_unopened_packaged") val isUnopenedPackaged: Boolean? = null,
    @SerializedName("package_expiry_date") val packageExpiryDate: String? = null,
    @SerializedName("donor_display_label") val donorDisplayLabel: String? = null,
    @SerializedName("is_location_masked") val isLocationMasked: Boolean = false,
    @SerializedName("compliance_notice") val complianceNotice: String? = null,
    @SerializedName("title") val title: String,
    @SerializedName("food_category") val foodCategory: String,
    @SerializedName("veg_non_veg") val vegNonVeg: String,
    @SerializedName("total_quantity") val totalQuantity: Double,
    @SerializedName("available_quantity") val availableQuantity: Double,
    @SerializedName("claimed_quantity") val claimedQuantity: Double,
    @SerializedName("unit") val unit: String,
    @SerializedName("estimated_portions") val estimatedPortions: Int,
    @SerializedName("preparation_timestamp") val preparationTimestamp: String,
    @SerializedName("consume_by_timestamp") val consumeByTimestamp: String,
    @SerializedName("pickup_start_timestamp") val pickupStartTimestamp: String,
    @SerializedName("pickup_end_timestamp") val pickupEndTimestamp: String,
    @SerializedName("storage_condition_declared") val storageConditionDeclared: String,
    @SerializedName("allergens_declared") val allergensDeclared: List<String>,
    @SerializedName("pickup_address") val pickupAddress: String,
    @SerializedName("latitude") val latitude: Double,
    @SerializedName("longitude") val longitude: Double,
    @SerializedName("donor_dropoff_possible") val donorDropoffPossible: Boolean,
    @SerializedName("state") val state: String,
    @SerializedName("rescue_round") val rescueRound: Int,
    @SerializedName("safety_flag_count") val safetyFlagCount: Int,
    @SerializedName("human_listing_confirmed") val humanListingConfirmed: Boolean,
    @SerializedName("additional_notes") val additionalNotes: String?,
    @SerializedName("photo_urls") val photoUrls: List<String>,
    @SerializedName("created_at") val createdAt: String
) {
    fun foodSourceDisplayLabel(): String = when (foodSourceType.uppercase()) {
        "HOMEMADE" -> "Homemade"
        "PACKAGED_UNOPENED" -> "Unopened Packaged"
        "COMMERCIAL_PREPARED" -> "Commercial Kitchen"
        else -> foodSourceType.replace('_', ' ')
    }
}

data class SafetyFlagResponseDto(
    @SerializedName("id") val id: String,
    @SerializedName("donation_id") val donationId: String,
    @SerializedName("flag_type") val flagType: String,
    @SerializedName("severity") val severity: String,
    @SerializedName("description") val description: String?,
    @SerializedName("is_resolved") val isResolved: Boolean,
    @SerializedName("safety_flag_count") val safetyFlagCount: Int,
    @SerializedName("created_at") val createdAt: String
)

data class RankedOfferDto(
    @SerializedName("donation") val donation: DonationDto,
    @SerializedName("score") val score: Double,
    @SerializedName("rescue_round") val rescueRound: Int,
    @SerializedName("distance_km") val distanceKm: Double,
    @SerializedName("estimated_transit_minutes") val estimatedTransitMinutes: Int,
    @SerializedName("explanation_text") val explanationText: String,
    @SerializedName("factor_breakdown") val factorBreakdown: Map<String, Double>,
    @SerializedName("effective_weights") val effectiveWeights: Map<String, Double>
)

data class ClaimDto(
    @SerializedName("id") val id: String,
    @SerializedName("donation_id") val donationId: String,
    @SerializedName("donation_title") val donationTitle: String?,
    @SerializedName("recipient_org_id") val recipientOrgId: String? = null,
    @SerializedName("recipient_org_name") val recipientOrgName: String? = null,
    @SerializedName("channel_type") val channelType: String = "NGO_DISTRIBUTION",
    @SerializedName("volunteer_user_id") val volunteerUserId: String? = null,
    @SerializedName("claimed_quantity") val claimedQuantity: Double,
    @SerializedName("claimed_portions") val claimedPortions: Int,
    @SerializedName("collected_quantity") val collectedQuantity: Double = 0.0,
    @SerializedName("delivered_quantity") val deliveredQuantity: Double = 0.0,
    @SerializedName("confirmed_quantity") val confirmedQuantity: Double = 0.0,
    @SerializedName("claim_status") val claimStatus: String,
    @SerializedName("transport_mode") val transportMode: String,
    @SerializedName("estimated_pickup_time") val estimatedPickupTime: String? = null,
    @SerializedName("pickup_verified_at") val pickupVerifiedAt: String? = null,
    @SerializedName("handover_verified_at") val handoverVerifiedAt: String? = null,
    @SerializedName("handover_accepted") val handoverAccepted: Boolean? = null,
    @SerializedName("rejection_reason") val rejectionReason: String? = null,
    @SerializedName("created_at") val createdAt: String
)

data class PhotoUploadResponseDto(
    @SerializedName("photo_url") val photoUrl: String,
    @SerializedName("file_name") val fileName: String,
    @SerializedName("mime_type") val mimeType: String,
    @SerializedName("file_size_bytes") val fileSizeBytes: Long
)

data class AIDraftExtractionDto(
    @SerializedName("food_name") val foodName: String,
    @SerializedName("suggested_category") val suggestedCategory: String,
    @SerializedName("suggested_veg_non_veg") val suggestedVegNonVeg: String,
    @SerializedName("suggested_quantity") val suggestedQuantity: Double,
    @SerializedName("suggested_unit") val suggestedUnit: String,
    @SerializedName("suggested_portions") val suggestedPortions: Int,
    @SerializedName("advisory_notes") val advisoryNotes: String,
    @SerializedName("disclaimer") val disclaimer: String,
    @SerializedName("extraction_source") val extractionSource: String = "LOCAL_FOOD_DETECTOR"
)

data class ImpactMetricsDto(
    @SerializedName("status_label") val statusLabel: String,
    @SerializedName("total_kg_rescued") val totalKgRescued: Double,
    @SerializedName("estimated_meals_rescued") val estimatedMealsRescued: Int,
    @SerializedName("configured_kg_per_meal") val configuredKgPerMeal: Double,
    @SerializedName("claim_completion_rate_percent") val claimCompletionRatePercent: Double,
    @SerializedName("median_claim_minutes") val medianClaimMinutes: Double,
    @SerializedName("active_donations_count") val activeDonationsCount: Int,
    @SerializedName("completed_rescues_count") val completedRescuesCount: Int,
    @SerializedName("expired_donations_count") val expiredDonationsCount: Int,
    @SerializedName("rejected_donations_count") val rejectedDonationsCount: Int,
    @SerializedName("participating_donors_count") val participatingDonorsCount: Int,
    @SerializedName("participating_recipients_count") val participatingRecipientsCount: Int,
    @SerializedName("allocated_kg") val allocatedKg: Double = 0.0,
    @SerializedName("collected_kg") val collectedKg: Double = 0.0,
    @SerializedName("delivered_kg") val deliveredKg: Double = 0.0,
    @SerializedName("confirmed_kg") val confirmedKg: Double = 0.0,
    @SerializedName("confirmed_meals_rescued") val confirmedMealsRescued: Int = 0,
    @SerializedName("direct_volunteer_confirmed_kg") val directVolunteerConfirmedKg: Double = 0.0,
    @SerializedName("ngo_confirmed_kg") val ngoConfirmedKg: Double = 0.0
)

data class VolunteerProfileDto(
    @SerializedName("id") val id: String,
    @SerializedName("user_id") val userId: String,
    @SerializedName("full_name") val fullName: String,
    @SerializedName("phone_number") val phoneNumber: String,
    @SerializedName("vehicle_type") val vehicleType: String,
    @SerializedName("max_carrying_capacity_kg") val maxCarryingCapacityKg: Double,
    @SerializedName("is_available") val isAvailable: Boolean,
    @SerializedName("current_lat") val currentLat: Double? = null,
    @SerializedName("current_lon") val currentLon: Double? = null,
    @SerializedName("verification_status") val verificationStatus: String,
    @SerializedName("id_document_type") val idDocumentType: String? = null,
    @SerializedName("id_document_url") val idDocumentUrl: String? = null,
    @SerializedName("service_radius_km") val serviceRadiusKm: Double = 12.0,
    @SerializedName("active_task_count") val activeTaskCount: Int = 0,
    @SerializedName("completed_distributions_count") val completedDistributionsCount: Int = 0,
    @SerializedName("reliability_score") val reliabilityScore: Double = 1.0,
    @SerializedName("reviewer_notes") val reviewerNotes: String? = null,
    @SerializedName("reviewed_at") val reviewedAt: String? = null,
    @SerializedName("created_at") val createdAt: String
)

data class VolunteerRankedOfferDto(
    @SerializedName("donation") val donation: DonationDto,
    @SerializedName("score") val score: Double,
    @SerializedName("distance_km") val distanceKm: Double,
    @SerializedName("estimated_transit_minutes") val estimatedTransitMinutes: Int,
    @SerializedName("recommended_max_portions") val recommendedMaxPortions: Int,
    @SerializedName("explanation_text") val explanationText: String,
    @SerializedName("factor_breakdown") val factorBreakdown: Map<String, Double> = emptyMap(),
    @SerializedName("effective_weights") val effectiveWeights: Map<String, Double> = emptyMap()
)

data class VolunteerTaskDto(
    @SerializedName("task_id") val taskId: String,
    @SerializedName("claim_id") val claimId: String,
    @SerializedName("channel_type") val channelType: String = "DIRECT_VOLUNTEER",
    @SerializedName("status") val status: String,
    @SerializedName("volunteer_user_id") val volunteerUserId: String? = null,
    @SerializedName("volunteer_name") val volunteerName: String? = null,
    @SerializedName("donation_id") val donationId: String = "",
    @SerializedName("donation_title") val donationTitle: String,
    @SerializedName("donor_label") val donorLabel: String = "Verified Donor",
    @SerializedName("food_source_type") val foodSourceType: String = "COMMERCIAL_PREPARED",
    @SerializedName("portions") val portions: Int,
    @SerializedName("claimed_quantity") val claimedQuantity: Double = 0.0,
    @SerializedName("collected_quantity") val collectedQuantity: Double = 0.0,
    @SerializedName("delivered_quantity") val deliveredQuantity: Double = 0.0,
    @SerializedName("confirmed_quantity") val confirmedQuantity: Double = 0.0,
    @SerializedName("pickup_address") val pickupAddress: String,
    @SerializedName("pickup_lat") val pickupLat: Double,
    @SerializedName("pickup_lon") val pickupLon: Double,
    @SerializedName("dropoff_label", alternate = ["dropoff_address"]) val dropoffAddress: String,
    @SerializedName("dropoff_lat") val dropoffLat: Double,
    @SerializedName("dropoff_lon") val dropoffLon: Double,
    @SerializedName("distance_km") val distanceKm: Double,
    @SerializedName("estimated_minutes") val estimatedMinutes: Int,
    @SerializedName("consume_by") val consumeBy: String,
    @SerializedName("accepted_at") val acceptedAt: String? = null,
    @SerializedName("collected_at") val collectedAt: String? = null,
    @SerializedName("completed_at") val completedAt: String? = null,
    @SerializedName("created_at") val createdAt: String? = null
)

data class RecipientGroupDto(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String,
    @SerializedName("area_label") val areaLabel: String,
    @SerializedName("community_type") val communityType: String,
    @SerializedName("managed_by_org_id") val managedByOrgId: String? = null,
    @SerializedName("approximate_headcount") val approximateHeadcount: Int,
    @SerializedName("dietary_notes") val dietaryNotes: String? = null,
    @SerializedName("latitude") val latitude: Double,
    @SerializedName("longitude") val longitude: Double,
    @SerializedName("is_active") val isActive: Boolean = true,
    @SerializedName("created_at") val createdAt: String = ""
)

data class DistributionBatchDto(
    @SerializedName("id") val id: String,
    @SerializedName("allocation_id") val allocationId: String,
    @SerializedName("task_id") val taskId: String? = null,
    @SerializedName("recipient_group_id") val recipientGroupId: String,
    @SerializedName("recipient_group_name") val recipientGroupName: String? = null,
    @SerializedName("recipient_group_area") val recipientGroupArea: String? = null,
    @SerializedName("quantity_distributed") val quantityDistributed: Double,
    @SerializedName("estimated_portions") val estimatedPortions: Int,
    @SerializedName("status") val status: String,
    @SerializedName("notes") val notes: String? = null,
    @SerializedName("confirmed_at") val confirmedAt: String? = null,
    @SerializedName("created_at") val createdAt: String = ""
)

data class AllocationWithBatchesDto(
    @SerializedName("id") val id: String,
    @SerializedName("donation_id") val donationId: String,
    @SerializedName("channel_type") val channelType: String,
    @SerializedName("claim_status") val claimStatus: String,
    @SerializedName("recipient_org_id") val recipientOrgId: String? = null,
    @SerializedName("recipient_org_name") val recipientOrgName: String? = null,
    @SerializedName("volunteer_user_id") val volunteerUserId: String? = null,
    @SerializedName("volunteer_name") val volunteerName: String? = null,
    @SerializedName("claimed_quantity") val claimedQuantity: Double,
    @SerializedName("collected_quantity") val collectedQuantity: Double,
    @SerializedName("delivered_quantity") val deliveredQuantity: Double,
    @SerializedName("confirmed_quantity") val confirmedQuantity: Double,
    @SerializedName("claimed_portions") val claimedPortions: Int,
    @SerializedName("transport_mode") val transportMode: String,
    @SerializedName("handover_accepted") val handoverAccepted: Boolean? = null,
    @SerializedName("handover_verified_at") val handoverVerifiedAt: String? = null,
    @SerializedName("created_at") val createdAt: String = "",
    @SerializedName("batches") val batches: List<DistributionBatchDto> = emptyList()
)

data class ChannelMetricsBreakdownDto(
    @SerializedName("allocations_count") val allocationsCount: Int = 0,
    @SerializedName("allocated_quantity") val allocatedQuantity: Double = 0.0,
    @SerializedName("collected_quantity") val collectedQuantity: Double = 0.0,
    @SerializedName("delivered_quantity") val deliveredQuantity: Double = 0.0,
    @SerializedName("confirmed_quantity") val confirmedQuantity: Double = 0.0
)

data class ChannelSummaryDto(
    @SerializedName("direct_volunteer") val directVolunteer: ChannelMetricsBreakdownDto = ChannelMetricsBreakdownDto(),
    @SerializedName("ngo_distribution") val ngoDistribution: ChannelMetricsBreakdownDto = ChannelMetricsBreakdownDto(),
    @SerializedName("verified_volunteers_count") val verifiedVolunteersCount: Int = 0,
    @SerializedName("pending_volunteers_count") val pendingVolunteersCount: Int = 0,
    @SerializedName("verified_ngos_count") val verifiedNgosCount: Int = 0,
    @SerializedName("pending_ngos_count") val pendingNgosCount: Int = 0
)

data class NotificationItemDto(
    @SerializedName("id") val id: String = "",
    @SerializedName("created_at", alternate = ["timestamp"]) val timestamp: String = "",
    @SerializedName("recipient_phone") val recipientPhone: String? = null,
    @SerializedName("title") val title: String,
    @SerializedName("message") val message: String,
    @SerializedName("category") val category: String,
    @SerializedName("badge") val badge: String = "[SIMULATED SMS/PUSH]",
    @SerializedName("is_read") val isRead: Boolean = false
)

data class DonationTraceabilityDto(
    @SerializedName("donation_id") val donationId: String,
    @SerializedName("trace_log") val traceLog: List<Map<String, Any>> = emptyList(),
    @SerializedName("last_updated") val lastUpdated: String? = null
)

data class TraceabilityEvent(
    val timestamp: String,
    val event: String,
    val summary: String
) {
    companion object {
        fun fromMap(raw: Map<String, Any>): TraceabilityEvent {
            val timestamp = raw["timestamp"]?.toString().orEmpty()
            val event = raw["event"]?.toString() ?: "EVENT"
            val summaryParts = raw.entries
                .filter { it.key != "timestamp" && it.key != "event" && it.key != "actor_id" }
                .map { (k, v) -> "${k.replace('_', ' ')}: $v" }
            val summary = if (summaryParts.isNotEmpty()) {
                summaryParts.joinToString(" • ")
            } else {
                "Recorded on FoodBridge audit chain"
            }
            return TraceabilityEvent(
                timestamp = timestamp,
                event = event,
                summary = summary
            )
        }
    }
}
