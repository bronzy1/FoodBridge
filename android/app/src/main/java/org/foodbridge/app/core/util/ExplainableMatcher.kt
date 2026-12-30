package org.foodbridge.app.core.util

import org.foodbridge.app.data.models.DonationDto
import org.foodbridge.app.data.models.ListingStatus
import org.foodbridge.app.data.models.RecipientPathways
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure deterministic rules-based matching engine for FoodBridge PRD v2.0 (§9, FR-15, §20).
 *
 * Hard eligibility gates run first. Eligible pairs are then scored using tunable weights:
 * - Pickup feasibility / distance: 35%
 * - Urgency (consume-by proximity): 30%
 * - Quantity / capacity fit: 25%
 * - Recipient preference: 10%
 *
 * This engine is strictly rules-based matching and is never labeled or presented as AI.
 */
object ExplainableMatcher {

    const val METHOD_LABEL = "Rules-based matching"

    const val KEY_PICKUP_FEASIBILITY = "pickup_feasibility"
    const val KEY_URGENCY = "urgency"
    const val KEY_QUANTITY_FIT = "quantity_fit"
    const val KEY_RECIPIENT_PREFERENCE = "recipient_preference"

    data class MatchingWeights(
        val pickupFeasibility: Double = 0.35,
        val urgency: Double = 0.30,
        val quantityFit: Double = 0.25,
        val recipientPreference: Double = 0.10
    ) {
        init {
            require(
                pickupFeasibility >= 0.0 &&
                    urgency >= 0.0 &&
                    quantityFit >= 0.0 &&
                    recipientPreference >= 0.0
            ) { "Matching weights must be non-negative." }
            require(sum() > 0.0) { "At least one matching weight must be positive." }
        }

        fun sum(): Double = pickupFeasibility + urgency + quantityFit + recipientPreference

        fun normalized(): MatchingWeights {
            val total = sum()
            return MatchingWeights(
                pickupFeasibility = pickupFeasibility / total,
                urgency = urgency / total,
                quantityFit = quantityFit / total,
                recipientPreference = recipientPreference / total
            )
        }

        fun asMap(): Map<String, Double> {
            val n = normalized()
            return linkedMapOf(
                KEY_PICKUP_FEASIBILITY to n.pickupFeasibility,
                KEY_URGENCY to n.urgency,
                KEY_QUANTITY_FIT to n.quantityFit,
                KEY_RECIPIENT_PREFERENCE to n.recipientPreference
            )
        }
    }

    data class MatchRecipientContext(
        val pathway: String = RecipientPathways.ORGANIZATION,
        val isEligible: Boolean = true,
        val eligibilityStatus: String = "VERIFIED",
        val latitude: Double? = null,
        val longitude: Double? = null,
        val maxPickupDistanceKm: Double = 15.0,
        val maxTransitMinutes: Int = 60,
        val requestedQuantity: Double? = null,
        val capacityQuantity: Double = 100.0,
        val dietaryPreferences: Set<String> = emptySet(),
        val allergenRestrictions: Set<String> = emptySet(),
        val preferredCategories: Set<String> = emptySet(),
        val preferredStorageConditions: Set<String> = emptySet(),
        val deliveryPreference: String? = null
    )

    data class MatchFactorScore(
        val key: String,
        val label: String,
        val weight: Double,
        val rawScore: Double,
        val weightedContribution: Double,
        val note: String
    )

    data class MatchResult(
        val eligible: Boolean,
        val totalScore: Double,
        val breakdown: Map<String, Double>,
        val reasons: List<String>,
        val methodLabel: String = METHOD_LABEL,
        val rejectionReasons: List<String> = emptyList(),
        val factorDetails: List<MatchFactorScore> = emptyList(),
        val effectiveWeights: Map<String, Double> = emptyMap(),
        val distanceKm: Double? = null,
        val estimatedTransitMinutes: Int? = null
    )

