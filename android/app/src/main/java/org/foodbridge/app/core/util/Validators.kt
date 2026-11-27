package org.foodbridge.app.core.util

/**
 * Shared client-side input validators enforcing FoodBridge registration,
 * conditional FSSAI (14-digit for Business/Organization donors, none for Individual),
 * quantity bounds, and hygiene compliance rules before hitting the API.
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
}
