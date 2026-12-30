package org.foodbridge.app.core.util

import org.foodbridge.app.data.models.ClaimDto
import org.foodbridge.app.data.models.DonationDto
import org.foodbridge.app.data.models.ImpactMetricsDto
import org.foodbridge.app.data.models.ListingStatus
import kotlin.math.roundToInt

/**
 * Computes transparent FoodBridge PRD v2.0 impact metrics (FR-25, FR-26, §21):
 * - Counts DELIVERED records ONLY (excludes draft, available, requested, confirmed,
 *   pickup-in-progress, expired, cancelled, and flagged records).
 * - Reports measurement unit and estimation method explicitly.
 * - Flags demo/sample records as simulated.
 * - Makes NO unvalidated CO2 or emissions claims.
 */
object ImpactCalculator {

    const val DEFAULT_KG_PER_MEAL = 0.40
    const val SAMPLE_STATUS_LABEL = "SAMPLE / SIMULATED DATA"
    const val LIVE_STATUS_LABEL = "LIVE RECORDED DATA"
    const val MEASUREMENT_UNIT = "kg"
    const val ESTIMATION_METHOD =
        "Counted from DELIVERED records only. Estimated meals = delivered_kg / configured_kg_per_meal (0.40 kg/meal). Quantities in PORTIONS are converted at 0.40 kg/portion when explicit kg is not recorded."
    const val SDG_NOTES =
        "Aligns with SDG 2 (Zero Hunger) and SDG 12 (Responsible Consumption & Production). Indirect relevance to SDG 13 (Climate Action) only; no unvalidated CO2 or emissions totals are asserted."