    fun evaluate(
        donation: DonationDto,
        recipient: MatchRecipientContext,
        weights: MatchingWeights = MatchingWeights(),
        nowMillis: Long = System.currentTimeMillis()
    ): MatchResult {
        val rejections = mutableListOf<String>()
        val normalizedWeights = weights.normalized()

        // Gate 1: Listing must be available/requestable and unflagged
        val normalizedStatus = ListingStatus.normalize(donation.state)
        if (!ListingStatus.isRequestable(donation.state) || normalizedStatus != ListingStatus.AVAILABLE) {
            rejections += "Listing status is ${ListingStatus.displayLabel(donation.state)} (not open for requests)."
        }
        if (donation.safetyFlagCount > 0) {
            rejections += "Listing has ${donation.safetyFlagCount} unresolved safety flag(s)."
        }

        // Gate 2: Not expired (consume-by and pickup window still open)
        val consumeByMillis = TimeUtils.parseIsoTimestampMillis(donation.consumeByTimestamp)
        val pickupEndMillis = TimeUtils.parseIsoTimestampMillis(donation.pickupEndTimestamp)
        val remainingConsumeHours = if (consumeByMillis != null) {
            (consumeByMillis - nowMillis) / (1000.0 * 3600.0)
        } else {
            null
        }
        val remainingPickupMinutes = if (pickupEndMillis != null) {
            ((pickupEndMillis - nowMillis) / (1000.0 * 60.0)).roundToInt()
        } else {
            null
        }

        if (remainingConsumeHours != null && remainingConsumeHours <= 0.0) {
            rejections += "Listing consume-by deadline has passed."
        }
        if (remainingPickupMinutes != null && remainingPickupMinutes <= 0) {
            rejections += "Pickup window has already closed."
        }

        // Gate 3: Recipient eligibility and pathway compatibility
        val statusUpper = recipient.eligibilityStatus.trim().uppercase()
        if (!recipient.isEligible || statusUpper !in setOf("VERIFIED", "ELIGIBLE")) {
            rejections += "Recipient status (${recipient.eligibilityStatus}) is not eligible to receive donations."
        }
        if (!RecipientPathways.allows(donation.allowedPathways, recipient.pathway)) {
            rejections += "Listing pathway (${RecipientPathways.displayLabel(donation.allowedPathways)}) excludes ${RecipientPathways.displayLabel(recipient.pathway)} recipients."
        }

        // Gate 4: Dietary and allergen compatibility
        val dietPrefs = recipient.dietaryPreferences.map { it.trim().uppercase() }.toSet()
        val donationDiet = donation.vegNonVeg.trim().uppercase()
        if (dietPrefs.contains("VEG") && !dietPrefs.contains("NON_VEG") && donationDiet == "NON_VEG") {
            rejections += "Donation is NON_VEG, incompatible with recipient VEG-only restriction."
        }
        val restrictedAllergens = recipient.allergenRestrictions.map { it.trim().uppercase() }.toSet()
        val overlappingAllergens = donation.allergensDeclared
            .map { it.trim().uppercase() }
            .filter { it in restrictedAllergens }
        if (overlappingAllergens.isNotEmpty()) {
            rejections += "Contains restricted allergen(s): ${overlappingAllergens.joinToString(", ")}."
        }

        // Gate 5: Quantity remaining (and requested quantity fits)
        if (donation.availableQuantity <= 0.0 || donation.claimedQuantity >= donation.totalQuantity - 1e-6) {
            rejections += "No remaining quantity available."
        }
        val requested = recipient.requestedQuantity
        if (requested != null && requested > donation.availableQuantity + 1e-6) {
            rejections += "Requested quantity (${formatNum(requested)}) exceeds remaining (${formatNum(donation.availableQuantity)})."
        }

        // Gate 6: Pickup/delivery feasibility within window
        val distanceKm = if (recipient.latitude != null && recipient.longitude != null) {
            haversineKm(donation.latitude, donation.longitude, recipient.latitude, recipient.longitude)
        } else {
            null
        }
        val estimatedTransitMinutes = distanceKm?.let { estimateTransitMinutes(it) }

        if (distanceKm != null && distanceKm > recipient.maxPickupDistanceKm && !donation.donorDropoffPossible) {
            rejections += "Distance (${String.format(Locale.US, "%.1f", distanceKm)} km) exceeds max pickup radius (${String.format(Locale.US, "%.1f", recipient.maxPickupDistanceKm)} km)."
        }
        if (estimatedTransitMinutes != null && estimatedTransitMinutes > recipient.maxTransitMinutes && !donation.donorDropoffPossible) {
            rejections += "Estimated transit ($estimatedTransitMinutes min) exceeds recipient limit (${recipient.maxTransitMinutes} min)."
        }
        if (estimatedTransitMinutes != null && remainingPickupMinutes != null && remainingPickupMinutes in 1 until estimatedTransitMinutes) {
            rejections += "Estimated transit ($estimatedTransitMinutes min) exceeds remaining pickup window ($remainingPickupMinutes min)."
        }

        if (rejections.isNotEmpty()) {
            return MatchResult(
                eligible = false,
                totalScore = 0.0,
                breakdown = linkedMapOf(
                    KEY_PICKUP_FEASIBILITY to 0.0,
                    KEY_URGENCY to 0.0,
                    KEY_QUANTITY_FIT to 0.0,
                    KEY_RECIPIENT_PREFERENCE to 0.0
                ),
                reasons = rejections,
                methodLabel = METHOD_LABEL,
                rejectionReasons = rejections,
                effectiveWeights = normalizedWeights.asMap(),
                distanceKm = distanceKm?.let { round2(it) },
                estimatedTransitMinutes = estimatedTransitMinutes
            )
        }

        // Deterministic weighted scoring (§9: 35 / 30 / 25 / 10 default)
        val pickupScore = computePickupFeasibilityScore(
            distanceKm = distanceKm,
            maxDistanceKm = recipient.maxPickupDistanceKm,
            estimatedTransitMinutes = estimatedTransitMinutes,
            remainingPickupMinutes = remainingPickupMinutes,
            donorDropoffPossible = donation.donorDropoffPossible
        )
        val urgencyScore = computeUrgencyScore(remainingConsumeHours)
        val quantityScore = computeQuantityFitScore(
            availableQuantity = donation.availableQuantity,
            targetQuantity = recipient.requestedQuantity ?: recipient.capacityQuantity
        )
        val preferenceScore = computeRecipientPreferenceScore(donation, recipient)

        val pickupDetail = MatchFactorScore(
            key = KEY_PICKUP_FEASIBILITY,
            label = "Pickup feasibility & distance",
            weight = normalizedWeights.pickupFeasibility,
            rawScore = round2(pickupScore),
            weightedContribution = round4(pickupScore * normalizedWeights.pickupFeasibility),
            note = buildPickupNote(distanceKm, estimatedTransitMinutes, donation.donorDropoffPossible)
        )
        val urgencyDetail = MatchFactorScore(
            key = KEY_URGENCY,
            label = "Urgency (deadline proximity)",
            weight = normalizedWeights.urgency,
            rawScore = round2(urgencyScore),
            weightedContribution = round4(urgencyScore * normalizedWeights.urgency),
            note = buildUrgencyNote(remainingConsumeHours)
        )
        val quantityDetail = MatchFactorScore(
            key = KEY_QUANTITY_FIT,
            label = "Quantity / capacity fit",
            weight = normalizedWeights.quantityFit,
            rawScore = round2(quantityScore),
            weightedContribution = round4(quantityScore * normalizedWeights.quantityFit),
            note = "${formatNum(donation.availableQuantity)} ${donation.unit.lowercase(Locale.US)} available vs ${formatNum(recipient.requestedQuantity ?: recipient.capacityQuantity)} target."
        )
        val preferenceDetail = MatchFactorScore(
            key = KEY_RECIPIENT_PREFERENCE,
            label = "Recipient preference",
            weight = normalizedWeights.recipientPreference,
            rawScore = round2(preferenceScore),
            weightedContribution = round4(preferenceScore * normalizedWeights.recipientPreference),
            note = buildPreferenceNote(donation, recipient)
        )

        val details = listOf(pickupDetail, urgencyDetail, quantityDetail, preferenceDetail)
        val totalScore = round4(details.sumOf { it.weightedContribution }.coerceIn(0.0, 1.0))

        val breakdown = linkedMapOf(
            KEY_PICKUP_FEASIBILITY to pickupDetail.rawScore,
            KEY_URGENCY to urgencyDetail.rawScore,
            KEY_QUANTITY_FIT to quantityDetail.rawScore,
            KEY_RECIPIENT_PREFERENCE to preferenceDetail.rawScore
        )

        val reasons = listOf(
            "$METHOD_LABEL (35/30/25/10 rules): score ${(totalScore * 100).roundToInt()}%",
            "Pickup (${pct(normalizedWeights.pickupFeasibility)}): ${pickupDetail.note}",
            "Urgency (${pct(normalizedWeights.urgency)}): ${urgencyDetail.note}",
            "Quantity fit (${pct(normalizedWeights.quantityFit)}): ${quantityDetail.note}",
            "Preference (${pct(normalizedWeights.recipientPreference)}): ${preferenceDetail.note}"
        )

        return MatchResult(
            eligible = true,
            totalScore = totalScore,
            breakdown = breakdown,
            reasons = reasons,
            methodLabel = METHOD_LABEL,
            rejectionReasons = emptyList(),
            factorDetails = details,
            effectiveWeights = normalizedWeights.asMap(),
            distanceKm = distanceKm?.let { round2(it) },
            estimatedTransitMinutes = estimatedTransitMinutes
        )
    }

