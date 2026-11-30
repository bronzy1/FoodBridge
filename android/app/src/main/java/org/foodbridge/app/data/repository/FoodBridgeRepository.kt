package org.foodbridge.app.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.foodbridge.app.core.database.CachedDonationDao
import org.foodbridge.app.core.database.CachedDonationEntity
import org.foodbridge.app.core.database.CachedTaskDao
import org.foodbridge.app.core.database.CachedTaskEntity
import org.foodbridge.app.core.network.ApiResult
import org.foodbridge.app.core.network.RetrofitClient
import org.foodbridge.app.core.session.UserSession
import org.foodbridge.app.data.models.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

data class PhotoUploadPayload(
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray
)

object FoodBridgeRepository {

    private const val MAX_PHOTO_UPLOAD_BYTES = 10 * 1024 * 1024
    private const val RECOMPRESS_THRESHOLD_BYTES = 4 * 1024 * 1024
    private const val MAX_UPLOAD_DIMENSION_PX = 1600

    private val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    private fun currentTimeIso(): String = isoFormat.format(Date())
    private fun hoursFromNowIso(hours: Double): String =
        isoFormat.format(Date(System.currentTimeMillis() + (hours * 3600 * 1000).toLong()))

    // In-memory reactive state
    private val _donations = MutableStateFlow<List<DonationDto>>(emptyList())
    val donations: StateFlow<List<DonationDto>> = _donations.asStateFlow()

    private val _rankedOffers = MutableStateFlow<List<RankedOfferDto>>(emptyList())
    val rankedOffers: StateFlow<List<RankedOfferDto>> = _rankedOffers.asStateFlow()

    private val _myClaims = MutableStateFlow<List<ClaimDto>>(emptyList())
    val myClaims: StateFlow<List<ClaimDto>> = _myClaims.asStateFlow()

    private val _volunteerTasks = MutableStateFlow<List<VolunteerTaskDto>>(emptyList())
    val volunteerTasks: StateFlow<List<VolunteerTaskDto>> = _volunteerTasks.asStateFlow()

    private val _verificationQueue = MutableStateFlow<List<Map<String, Any>>>(emptyList())
    val verificationQueue: StateFlow<List<Map<String, Any>>> = _verificationQueue.asStateFlow()

    private val _safetyFlags = MutableStateFlow<List<Map<String, Any>>>(emptyList())
    val safetyFlags: StateFlow<List<Map<String, Any>>> = _safetyFlags.asStateFlow()

    private val _auditLogs = MutableStateFlow<List<Map<String, Any>>>(emptyList())
    val auditLogs: StateFlow<List<Map<String, Any>>> = _auditLogs.asStateFlow()

    private val _notifications = MutableStateFlow<List<NotificationItemDto>>(emptyList())
    val notifications: StateFlow<List<NotificationItemDto>> = _notifications.asStateFlow()

    private val _volunteerProfile = MutableStateFlow<VolunteerProfileDto?>(null)
    val volunteerProfile: StateFlow<VolunteerProfileDto?> = _volunteerProfile.asStateFlow()

    private val _volunteerOffers = MutableStateFlow<List<VolunteerRankedOfferDto>>(emptyList())
    val volunteerOffers: StateFlow<List<VolunteerRankedOfferDto>> = _volunteerOffers.asStateFlow()

    private val _recipientGroups = MutableStateFlow<List<RecipientGroupDto>>(emptyList())
    val recipientGroups: StateFlow<List<RecipientGroupDto>> = _recipientGroups.asStateFlow()

    private val _distributionBatches = MutableStateFlow<List<DistributionBatchDto>>(emptyList())
    val distributionBatches: StateFlow<List<DistributionBatchDto>> = _distributionBatches.asStateFlow()

    private val _volunteerQueue = MutableStateFlow<List<Map<String, Any>>>(emptyList())
    val volunteerQueue: StateFlow<List<Map<String, Any>>> = _volunteerQueue.asStateFlow()

    private val _channelSummary = MutableStateFlow(ChannelSummaryDto())
    val channelSummary: StateFlow<ChannelSummaryDto> = _channelSummary.asStateFlow()

    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var donationDao: CachedDonationDao? = null
    @Volatile
    private var taskDao: CachedTaskDao? = null

    fun attachAppContext(context: Context) {
        appContext = context.applicationContext
    }

    fun attachCacheDaos(donationCache: CachedDonationDao, taskCache: CachedTaskDao) {
        donationDao = donationCache
        taskDao = taskCache
    }

    private val _impactMetrics = MutableStateFlow(
        ImpactMetricsDto(
            statusLabel = "KERALA RESCUE NETWORK",
            totalKgRescued = 142.5,
            estimatedMealsRescued = 356,
            configuredKgPerMeal = 0.40,
            claimCompletionRatePercent = 94.2,
            medianClaimMinutes = 18.5,
            activeDonationsCount = 3,
            completedRescuesCount = 8,
            expiredDonationsCount = 0,
            rejectedDonationsCount = 0,
            participatingDonorsCount = 4,
            participatingRecipientsCount = 5
        )
    )
    val impactMetrics: StateFlow<ImpactMetricsDto> = _impactMetrics.asStateFlow()

    private val _isBackendOnline = MutableStateFlow(false)
    val isBackendOnline: StateFlow<Boolean> = _isBackendOnline.asStateFlow()

    init {
        resetToDemoSeed()
    }

    fun resetDemoData() {
        resetToDemoSeed()
    }

    suspend fun checkBackendConnection(): Boolean {
        val online = RetrofitClient.checkBackendConnection()
        _isBackendOnline.value = online
        return online
    }

