package org.foodbridge.app.core.util

import org.foodbridge.app.data.models.DonationDto
import org.foodbridge.app.data.models.ListingStatus
import org.foodbridge.app.data.models.RecipientPathways

data class GuardResult(
    val allowed: Boolean,
    val reason: String? = null,
    val errorCode: Int = if (allowed) 200 else 400
)

/**
 * Shared client-side input validators enforcing FoodBridge PRD v2.0 registration,
 * conditional FSSAI (14-digit for Business/Organization donors, none for Individual),
 * FR-07 status lifecycle transitions, FR-08 expiry/cancelled/full guards,
 * FR-12 over-allocation prevention, FR-19/FR-20 handoff confirmation, and FR-24 moderation reasons.
 */
object Validators {

    fun validatePhoneNumber(phone: String): String? {
        val cleaned = phone.trim().replace(" ", "")
        return when {
            cleaned.length < 10 -> "Please enter a valid 10-digit phone number (e.g. +919847012345)."
            !cleaned.all { it.isDigit() || it == '+' } -> "Phone number may only contain digits and '+'."
            else -> null
        }
    }

    fun validateOptionalEmail(email: String): String? {
        val trimmed = email.trim()
        if (trimmed.isEmpty()) return null
        val atIdx = trimmed.indexOf('@')
        val dotIdx = trimmed.lastIndexOf('.')
        return if (atIdx <= 0 || dotIdx <= atIdx + 1 || dotIdx >= trimmed.length - 1) {
            "Please enter a valid email address."
        } else null
    }

    /**
     * Validates FSSAI 14-digit licence/registration strictly for BUSINESS and ORGANIZATION donors.
     * INDIVIDUAL donors do not submit FSSAI credentials on FoodBridge.
     */
    fun validateConditionalFssai(donorCategory: String, fssaiInput: String): String? {
        val normalized = donorCategory.trim().uppercase()
        if (normalized == "INDIVIDUAL") return null
        val digits = fssaiInput.filter { it.isDigit() }
        return if (digits.length != 14) {
            "A valid 14-digit FSSAI Licence / Registration Number is required for Business and Organization donors."
        } else null
    }

    fun validatePositiveQuantity(quantityText: String, maxAllowed: Double? = null): String? {
        val value = quantityText.trim().toDoubleOrNull()
        return when {
            value == null || value <= 0.0 -> "Quantity must be greater than zero."
            maxAllowed != null && value > maxAllowed -> "Requested quantity exceeds maximum allowed (${maxAllowed.toInt()})."
            else -> null
        }
    }

    fun validateConsumeWindowHours(hours: Double): String? =
        if (hours < 0.5) "Consume-by window must be at least 0.5 hours." else null

    /**
     * FR-08 + FR-10 + FR-12 guard: verifies a donation can accept a request for [requestedQuantity]
     * from [recipientPathway] without violating expiry, cancelled/flagged status, pathway restriction,
     * or allocation bounds.
     */
    fun validateDonationRequestable(
        donation: DonationDto,
        requestedQuantity: Double,
        recipientPathway: String = RecipientPathways.ORGANIZATION,
        nowMillis: Long = System.currentTimeMillis()
    ): GuardResult {
        val normalized = ListingStatus.normalize(donation.state)
        if (normalized == ListingStatus.EXPIRED) {
            return GuardResult(false, "This listing has expired and cannot be requested.", 409)
        }
        if (normalized == ListingStatus.CANCELLED) {
            return GuardResult(false, "This listing was cancelled by the donor.", 409)
        }
        if (normalized == ListingStatus.DRAFT) {
            return GuardResult(false, "Draft listings are not open for requests.", 409)
        }
        if (normalized == ListingStatus.FLAGGED || donation.safetyFlagCount > 0) {
            return GuardResult(false, "This listing is flagged for review and paused from requests.", 409)
        }
        if (normalized == ListingStatus.DELIVERED) {
            return GuardResult(false, "This listing has already been delivered.", 409)
        }
        if (!ListingStatus.isRequestable(donation.state)) {
            return GuardResult(false, "Listing is currently ${ListingStatus.displayLabel(donation.state)} and cannot accept new requests.", 409)
        }

        val consumeByMillis = TimeUtils.parseIsoTimestampMillis(donation.consumeByTimestamp)
        if (consumeByMillis != null && consumeByMillis <= nowMillis) {
            return GuardResult(false, "This listing has passed its consume-by window and is expired.", 409)
        }

        if (!RecipientPathways.allows(donation.allowedPathways, recipientPathway)) {
            return GuardResult(
                false,
                "This listing only allows ${RecipientPathways.displayLabel(donation.allowedPathways)} recipients.",
                403
            )
        }

        if (donation.availableQuantity <= 0.0 || donation.claimedQuantity >= donation.totalQuantity - 1e-6) {
            return GuardResult(false, "This listing is already fully allocated.", 409)
        }

        if (requestedQuantity <= 0.0) {
            return GuardResult(false, "Requested quantity must be greater than zero.", 400)
        }

        return validateAllocationTotal(
            totalQuantity = donation.totalQuantity,
            existingAllocatedQuantity = donation.claimedQuantity,
            additionalQuantity = requestedQuantity,
            availableQuantity = donation.availableQuantity
        )
    }