    fun computeFromRecords(
        donations: List<DonationDto>,
        claims: List<ClaimDto>,
        kgPerMeal: Double = DEFAULT_KG_PER_MEAL,
        isSimulated: Boolean = donations.any { it.isSimulated } || claims.any { it.isSimulated },
        statusLabel: String = if (isSimulated) SAMPLE_STATUS_LABEL else LIVE_STATUS_LABEL
    ): ImpactMetricsDto {
        val safeKgPerMeal = if (kgPerMeal > 0.0) kgPerMeal else DEFAULT_KG_PER_MEAL
        val donationById = donations.associateBy { it.id }

        val deliveredClaims = claims.filter {
            ListingStatus.normalize(it.claimStatus) == ListingStatus.DELIVERED &&
                it.handoverAccepted != false
        }
        val rejectedCount = claims.count {
            ListingStatus.normalize(it.claimStatus) == ListingStatus.FLAGGED &&
                it.handoverAccepted == false
        } + donations.count {
            ListingStatus.normalize(it.state) == ListingStatus.FLAGGED
        }

        fun claimKg(claim: ClaimDto, fallbackToClaimed: Boolean): Double {
            val donation = donationById[claim.donationId]
            val isKgUnit = donation?.unit?.equals("KG", ignoreCase = true) == true
            val rawQty = when {
                claim.confirmedQuantity > 0.0 -> claim.confirmedQuantity
                claim.deliveredQuantity > 0.0 -> claim.deliveredQuantity
                fallbackToClaimed && claim.claimedQuantity > 0.0 -> claim.claimedQuantity
                else -> 0.0
            }
            return if (isKgUnit) {
                rawQty
            } else {
                val portions = if (rawQty > 0.0) rawQty else claim.claimedPortions.toDouble()
                if (rawQty > 0.0 && (claim.confirmedQuantity > 0.0 || claim.deliveredQuantity > 0.0)) {
                    // When portions are delivered, convert consistently via safeKgPerMeal.
                    portions * safeKgPerMeal
                } else {
                    portions * safeKgPerMeal
                }
            }
        }

        val deliveredKg = round2(deliveredClaims.sumOf { claimKg(it, fallbackToClaimed = true) })
        val confirmedKg = round2(
            deliveredClaims
                .filter { it.handoverAccepted == true || it.confirmedQuantity > 0.0 || it.handoffConfirmation?.accepted == true }
                .sumOf { claimKg(it, fallbackToClaimed = true) }
        )
        val allocatedKg = round2(
            claims.filter {
                ListingStatus.normalize(it.claimStatus) !in setOf(ListingStatus.CANCELLED, ListingStatus.EXPIRED)
            }.sumOf { claim ->
                val donation = donationById[claim.donationId]
                val isKgUnit = donation?.unit?.equals("KG", ignoreCase = true) == true
                if (isKgUnit) claim.claimedQuantity else claim.claimedPortions * safeKgPerMeal
            }
        )
        val collectedKg = round2(
            claims.filter {
                ListingStatus.normalize(it.claimStatus) in setOf(ListingStatus.PICKUP_IN_PROGRESS, ListingStatus.DELIVERED)
            }.sumOf { claim ->
                val donation = donationById[claim.donationId]
                val isKgUnit = donation?.unit?.equals("KG", ignoreCase = true) == true
                val qty = if (claim.collectedQuantity > 0.0) claim.collectedQuantity else claim.claimedQuantity
                if (isKgUnit) qty else qty * safeKgPerMeal
            }
        )

        val directDeliveredKg = round2(
            deliveredClaims
                .filter { it.channelType.equals("DIRECT_VOLUNTEER", ignoreCase = true) || it.recipientPathway.equals("INDIVIDUAL", ignoreCase = true) }
                .sumOf { claimKg(it, fallbackToClaimed = true) }
        )
        val ngoDeliveredKg = round2((deliveredKg - directDeliveredKg).coerceAtLeast(0.0))

        val estimatedMeals = (deliveredKg / safeKgPerMeal).roundToInt()
        val confirmedMeals = (confirmedKg / safeKgPerMeal).roundToInt()

        val activeDonations = donations.count {
            ListingStatus.normalize(it.state) == ListingStatus.AVAILABLE && it.availableQuantity > 0.0
        }
        val expiredDonations = donations.count {
            ListingStatus.normalize(it.state) == ListingStatus.EXPIRED
        }
        val donorIds = donations.mapNotNull { it.donorOrgId ?: it.donorDisplayLabel }.toSet()
        val recipientIds = deliveredClaims.mapNotNull { it.recipientOrgId ?: it.individualRecipientId }.toSet()

        val totalEligibleClaims = claims.count {
            ListingStatus.normalize(it.claimStatus) != ListingStatus.CANCELLED
        }
        val completionRate = if (totalEligibleClaims > 0) {
            round1((deliveredClaims.size.toDouble() / totalEligibleClaims.toDouble()) * 100.0)
        } else {
            0.0
        }

        val medianClaimMinutes = computeMedianClaimMinutes(donationById, deliveredClaims)

        return ImpactMetricsDto(
            statusLabel = statusLabel,
            totalKgRescued = deliveredKg,
            estimatedMealsRescued = estimatedMeals,
            configuredKgPerMeal = safeKgPerMeal,
            claimCompletionRatePercent = completionRate,
            medianClaimMinutes = medianClaimMinutes,
            activeDonationsCount = activeDonations,
            completedRescuesCount = deliveredClaims.size,
            expiredDonationsCount = expiredDonations,
            rejectedDonationsCount = rejectedCount,
            participatingDonorsCount = donorIds.size,
            participatingRecipientsCount = recipientIds.size,
            allocatedKg = allocatedKg,
            collectedKg = collectedKg,
            deliveredKg = deliveredKg,
            confirmedKg = confirmedKg,
            confirmedMealsRescued = confirmedMeals,
            directVolunteerConfirmedKg = directDeliveredKg,
            ngoConfirmedKg = ngoDeliveredKg,
            isSimulated = isSimulated,
            measurementUnit = MEASUREMENT_UNIT,
            estimationMethod = ESTIMATION_METHOD,
            deliveredRecordsOnly = true,
            sdgNotes = SDG_NOTES
        )
    }

    private fun computeMedianClaimMinutes(
        donationById: Map<String, DonationDto>,
        deliveredClaims: List<ClaimDto>
    ): Double {
        val deltas = deliveredClaims.mapNotNull { claim ->
            val donMillis = TimeUtils.parseIsoTimestampMillis(donationById[claim.donationId]?.createdAt)
            val claimMillis = TimeUtils.parseIsoTimestampMillis(claim.createdAt)
            if (donMillis != null && claimMillis != null && claimMillis >= donMillis) {
                (claimMillis - donMillis) / (1000.0 * 60.0)
            } else {
                null
            }
        }.sorted()
        if (deltas.isEmpty()) return 0.0
        val mid = deltas.size / 2
        val median = if (deltas.size % 2 == 1) deltas[mid] else (deltas[mid - 1] + deltas[mid]) / 2.0
        return round1(median)
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