    fun rankDonations(
        donations: List<DonationDto>,
        recipient: MatchRecipientContext,
        weights: MatchingWeights = MatchingWeights(),
        nowMillis: Long = System.currentTimeMillis()
    ): List<Pair<DonationDto, MatchResult>> {
        return donations
            .map { it to evaluate(it, recipient, weights, nowMillis) }
            .filter { it.second.eligible }
            .sortedWith(
                compareByDescending<Pair<DonationDto, MatchResult>> { it.second.totalScore }
                    .thenBy { it.second.distanceKm ?: Double.MAX_VALUE }
                    .thenBy { TimeUtils.parseIsoTimestampMillis(it.first.consumeByTimestamp) ?: Long.MAX_VALUE }
            )
    }

    fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val earthRadiusKm = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1.0 - a))
        return earthRadiusKm * c
    }

    fun estimateTransitMinutes(distanceKm: Double): Int =
        ceil(distanceKm * 3.5 + 10.0).toInt().coerceAtLeast(10)

    private fun computePickupFeasibilityScore(
        distanceKm: Double?,
        maxDistanceKm: Double,
        estimatedTransitMinutes: Int?,
        remainingPickupMinutes: Int?,
        donorDropoffPossible: Boolean
    ): Double {
        val distanceScore = if (distanceKm != null && maxDistanceKm > 0.0) {
            (1.0 - (distanceKm / maxDistanceKm)).coerceIn(0.0, 1.0)
        } else {
            0.70
        }
        val windowScore = if (estimatedTransitMinutes != null && remainingPickupMinutes != null && remainingPickupMinutes > 0) {
            val slackRatio = (remainingPickupMinutes - estimatedTransitMinutes).toDouble() / remainingPickupMinutes.toDouble()
            slackRatio.coerceIn(0.15, 1.0)
        } else {
            0.75
        }
        val dropoffBonus = if (donorDropoffPossible) 0.15 else 0.0
        return (distanceScore * 0.65 + windowScore * 0.35 + dropoffBonus).coerceIn(0.0, 1.0)
    }

    private fun computeUrgencyScore(remainingHours: Double?): Double {
        val hrs = remainingHours ?: return 0.50
        return when {
            hrs <= 2.0 -> 1.00
            hrs <= 4.0 -> 0.80
            hrs <= 8.0 -> 0.60
            hrs <= 24.0 -> 0.35
            else -> 0.20
        }
    }

    private fun computeQuantityFitScore(availableQuantity: Double, targetQuantity: Double): Double {
        if (targetQuantity <= 0.0) return 0.50
        val ratio = availableQuantity / targetQuantity
        return when {
            ratio in 0.75..1.15 -> 1.00
            ratio in 0.50..0.75 -> 0.85
            ratio in 1.15..1.50 -> 0.80
            ratio in 0.25..0.50 -> 0.65
            ratio > 1.50 -> 0.60
            else -> 0.40
        }
    }

    private fun computeRecipientPreferenceScore(
        donation: DonationDto,
        recipient: MatchRecipientContext
    ): Double {
        var score = 0.40
        val prefCats = recipient.preferredCategories.map { it.trim().uppercase() }.toSet()
        if (prefCats.isNotEmpty() && donation.foodCategory.trim().uppercase() in prefCats) {
            score += 0.30
        } else if (prefCats.isEmpty()) {
            score += 0.15
        }
        val prefStorage = recipient.preferredStorageConditions.map { it.trim().uppercase() }.toSet()
        if (prefStorage.isNotEmpty() && donation.storageConditionDeclared.trim().uppercase() in prefStorage) {
            score += 0.15
        } else if (prefStorage.isEmpty()) {
            score += 0.10
        }
        val prefDiet = recipient.dietaryPreferences.map { it.trim().uppercase() }.toSet()
        if (prefDiet.isNotEmpty() && donation.vegNonVeg.trim().uppercase() in prefDiet) {
            score += 0.15
        }
        if (recipient.deliveryPreference.equals("VOLUNTEER_DELIVERY", ignoreCase = true) && donation.donorDropoffPossible) {
            score += 0.10
        }
        return score.coerceIn(0.0, 1.0)
    }

    private fun buildPickupNote(
        distanceKm: Double?,
        transitMinutes: Int?,
        dropoffPossible: Boolean
    ): String {
        val parts = mutableListOf<String>()
        if (distanceKm != null) {
            parts += "${String.format(Locale.US, "%.1f", distanceKm)} km"
        }
        if (transitMinutes != null) {
            parts += "~$transitMinutes min transit"
        }
        if (dropoffPossible) {
            parts += "donor drop-off available"
        }
        return if (parts.isEmpty()) "Approximate area feasible." else parts.joinToString(" • ")
    }

    private fun buildUrgencyNote(remainingHours: Double?): String {
        val hrs = remainingHours ?: return "Deadline window available."
        return when {
            hrs <= 2.0 -> "High urgency (${String.format(Locale.US, "%.1f", hrs)}h left)"
            hrs <= 4.0 -> "Moderate urgency (${String.format(Locale.US, "%.1f", hrs)}h left)"
            else -> "${String.format(Locale.US, "%.1f", hrs)}h remaining before consume-by"
        }
    }

    private fun buildPreferenceNote(
        donation: DonationDto,
        recipient: MatchRecipientContext
    ): String {
        val matches = mutableListOf<String>()
        if (recipient.preferredCategories.any { it.equals(donation.foodCategory, ignoreCase = true) }) {
            matches += donation.foodCategory.lowercase(Locale.US).replace('_', ' ')
        }
        if (recipient.preferredStorageConditions.any { it.equals(donation.storageConditionDeclared, ignoreCase = true) }) {
            matches += "${donation.storageConditionDeclared.lowercase(Locale.US).replace('_', ' ')} storage"
        }
        if (recipient.dietaryPreferences.any { it.equals(donation.vegNonVeg, ignoreCase = true) }) {
            matches += donation.vegNonVeg
        }
        return if (matches.isEmpty()) "General preference compatibility" else "Matches ${matches.joinToString(", ")}"
    }

    private fun pct(weight: Double): String = "${(weight * 100).roundToInt()}%"
    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
    private fun round4(v: Double): Double = (v * 10000.0).roundToInt() / 10000.0
    private fun formatNum(v: Double): String =
        if (v % 1.0 == 0.0) v.toInt().toString() else String.format(Locale.US, "%.1f", v)
}