    /**
     * FR-12 over-allocation prevention guard.
     */
    fun validateAllocationTotal(
        totalQuantity: Double,
        existingAllocatedQuantity: Double,
        additionalQuantity: Double,
        availableQuantity: Double = (totalQuantity - existingAllocatedQuantity).coerceAtLeast(0.0)
    ): GuardResult {
        if (additionalQuantity <= 0.0) {
            return GuardResult(false, "Allocated quantity must be greater than zero.", 400)
        }
        if (additionalQuantity > availableQuantity + 1e-6) {
            return GuardResult(
                false,
                "Requested ${formatQty(additionalQuantity)} exceeds remaining ${formatQty(availableQuantity)} available.",
                409
            )
        }
        if (existingAllocatedQuantity + additionalQuantity > totalQuantity + 1e-6) {
            return GuardResult(
                false,
                "Total allocation (${formatQty(existingAllocatedQuantity + additionalQuantity)}) would exceed listing total (${formatQty(totalQuantity)}).",
                409
            )
        }
        return GuardResult(true)
    }

    /**
     * FR-07 lifecycle transition validator.
     */
    fun validateStatusTransition(fromStatus: String, toStatus: String): GuardResult {
        val from = ListingStatus.normalize(fromStatus)
        val to = ListingStatus.normalize(toStatus)
        if (from == to) return GuardResult(true)

        val allowedNext: Set<String> = when (from) {
            ListingStatus.DRAFT -> setOf(ListingStatus.AVAILABLE, ListingStatus.CANCELLED)
            ListingStatus.AVAILABLE -> setOf(
                ListingStatus.REQUESTED,
                ListingStatus.CONFIRMED,
                ListingStatus.EXPIRED,
                ListingStatus.CANCELLED,
                ListingStatus.FLAGGED
            )
            ListingStatus.REQUESTED -> setOf(
                ListingStatus.CONFIRMED,
                ListingStatus.AVAILABLE,
                ListingStatus.EXPIRED,
                ListingStatus.CANCELLED,
                ListingStatus.FLAGGED
            )
            ListingStatus.CONFIRMED -> setOf(
                ListingStatus.PICKUP_IN_PROGRESS,
                ListingStatus.AVAILABLE,
                ListingStatus.EXPIRED,
                ListingStatus.CANCELLED,
                ListingStatus.FLAGGED
            )
            ListingStatus.PICKUP_IN_PROGRESS -> setOf(
                ListingStatus.DELIVERED,
                ListingStatus.AVAILABLE,
                ListingStatus.FLAGGED
            )
            ListingStatus.FLAGGED -> setOf(
                ListingStatus.AVAILABLE,
                ListingStatus.CANCELLED,
                ListingStatus.EXPIRED
            )
            ListingStatus.DELIVERED, ListingStatus.EXPIRED, ListingStatus.CANCELLED -> emptySet()
            else -> emptySet()
        }

        return if (to in allowedNext) {
            GuardResult(true)
        } else {
            GuardResult(
                false,
                "Invalid status transition from ${ListingStatus.displayLabel(from)} to ${ListingStatus.displayLabel(to)}.",
                409
            )
        }
    }

    /**
     * FR-19 / FR-20 handoff confirmation & failed-delivery guard.
     */
    fun validateHandoffConfirmation(
        verifierType: String,
        accepted: Boolean,
        failureReason: String?
    ): GuardResult {
        val normalizedVerifier = verifierType.trim().uppercase()
        if (normalizedVerifier !in setOf("RECIPIENT", "INDIVIDUAL_RECIPIENT", "TRUSTED_VERIFIER")) {
            return GuardResult(
                false,
                "Handoff must be confirmed by the recipient or a trusted verifier.",
                400
            )
        }
        if (!accepted && (failureReason.isNullOrBlank() || failureReason.trim().length < 5)) {
            return GuardResult(
                false,
                "Please provide a failure reason (at least 5 characters) to escalate or reassign.",
                400
            )
        }
        return GuardResult(true)
    }

    /**
     * FR-24 admin moderation reason guard.
     */
    fun validateAdminModerationReason(reason: String?): GuardResult =
        if (reason.isNullOrBlank() || reason.trim().length < 5) {
            GuardResult(false, "A logged reason (at least 5 characters) is required for moderation actions.", 400)
        } else {
            GuardResult(true)
        }

    private fun formatQty(value: Double): String =
        if (value % 1.0 == 0.0) value.toInt().toString() else String.format(java.util.Locale.US, "%.1f", value)
}