    fun resetToDemoSeed() {
        val don1 = DonationDto(
            id = "don-001",
            donorOrgId = "org-donor-001",
            donorOrgName = "Azad Hotel & Bakery, Palayam",
            title = "Surplus Kerala Vegetable Biryani & Soya Kurma",
            foodCategory = "COOKED_MEALS",
            vegNonVeg = "VEG",
            totalQuantity = 100.0,
            availableQuantity = 25.0,
            claimedQuantity = 75.0,
            unit = "PORTIONS",
            estimatedPortions = 100,
            preparationTimestamp = hoursFromNowIso(-1.5),
            consumeByTimestamp = hoursFromNowIso(2.5),
            pickupStartTimestamp = hoursFromNowIso(-1.0),
            pickupEndTimestamp = hoursFromNowIso(2.0),
            storageConditionDeclared = "HEATED_WARMER",
            allergensDeclared = listOf("DAIRY", "NUTS"),
            pickupAddress = "Palayam, Thiruvananthapuram, Kerala 695034",
            latitude = 8.5022,
            longitude = 76.9522,
            donorDropoffPossible = false,
            state = "PARTIALLY_CLAIMED",
            rescueRound = 1,
            safetyFlagCount = 0,
            humanListingConfirmed = true,
            additionalNotes = "Hot catering chafers. Prepared for wedding banquet.",
            photoUrls = listOf("https://storage.foodbridge.in/demo/kerala-biryani.jpg"),
            createdAt = hoursFromNowIso(-1.5)
        )

        val don2 = DonationDto(
            id = "don-002",
            donorOrgId = "org-donor-002",
            donorOrgName = "Sree Padmanabha Catering",
            title = "Malabar Porotta & Vegetable Kurma",
            foodCategory = "COOKED_MEALS",
            vegNonVeg = "VEG",
            totalQuantity = 80.0,
            availableQuantity = 80.0,
            claimedQuantity = 0.0,
            unit = "PORTIONS",
            estimatedPortions = 80,
            preparationTimestamp = hoursFromNowIso(-0.5),
            consumeByTimestamp = hoursFromNowIso(4.0),
            pickupStartTimestamp = hoursFromNowIso(0.0),
            pickupEndTimestamp = hoursFromNowIso(3.5),
            storageConditionDeclared = "HEATED_WARMER",
            allergensDeclared = listOf("GLUTEN"),
            pickupAddress = "MG Road, Statue, Thiruvananthapuram 695001",
            latitude = 8.4970,
            longitude = 76.9490,
            donorDropoffPossible = true,
            state = "AVAILABLE",
            rescueRound = 1,
            safetyFlagCount = 0,
            humanListingConfirmed = true,
            additionalNotes = "Freshly cooked batch from noon lunch service.",
            photoUrls = listOf("https://storage.foodbridge.in/demo/parotta-kurma.jpg"),
            createdAt = hoursFromNowIso(-0.5)
        )

        val don3 = DonationDto(
            id = "don-003",
            donorOrgId = "org-donor-003",
            donorOrgName = "Bread Factory, Vazhuthacaud",
            title = "Assorted Whole Wheat Buns & Sandwich Loaves",
            foodCategory = "BAKERY_AND_BREAD",
            vegNonVeg = "VEG",
            totalQuantity = 50.0,
            availableQuantity = 50.0,
            claimedQuantity = 0.0,
            unit = "PACKS",
            estimatedPortions = 50,
            preparationTimestamp = hoursFromNowIso(-3.0),
            consumeByTimestamp = hoursFromNowIso(18.0),
            pickupStartTimestamp = hoursFromNowIso(0.0),
            pickupEndTimestamp = hoursFromNowIso(12.0),
            storageConditionDeclared = "AMBIENT",
            allergensDeclared = listOf("GLUTEN", "SESAME"),
            pickupAddress = "Vazhuthacaud Junction, Thiruvananthapuram 695014",
            latitude = 8.4998,
            longitude = 76.9585,
            donorDropoffPossible = false,
            state = "AVAILABLE",
            rescueRound = 1,
            safetyFlagCount = 0,
            humanListingConfirmed = true,
            additionalNotes = "Baked this morning. Sealed in food-grade kraft bags.",
            photoUrls = listOf("https://storage.foodbridge.in/demo/bakery-buns.jpg"),
            createdAt = hoursFromNowIso(-3.0)
        )

        val don4 = DonationDto(
            id = "don-004",
            donorOrgId = "org-donor-004",
            donorOrgName = "Subrahmania Hall Catering, East Fort",
            title = "Kerala Sadhya Surplus (Parippu, Sambar, Aviyal, Rice)",
            foodCategory = "COOKED_MEALS",
            vegNonVeg = "VEG",
            totalQuantity = 120.0,
            availableQuantity = 120.0,
            claimedQuantity = 0.0,
            unit = "PORTIONS",
            estimatedPortions = 120,
            preparationTimestamp = hoursFromNowIso(-1.0),
            consumeByTimestamp = hoursFromNowIso(1.75), // < 2 hrs -> Urgent!
            pickupStartTimestamp = hoursFromNowIso(0.0),
            pickupEndTimestamp = hoursFromNowIso(1.5),
            storageConditionDeclared = "HEATED_WARMER",
            allergensDeclared = listOf("DAIRY"),
            pickupAddress = "East Fort Road, Thiruvananthapuram 695023",
            latitude = 8.4832,
            longitude = 76.9477,
            donorDropoffPossible = true,
            state = "AVAILABLE",
            rescueRound = 1,
            safetyFlagCount = 0,
            humanListingConfirmed = true,
            additionalNotes = "Traditional festival feast leftovers. Maintained above 65°C.",
            photoUrls = listOf("https://storage.foodbridge.in/demo/sadhya.jpg"),
            createdAt = hoursFromNowIso(-1.0)
        )

        val don5 = DonationDto(
            id = "don-005",
            donorOrgId = null,
            donorOrgName = "Household Donor • Kowdiar, Thiruvananthapuram",
            donorType = "INDIVIDUAL",
            foodSourceType = "HOMEMADE",
            isUnopenedPackaged = null,
            packageExpiryDate = null,
            donorDisplayLabel = "Household Donor • Kowdiar, Thiruvananthapuram",
            title = "Home-Prepared Appam & Coconut Stew",
            foodCategory = "COOKED_MEALS",
            vegNonVeg = "VEG",
            totalQuantity = 12.0,
            availableQuantity = 12.0,
            claimedQuantity = 0.0,
            unit = "PORTIONS",
            estimatedPortions = 12,
            preparationTimestamp = hoursFromNowIso(-0.8),
            consumeByTimestamp = hoursFromNowIso(4.0),
            pickupStartTimestamp = hoursFromNowIso(0.0),
            pickupEndTimestamp = hoursFromNowIso(3.0),
            storageConditionDeclared = "AMBIENT",
            allergensDeclared = emptyList(),
            pickupAddress = "Kowdiar, Thiruvananthapuram (Exact street address shared after claim)",
            latitude = 8.5241,
            longitude = 76.9602,
            donorDropoffPossible = true,
            state = "AVAILABLE",
            rescueRound = 1,
            safetyFlagCount = 0,
            humanListingConfirmed = true,
            additionalNotes = "Prepared at home for family dinner, packed in clean stainless steel containers.",
            photoUrls = listOf("https://storage.foodbridge.in/demo/parotta-kurma.jpg"),
            createdAt = hoursFromNowIso(-0.8)
        )

        _donations.value = listOf(don1, don2, don3, don4, don5)

        // Seed Claims
        val claim1 = ClaimDto(
            id = "claim-001",
            donationId = "don-001",
            donationTitle = "Surplus Kerala Vegetable Biryani & Soya Kurma",
            recipientOrgId = "org-recip-001",
            recipientOrgName = "Karunalayam Trust, Pattom",
            claimedQuantity = 40.0,
            claimedPortions = 40,
            claimStatus = "CLAIMED",
            transportMode = "RECIPIENT_PICKUP",
            estimatedPickupTime = hoursFromNowIso(0.5),
            pickupVerifiedAt = null,
            handoverVerifiedAt = null,
            handoverAccepted = null,
            rejectionReason = null,
            createdAt = hoursFromNowIso(-1.0)
        )

        val claim2 = ClaimDto(
            id = "claim-002",
            donationId = "don-001",
            donationTitle = "Surplus Kerala Vegetable Biryani & Soya Kurma",
            recipientOrgId = "org-recip-002",
            recipientOrgName = "Santhivanam Care Home, Peroorkada",
            claimedQuantity = 35.0,
            claimedPortions = 35,
            claimStatus = "CLAIMED",
            transportMode = "VOLUNTEER_ASSISTED",
            estimatedPickupTime = hoursFromNowIso(0.75),
            pickupVerifiedAt = null,
            handoverVerifiedAt = null,
            handoverAccepted = null,
            rejectionReason = null,
            createdAt = hoursFromNowIso(-0.8)
        )

        _myClaims.value = listOf(claim1, claim2)

        // Seed Volunteer Tasks
        val task1 = VolunteerTaskDto(
            taskId = "task-001",
            claimId = "claim-002",
            donationTitle = "Surplus Kerala Vegetable Biryani & Soya Kurma",
            portions = 35,
            pickupAddress = "Azad Hotel & Bakery, Palayam, Thiruvananthapuram",
            pickupLat = 8.5022,
            pickupLon = 76.9522,
            dropoffAddress = "Santhivanam Care Home, Peroorkada, Thiruvananthapuram",
            dropoffLat = 8.5364,
            dropoffLon = 76.9687,
            distanceKm = 4.2,
            estimatedMinutes = 18,
            consumeBy = hoursFromNowIso(2.5),
            status = "AVAILABLE"
        )
        _volunteerTasks.value = listOf(task1)

        // Seed Verifications Queue
        _verificationQueue.value = listOf(
            mapOf(
                "verification_id" to "verif-101",
                "organization_name" to "Pattom Community Relief Trust",
                "org_type" to "COMMUNITY_KITCHEN",
                "role_type" to "RECIPIENT",
                "document_type" to "NGO_DARPAN_REGISTRATION",
                "fssai_license" to "21323145000981",
                "darpan_id" to "KL/2023/0349182",
                "address" to "Near Pattom Junction, Thiruvananthapuram 695004",
                "contact_phone" to "+919847099881",
                "submitted_at" to hoursFromNowIso(-4.0)
            ),
            mapOf(
                "verification_id" to "verif-102",
                "organization_name" to "Ulloor Annadanam Center",
                "org_type" to "FOOD_BANK",
                "role_type" to "RECIPIENT",
                "document_type" to "FSSAI_ANNAPURNA_PERMIT",
                "fssai_license" to "11321004000329",
                "darpan_id" to "KL/2022/0192843",
                "address" to "Medical College Road, Ulloor, Thiruvananthapuram 695011",
                "contact_phone" to "+919847044321",
                "submitted_at" to hoursFromNowIso(-12.0)
            )
        )

        // Seed Safety Flags
        _safetyFlags.value = listOf(
            mapOf(
                "flag_id" to "flag-001",
                "donation_id" to "don-001",
                "donation_title" to "Surplus Kerala Vegetable Biryani",
                "flag_type" to "TEMPERATURE_ADVISORY",
                "severity" to "ADVISORY",
                "description" to "Warmer reading logged at 62°C (Safe threshold: >60°C). Advisory alert logged for driver thermal monitoring.",
                "is_resolved" to false,
                "created_at" to hoursFromNowIso(-1.0)
            )
        )

        // Seed Audit Logs
        _auditLogs.value = listOf(
            mapOf(
                "id" to "audit-001",
                "action" to "STATE_TRANSITION",
                "details" to "Donation don-001 moved from AVAILABLE to PARTIALLY_CLAIMED by Karunalayam Trust (40 portions)",
                "actor_role" to "RECIPIENT",
                "timestamp" to hoursFromNowIso(-1.0)
            ),
            mapOf(
                "id" to "audit-002",
                "action" to "PUBLISH_CONFIRMED",
                "details" to "Donation don-002 published by Biju Thomas after safety checklist verification",
                "actor_role" to "DONOR",
                "timestamp" to hoursFromNowIso(-0.5)
            ),
            mapOf(
                "id" to "audit-003",
                "action" to "ORGANIZATION_VERIFIED",
                "details" to "Azad Hotel & Bakery FSSAI license 11321004000123 approved by Nithya Rajendran",
                "actor_role" to "ADMIN",
                "timestamp" to hoursFromNowIso(-24.0)
            )
        )

        // Seed Notifications
        _notifications.value = listOf(
            NotificationItemDto(
                id = "notif-001",
                timestamp = currentTimeIso(),
                recipientPhone = "+919847022222",
                title = "Donation Match Priority",
                message = "40 Portions of hot Biryani confirmed for pickup from Azad Hotel & Bakery, Palayam.",
                category = "CLAIM_CONFIRMED",
                badge = "CLAIM ACTIVE"
            ),
            NotificationItemDto(
                id = "notif-002",
                timestamp = hoursFromNowIso(-0.5),
                recipientPhone = "+919847011111",
                title = "Partial Claim Received",
                message = "Karunalayam Trust claimed 40 portions. 25 portions remaining available.",
                category = "DONATION_CLAIMED",
                badge = "DONATION UPDATE"
            ),
            NotificationItemDto(
                id = "notif-003",
                timestamp = hoursFromNowIso(-1.0),
                recipientPhone = "+919847033333",
                title = "Urgent Surplus Available",
                message = "Subrahmania Hall Catering listed 120 portions of Kerala Sadhya expiring in under 2 hours.",
                category = "DONATION_PUBLISHED",
                badge = "URGENT RESCUE"
            )
        )

        // Seed Dual-Channel Volunteer & Community Groups (for explicit Demo Offline Mode)
        _volunteerProfile.value = VolunteerProfileDto(
            id = "vol-prof-001",
            userId = "user-vol-001",
            fullName = "Vineeth Krishnan",
            phoneNumber = "+919847077777",
            vehicleType = "TWO_WHEELER",
            maxCarryingCapacityKg = 25.0,
            isAvailable = true,
            currentLat = 8.5686,
            currentLon = 76.8731,
            verificationStatus = "VERIFIED",
            idDocumentType = "DRIVING_LICENSE",
            serviceRadiusKm = 15.0,
            activeTaskCount = 1,
            completedDistributionsCount = 14,
            reliabilityScore = 0.97,
            createdAt = hoursFromNowIso(-72.0)
        )

        val group1 = RecipientGroupDto(
            id = "grp-001",
            name = "East Fort Night Shelter Kitchen",
            areaLabel = "East Fort, Thiruvananthapuram",
            communityType = "COMMUNITY_KITCHEN",
            approximateHeadcount = 45,
            dietaryNotes = "Veg preferred",
            latitude = 8.4832,
            longitude = 76.9477,
            createdAt = hoursFromNowIso(-48.0)
        )
        val group2 = RecipientGroupDto(
            id = "grp-002",
            name = "Medical College Gate Outreach Point",
            areaLabel = "Ulloor, Thiruvananthapuram",
            communityType = "OUTREACH_POINT",
            approximateHeadcount = 30,
            dietaryNotes = "Warm dinner meals",
            latitude = 8.5226,
            longitude = 76.9285,
            createdAt = hoursFromNowIso(-48.0)
        )
        _recipientGroups.value = listOf(group1, group2)

        _volunteerQueue.value = listOf(
            mapOf(
                "profile_id" to "vol-prof-pending-002",
                "full_name" to "Lakshmi Krishnan",
                "phone_number" to "+919847088888",
                "vehicle_type" to "CAR",
                "max_carrying_capacity_kg" to 60.0,
                "verification_status" to "PENDING",
                "id_document_type" to "AADHAAR_REF",
                "service_radius_km" to 20.0
            )
        )

        _channelSummary.value = ChannelSummaryDto(
            directVolunteer = ChannelMetricsBreakdownDto(1, 12.0, 12.0, 12.0, 12.0),
            ngoDistribution = ChannelMetricsBreakdownDto(2, 75.0, 40.0, 40.0, 40.0),
            verifiedVolunteersCount = 1,
            pendingVolunteersCount = 1,
            verifiedNgosCount = 4,
            pendingNgosCount = 1
        )
    }

    // ==========================================
    // AUTHENTICATION & ORGANIZATION MANAGEMENT
    // ==========================================
    suspend fun login(phoneOrEmail: String, password: String): ApiResult<TokenResponseDto> {
        val result = RetrofitClient.execute(handleUnauthorized = false) { api ->
            api.login(mapOf("phone_or_email" to phoneOrEmail.trim(), "password" to password))
        }
        if (result is ApiResult.Success) {
            _isBackendOnline.value = true
            saveTokenSession(result.data)
        } else if (result is ApiResult.NetworkError) {
            _isBackendOnline.value = false
        }
        return result
    }

    suspend fun registerUser(
        fullName: String,
        phoneNumber: String,
        email: String?,
        password: String,
        role: String
    ): ApiResult<TokenResponseDto> {
        val payload = buildMap<String, Any> {
            put("full_name", fullName.trim())
            put("phone_number", phoneNumber.trim())
            put("password", password)
            put("role", role.uppercase())
            if (!email.isNullOrBlank()) {
                put("email", email.trim())
            }
        }
        val result = RetrofitClient.execute(handleUnauthorized = false) { api ->
            api.register(payload)
        }
        if (result is ApiResult.Success) {
            _isBackendOnline.value = true
            saveTokenSession(result.data)
        } else if (result is ApiResult.NetworkError) {
            _isBackendOnline.value = false
        }
        return result
    }

    suspend fun restoreAndVerifySession(): ApiResult<UserSession> {
        val current = RetrofitClient.sessionManager.currentSession
            ?: return ApiResult.HttpError(401, "No active session.")
        if (current.isDemoOffline) {
            return ApiResult.Success(current)
        }

        val profileRes = RetrofitClient.execute(handleUnauthorized = true) { it.getProfile() }
        return when (profileRes) {
            is ApiResult.Success -> {
                _isBackendOnline.value = true
                val profile = profileRes.data
                var orgId = current.organizationId
                var orgName = current.organizationName
                var verifStatus = current.verificationStatus
                val orgRes = RetrofitClient.execute(handleUnauthorized = false) { it.getMyOrganization() }
                if (orgRes is ApiResult.Success) {
                    orgId = orgRes.data.id
                    orgName = orgRes.data.name
                    verifStatus = orgRes.data.verificationStatus
                }
                val updated = current.copy(
                    userId = profile.id,
                    fullName = profile.fullName,
                    role = profile.role,
                    donorCategory = profile.donorCategory ?: current.donorCategory,
                    organizationId = orgId,
                    organizationName = orgName,
                    verificationStatus = verifStatus,
                    isDemoOffline = false
                )
                RetrofitClient.sessionManager.saveSession(updated)
                ApiResult.Success(updated)
            }
            is ApiResult.HttpError -> profileRes
            is ApiResult.NetworkError -> {
                _isBackendOnline.value = false
                // Allow offline read-only access using cached session
                ApiResult.Success(current)
            }
        }
    }

