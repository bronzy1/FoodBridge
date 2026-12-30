package org.foodbridge.app

import com.google.gson.Gson
import kotlinx.coroutines.test.runTest
import org.foodbridge.app.core.network.ApiResult
import org.foodbridge.app.core.network.RetrofitClient
import org.foodbridge.app.core.session.InMemorySessionStore
import org.foodbridge.app.core.session.SessionManager
import org.foodbridge.app.core.util.ExplainableMatcher
import org.foodbridge.app.core.util.ImpactCalculator
import org.foodbridge.app.core.util.Validators
import org.foodbridge.app.data.models.ClaimDto
import org.foodbridge.app.data.models.DonationDto
import org.foodbridge.app.data.models.IndividualRecipientProfileDto
import org.foodbridge.app.data.models.ListingStatus
import org.foodbridge.app.data.models.PrivacyMasking
import org.foodbridge.app.data.models.RecipientPathways
import org.foodbridge.app.data.repository.FoodBridgeRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class PrdV2DomainAndMatcherTest {

    private val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    private val fixedNow = isoFormat.parse("2026-12-29T10:00:00Z")!!.time

    private fun isoAtOffsetHours(hours: Double): String =
        isoFormat.format(Date(fixedNow + (hours * 3600 * 1000).toLong()))

    private fun sampleDonation(
        id: String = "don-test-1",
        state: String = ListingStatus.AVAILABLE,
        allowedPathways: String = RecipientPathways.BOTH,
        vegNonVeg: String = "VEG",
        allergens: List<String> = emptyList(),
        totalQuantity: Double = 50.0,
        availableQuantity: Double = 40.0,
        claimedQuantity: Double = 10.0,
        unit: String = "PORTIONS",
        consumeByHours: Double = 2.5,
        pickupEndHours: Double = 2.0,
        lat: Double = 8.5022,
        lon: Double = 76.9522,
        dropoffPossible: Boolean = false,
        safetyFlagCount: Int = 0,
        category: String = "COOKED_MEALS",
        storage: String = "HEATED_WARMER",
        isSimulated: Boolean = true
    ): DonationDto = DonationDto(
        id = id,
        donorOrgId = "org-d1",
        donorOrgName = "Azad Hotel & Bakery, Palayam",
        title = "Surplus Kerala Meal",
        foodCategory = category,
        vegNonVeg = vegNonVeg,
        totalQuantity = totalQuantity,
        availableQuantity = availableQuantity,
        claimedQuantity = claimedQuantity,
        unit = unit,
        estimatedPortions = totalQuantity.toInt(),
        preparationTimestamp = isoAtOffsetHours(-1.0),
        consumeByTimestamp = isoAtOffsetHours(consumeByHours),
        pickupStartTimestamp = isoAtOffsetHours(-0.5),
        pickupEndTimestamp = isoAtOffsetHours(pickupEndHours),
        storageConditionDeclared = storage,
        allergensDeclared = allergens,
        pickupAddress = "Palayam, Thiruvananthapuram",
        latitude = lat,
        longitude = lon,
        donorDropoffPossible = dropoffPossible,
        state = state,
        rescueRound = 1,
        safetyFlagCount = safetyFlagCount,
        humanListingConfirmed = true,
        additionalNotes = null,
        photoUrls = emptyList(),
        createdAt = isoAtOffsetHours(-1.0),
        allowedPathways = allowedPathways,
        isSimulated = isSimulated
    )

    private fun sampleRecipient(
        pathway: String = RecipientPathways.ORGANIZATION,
        isEligible: Boolean = true,
        eligibilityStatus: String = "VERIFIED",
        lat: Double = 8.5180,
        lon: Double = 76.9430,
        maxDistanceKm: Double = 15.0,
        maxTransitMinutes: Int = 60,
        requestedQty: Double? = null,
        capacityQty: Double = 40.0,
        dietaryPrefs: Set<String> = emptySet(),
        allergenRestrictions: Set<String> = emptySet(),
        preferredCategories: Set<String> = setOf("COOKED_MEALS"),
        preferredStorage: Set<String> = setOf("HEATED_WARMER")
    ) = ExplainableMatcher.MatchRecipientContext(
        pathway = pathway,
        isEligible = isEligible,
        eligibilityStatus = eligibilityStatus,
        latitude = lat,
        longitude = lon,
        maxPickupDistanceKm = maxDistanceKm,
        maxTransitMinutes = maxTransitMinutes,
        requestedQuantity = requestedQty,
        capacityQuantity = capacityQty,
        dietaryPreferences = dietaryPrefs,
        allergenRestrictions = allergenRestrictions,
        preferredCategories = preferredCategories,
        preferredStorageConditions = preferredStorage
    )

    @Before
    fun setupSession() {
        RetrofitClient.init(SessionManager(InMemorySessionStore()))
        FoodBridgeRepository.resetToDemoSeed()
    }

    // -----------------------------------------
    // ExplainableMatcher (§9, FR-15, §20)
    // -----------------------------------------

    @Test
    fun matcherAppliesDefault35_30_25_10WeightsAndNeverLabelsAi() {
        val weights = ExplainableMatcher.MatchingWeights()
        assertEquals(0.35, weights.pickupFeasibility, 0.0001)
        assertEquals(0.30, weights.urgency, 0.0001)
        assertEquals(0.25, weights.quantityFit, 0.0001)
        assertEquals(0.10, weights.recipientPreference, 0.0001)
        assertEquals(1.0, weights.sum(), 0.0001)

        val donation = sampleDonation(consumeByHours = 1.5, pickupEndHours = 1.2, availableQuantity = 40.0)
        val recipient = sampleRecipient(capacityQty = 40.0, dietaryPrefs = setOf("VEG"))
        val result = ExplainableMatcher.evaluate(donation, recipient, weights, fixedNow)

        assertTrue(result.eligible)
        assertEquals("Rules-based matching", result.methodLabel)
        assertFalse(result.methodLabel.contains("AI", ignoreCase = true))
        assertTrue(result.reasons.none { Regex("\\bAI\\b", RegexOption.IGNORE_CASE).containsMatchIn(it) })
        assertEquals(
            setOf(
                ExplainableMatcher.KEY_PICKUP_FEASIBILITY,
                ExplainableMatcher.KEY_URGENCY,
                ExplainableMatcher.KEY_QUANTITY_FIT,
                ExplainableMatcher.KEY_RECIPIENT_PREFERENCE
            ),
            result.breakdown.keys
        )

        val recomputedTotal = result.factorDetails.sumOf { it.rawScore * it.weight }
        assertEquals(recomputedTotal, result.totalScore, 0.01)
        assertTrue(result.reasons.size >= 4)
        assertNotNull(result.distanceKm)
        assertNotNull(result.estimatedTransitMinutes)
    }

    @Test
    fun matcherHardGatesBlockExpiredFlaggedIneligibleDietAllergenAndWindow() {
        val recipient = sampleRecipient(
            pathway = RecipientPathways.INDIVIDUAL,
            dietaryPrefs = setOf("VEG"),
            allergenRestrictions = setOf("NUTS"),
            maxDistanceKm = 5.0
        )

        // Expired consume-by
        val expired = ExplainableMatcher.evaluate(
            sampleDonation(consumeByHours = -0.5, pickupEndHours = 1.0),
            recipient,
            nowMillis = fixedNow
        )
        assertFalse(expired.eligible)
        assertEquals(0.0, expired.totalScore, 0.0001)
        assertTrue(expired.rejectionReasons.any { it.contains("deadline", ignoreCase = true) })

        // Flagged / safety flags
        val flagged = ExplainableMatcher.evaluate(
            sampleDonation(state = ListingStatus.FLAGGED, safetyFlagCount = 1),
            recipient,
            nowMillis = fixedNow
        )
        assertFalse(flagged.eligible)
        assertTrue(flagged.rejectionReasons.isNotEmpty())

        // Pathway mismatch (ORG only vs INDIVIDUAL)
        val orgOnly = ExplainableMatcher.evaluate(
            sampleDonation(allowedPathways = RecipientPathways.ORGANIZATION),
            recipient,
            nowMillis = fixedNow
        )
        assertFalse(orgOnly.eligible)
        assertTrue(orgOnly.rejectionReasons.any { it.contains("pathway", ignoreCase = true) })

        // Dietary incompatibility (NON_VEG vs VEG-only)
        val nonVeg = ExplainableMatcher.evaluate(
            sampleDonation(vegNonVeg = "NON_VEG"),
            recipient,
            nowMillis = fixedNow
        )
        assertFalse(nonVeg.eligible)
        assertTrue(nonVeg.rejectionReasons.any { it.contains("NON_VEG", ignoreCase = true) })

        // Allergen restriction overlap
        val allergenConflict = ExplainableMatcher.evaluate(
            sampleDonation(allergens = listOf("NUTS", "DAIRY")),
            recipient,
            nowMillis = fixedNow
        )
        assertFalse(allergenConflict.eligible)
        assertTrue(allergenConflict.rejectionReasons.any { it.contains("NUTS", ignoreCase = true) })

        // Ineligible recipient
        val ineligibleRecipient = ExplainableMatcher.evaluate(
            sampleDonation(),
            sampleRecipient(isEligible = false, eligibilityStatus = "SUSPENDED"),
            nowMillis = fixedNow
        )
        assertFalse(ineligibleRecipient.eligible)

        // Quantity exceeded
        val overRequested = ExplainableMatcher.evaluate(
            sampleDonation(availableQuantity = 5.0),
            sampleRecipient(requestedQty = 10.0),
            nowMillis = fixedNow
        )
        assertFalse(overRequested.eligible)

        // Distance infeasible without drop-off
        val tooFar = ExplainableMatcher.evaluate(
            sampleDonation(lat = 9.9816, lon = 76.2798, dropoffPossible = false),
            recipient,
            nowMillis = fixedNow
        )
        assertFalse(tooFar.eligible)
        assertTrue(tooFar.rejectionReasons.any { it.contains("Distance", ignoreCase = true) })

        // Window too short for transit
        val tightWindow = ExplainableMatcher.evaluate(
            sampleDonation(lat = 8.5364, lon = 76.9687, pickupEndHours = 0.05, consumeByHours = 2.0),
            recipient.copy(maxPickupDistanceKm = 15.0),
            nowMillis = fixedNow
        )
        assertFalse(tightWindow.eligible)
        assertTrue(tightWindow.rejectionReasons.any { it.contains("window", ignoreCase = true) })
    }

    @Test
    fun matcherRanksUrgentCloserListingHigher() {
        val urgentNear = sampleDonation(id = "d-urgent", consumeByHours = 1.2, pickupEndHours = 1.0, lat = 8.5150, lon = 76.9440)
        val slowFar = sampleDonation(id = "d-slow", consumeByHours = 20.0, pickupEndHours = 12.0, lat = 8.5686, lon = 76.8731)
        val recipient = sampleRecipient(maxDistanceKm = 20.0, capacityQty = 40.0)

        val ranked = ExplainableMatcher.rankDonations(listOf(slowFar, urgentNear), recipient, nowMillis = fixedNow)
        assertEquals(2, ranked.size)
        assertEquals("d-urgent", ranked.first().first.id)
        assertTrue(ranked[0].second.totalScore > ranked[1].second.totalScore)
    }

    @Test
    fun matcherSupportsTunableWeights() {
        val urgentFar = sampleDonation(id = "d-urgent-far", consumeByHours = 1.0, pickupEndHours = 0.9, lat = 8.5580, lon = 76.9000)
        val relaxedNear = sampleDonation(id = "d-relaxed-near", consumeByHours = 18.0, pickupEndHours = 12.0, lat = 8.5182, lon = 76.9432)
        val recipient = sampleRecipient(maxDistanceKm = 20.0, capacityQty = 40.0)

        val urgencyHeavy = ExplainableMatcher.MatchingWeights(
            pickupFeasibility = 0.10,
            urgency = 0.70,
            quantityFit = 0.10,
            recipientPreference = 0.10
        )
        val distanceHeavy = ExplainableMatcher.MatchingWeights(
            pickupFeasibility = 0.70,
            urgency = 0.10,
            quantityFit = 0.10,
            recipientPreference = 0.10
        )

        val topUrgency = ExplainableMatcher.rankDonations(listOf(relaxedNear, urgentFar), recipient, urgencyHeavy, fixedNow)
        val topDistance = ExplainableMatcher.rankDonations(listOf(relaxedNear, urgentFar), recipient, distanceHeavy, fixedNow)

        assertEquals("d-urgent-far", topUrgency.first().first.id)
        assertEquals("d-relaxed-near", topDistance.first().first.id)
    }

    // -----------------------------------------
    // FR-07, FR-08, FR-12 Status & Allocation Guards
    // -----------------------------------------

    @Test
    fun guardsBlockExpiredCancelledFullAndOverAllocation() {
        assertFalse(Validators.validateDonationRequestable(sampleDonation(state = ListingStatus.EXPIRED), 5.0, nowMillis = fixedNow).allowed)
        assertFalse(Validators.validateDonationRequestable(sampleDonation(state = ListingStatus.CANCELLED), 5.0, nowMillis = fixedNow).allowed)
        assertFalse(Validators.validateDonationRequestable(sampleDonation(state = ListingStatus.DRAFT), 5.0, nowMillis = fixedNow).allowed)
        assertFalse(Validators.validateDonationRequestable(sampleDonation(state = ListingStatus.FLAGGED), 5.0, nowMillis = fixedNow).allowed)
        assertFalse(Validators.validateDonationRequestable(sampleDonation(availableQuantity = 0.0, claimedQuantity = 50.0), 5.0, nowMillis = fixedNow).allowed)
        assertFalse(Validators.validateDonationRequestable(sampleDonation(consumeByHours = -1.0), 5.0, nowMillis = fixedNow).allowed)
        assertFalse(Validators.validateDonationRequestable(sampleDonation(availableQuantity = 10.0, claimedQuantity = 40.0), 15.0, nowMillis = fixedNow).allowed)

        // Pathway mismatch
        val pathwayCheck = Validators.validateDonationRequestable(
            sampleDonation(allowedPathways = RecipientPathways.ORGANIZATION),
            requestedQuantity = 5.0,
            recipientPathway = RecipientPathways.INDIVIDUAL,
            nowMillis = fixedNow
        )
        assertFalse(pathwayCheck.allowed)
        assertEquals(403, pathwayCheck.errorCode)

        // Valid request
        assertTrue(Validators.validateDonationRequestable(sampleDonation(availableQuantity = 20.0, claimedQuantity = 30.0), 10.0, nowMillis = fixedNow).allowed)
    }

    @Test
    fun statusLifecycleTransitionsAndModerationGuardsEnforced() {
        assertTrue(Validators.validateStatusTransition(ListingStatus.DRAFT, ListingStatus.AVAILABLE).allowed)
        assertTrue(Validators.validateStatusTransition(ListingStatus.AVAILABLE, ListingStatus.REQUESTED).allowed)
        assertTrue(Validators.validateStatusTransition(ListingStatus.REQUESTED, ListingStatus.CONFIRMED).allowed)
        assertTrue(Validators.validateStatusTransition(ListingStatus.CONFIRMED, ListingStatus.PICKUP_IN_PROGRESS).allowed)
        assertTrue(Validators.validateStatusTransition(ListingStatus.PICKUP_IN_PROGRESS, ListingStatus.DELIVERED).allowed)

        // Terminal states cannot reopen
        assertFalse(Validators.validateStatusTransition(ListingStatus.DELIVERED, ListingStatus.AVAILABLE).allowed)
        assertFalse(Validators.validateStatusTransition(ListingStatus.EXPIRED, ListingStatus.REQUESTED).allowed)
        assertFalse(Validators.validateStatusTransition(ListingStatus.CANCELLED, ListingStatus.AVAILABLE).allowed)

        // Handoff & moderation reason guards
        assertTrue(Validators.validateHandoffConfirmation("TRUSTED_VERIFIER", accepted = true, failureReason = null).allowed)
        assertFalse(Validators.validateHandoffConfirmation("STRANGER", accepted = true, failureReason = null).allowed)
        assertFalse(Validators.validateHandoffConfirmation("RECIPIENT", accepted = false, failureReason = "no").allowed)
        assertTrue(Validators.validateHandoffConfirmation("RECIPIENT", accepted = false, failureReason = "Recipient unreachable after 2 calls").allowed)
        assertFalse(Validators.validateAdminModerationReason("  ").allowed)
        assertTrue(Validators.validateAdminModerationReason("Verified missing license document").allowed)
    }

    // -----------------------------------------
    // Privacy Masking & INDIVIDUAL_RECIPIENT Persona
    // -----------------------------------------

    @Test
    fun privacyMaskingProtectsIndividualRecipientIdentityAndContact() {
        val profile = IndividualRecipientProfileDto(
            id = "indiv-1",
            userId = "user-indiv-1",
            displayAlias = "Eligible Household • Kowdiar",
            eligibilityStatus = "ELIGIBLE",
            approximateArea = "Kowdiar / Pattom, Thiruvananthapuram",
            consentAccepted = true,
            isDirectoryVisible = false,
            maskedPhone = PrivacyMasking.maskPhone("+919847054412"),
            maskedAddress = PrivacyMasking.maskAddress("Kowdiar / Pattom, Thiruvananthapuram", "House 14, Kuravankonam Lane", false)
        )

        assertFalse(PrivacyMasking.isVisibleInPublicDirectory(profile))
        assertEquals("+91 ••••••4412", profile.maskedPhone)
        assertFalse(profile.maskedAddress!!.contains("House 14"))
        assertTrue(profile.maskedAddress!!.contains("Kowdiar / Pattom"))

        // Authorized participant sees exact address when explicitly passed
        val revealed = PrivacyMasking.maskAddress("Kowdiar / Pattom", "House 14, Kuravankonam Lane", true)
        assertEquals("House 14, Kuravankonam Lane", revealed)

        // Public label hides alias
        assertFalse(PrivacyMasking.safeIndividualDisplayLabel(profile, isAuthorizedParticipant = false).contains("Meenu"))
    }

    @Test
    fun individualRecipientDemoPersonaIsScopedAndBlocksOrgOnlyListings() = runTest {
        FoodBridgeRepository.enterDemoOfflineMode("INDIVIDUAL_RECIPIENT")
        val session = RetrofitClient.sessionManager.currentSession
        assertNotNull(session)
        assertEquals("INDIVIDUAL_RECIPIENT", session?.role)
        assertEquals("Meenu Suresh", session?.fullName)
        assertTrue(session?.consentAccepted == true)
        assertTrue(session?.isSimulated == true)

        val profileRes = FoodBridgeRepository.getMyIndividualRecipientProfileResult()
        assertTrue(profileRes is ApiResult.Success)
        val profile = (profileRes as ApiResult.Success).data
        assertFalse(profile.isDirectoryVisible)
        assertTrue(profile.consentAccepted)

        // Non-owner role blocked from viewing private individual recipient profile
        FoodBridgeRepository.switchRole("DONOR")
        val deniedRes = FoodBridgeRepository.getMyIndividualRecipientProfileResult()
        assertTrue(deniedRes is ApiResult.HttpError)
        assertEquals(403, (deniedRes as ApiResult.HttpError).code)

        // Back to INDIVIDUAL_RECIPIENT: Org-only donation blocked
        FoodBridgeRepository.switchRole("INDIVIDUAL_RECIPIENT")
        val claimOrgOnly = FoodBridgeRepository.claimDonationResult("don-001", 2, "VOLUNTEER_ASSISTED")
        assertTrue(claimOrgOnly is ApiResult.HttpError)
        assertEquals(403, (claimOrgOnly as ApiResult.HttpError).code)

        // Individual-allowed donation succeeds
        val claimIndiv = FoodBridgeRepository.claimDonationResult("don-005", 2, "VOLUNTEER_ASSISTED")
        assertTrue(claimIndiv is ApiResult.Success)
    }

    // -----------------------------------------
    // DELIVERED-only Impact Metrics (FR-25, FR-26, §21)
    // -----------------------------------------

    @Test
    fun impactCalculatorCountsDeliveredRecordsOnlyAndAvoidsUnvalidatedCo2Claims() {
        val don1 = sampleDonation(id = "don-1", state = ListingStatus.DELIVERED, unit = "PORTIONS", availableQuantity = 0.0, claimedQuantity = 40.0)
        val don2 = sampleDonation(id = "don-2", state = ListingStatus.AVAILABLE, unit = "PORTIONS")

        val claims = listOf(
            ClaimDto(
                id = "c-delivered",
                donationId = "don-1",
                donationTitle = "Delivered Batch",
                recipientOrgId = "org-1",
                claimedQuantity = 40.0,
                claimedPortions = 40,
                collectedQuantity = 40.0,
                deliveredQuantity = 40.0,
                confirmedQuantity = 40.0,
                claimStatus = ListingStatus.DELIVERED,
                transportMode = "RECIPIENT_PICKUP",
                handoverAccepted = true,
                createdAt = isoAtOffsetHours(-0.5),
                isSimulated = true
            ),
            ClaimDto(
                id = "c-requested",
                donationId = "don-2",
                donationTitle = "Requested Batch",
                recipientOrgId = "org-2",
                claimedQuantity = 30.0,
                claimedPortions = 30,
                claimStatus = ListingStatus.REQUESTED,
                transportMode = "RECIPIENT_PICKUP",
                createdAt = isoAtOffsetHours(-0.4),
                isSimulated = true
            ),
            ClaimDto(
                id = "c-cancelled",
                donationId = "don-2",
                donationTitle = "Cancelled Batch",
                recipientOrgId = "org-3",
                claimedQuantity = 20.0,
                claimedPortions = 20,
                claimStatus = ListingStatus.CANCELLED,
                transportMode = "RECIPIENT_PICKUP",
                createdAt = isoAtOffsetHours(-0.3),
                isSimulated = true
            ),
            ClaimDto(
                id = "c-flagged",
                donationId = "don-2",
                donationTitle = "Flagged Batch",
                recipientOrgId = "org-4",
                claimedQuantity = 10.0,
                claimedPortions = 10,
                claimStatus = ListingStatus.FLAGGED,
                transportMode = "RECIPIENT_PICKUP",
                handoverAccepted = false,
                createdAt = isoAtOffsetHours(-0.2),
                isSimulated = true
            )
        )

        val metrics = ImpactCalculator.computeFromRecords(listOf(don1, don2), claims, kgPerMeal = 0.40, isSimulated = true)
        assertEquals(1, metrics.completedRescuesCount)
        assertEquals(16.0, metrics.deliveredKg, 0.001)
        assertEquals(16.0, metrics.totalKgRescued, 0.001)
        assertEquals(40, metrics.estimatedMealsRescued)
        assertTrue(metrics.deliveredRecordsOnly)
        assertTrue(metrics.isSimulated)
        assertTrue(metrics.statusLabel.contains("SIMULATED", ignoreCase = true))
        assertEquals("kg", metrics.measurementUnit)
        assertTrue(metrics.estimationMethod.contains("DELIVERED", ignoreCase = true))
        assertTrue(metrics.sdgNotes.contains("SDG 2"))
        assertTrue(metrics.sdgNotes.contains("SDG 12"))
        assertTrue(metrics.sdgNotes.contains("SDG 13"))
        assertTrue(metrics.sdgNotes.contains("no unvalidated CO2", ignoreCase = true))
    }

    @Test
    fun gsonDefaultsBackwardCompatibleForAdditivePrdV2Fields() {
        val legacyDonationJson = """
            {
              "id": "don-legacy",
              "donor_org_name": "Azad Hotel & Bakery",
              "title": "Appam",
              "food_category": "COOKED_MEALS",
              "veg_non_veg": "VEG",
              "total_quantity": 20.0,
              "available_quantity": 20.0,
              "claimed_quantity": 0.0,
              "unit": "PORTIONS",
              "estimated_portions": 20,
              "preparation_timestamp": "2026-12-29T08:00:00Z",
              "consume_by_timestamp": "2026-12-29T12:00:00Z",
              "pickup_start_timestamp": "2026-12-29T08:30:00Z",
              "pickup_end_timestamp": "2026-12-29T11:30:00Z",
              "storage_condition_declared": "AMBIENT",
              "allergens_declared": [],
              "pickup_address": "Palayam, Thiruvananthapuram",
              "latitude": 8.5022,
              "longitude": 76.9522,
              "donor_dropoff_possible": false,
              "state": "AVAILABLE",
              "rescue_round": 1,
              "safety_flag_count": 0,
              "human_listing_confirmed": true,
              "photo_urls": [],
              "created_at": "2026-12-29T08:00:00Z"
            }
        """.trimIndent()
        val parsed = Gson().fromJson(legacyDonationJson, DonationDto::class.java)
        assertEquals(ListingStatus.AVAILABLE, parsed.normalizedStatus())
        assertTrue(parsed.allowsPathway(RecipientPathways.ORGANIZATION))
    }
}