    suspend fun registerOrganization(payload: Map<String, Any>): ApiResult<OrganizationDto> {
        val result = RetrofitClient.execute { it.registerOrganization(payload) }
        if (result is ApiResult.Success) {
            _isBackendOnline.value = true
            val org = result.data
            RetrofitClient.sessionManager.updateOrganization(
                organizationId = org.id,
                organizationName = org.name,
                verificationStatus = org.verificationStatus
            )
        } else if (result is ApiResult.NetworkError) {
            _isBackendOnline.value = false
        }
        return result
    }

    suspend fun submitVerificationDocument(
        documentType: String,
        documentUrl: String
    ): ApiResult<Map<String, Any>> {
        return RetrofitClient.execute {
            it.submitVerification(
                mapOf(
                    "document_type" to documentType,
                    "document_url" to documentUrl
                )
            )
        }
    }

    suspend fun refreshMyOrganization(): ApiResult<OrganizationDto> {
        val result = RetrofitClient.execute { it.getMyOrganization() }
        if (result is ApiResult.Success) {
            _isBackendOnline.value = true
            val org = result.data
            RetrofitClient.sessionManager.updateOrganization(
                organizationId = org.id,
                organizationName = org.name,
                verificationStatus = org.verificationStatus
            )
        } else if (result is ApiResult.NetworkError) {
            _isBackendOnline.value = false
        }
        return result
    }

    fun enterDemoOfflineMode(role: String) {
        resetToDemoSeed()
        switchRole(role)
    }

    fun logout() {
        RetrofitClient.sessionManager.clearSession()
        _isBackendOnline.value = false
    }

    private fun saveTokenSession(token: TokenResponseDto) {
        RetrofitClient.sessionManager.saveSession(
            UserSession(
                accessToken = token.accessToken,
                userId = token.userId,
                fullName = token.fullName,
                role = token.role.uppercase(),
                donorCategory = token.donorCategory,
                organizationId = token.organizationId,
                organizationName = token.organizationName,
                verificationStatus = token.verificationStatus,
                isDemoOffline = false
            )
        )
    }

    // Role Switching for explicit Demo Offline Mode
    fun switchRole(role: String) {
        val normalized = role.uppercase()
        val session = when (normalized) {
            "DONOR" -> UserSession(
                accessToken = "demo-token-donor",
                userId = "user-donor-001",
                fullName = "Biju Thomas",
                role = "DONOR",
                organizationId = "org-donor-001",
                organizationName = "Azad Hotel & Bakery, Palayam",
                verificationStatus = "VERIFIED",
                isDemoOffline = true
            )
            "INDIVIDUAL" -> UserSession(
                accessToken = "demo-token-individual",
                userId = "user-indiv-001",
                fullName = "Anjali Menon",
                role = "INDIVIDUAL",
                organizationId = null,
                organizationName = "Kowdiar Household",
                verificationStatus = "VERIFIED",
                isDemoOffline = true
            )
            "RECIPIENT" -> UserSession(
                accessToken = "demo-token-recipient",
                userId = "user-recip-001",
                fullName = "Fr. Mathews George",
                role = "RECIPIENT",
                organizationId = "org-recip-001",
                organizationName = "Karunalayam Trust, Pattom",
                verificationStatus = "VERIFIED",
                isDemoOffline = true
            )
            "VOLUNTEER" -> UserSession(
                accessToken = "demo-token-volunteer",
                userId = "user-volun-001",
                fullName = "Vineeth Krishnan",
                role = "VOLUNTEER",
                organizationId = "org-volun-001",
                organizationName = "Trivandrum Volunteers",
                verificationStatus = "VERIFIED",
                isDemoOffline = true
            )
            "ADMIN" -> UserSession(
                accessToken = "demo-token-admin",
                userId = "user-admin-001",
                fullName = "Nithya Rajendran",
                role = "ADMIN",
                organizationId = "org-admin-001",
                organizationName = "Kerala Food Safety Authority",
                verificationStatus = "VERIFIED",
                isDemoOffline = true
            )
            else -> UserSession(
                accessToken = "demo-token-donor",
                userId = "user-donor-001",
                fullName = "Biju Thomas",
                role = "DONOR",
                organizationId = "org-donor-001",
                organizationName = "Azad Hotel & Bakery, Palayam",
                verificationStatus = "VERIFIED",
                isDemoOffline = true
            )
        }
        RetrofitClient.sessionManager.saveSession(session)
    }

    suspend fun refreshDonationsResult(): ApiResult<List<DonationDto>> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            val visible = if (session.role.equals("INDIVIDUAL", ignoreCase = true)) {
                _donations.value.filter { it.donorType == "INDIVIDUAL" }
            } else {
                _donations.value
            }
            return ApiResult.Success(visible)
        }
        val result = RetrofitClient.execute { it.listDonations() }
        when (result) {
            is ApiResult.Success -> {
                _isBackendOnline.value = true
                _donations.value = result.data
                runCatching {
                    donationDao?.insertAll(result.data.map { CachedDonationEntity.fromDto(it) })
                }
            }
            is ApiResult.NetworkError -> {
                _isBackendOnline.value = false
                if (_donations.value.isEmpty()) {
                    val cachedRows = runCatching { donationDao?.getAllSnapshot() }.getOrNull().orEmpty()
                    if (cachedRows.isNotEmpty()) {
                        _donations.value = cachedRows.map { it.toDto() }
                    }
                }
            }
            is ApiResult.HttpError -> Unit
        }
        return result
    }

    suspend fun refreshImpactMetricsResult(): ApiResult<ImpactMetricsDto> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            return ApiResult.Success(_impactMetrics.value)
        }
        val result = RetrofitClient.execute { it.getImpactMetrics() }
        when (result) {
            is ApiResult.Success -> {
                _isBackendOnline.value = true
                _impactMetrics.value = result.data
            }
            is ApiResult.NetworkError -> {
                _isBackendOnline.value = false
            }
            is ApiResult.HttpError -> Unit
        }
        return result
    }

    suspend fun refreshDonations(): List<DonationDto> {
        return when (val res = refreshDonationsResult()) {
            is ApiResult.Success -> res.data
            else -> _donations.value
        }
    }

    fun getDonationById(id: String): DonationDto? {
        return _donations.value.find { it.id == id }
    }

    suspend fun getDonationDetailResult(donationId: String): ApiResult<DonationDto> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            val found = getDonationById(donationId)
            return found?.let { ApiResult.Success(it) }
                ?: ApiResult.HttpError(404, "Donation not found.")
        }
        val result = RetrofitClient.execute { it.getDonationDetail(donationId) }
        when (result) {
            is ApiResult.Success -> {
                _isBackendOnline.value = true
                _donations.value = if (_donations.value.any { it.id == result.data.id }) {
                    _donations.value.map { if (it.id == result.data.id) result.data else it }
                } else {
                    listOf(result.data) + _donations.value
                }
            }
            is ApiResult.NetworkError -> _isBackendOnline.value = false
            is ApiResult.HttpError -> Unit
        }
        return result
    }

    suspend fun getDonationTraceabilityResult(donationId: String): ApiResult<List<TraceabilityEvent>> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            val don = getDonationById(donationId)
            val demoEvents = listOfNotNull(
                don?.let {
                    TraceabilityEvent(
                        timestamp = it.createdAt,
                        event = "DONATION_PUBLISHED",
                        summary = "Published '${it.title}' (${it.totalQuantity.toInt()} ${it.unit})"
                    )
                },
                if (don != null && don.claimedQuantity > 0) {
                    TraceabilityEvent(
                        timestamp = currentTimeIso(),
                        event = "PARTIAL_CLAIM_RECORDED",
                        summary = "${don.claimedQuantity.toInt()} ${don.unit} claimed • ${don.availableQuantity.toInt()} remaining"
                    )
                } else null
            )
            return ApiResult.Success(demoEvents)
        }
        val result = RetrofitClient.execute { it.getDonationTraceability(donationId) }
        return when (result) {
            is ApiResult.Success -> {
                _isBackendOnline.value = true
                ApiResult.Success(result.data.traceLog.map { TraceabilityEvent.fromMap(it) })
            }
            is ApiResult.HttpError -> result
            is ApiResult.NetworkError -> {
                _isBackendOnline.value = false
                result
            }
        }
    }

    fun isLocalPhotoUri(photoUrl: String): Boolean {
        val trimmed = photoUrl.trim()
        if (trimmed.isEmpty()) return false
        if (
            trimmed.startsWith("content://", ignoreCase = true) ||
            trimmed.startsWith("file://", ignoreCase = true)
        ) {
            return true
        }
        if (
            trimmed.startsWith("/uploads/", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return false
        }
        return trimmed.startsWith("/storage/", ignoreCase = true) ||
            trimmed.startsWith("/data/", ignoreCase = true) ||
            trimmed.startsWith("/sdcard/", ignoreCase = true) ||
            runCatching { File(trimmed).isFile }.getOrDefault(false)
    }

    fun detectSupportedImageMime(bytes: ByteArray): String? {
        if (bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        ) {
            return "image/jpeg"
        }
        if (bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte() &&
            bytes[4] == 0x0D.toByte() &&
            bytes[5] == 0x0A.toByte() &&
            bytes[6] == 0x1A.toByte() &&
            bytes[7] == 0x0A.toByte()
        ) {
            return "image/png"
        }
        if (bytes.size >= 12 &&
            bytes[0] == 0x52.toByte() &&
            bytes[1] == 0x49.toByte() &&
            bytes[2] == 0x46.toByte() &&
            bytes[3] == 0x46.toByte() &&
            bytes[8] == 0x57.toByte() &&
            bytes[9] == 0x45.toByte() &&
            bytes[10] == 0x42.toByte() &&
            bytes[11] == 0x50.toByte()
        ) {
            return "image/webp"
        }
        return null
    }

    fun buildPhotoMultipartPart(payload: PhotoUploadPayload): MultipartBody.Part {
        val requestBody = payload.bytes.toRequestBody(payload.mimeType.toMediaType())
        return MultipartBody.Part.createFormData("file", payload.fileName, requestBody)
    }

    private fun extensionForMime(mimeType: String): String = when (mimeType) {
        "image/png" -> ".png"
        "image/webp" -> ".webp"
        else -> ".jpg"
    }

    private suspend fun readPhotoPayload(uriString: String): PhotoUploadPayload? = withContext(Dispatchers.IO) {
        val trimmed = uriString.trim()
        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return@withContext null
        val rawBytes = when (parsed.scheme?.lowercase(Locale.US)) {
            "file" -> parsed.path?.let { File(it) }?.takeIf { it.isFile }?.let {
                runCatching { it.readBytes() }.getOrNull()
            }
            "content" -> appContext?.contentResolver?.let { resolver ->
                runCatching { resolver.openInputStream(parsed)?.use { it.readBytes() } }.getOrNull()
            }
            null -> File(trimmed).takeIf { it.isFile }?.let {
                runCatching { it.readBytes() }.getOrNull()
            }
            else -> null
        } ?: return@withContext null

        if (rawBytes.isEmpty()) return@withContext null

        val detectedMime = detectSupportedImageMime(rawBytes)
        val compressedJpeg = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
            if (maxSide <= 0) return@runCatching null
            var sampleSize = 1
            while (maxSide / sampleSize > MAX_UPLOAD_DIMENSION_PX) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return@runCatching null
            try {
                ByteArrayOutputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                    out.toByteArray()
                }
            } finally {
                bitmap.recycle()
            }
        }.getOrNull()

        if (compressedJpeg != null && compressedJpeg.isNotEmpty() && compressedJpeg.size <= MAX_PHOTO_UPLOAD_BYTES) {
            return@withContext PhotoUploadPayload(
                fileName = "food_photo.jpg",
                mimeType = "image/jpeg",
                bytes = compressedJpeg
            )
        }

        if (detectedMime != null && rawBytes.size <= MAX_PHOTO_UPLOAD_BYTES) {
            return@withContext PhotoUploadPayload(
                fileName = "food_photo${extensionForMime(detectedMime)}",
                mimeType = detectedMime,
                bytes = rawBytes
            )
        }
        null
    }

    suspend fun uploadDonationPhotoResult(localUriString: String): ApiResult<PhotoUploadResponseDto> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            return ApiResult.Success(
                PhotoUploadResponseDto(
                    photoUrl = localUriString,
                    fileName = "demo-local.jpg",
                    mimeType = "image/jpeg",
                    fileSizeBytes = 0L
                )
            )
        }
        val payload = readPhotoPayload(localUriString)
            ?: return ApiResult.HttpError(
                400,
                "Could not read selected photo. Please use a JPEG, PNG, or WebP image under 10 MB."
            )
        val part = buildPhotoMultipartPart(payload)
        val result = RetrofitClient.execute { it.uploadDonationPhoto(part) }
        when (result) {
            is ApiResult.Success -> _isBackendOnline.value = true
            is ApiResult.NetworkError -> _isBackendOnline.value = false
            is ApiResult.HttpError -> Unit
        }
        return result
    }

    suspend fun analyzePhotoDraftResult(
        photoUrl: String,
        notesHint: String
    ): ApiResult<AIDraftExtractionDto> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            return ApiResult.Success(localAiDraftFallback(notesHint))
        }
        val result = RetrofitClient.execute {
            it.analyzePhotoDraft(mapOf("photo_url" to photoUrl, "notes_hint" to notesHint))
        }
        when (result) {
            is ApiResult.Success -> _isBackendOnline.value = true
            is ApiResult.NetworkError -> _isBackendOnline.value = false
            is ApiResult.HttpError -> Unit
        }
        return result
    }

    fun localAiDraftFallback(notesHint: String): AIDraftExtractionDto = when {
        notesHint.contains("Sadhya", ignoreCase = true) -> AIDraftExtractionDto(
            foodName = "Kerala Sadhya Surplus (Parippu, Sambar, Aviyal, Rice)",
            suggestedCategory = "COOKED_MEALS",
            suggestedVegNonVeg = "VEG",
            suggestedQuantity = 120.0,
            suggestedUnit = "PORTIONS",
            suggestedPortions = 120,
            advisoryNotes = "Traditional feast banquet surplus. Heated warmer containers required (>60°C).",
            disclaimer = "AI provides draft extraction only. Human donor declaration is mandatory."
        )
        notesHint.contains("Bakery", ignoreCase = true) || notesHint.contains("Buns", ignoreCase = true) -> AIDraftExtractionDto(
            foodName = "Assorted Whole Wheat Buns & Sandwich Loaves",
            suggestedCategory = "BAKERY_AND_BREAD",
            suggestedVegNonVeg = "VEG",
            suggestedQuantity = 50.0,
            suggestedUnit = "PACKS",
            suggestedPortions = 50,
            advisoryNotes = "Sealed ambient packaging. Stable shelf life of 24 hours.",
            disclaimer = "AI provides draft extraction only. Human donor declaration is mandatory."
        )
        notesHint.contains("Chicken", ignoreCase = true) -> AIDraftExtractionDto(
            foodName = "Chicken Curry & Kerala Porotta",
            suggestedCategory = "COOKED_MEALS",
            suggestedVegNonVeg = "NON_VEG",
            suggestedQuantity = 60.0,
            suggestedUnit = "PORTIONS",
            suggestedPortions = 60,
            advisoryNotes = "Non-vegetarian cooked food. Must be held in insulated thermal containers >65°C.",
            disclaimer = "AI provides draft extraction only. Human donor declaration is mandatory."
        )
        else -> AIDraftExtractionDto(
            foodName = "Vegetable Biryani & Soya Kurma",
            suggestedCategory = "COOKED_MEALS",
            suggestedVegNonVeg = "VEG",
            suggestedQuantity = 100.0,
            suggestedUnit = "PORTIONS",
            suggestedPortions = 100,
            advisoryNotes = "Hot catering chafers detected. Recommended holding in heated warmers until recipient collection.",
            disclaimer = "AI provides draft extraction only. Human donor declaration is mandatory."
        )
    }

    suspend fun createAndPublishDonationResult(
        title: String,
        foodCategory: String,
        vegNonVeg: String,
        totalQuantity: Double,
        unit: String,
        storageCondition: String,
        allergens: List<String>,
        pickupAddress: String,
        consumeByHours: Double,
        notes: String,
        photoUrls: List<String> = emptyList(),
        foodSourceType: String = "COMMERCIAL_PREPARED",
        isUnopenedPackaged: Boolean? = null,
        packageExpiryDays: Int? = null,
        donorDropoffPossible: Boolean = false,
        latitude: Double = 9.9816,
        longitude: Double = 76.2798
    ): ApiResult<DonationDto> {
        val prepTime = currentTimeIso()
        val consumeTime = hoursFromNowIso(consumeByHours)
        val pickupStart = currentTimeIso()
        val pickupEnd = hoursFromNowIso(consumeByHours * 0.85)
        val normalizedSource = foodSourceType.uppercase()
        val pkgExpiryIso = if (normalizedSource == "PACKAGED_UNOPENED" && packageExpiryDays != null && packageExpiryDays > 0) {
            hoursFromNowIso((packageExpiryDays * 24).toDouble())
        } else null

        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline != true) {
            val draftPayload = buildMap<String, Any> {
                put("title", title.trim())
                put("food_category", foodCategory)
                put("food_source_type", normalizedSource)
                if (normalizedSource == "PACKAGED_UNOPENED") {
                    put("is_unopened_packaged", isUnopenedPackaged == true)
                    if (pkgExpiryIso != null) put("package_expiry_date", pkgExpiryIso)
                }
                put("veg_non_veg", vegNonVeg)
                put("total_quantity", totalQuantity)
                put("unit", unit)
                put("estimated_portions", totalQuantity.toInt().coerceAtLeast(1))
                put("preparation_timestamp", prepTime)
                put("consume_by_timestamp", consumeTime)
                put("pickup_start_timestamp", pickupStart)
                put("pickup_end_timestamp", pickupEnd)
                put("storage_condition_declared", storageCondition)
                put("allergens_declared", allergens)
                put("pickup_address", pickupAddress.trim())
                put("latitude", latitude)
                put("longitude", longitude)
                put("donor_dropoff_possible", donorDropoffPossible)
                put("additional_notes", notes)
                put("photo_urls", photoUrls)
            }
            val draftRes = RetrofitClient.execute { it.createDonationDraft(draftPayload) }
            if (draftRes !is ApiResult.Success) {
                if (draftRes is ApiResult.NetworkError) _isBackendOnline.value = false
                return draftRes
            }
            val pubRes = RetrofitClient.execute {
                it.publishDonation(
                    id = draftRes.data.id,
                    body = mapOf("human_confirmed" to true, "safety_checklist_passed" to true)
                )
            }
            if (pubRes is ApiResult.Success) {
                _isBackendOnline.value = true
                _donations.value = listOf(pubRes.data) + _donations.value.filterNot { it.id == pubRes.data.id }
            } else if (pubRes is ApiResult.NetworkError) {
                _isBackendOnline.value = false
            }
            return pubRes
        }

        // Explicit Demo Offline Mode local creation
        val isIndividual = session.role.equals("INDIVIDUAL", ignoreCase = true)
        val displayLabel = if (isIndividual) {
            "Household Donor • Thiruvananthapuram"
        } else {
            RetrofitClient.currentOrgName.ifEmpty { "Azad Hotel & Bakery, Palayam" }
        }
        val newDonation = DonationDto(
            id = "don-${UUID.randomUUID().toString().take(8)}",
            donorOrgId = if (isIndividual) null else RetrofitClient.currentOrgId.ifEmpty { "org-donor-001" },
            donorOrgName = displayLabel,
            donorType = if (isIndividual) "INDIVIDUAL" else "DONOR",
            donorCategory = if (isIndividual) "INDIVIDUAL" else (session.donorCategory?.ifBlank { "BUSINESS" } ?: "BUSINESS"),
            foodSourceType = normalizedSource,
            isUnopenedPackaged = if (normalizedSource == "PACKAGED_UNOPENED") isUnopenedPackaged else null,
            packageExpiryDate = pkgExpiryIso,
            donorDisplayLabel = displayLabel,
            title = title.trim(),
            foodCategory = foodCategory,
            vegNonVeg = vegNonVeg,
            totalQuantity = totalQuantity,
            availableQuantity = totalQuantity,
            claimedQuantity = 0.0,
            unit = unit,
            estimatedPortions = totalQuantity.toInt().coerceAtLeast(1),
            preparationTimestamp = prepTime,
            consumeByTimestamp = consumeTime,
            pickupStartTimestamp = pickupStart,
            pickupEndTimestamp = pickupEnd,
            storageConditionDeclared = storageCondition,
            allergensDeclared = allergens,
            pickupAddress = pickupAddress.trim(),
            latitude = latitude,
            longitude = longitude,
            donorDropoffPossible = donorDropoffPossible,
            state = "AVAILABLE",
            rescueRound = 1,
            safetyFlagCount = 0,
            humanListingConfirmed = true,
            additionalNotes = notes,
            photoUrls = photoUrls.ifEmpty { listOf("https://storage.foodbridge.in/demo/custom-donation.jpg") },
            createdAt = currentTimeIso()
        )
        _donations.value = listOf(newDonation) + _donations.value
        logAudit(
            action = "DONATION_PUBLISHED",
            details = "Published '$title' ($totalQuantity $unit) by ${RetrofitClient.currentUserName}"
        )
        addNotification(
            title = "Donation Published",
            message = "'$title' ($totalQuantity $unit) published and broadcast to nearby verified shelters.",
            category = "DONATION_PUBLISHED",
            badge = "PUBLISHED"
        )
        return ApiResult.Success(newDonation)
    }

    suspend fun createAndPublishDonation(
        title: String,
        foodCategory: String,
        vegNonVeg: String,
        totalQuantity: Double,
        unit: String,
        storageCondition: String,
        allergens: List<String>,
        pickupAddress: String,
        consumeByHours: Double,
        notes: String
    ): DonationDto {
        val prepTime = currentTimeIso()
        val consumeTime = hoursFromNowIso(consumeByHours)
        val pickupStart = currentTimeIso()
        val pickupEnd = hoursFromNowIso(consumeByHours * 0.85)

        // Try API first
        try {
            val draftRes = RetrofitClient.apiService.createDonationDraft(
                mapOf(
                    "title" to title,
                    "food_category" to foodCategory,
                    "veg_non_veg" to vegNonVeg,
                    "total_quantity" to totalQuantity,
                    "unit" to unit,
                    "estimated_portions" to totalQuantity.toInt(),
                    "preparation_timestamp" to prepTime,
                    "consume_by_timestamp" to consumeTime,
                    "pickup_start_timestamp" to pickupStart,
                    "pickup_end_timestamp" to pickupEnd,
                    "storage_condition_declared" to storageCondition,
                    "allergens_declared" to allergens,
                    "pickup_address" to pickupAddress,
                    "latitude" to 9.9816,
                    "longitude" to 76.2798,
                    "donor_dropoff_possible" to false,
                    "additional_notes" to notes
                )
            )
            if (draftRes.isSuccessful && draftRes.body() != null) {
                val createdId = draftRes.body()!!.id
                val pubRes = RetrofitClient.apiService.publishDonation(
                    id = createdId,
                    body = mapOf("human_confirmed" to true, "safety_checklist_passed" to true)
                )
                if (pubRes.isSuccessful && pubRes.body() != null) {
                    _isBackendOnline.value = true
                    refreshDonations()
                    return pubRes.body()!!
                }
            }
        } catch (e: Exception) {
            _isBackendOnline.value = false
        }

        // Local creation fallback
        val newDonation = DonationDto(
            id = "don-${UUID.randomUUID().toString().take(8)}",
            donorOrgId = RetrofitClient.currentOrgId,
            donorOrgName = RetrofitClient.currentOrgName.ifEmpty { "Grand Malabar Spice Restaurant" },
            title = title,
            foodCategory = foodCategory,
            vegNonVeg = vegNonVeg,
            totalQuantity = totalQuantity,
            availableQuantity = totalQuantity,
            claimedQuantity = 0.0,
            unit = unit,
            estimatedPortions = totalQuantity.toInt(),
            preparationTimestamp = prepTime,
            consumeByTimestamp = consumeTime,
            pickupStartTimestamp = pickupStart,
            pickupEndTimestamp = pickupEnd,
            storageConditionDeclared = storageCondition,
            allergensDeclared = allergens,
            pickupAddress = pickupAddress,
            latitude = 9.9816,
            longitude = 76.2798,
            donorDropoffPossible = false,
            state = "AVAILABLE",
            rescueRound = 1,
            safetyFlagCount = 0,
            humanListingConfirmed = true,
            additionalNotes = notes,
            photoUrls = listOf("https://storage.foodbridge.in/demo/custom-donation.jpg"),
            createdAt = currentTimeIso()
        )

        _donations.value = listOf(newDonation) + _donations.value

        // Log audit
        logAudit(
            action = "DONATION_PUBLISHED",
            details = "Published '$title' ($totalQuantity $unit) by ${RetrofitClient.currentUserName}"
        )

        // Notification
        addNotification(
            title = "Donation Published",
            message = "'$title' ($totalQuantity $unit) published and broadcast to nearby verified shelters.",
            category = "DONATION_PUBLISHED",
            badge = "PUBLISHED"
        )

        return newDonation
    }

    suspend fun cancelDonationResult(donationId: String, reason: String): ApiResult<DonationDto> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            var updatedDonation: DonationDto? = null
            _donations.value = _donations.value.map {
                if (it.id == donationId) {
                    it.copy(state = "CANCELLED").also { updated -> updatedDonation = updated }
                } else it
            }
            logAudit(
                action = "DONATION_CANCELLED",
                details = "Donation $donationId cancelled. Reason: $reason"
            )
            return updatedDonation?.let { ApiResult.Success(it) }
                ?: ApiResult.HttpError(404, "Donation not found.")
        }

        val result = RetrofitClient.execute { api ->
            api.cancelDonation(donationId, mapOf("reason" to reason))
        }
        when (result) {
            is ApiResult.Success -> {
                _isBackendOnline.value = true
                val updated = result.data
                _donations.value = _donations.value.map { if (it.id == updated.id) updated else it }
            }
            is ApiResult.NetworkError -> {
                _isBackendOnline.value = false
            }
            is ApiResult.HttpError -> Unit
        }
        return result
    }

    fun cancelDonation(donationId: String, reason: String) {
        val current = _donations.value
        _donations.value = current.map {
            if (it.id == donationId) {
                it.copy(state = "CANCELLED")
            } else it
        }
        logAudit(
            action = "DONATION_CANCELLED",
            details = "Donation $donationId cancelled. Reason: $reason"
        )
    }

    suspend fun getRankedOffersResult(): ApiResult<List<RankedOfferDto>> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            val demoOffers = buildDemoRankedOffers()
            _rankedOffers.value = demoOffers
            return ApiResult.Success(demoOffers)
        }
        val result = RetrofitClient.execute { it.getRankedOffers() }
        when (result) {
            is ApiResult.Success -> {
                _isBackendOnline.value = true
                _rankedOffers.value = result.data
                // Keep donation cache in sync for detail screens
                val merged = result.data.map { it.donation }.associateBy { it.id } +
                    _donations.value.associateBy { it.id }
                _donations.value = merged.values.toList()
            }
            is ApiResult.NetworkError -> _isBackendOnline.value = false
            is ApiResult.HttpError -> Unit
        }
        return result
    }

    suspend fun refreshMyClaimsResult(): ApiResult<List<ClaimDto>> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            return ApiResult.Success(_myClaims.value)
        }
        val result = RetrofitClient.execute { it.listMyClaims() }
        when (result) {
            is ApiResult.Success -> {
                _isBackendOnline.value = true
                _myClaims.value = result.data
            }
            is ApiResult.NetworkError -> _isBackendOnline.value = false
            is ApiResult.HttpError -> Unit
        }
        return result
    }

    suspend fun claimDonationResult(
        donationId: String,
        claimedPortions: Int,
        transportMode: String
    ): ApiResult<ClaimDto> {
        if (claimedPortions <= 0) {
            return ApiResult.HttpError(400, "Claimed portions must be greater than zero.")
        }
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline != true) {
            val payload = mapOf<String, Any>(
                "claimed_quantity" to claimedPortions.toDouble(),
                "claimed_portions" to claimedPortions,
                "transport_mode" to transportMode
            )
            val result = RetrofitClient.execute { it.claimDonation(donationId, payload) }
            when (result) {
                is ApiResult.Success -> {
                    _isBackendOnline.value = true
                    _myClaims.value = listOf(result.data) + _myClaims.value.filterNot { it.id == result.data.id }
                    getRankedOffersResult()
                }
                is ApiResult.NetworkError -> _isBackendOnline.value = false
                is ApiResult.HttpError -> Unit
            }
            return result
        }

        // Demo Offline Mode simulation with strict invariant check
        val targetDonation = _donations.value.find { it.id == donationId }
            ?: return ApiResult.HttpError(404, "Donation not found.")
        if (claimedPortions > targetDonation.availableQuantity) {
            return ApiResult.HttpError(
                409,
                "Requested $claimedPortions portions exceeds remaining ${targetDonation.availableQuantity.toInt()} portions."
            )
        }

        val newClaimed = targetDonation.claimedQuantity + claimedPortions
        val newAvailable = targetDonation.totalQuantity - newClaimed
        val newState = if (newAvailable <= 0.0) "CLAIMED" else "PARTIALLY_CLAIMED"
        _donations.value = _donations.value.map {
            if (it.id == donationId) it.copy(claimedQuantity = newClaimed, availableQuantity = newAvailable, state = newState) else it
        }
        val claim = ClaimDto(
            id = "claim-${UUID.randomUUID().toString().take(8)}",
            donationId = donationId,
            donationTitle = targetDonation.title,
            recipientOrgId = RetrofitClient.currentOrgId,
            recipientOrgName = RetrofitClient.currentOrgName.ifEmpty { "Snehabhavan Children's Shelter" },
            claimedQuantity = claimedPortions.toDouble(),
            claimedPortions = claimedPortions,
            claimStatus = "CLAIMED",
            transportMode = transportMode,
            estimatedPickupTime = hoursFromNowIso(0.5),
            pickupVerifiedAt = null,
            handoverVerifiedAt = null,
            handoverAccepted = null,
            rejectionReason = null,
            createdAt = currentTimeIso()
        )
        _myClaims.value = listOf(claim) + _myClaims.value
        if (transportMode == "VOLUNTEER_ASSISTED") {
            val newTask = VolunteerTaskDto(
                taskId = "task-${UUID.randomUUID().toString().take(6)}",
                claimId = claim.id,
                donationTitle = targetDonation.title,
                portions = claimedPortions,
                pickupAddress = targetDonation.pickupAddress,
                pickupLat = targetDonation.latitude,
                pickupLon = targetDonation.longitude,
                dropoffAddress = "${RetrofitClient.currentOrgName.ifEmpty { "Recipient Shelter" }}, Kochi",
                dropoffLat = 9.9984,
                dropoffLon = 76.2921,
                distanceKm = 2.4,
                estimatedMinutes = 18,
                consumeBy = targetDonation.consumeByTimestamp,
                status = "AVAILABLE"
            )
            _volunteerTasks.value = listOf(newTask) + _volunteerTasks.value
        }
        logAudit(
            action = "CLAIM_RECORDED",
            details = "Claimed $claimedPortions portions of '${targetDonation.title}' by ${RetrofitClient.currentOrgName}"
        )
        return ApiResult.Success(claim)
    }

    suspend fun verifyHandoverResult(
        claimId: String,
        accepted: Boolean,
        rejectionReason: String?,
        temperatureReading: Double?,
        inspectorName: String
    ): ApiResult<ClaimDto> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline != true) {
            val payload = buildMap<String, Any> {
                put("accepted", accepted)
                if (!rejectionReason.isNullOrBlank()) put("rejection_reason", rejectionReason.trim())
                if (temperatureReading != null) put("temperature_reading_celsius", temperatureReading)
                put("sanitary_condition_verified", accepted)
                put("recipient_signature_name", inspectorName.trim())
            }
            val result = RetrofitClient.execute { it.verifyHandover(claimId, payload) }
            when (result) {
                is ApiResult.Success -> {
                    _isBackendOnline.value = true
                    val updated = result.data
                    _myClaims.value = _myClaims.value.map { if (it.id == updated.id) updated else it }
                    refreshImpactMetricsResult()
                }
                is ApiResult.NetworkError -> _isBackendOnline.value = false
                is ApiResult.HttpError -> Unit
            }
            return result
        }

        // Demo Offline Mode update
        var updatedClaim: ClaimDto? = null
        _myClaims.value = _myClaims.value.map {
            if (it.id == claimId) {
                it.copy(
                    claimStatus = if (accepted) "DELIVERED" else "REJECTED",
                    handoverAccepted = accepted,
                    handoverVerifiedAt = currentTimeIso(),
                    rejectionReason = if (!accepted) rejectionReason else null
                ).also { c -> updatedClaim = c }
            } else it
        }
        val claim = updatedClaim ?: return ApiResult.HttpError(404, "Claim not found.")
        if (accepted) {
            val cur = _impactMetrics.value
            val kgDelta = claim.claimedPortions * cur.configuredKgPerMeal
            _impactMetrics.value = cur.copy(
                completedRescuesCount = cur.completedRescuesCount + 1,
                totalKgRescued = cur.totalKgRescued + kgDelta,
                estimatedMealsRescued = cur.estimatedMealsRescued + claim.claimedPortions
            )
        } else {
            val cur = _impactMetrics.value
            _impactMetrics.value = cur.copy(rejectedDonationsCount = cur.rejectedDonationsCount + 1)
        }
        return ApiResult.Success(claim)
    }

    suspend fun reportDonationSafetyResult(
        donationId: String,
        flagType: String,
        severity: String,
        description: String
    ): ApiResult<SafetyFlagResponseDto> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline != true) {
            val payload = mapOf(
                "flag_type" to flagType.trim().uppercase(),
                "severity" to severity.trim().uppercase(),
                "description" to description.trim()
            )
            val result = RetrofitClient.execute { it.reportDonationSafety(donationId, payload) }
            when (result) {
                is ApiResult.Success -> {
                    _isBackendOnline.value = true
                    _donations.value = _donations.value.map {
                        if (it.id == donationId) it.copy(safetyFlagCount = result.data.safetyFlagCount) else it
                    }
                    _rankedOffers.value = _rankedOffers.value.filterNot { it.donation.id == donationId }
                }
                is ApiResult.NetworkError -> _isBackendOnline.value = false
                is ApiResult.HttpError -> Unit
            }
            return result
        }

        // Demo Offline Mode safety flag creation
        var updatedFlagCount = 1
        _donations.value = _donations.value.map { don ->
            if (don.id == donationId) {
                updatedFlagCount = don.safetyFlagCount + 1
                don.copy(safetyFlagCount = updatedFlagCount)
            } else don
        }
        _rankedOffers.value = buildDemoRankedOffers()
        logAudit(
            action = "REPORT_DONATION_SAFETY",
            details = "Flagged $donationId ($flagType/$severity): ${description.trim()}"
        )
        return ApiResult.Success(
            SafetyFlagResponseDto(
                id = "flag-${UUID.randomUUID().toString().take(8)}",
                donationId = donationId,
                flagType = flagType.trim().uppercase(),
                severity = severity.trim().uppercase(),
                description = description.trim(),
                isResolved = false,
                safetyFlagCount = updatedFlagCount,
                createdAt = currentTimeIso()
            )
        )
    }

    private fun buildDemoRankedOffers(): List<RankedOfferDto> {
        return _donations.value
            .filter {
                (it.state == "AVAILABLE" || it.state == "PARTIALLY_CLAIMED") &&
                    it.availableQuantity > 0 &&
                    it.safetyFlagCount == 0
            }
            .map { don ->
                val dist = when (don.id) {
                    "don-001" -> 2.3
                    "don-002" -> 3.1
                    "don-003" -> 1.8
                    "don-004" -> 4.5
                    else -> 2.8
                }
                val transit = (dist * 2.4 + 15).toInt()
                val score = when (don.id) {
                    "don-004" -> 0.94
                    "don-001" -> 0.88
                    "don-002" -> 0.84
                    "don-003" -> 0.79
                    else -> 0.82
                }
                val explanation = if (don.id == "don-004") {
                    "CRITICAL PRIORITY: Expires in under 2 hours. High portions match shelter daily demand, compatible cold storage, short transit (${transit}m)."
                } else {
                    "Recommended because your organization has unmet meal demand, compatible storage, close ${dist}km pickup route (${transit}m), and safe temperature holding."
                }
                RankedOfferDto(
                    donation = don,
                    score = score,
                    rescueRound = don.rescueRound,
                    distanceKm = dist,
                    estimatedTransitMinutes = transit,
                    explanationText = explanation,
                    factorBreakdown = mapOf(
                        "time_feasibility" to 0.90,
                        "unmet_demand" to 0.85,
                        "fairness" to 0.76,
                        "diet_fit" to 1.0,
                        "storage_headroom" to 0.88,
                        "reliability" to 0.96
                    ),
                    effectiveWeights = mapOf(
                        "time_feasibility" to 0.25,
                        "unmet_demand" to 0.20,
                        "fairness" to 0.20,
                        "diet_fit" to 0.15,
                        "storage_headroom" to 0.10,
                        "reliability" to 0.10
                    )
                )
            }.sortedByDescending { it.score }
    }

    suspend fun getRankedOffers(): List<RankedOfferDto> {
        try {
            val res = RetrofitClient.apiService.getRankedOffers()
            if (res.isSuccessful && !res.body().isNullOrEmpty()) {
                _isBackendOnline.value = true
                return res.body()!!
            }
        } catch (e: Exception) {
            _isBackendOnline.value = false
        }

        // Local engine simulation for all AVAILABLE and PARTIALLY_CLAIMED donations
        return _donations.value
            .filter { (it.state == "AVAILABLE" || it.state == "PARTIALLY_CLAIMED") && it.availableQuantity > 0 }
            .map { don ->
                val dist = when (don.id) {
                    "don-001" -> 2.3
                    "don-002" -> 3.1
                    "don-003" -> 1.8
                    "don-004" -> 4.5
                    else -> 2.8
                }
                val transit = (dist * 2.4 + 15).toInt()
                val score = when (don.id) {
                    "don-004" -> 0.94 // Urgent!
                    "don-001" -> 0.88
                    "don-002" -> 0.84
                    "don-003" -> 0.79
                    else -> 0.82
                }
                val explanation = if (don.id == "don-004") {
                    "CRITICAL PRIORITY: Expires in under 2 hours. High portions match Snehabhavan daily demand, compliant cold storage, short transit (${transit}m)."
                } else {
                    "Recommended because Snehabhavan has unmet meal requests, verified storage, close ${dist}km pickup route (${transit}m), and safe temperature holding."
                }

                RankedOfferDto(
                    donation = don,
                    score = score,
                    rescueRound = don.rescueRound,
                    distanceKm = dist,
                    estimatedTransitMinutes = transit,
                    explanationText = explanation,
                    factorBreakdown = mapOf(
                        "Time Feasibility" to 0.90,
                        "Unmet Meal Demand" to 0.85,
                        "Fairness Rotation" to 0.76,
                        "Dietary / Halal Match" to 1.0,
                        "Storage Compatibility" to 0.88,
                        "Historical Reliability" to 0.96
                    ),
                    effectiveWeights = mapOf(
                        "time_feasibility" to 0.25,
                        "unmet_demand" to 0.20,
                        "fairness" to 0.20,
                        "diet_fit" to 0.15,
                        "storage_headroom" to 0.10,
                        "reliability" to 0.10
                    )
                )
            }.sortedByDescending { it.score }
    }

    suspend fun claimDonation(
        donationId: String,
        claimedPortions: Int,
        transportMode: String
    ): Result<ClaimDto> {
        val targetDonation = _donations.value.find { it.id == donationId }
            ?: return Result.failure(Exception("Donation not found"))

        if (claimedPortions > targetDonation.availableQuantity) {
            return Result.failure(Exception("Cannot claim $claimedPortions portions. Only ${targetDonation.availableQuantity.toInt()} available."))
        }

        // Try API
        try {
            val res = RetrofitClient.apiService.claimDonation(
                id = donationId,
                body = mapOf(
                    "claimed_quantity" to claimedPortions.toDouble(),
                    "claimed_portions" to claimedPortions,
                    "transport_mode" to transportMode
                )
            )
            if (res.isSuccessful && res.body() != null) {
                _isBackendOnline.value = true
                val serverClaim = res.body()!!
                _myClaims.value = listOf(serverClaim) + _myClaims.value
                refreshDonations()
                return Result.success(serverClaim)
            }
        } catch (e: Exception) {
            _isBackendOnline.value = false
        }

        // Local state machine update
        val newClaimed = targetDonation.claimedQuantity + claimedPortions
        val newAvailable = targetDonation.totalQuantity - newClaimed
        val newState = if (newAvailable <= 0.0) "CLAIMED" else "PARTIALLY_CLAIMED"

        _donations.value = _donations.value.map {
            if (it.id == donationId) {
                it.copy(
                    claimedQuantity = newClaimed,
                    availableQuantity = newAvailable,
                    state = newState
                )
            } else it
        }

        val claim = ClaimDto(
            id = "claim-${UUID.randomUUID().toString().take(8)}",
            donationId = donationId,
            donationTitle = targetDonation.title,
            recipientOrgId = RetrofitClient.currentOrgId,
            recipientOrgName = RetrofitClient.currentOrgName.ifEmpty { "Snehabhavan Children's Shelter" },
            claimedQuantity = claimedPortions.toDouble(),
            claimedPortions = claimedPortions,
            claimStatus = "CLAIMED",
            transportMode = transportMode,
            estimatedPickupTime = hoursFromNowIso(0.5),
            pickupVerifiedAt = null,
            handoverVerifiedAt = null,
            handoverAccepted = null,
            rejectionReason = null,
            createdAt = currentTimeIso()
        )

        _myClaims.value = listOf(claim) + _myClaims.value

        // If volunteer transport, create task
        if (transportMode == "VOLUNTEER_ASSISTED") {
            val newTask = VolunteerTaskDto(
                taskId = "task-${UUID.randomUUID().toString().take(6)}",
                claimId = claim.id,
                donationTitle = targetDonation.title,
                portions = claimedPortions,
                pickupAddress = targetDonation.pickupAddress,
                pickupLat = targetDonation.latitude,
                pickupLon = targetDonation.longitude,
                dropoffAddress = "Snehabhavan Children's Shelter, Kaloor, Kochi",
                dropoffLat = 9.9984,
                dropoffLon = 76.2921,
                distanceKm = 2.4,
                estimatedMinutes = 18,
                consumeBy = targetDonation.consumeByTimestamp,
                status = "AVAILABLE"
            )
            _volunteerTasks.value = listOf(newTask) + _volunteerTasks.value
        }

        logAudit(
            action = "CLAIM_RECORDED",
            details = "Claimed $claimedPortions portions of '${targetDonation.title}' by ${RetrofitClient.currentOrgName}"
        )

        addNotification(
            title = "Claim Confirmed",
            message = "Successfully claimed $claimedPortions portions. Coordinate pickup at ${targetDonation.pickupAddress}.",
            category = "CLAIM_CONFIRMED",
            badge = "CLAIM ACTIVE"
        )

        return Result.success(claim)
    }

    suspend fun verifyHandover(
        claimId: String,
        accepted: Boolean,
        rejectionReason: String,
        temperatureReading: Double,
        inspectorName: String
    ): Result<Unit> {
        // Try API
        try {
            val res = RetrofitClient.apiService.verifyHandover(
                id = claimId,
                body = mapOf(
                    "accepted" to accepted,
                    "rejection_reason" to rejectionReason,
                    "temperature_reading_celsius" to temperatureReading,
                    "recipient_signature_name" to inspectorName,
                    "sanitary_condition_verified" to accepted
                )
            )
            if (res.isSuccessful) {
                _isBackendOnline.value = true
            }
        } catch (e: Exception) {
            _isBackendOnline.value = false
        }

        // Local update
        _myClaims.value = _myClaims.value.map {
            if (it.id == claimId) {
                it.copy(
                    claimStatus = if (accepted) "DELIVERED" else "REJECTED",
                    handoverAccepted = accepted,
                    handoverVerifiedAt = currentTimeIso(),
                    rejectionReason = if (!accepted) rejectionReason else null
                )
            } else it
        }

        if (accepted) {
            val cur = _impactMetrics.value
            _impactMetrics.value = cur.copy(
                completedRescuesCount = cur.completedRescuesCount + 1,
                totalKgRescued = cur.totalKgRescued + 16.0,
                estimatedMealsRescued = cur.estimatedMealsRescued + 40
            )
            logAudit(
                action = "HANDOVER_ACCEPTED",
                details = "Inspection passed (${temperatureReading}°C). Verified by $inspectorName."
            )
            addNotification(
                title = "Handover Verified",
                message = "Surplus food safely received and distributed to shelter beneficiaries.",
                category = "HANDOVER_COMPLETE",
                badge = "DELIVERED"
            )
        } else {
            val cur = _impactMetrics.value
            _impactMetrics.value = cur.copy(
                rejectedDonationsCount = cur.rejectedDonationsCount + 1
            )
            // Add safety flag for admin
            val newFlag = mapOf(
                "flag_id" to "flag-${UUID.randomUUID().toString().take(6)}",
                "donation_id" to claimId,
                "donation_title" to "Handover Rejection Inspection",
                "flag_type" to "TEMPERATURE_OR_SPOILAGE_VIOLATION",
                "severity" to "CRITICAL",
                "description" to "Rejected by $inspectorName at handover: $rejectionReason (${temperatureReading}°C)",
                "is_resolved" to false,
                "created_at" to currentTimeIso()
            )
            _safetyFlags.value = listOf(newFlag) + _safetyFlags.value

            logAudit(
                action = "HANDOVER_REJECTED",
                details = "Inspection REJECTED ($rejectionReason, ${temperatureReading}°C) by $inspectorName."
            )
        }

        return Result.success(Unit)
    }

    suspend fun acceptVolunteerTask(taskId: String) {
        try {
            RetrofitClient.apiService.acceptVolunteerTask(taskId)
            _isBackendOnline.value = true
        } catch (e: Exception) {
            _isBackendOnline.value = false
        }

        _volunteerTasks.value = _volunteerTasks.value.map {
            if (it.taskId == taskId) {
                it.copy(status = "ASSIGNED")
            } else it
        }

        logAudit(
            action = "VOLUNTEER_TASK_ACCEPTED",
            details = "Volunteer ${RetrofitClient.currentUserName} accepted delivery task $taskId"
        )
    }

    fun completeVolunteerTask(taskId: String) {
        _volunteerTasks.value = _volunteerTasks.value.map {
            if (it.taskId == taskId) {
                it.copy(status = "DELIVERED")
            } else it
        }
        logAudit(
            action = "VOLUNTEER_TASK_DELIVERED",
            details = "Task $taskId marked delivered by ${RetrofitClient.currentUserName}"
        )
    }

    fun updateTaskStatus(taskId: String, newStatus: String) {
        _volunteerTasks.value = _volunteerTasks.value.map {
            if (it.taskId == taskId) {
                it.copy(status = newStatus)
            } else it
        }
        logAudit(
            action = "VOLUNTEER_TASK_STATUS_UPDATED",
            details = "Task $taskId status updated to $newStatus by ${RetrofitClient.currentUserName}"
        )
    }

    suspend fun reviewVerification(verifId: String, approved: Boolean, notes: String) {
        try {
            RetrofitClient.apiService.reviewVerification(
                id = verifId,
                body = mapOf("approved" to approved, "reviewer_notes" to notes)
            )
            _isBackendOnline.value = true
        } catch (e: Exception) {
            _isBackendOnline.value = false
        }

        _verificationQueue.value = _verificationQueue.value.filter {
            (it["verification_id"] ?: "") != verifId
        }

        logAudit(
            action = if (approved) "ORGANIZATION_APPROVED" else "ORGANIZATION_REJECTED",
            details = "Verification $verifId ${if (approved) "APPROVED" else "REJECTED"} by Admin ${RetrofitClient.currentUserName}. Notes: $notes"
        )
    }

    fun resolveSafetyFlag(flagId: String, notes: String) {
        _safetyFlags.value = _safetyFlags.value.filter {
            (it["flag_id"] ?: "") != flagId
        }
        logAudit(
            action = "SAFETY_FLAG_RESOLVED",
            details = "Safety flag $flagId resolved with notes: $notes"
        )
    }

    private fun logAudit(action: String, details: String) {
        val entry = mapOf(
            "id" to "audit-${UUID.randomUUID().toString().take(6)}",
            "action" to action,
            "details" to details,
            "actor_role" to RetrofitClient.userRole,
            "timestamp" to currentTimeIso()
        )
        _auditLogs.value = listOf(entry) + _auditLogs.value
    }

    private fun addNotification(title: String, message: String, category: String, badge: String) {
        val notif = NotificationItemDto(
            id = "notif-${UUID.randomUUID().toString().take(8)}",
            timestamp = currentTimeIso(),
            recipientPhone = "+919847000000",
            title = title,
            message = message,
            category = category,
            badge = badge,
            isRead = false
        )
        _notifications.value = listOf(notif) + _notifications.value
    }

    // ==========================================
    // DUAL-CHANNEL, VOLUNTEER, ADMIN & NOTIFICATIONS APIs
    // ==========================================
    suspend fun getDonationAllocationsResult(donationId: String): ApiResult<List<AllocationWithBatchesDto>> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            val demoClaims = _myClaims.value.filter { it.donationId == donationId }
            val mapped = demoClaims.map { c ->
                AllocationWithBatchesDto(
                    id = c.id,
                    donationId = c.donationId,
                    channelType = c.channelType,
                    claimStatus = c.claimStatus,
                    recipientOrgId = c.recipientOrgId,
                    recipientOrgName = c.recipientOrgName,
                    volunteerUserId = c.volunteerUserId,
                    claimedQuantity = c.claimedQuantity,
                    collectedQuantity = c.collectedQuantity,
                    deliveredQuantity = c.deliveredQuantity,
                    confirmedQuantity = c.confirmedQuantity,
                    claimedPortions = c.claimedPortions,
                    transportMode = c.transportMode,
                    handoverAccepted = c.handoverAccepted,
                    handoverVerifiedAt = c.handoverVerifiedAt,
                    createdAt = c.createdAt,
                    batches = _distributionBatches.value.filter { it.allocationId == c.id }
                )
            }
            return ApiResult.Success(mapped)
        }
        val res = RetrofitClient.execute { it.getDonationAllocations(donationId) }
        if (res is ApiResult.Success) _isBackendOnline.value = true
        else if (res is ApiResult.NetworkError) _isBackendOnline.value = false
        return res
    }

    suspend fun getMyVolunteerProfileResult(): ApiResult<VolunteerProfileDto> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            return _volunteerProfile.value?.let { ApiResult.Success(it) }
                ?: ApiResult.HttpError(404, "Volunteer profile not registered yet.")
        }
        val res = RetrofitClient.execute { it.getMyVolunteerProfile() }
        if (res is ApiResult.Success) {
            _isBackendOnline.value = true
            _volunteerProfile.value = res.data
        } else if (res is ApiResult.NetworkError) _isBackendOnline.value = false
        return res
    }

    suspend fun registerVolunteerProfileResult(
        vehicleType: String,
        maxCapacityKg: Double,
        serviceRadiusKm: Double,
        latitude: Double,
        longitude: Double,
        idDocumentType: String,
        idDocumentUrl: String
    ): ApiResult<VolunteerProfileDto> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            val profile = VolunteerProfileDto(
                id = "vol-prof-demo",
                userId = session.userId,
                fullName = session.fullName,
                phoneNumber = "+919847077777",
                vehicleType = vehicleType.uppercase(),
                maxCarryingCapacityKg = maxCapacityKg,
                isAvailable = true,
                currentLat = latitude,
                currentLon = longitude,
                verificationStatus = "PENDING",
                idDocumentType = idDocumentType,
                idDocumentUrl = idDocumentUrl,
                serviceRadiusKm = serviceRadiusKm,
                createdAt = currentTimeIso()
            )
            _volunteerProfile.value = profile
            return ApiResult.Success(profile)
        }
        val res = RetrofitClient.execute {
            it.registerVolunteerProfile(
                mapOf(
                    "vehicle_type" to vehicleType.uppercase(),
                    "max_carrying_capacity_kg" to maxCapacityKg,
                    "service_radius_km" to serviceRadiusKm,
                    "current_lat" to latitude,
                    "current_lon" to longitude,
                    "id_document_type" to idDocumentType.uppercase(),
                    "id_document_url" to idDocumentUrl,
                    "is_available" to true
                )
            )
        }
        if (res is ApiResult.Success) {
            _isBackendOnline.value = true
            _volunteerProfile.value = res.data
        } else if (res is ApiResult.NetworkError) _isBackendOnline.value = false
        return res
    }

    suspend fun setVolunteerAvailabilityResult(isAvailable: Boolean): ApiResult<VolunteerProfileDto> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            val updated = (_volunteerProfile.value ?: return ApiResult.HttpError(404, "No profile")).copy(isAvailable = isAvailable)
            _volunteerProfile.value = updated
            return ApiResult.Success(updated)
        }
        val res = RetrofitClient.execute { it.setVolunteerAvailability(isAvailable) }
        if (res is ApiResult.Success) {
            _isBackendOnline.value = true
            _volunteerProfile.value = res.data
        } else if (res is ApiResult.NetworkError) _isBackendOnline.value = false
        return res
    }

    suspend fun getVolunteerOffersResult(): ApiResult<List<VolunteerRankedOfferDto>> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            val demoOffers = _donations.value
                .filter { (it.state == "AVAILABLE" || it.state == "PARTIALLY_CLAIMED") && it.availableQuantity > 0 && it.safetyFlagCount == 0 }
                .map { don ->
                    VolunteerRankedOfferDto(
                        donation = don,
                        score = 0.89,
                        distanceKm = 2.6,
                        estimatedTransitMinutes = 17,
                        recommendedMaxPortions = don.availableQuantity.toInt().coerceAtMost(50),
                        explanationText = "Recommended for direct distribution: 2.6 km from your center, fits carrying capacity."
                    )
                }
            _volunteerOffers.value = demoOffers
            return ApiResult.Success(demoOffers)
        }
        val res = RetrofitClient.execute { it.getVolunteerOffers() }
        if (res is ApiResult.Success) {
            _isBackendOnline.value = true
            _volunteerOffers.value = res.data
        } else if (res is ApiResult.NetworkError) _isBackendOnline.value = false
        return res
    }

    suspend fun createDirectVolunteerClaimResult(
        donationId: String,
        portions: Int,
        recipientGroupId: String? = null
    ): ApiResult<ClaimDto> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            val target = _donations.value.find { it.id == donationId }
                ?: return ApiResult.HttpError(404, "Donation not found.")
            if (portions > target.availableQuantity) {
                return ApiResult.HttpError(409, "Requested quantity exceeds remaining available portions.")
            }
            val newClaimed = target.claimedQuantity + portions
            val newAvail = (target.totalQuantity - newClaimed).coerceAtLeast(0.0)
            _donations.value = _donations.value.map {
                if (it.id == donationId) it.copy(claimedQuantity = newClaimed, availableQuantity = newAvail, state = if (newAvail <= 0) "CLAIMED" else "PARTIALLY_CLAIMED")
                else it
            }
            val claim = ClaimDto(
                id = "vclaim-${UUID.randomUUID().toString().take(8)}",
                donationId = donationId,
                donationTitle = target.title,
                recipientOrgId = null,
                recipientOrgName = _recipientGroups.value.find { it.id == recipientGroupId }?.name ?: "Community Outreach Point",
                channelType = "DIRECT_VOLUNTEER",
                volunteerUserId = session.userId,
                claimedQuantity = portions.toDouble(),
                claimedPortions = portions,
                claimStatus = "PICKUP_SCHEDULED",
                transportMode = "DIRECT_VOLUNTEER",
                createdAt = currentTimeIso()
            )
            _myClaims.value = listOf(claim) + _myClaims.value
            val grp = _recipientGroups.value.find { it.id == recipientGroupId }
            val task = VolunteerTaskDto(
                taskId = "task-${UUID.randomUUID().toString().take(6)}",
                claimId = claim.id,
                channelType = "DIRECT_VOLUNTEER",
                status = "PICKUP_SCHEDULED",
                volunteerUserId = session.userId,
                volunteerName = session.fullName,
                donationId = donationId,
                donationTitle = target.title,
                donorLabel = target.donorDisplayLabel ?: target.donorOrgName ?: "Donor",
                foodSourceType = target.foodSourceType,
                portions = portions,
                claimedQuantity = portions.toDouble(),
                pickupAddress = target.pickupAddress,
                pickupLat = target.latitude,
                pickupLon = target.longitude,
                dropoffAddress = grp?.name ?: "Community Distribution Point",
                dropoffLat = grp?.latitude ?: 9.9692,
                dropoffLon = grp?.longitude ?: 76.2904,
                distanceKm = 2.6,
                estimatedMinutes = 17,
                consumeBy = target.consumeByTimestamp
            )
            _volunteerTasks.value = listOf(task) + _volunteerTasks.value
            return ApiResult.Success(claim)
        }

        val payload = buildMap<String, Any> {
            put("claimed_quantity", portions.toDouble())
            put("claimed_portions", portions)
            if (!recipientGroupId.isNullOrBlank()) put("recipient_group_id", recipientGroupId)
        }
        val res = RetrofitClient.execute { it.createDirectVolunteerClaim(donationId, payload) }
        if (res is ApiResult.Success) {
            _isBackendOnline.value = true
            listVolunteerTasksResult()
        } else if (res is ApiResult.NetworkError) _isBackendOnline.value = false
        return res
    }

    suspend fun listVolunteerTasksResult(): ApiResult<List<VolunteerTaskDto>> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            return ApiResult.Success(_volunteerTasks.value)
        }
        val res = RetrofitClient.execute { it.listVolunteerTasks() }
        when (res) {
            is ApiResult.Success -> {
                _isBackendOnline.value = true
                _volunteerTasks.value = res.data
                runCatching {
                    taskDao?.insertAll(res.data.map { CachedTaskEntity.fromDto(it) })
                }
            }
            is ApiResult.NetworkError -> {
                _isBackendOnline.value = false
                if (_volunteerTasks.value.isEmpty()) {
                    val cached = runCatching { taskDao?.getAllSnapshot() }.getOrNull().orEmpty()
                    if (cached.isNotEmpty()) {
                        _volunteerTasks.value = cached.map { it.toDto() }
                    }
                }
            }
            is ApiResult.HttpError -> Unit
        }
        return res
    }

    suspend fun acceptVolunteerTaskResult(taskId: String): ApiResult<Unit> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            val found = _volunteerTasks.value.find { it.taskId == taskId }
                ?: return ApiResult.HttpError(404, "Task not found.")
            if (found.status != "AVAILABLE") {
                return ApiResult.HttpError(409, "Task already assigned.")
            }
            _volunteerTasks.value = _volunteerTasks.value.map {
                if (it.taskId == taskId) it.copy(status = "PICKUP_SCHEDULED", volunteerUserId = session.userId) else it
            }
            return ApiResult.Success(Unit)
        }
        val res = RetrofitClient.execute { it.acceptVolunteerTask(taskId) }
        return when (res) {
            is ApiResult.Success -> {
                _isBackendOnline.value = true
                listVolunteerTasksResult()
                ApiResult.Success(Unit)
            }
            is ApiResult.HttpError -> res
            is ApiResult.NetworkError -> {
                _isBackendOnline.value = false
                res
            }
        }
    }

    suspend fun updateVolunteerTaskStatusResult(
        taskId: String,
        targetStatus: String,
        notes: String? = null
    ): ApiResult<Unit> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            _volunteerTasks.value = _volunteerTasks.value.map { t ->
                if (t.taskId == taskId) {
                    t.copy(
                        status = targetStatus,
                        collectedQuantity = if (targetStatus in listOf("COLLECTED", "IN_TRANSIT", "DELIVERED", "DISTRIBUTED")) t.claimedQuantity else t.collectedQuantity,
                        deliveredQuantity = if (targetStatus in listOf("DELIVERED", "DISTRIBUTED")) t.claimedQuantity else t.deliveredQuantity
                    )
                } else t
            }
            return ApiResult.Success(Unit)
        }
        val payload = buildMap<String, Any> {
            put("status", targetStatus)
            if (!notes.isNullOrBlank()) put("notes", notes)
        }
        val res = RetrofitClient.execute { it.updateVolunteerTaskStatus(taskId, payload) }
        return when (res) {
            is ApiResult.Success -> {
                _isBackendOnline.value = true
                listVolunteerTasksResult()
                ApiResult.Success(Unit)
            }
            is ApiResult.HttpError -> res
            is ApiResult.NetworkError -> {
                _isBackendOnline.value = false
                res
            }
        }
    }

    suspend fun listRecipientGroupsResult(): ApiResult<List<RecipientGroupDto>> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) return ApiResult.Success(_recipientGroups.value)
        val res = RetrofitClient.execute { it.listRecipientGroups() }
        if (res is ApiResult.Success) {
            _isBackendOnline.value = true
            _recipientGroups.value = res.data
        } else if (res is ApiResult.NetworkError) _isBackendOnline.value = false
        return res
    }

    suspend fun createRecipientGroupResult(
        name: String,
        areaLabel: String,
        communityType: String,
        headcount: Int,
        dietaryNotes: String?,
        lat: Double,
        lon: Double
    ): ApiResult<RecipientGroupDto> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            val g = RecipientGroupDto(
                id = "grp-${UUID.randomUUID().toString().take(6)}",
                name = name,
                areaLabel = areaLabel,
                communityType = communityType,
                approximateHeadcount = headcount,
                dietaryNotes = dietaryNotes,
                latitude = lat,
                longitude = lon,
                createdAt = currentTimeIso()
            )
            _recipientGroups.value = listOf(g) + _recipientGroups.value
            return ApiResult.Success(g)
        }
        val payload = buildMap<String, Any> {
            put("name", name.trim())
            put("area_label", areaLabel.trim())
            put("community_type", communityType)
            put("approximate_headcount", headcount)
            if (!dietaryNotes.isNullOrBlank()) put("dietary_notes", dietaryNotes.trim())
            put("latitude", lat)
            put("longitude", lon)
        }
        val res = RetrofitClient.execute { it.createRecipientGroup(payload) }
        if (res is ApiResult.Success) {
            _isBackendOnline.value = true
            _recipientGroups.value = listOf(res.data) + _recipientGroups.value
        } else if (res is ApiResult.NetworkError) _isBackendOnline.value = false
        return res
    }

    suspend fun createDistributionBatchResult(
        allocationId: String,
        recipientGroupId: String,
        quantity: Double,
        portions: Int,
        notes: String?
    ): ApiResult<DistributionBatchDto> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            val grp = _recipientGroups.value.find { it.id == recipientGroupId }
            val batch = DistributionBatchDto(
                id = "batch-${UUID.randomUUID().toString().take(8)}",
                allocationId = allocationId,
                recipientGroupId = recipientGroupId,
                recipientGroupName = grp?.name ?: "Community Group",
                recipientGroupArea = grp?.areaLabel ?: "Kochi",
                quantityDistributed = quantity,
                estimatedPortions = portions,
                status = "DISTRIBUTED",
                notes = notes,
                createdAt = currentTimeIso()
            )
            _distributionBatches.value = listOf(batch) + _distributionBatches.value
            return ApiResult.Success(batch)
        }
        val payload = buildMap<String, Any> {
            put("allocation_id", allocationId)
            put("recipient_group_id", recipientGroupId)
            put("quantity_distributed", quantity)
            put("estimated_portions", portions)
            if (!notes.isNullOrBlank()) put("notes", notes.trim())
        }
        val res = RetrofitClient.execute { it.createDistributionBatch(payload) }
        if (res is ApiResult.Success) {
            _isBackendOnline.value = true
            _distributionBatches.value = listOf(res.data) + _distributionBatches.value
        } else if (res is ApiResult.NetworkError) _isBackendOnline.value = false
        return res
    }

    suspend fun listMyDistributionBatchesResult(): ApiResult<List<DistributionBatchDto>> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) return ApiResult.Success(_distributionBatches.value)
        val res = RetrofitClient.execute { it.listMyDistributionBatches() }
        if (res is ApiResult.Success) {
            _isBackendOnline.value = true
            _distributionBatches.value = res.data
        } else if (res is ApiResult.NetworkError) _isBackendOnline.value = false
        return res
    }

    suspend fun confirmDistributionBatchResult(batchId: String): ApiResult<DistributionBatchDto> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            var updated: DistributionBatchDto? = null
            _distributionBatches.value = _distributionBatches.value.map {
                if (it.id == batchId) it.copy(status = "CONFIRMED", confirmedAt = currentTimeIso()).also { b -> updated = b }
                else it
            }
            return updated?.let { ApiResult.Success(it) } ?: ApiResult.HttpError(404, "Batch not found")
        }
        val res = RetrofitClient.execute { it.confirmDistributionBatch(batchId) }
        if (res is ApiResult.Success) {
            _isBackendOnline.value = true
            _distributionBatches.value = _distributionBatches.value.map { if (it.id == batchId) res.data else it }
        } else if (res is ApiResult.NetworkError) _isBackendOnline.value = false
        return res
    }

    // Admin Result methods
    suspend fun getAdminVerificationQueueResult(): ApiResult<List<Map<String, Any>>> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) return ApiResult.Success(_verificationQueue.value)
        val res = RetrofitClient.execute { it.listVerificationQueue() }
        if (res is ApiResult.Success) {
            _isBackendOnline.value = true
            _verificationQueue.value = res.data
        } else if (res is ApiResult.NetworkError) _isBackendOnline.value = false
        return res
    }

    suspend fun reviewOrganizationVerificationResult(
        verifId: String,
        approved: Boolean,
        notes: String
    ): ApiResult<Unit> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            _verificationQueue.value = _verificationQueue.value.filter { (it["verification_id"] ?: "") != verifId }
            logAudit(if (approved) "ORGANIZATION_APPROVED" else "ORGANIZATION_REJECTED", "Reviewed $verifId: $notes")
            return ApiResult.Success(Unit)
        }
        val res = RetrofitClient.execute {
            it.reviewVerification(verifId, mapOf("approved" to approved, "reviewer_notes" to notes))
        }
        return when (res) {
            is ApiResult.Success -> {
                _isBackendOnline.value = true
                _verificationQueue.value = _verificationQueue.value.filter { (it["verification_id"] ?: "") != verifId }
                ApiResult.Success(Unit)
            }
            is ApiResult.HttpError -> res
            is ApiResult.NetworkError -> {
                _isBackendOnline.value = false
                res
            }
        }
    }

    suspend fun getAdminVolunteerQueueResult(): ApiResult<List<Map<String, Any>>> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) return ApiResult.Success(_volunteerQueue.value)
        val res = RetrofitClient.execute { it.listVolunteerVerificationQueue() }
        if (res is ApiResult.Success) {
            _isBackendOnline.value = true
            _volunteerQueue.value = res.data
        } else if (res is ApiResult.NetworkError) _isBackendOnline.value = false
        return res
    }

    suspend fun reviewVolunteerVerificationResult(
        profileId: String,
        approved: Boolean,
        notes: String
    ): ApiResult<Unit> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            _volunteerQueue.value = _volunteerQueue.value.filter { (it["profile_id"] ?: "") != profileId }
            return ApiResult.Success(Unit)
        }
        val res = RetrofitClient.execute {
            it.reviewVolunteerVerification(profileId, mapOf("approved" to approved, "reviewer_notes" to notes))
        }
        return when (res) {
            is ApiResult.Success -> {
                _isBackendOnline.value = true
                _volunteerQueue.value = _volunteerQueue.value.filter { (it["profile_id"] ?: "") != profileId }
                ApiResult.Success(Unit)
            }
            is ApiResult.HttpError -> res
            is ApiResult.NetworkError -> {
                _isBackendOnline.value = false
                res
            }
        }
    }

    suspend fun getAdminChannelSummaryResult(): ApiResult<ChannelSummaryDto> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) return ApiResult.Success(_channelSummary.value)
        val res = RetrofitClient.execute { it.getAdminChannelSummary() }
        if (res is ApiResult.Success) {
            _isBackendOnline.value = true
            _channelSummary.value = res.data
        } else if (res is ApiResult.NetworkError) _isBackendOnline.value = false
        return res
    }

    suspend fun listSafetyFlagsResult(): ApiResult<List<Map<String, Any>>> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) return ApiResult.Success(_safetyFlags.value)
        val res = RetrofitClient.execute { it.listSafetyFlags() }
        if (res is ApiResult.Success) {
            _isBackendOnline.value = true
            _safetyFlags.value = res.data
        } else if (res is ApiResult.NetworkError) _isBackendOnline.value = false
        return res
    }

    suspend fun resolveSafetyFlagResult(flagId: String, notes: String): ApiResult<Unit> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            resolveSafetyFlag(flagId, notes)
            return ApiResult.Success(Unit)
        }
        val res = RetrofitClient.execute { it.resolveSafetyFlag(flagId, notes) }
        return when (res) {
            is ApiResult.Success -> {
                _isBackendOnline.value = true
                _safetyFlags.value = _safetyFlags.value.filter { (it["id"] ?: it["flag_id"] ?: "") != flagId }
                ApiResult.Success(Unit)
            }
            is ApiResult.HttpError -> res
            is ApiResult.NetworkError -> {
                _isBackendOnline.value = false
                res
            }
        }
    }

    suspend fun listAuditLogsResult(): ApiResult<List<Map<String, Any>>> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) return ApiResult.Success(_auditLogs.value)
        val res = RetrofitClient.execute { it.listAuditLogs() }
        if (res is ApiResult.Success) {
            _isBackendOnline.value = true
            _auditLogs.value = res.data
        } else if (res is ApiResult.NetworkError) _isBackendOnline.value = false
        return res
    }

    suspend fun listNotificationsResult(): ApiResult<List<NotificationItemDto>> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) return ApiResult.Success(_notifications.value)
        val res = RetrofitClient.execute { it.listNotifications() }
        if (res is ApiResult.Success) {
            _isBackendOnline.value = true
            _notifications.value = res.data
        } else if (res is ApiResult.NetworkError) _isBackendOnline.value = false
        return res
    }

    suspend fun markNotificationReadResult(notificationId: String): ApiResult<NotificationItemDto> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            var found: NotificationItemDto? = null
            _notifications.value = _notifications.value.map {
                if (it.id == notificationId) it.copy(isRead = true).also { n -> found = n } else it
            }
            return found?.let { ApiResult.Success(it) } ?: ApiResult.HttpError(404, "Notification not found")
        }
        val res = RetrofitClient.execute { it.markNotificationRead(notificationId) }
        if (res is ApiResult.Success) {
            _isBackendOnline.value = true
            _notifications.value = _notifications.value.map { if (it.id == notificationId) res.data else it }
        } else if (res is ApiResult.NetworkError) _isBackendOnline.value = false
        return res
    }

    suspend fun markAllNotificationsReadResult(): ApiResult<Unit> {
        val session = RetrofitClient.sessionManager.currentSession
        if (session?.isDemoOffline == true) {
            _notifications.value = _notifications.value.map { it.copy(isRead = true) }
            return ApiResult.Success(Unit)
        }
        val res = RetrofitClient.execute { it.markAllNotificationsRead() }
        return when (res) {
            is ApiResult.Success -> {
                _isBackendOnline.value = true
                _notifications.value = _notifications.value.map { it.copy(isRead = true) }
                ApiResult.Success(Unit)
            }
            is ApiResult.HttpError -> res
            is ApiResult.NetworkError -> {
                _isBackendOnline.value = false
                res
            }
        }
    }
}
