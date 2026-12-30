package org.foodbridge.app.core.network

import okhttp3.MultipartBody
import org.foodbridge.app.data.models.*
import retrofit2.Response
import retrofit2.http.*

interface FoodBridgeApiService {

    // Auth
    @POST("api/v1/auth/register")
    suspend fun register(@Body body: Map<String, Any>): Response<TokenResponseDto>

    @POST("api/v1/auth/login")
    suspend fun login(@Body body: Map<String, String>): Response<TokenResponseDto>

    @GET("api/v1/auth/me")
    suspend fun getProfile(): Response<UserProfileDto>

    // Organizations
    @POST("api/v1/organizations/")
    suspend fun registerOrganization(@Body body: @JvmSuppressWildcards Map<String, Any>): Response<OrganizationDto>

    @GET("api/v1/organizations/my")
    suspend fun getMyOrganization(): Response<OrganizationDto>

    // Private Individual Recipient profile (strictly self-scoped, NO public directory)
    @POST("api/v1/individual-recipients/profile")
    suspend fun registerIndividualRecipientProfile(
        @Body body: @JvmSuppressWildcards Map<String, Any>
    ): Response<IndividualRecipientProfileDto>

    @GET("api/v1/individual-recipients/profile/my")
    suspend fun getMyIndividualRecipientProfile(): Response<IndividualRecipientProfileDto>

    @GET("api/v1/individual-recipients/offers")
    suspend fun getIndividualOffers(): Response<List<RankedOfferDto>>

    @POST("api/v1/individual-recipients/donations/{id}/request")
    suspend fun requestDonationAsIndividual(
        @Path("id") id: String,
        @Body body: @JvmSuppressWildcards Map<String, Any>
    ): Response<ClaimDto>

    @POST("api/v1/organizations/verification")
    suspend fun submitVerification(@Body body: Map<String, String>): Response<Map<String, Any>>

    // Donations
    @Multipart
    @POST("api/v1/donations/upload-photo")
    suspend fun uploadDonationPhoto(
        @Part file: MultipartBody.Part
    ): Response<PhotoUploadResponseDto>

    @POST("api/v1/donations/ai-draft")
    suspend fun analyzePhotoDraft(@Body body: Map<String, String>): Response<AIDraftExtractionDto>

    @POST("api/v1/donations/draft")
    suspend fun createDonationDraft(@Body body: @JvmSuppressWildcards Map<String, Any>): Response<DonationDto>

    @POST("api/v1/donations/{id}/publish")
    suspend fun publishDonation(
        @Path("id") id: String,
        @Body body: @JvmSuppressWildcards Map<String, Boolean>
    ): Response<DonationDto>

    @PATCH("api/v1/donations/{id}")
    suspend fun updateDonation(
        @Path("id") id: String,
        @Body body: @JvmSuppressWildcards Map<String, Any>
    ): Response<DonationDto>

    @POST("api/v1/donations/{id}/cancel")
    suspend fun cancelDonation(
        @Path("id") id: String,
        @Body body: @JvmSuppressWildcards Map<String, String>
    ): Response<DonationDto>

    @POST("api/v1/donations/{id}/report")
    suspend fun reportDonationSafety(
        @Path("id") id: String,
        @Body body: @JvmSuppressWildcards Map<String, String>
    ): Response<SafetyFlagResponseDto>

    @GET("api/v1/donations/")
    suspend fun listDonations(@Query("state") state: String? = null): Response<List<DonationDto>>

    @GET("api/v1/donations/{id}")
    suspend fun getDonationDetail(@Path("id") id: String): Response<DonationDto>

    @GET("api/v1/donations/{id}/traceability")
    suspend fun getDonationTraceability(@Path("id") id: String): Response<DonationTraceabilityDto>

    @GET("api/v1/donations/{id}/allocations")
    suspend fun getDonationAllocations(@Path("id") id: String): Response<List<AllocationWithBatchesDto>>

    // Rescue Offers & Claims
    @GET("api/v1/rescue/offers")
    suspend fun getRankedOffers(): Response<List<RankedOfferDto>>

    @GET("api/v1/rescue/volunteer-offers")
    suspend fun getVolunteerOffers(): Response<List<VolunteerRankedOfferDto>>

    @POST("api/v1/claims/donations/{id}/claim")
    suspend fun claimDonation(
        @Path("id") id: String,
        @Body body: @JvmSuppressWildcards Map<String, Any>
    ): Response<ClaimDto>

    @GET("api/v1/claims/my")
    suspend fun listMyClaims(): Response<List<ClaimDto>>

    @POST("api/v1/claims/{id}/confirm")
    suspend fun confirmClaimRequest(@Path("id") id: String): Response<ClaimDto>

    @POST("api/v1/claims/{id}/verify-handover")
    suspend fun verifyHandover(
        @Path("id") id: String,
        @Body body: @JvmSuppressWildcards Map<String, Any>
    ): Response<ClaimDto>

    // Volunteer & Dual-Channel Distributions
    @POST("api/v1/volunteers/profile")
    suspend fun registerVolunteerProfile(
        @Body body: @JvmSuppressWildcards Map<String, Any>
    ): Response<VolunteerProfileDto>

    @GET("api/v1/volunteers/profile/my")
    suspend fun getMyVolunteerProfile(): Response<VolunteerProfileDto>

    @PATCH("api/v1/volunteers/profile/availability")
    suspend fun setVolunteerAvailability(@Query("is_available") isAvailable: Boolean): Response<VolunteerProfileDto>

    @GET("api/v1/volunteers/tasks")
    suspend fun listVolunteerTasks(): Response<List<VolunteerTaskDto>>

    @POST("api/v1/volunteers/tasks/{id}/accept")
    suspend fun acceptVolunteerTask(@Path("id") id: String): Response<Map<String, Any>>

    @POST("api/v1/volunteers/tasks/{id}/decline")
    suspend fun declineVolunteerTask(@Path("id") id: String): Response<Map<String, Any>>

    @POST("api/v1/volunteers/tasks/{id}/status")
    suspend fun updateVolunteerTaskStatus(
        @Path("id") id: String,
        @Body body: @JvmSuppressWildcards Map<String, Any>
    ): Response<Map<String, Any>>

    @POST("api/v1/volunteers/tasks/{id}/report-failed")
    suspend fun escalateFailedVolunteerTask(
        @Path("id") id: String,
        @Body body: @JvmSuppressWildcards Map<String, Any>
    ): Response<Map<String, Any>>

    @POST("api/v1/distributions/volunteer-claim/{donationId}")
    suspend fun createDirectVolunteerClaim(
        @Path("donationId") donationId: String,
        @Body body: @JvmSuppressWildcards Map<String, Any>
    ): Response<ClaimDto>

    @GET("api/v1/distributions/groups")
    suspend fun listRecipientGroups(): Response<List<RecipientGroupDto>>

    @POST("api/v1/distributions/groups")
    suspend fun createRecipientGroup(
        @Body body: @JvmSuppressWildcards Map<String, Any>
    ): Response<RecipientGroupDto>

    @POST("api/v1/distributions/batches")
    suspend fun createDistributionBatch(
        @Body body: @JvmSuppressWildcards Map<String, Any>
    ): Response<DistributionBatchDto>

    @GET("api/v1/distributions/batches/my")
    suspend fun listMyDistributionBatches(): Response<List<DistributionBatchDto>>

    @POST("api/v1/distributions/batches/{batchId}/confirm")
    suspend fun confirmDistributionBatch(@Path("batchId") batchId: String): Response<DistributionBatchDto>

    // Admin
    @GET("api/v1/admin/verifications/queue")
    suspend fun listVerificationQueue(): Response<List<Map<String, Any>>>

    @POST("api/v1/admin/verifications/{id}/review")
    suspend fun reviewVerification(
        @Path("id") id: String,
        @Body body: @JvmSuppressWildcards Map<String, Any>
    ): Response<Map<String, Any>>

    @GET("api/v1/admin/volunteers/queue")
    suspend fun listVolunteerVerificationQueue(@Query("status_filter") statusFilter: String? = null): Response<List<Map<String, Any>>>

    @POST("api/v1/admin/volunteers/{id}/review")
    suspend fun reviewVolunteerVerification(
        @Path("id") id: String,
        @Body body: @JvmSuppressWildcards Map<String, Any>
    ): Response<Map<String, Any>>

    @GET("api/v1/admin/safety-flags")
    suspend fun listSafetyFlags(): Response<List<Map<String, Any>>>

    @POST("api/v1/admin/safety-flags/{id}/resolve")
    suspend fun resolveSafetyFlag(
        @Path("id") id: String,
        @Query("resolution_notes") resolutionNotes: String
    ): Response<Map<String, Any>>

    @GET("api/v1/admin/channels/summary")
    suspend fun getAdminChannelSummary(): Response<ChannelSummaryDto>

    @GET("api/v1/admin/individual-recipients/queue")
    suspend fun listIndividualRecipientQueue(
        @Query("status_filter") statusFilter: String? = null
    ): Response<List<Map<String, Any>>>

    @POST("api/v1/admin/individual-recipients/{id}/review")
    suspend fun reviewIndividualRecipient(
        @Path("id") id: String,
        @Body body: @JvmSuppressWildcards Map<String, Any>
    ): Response<Map<String, Any>>

    @POST("api/v1/admin/donations/{id}/flag")
    suspend fun adminFlagDonation(
        @Path("id") id: String,
        @Body body: @JvmSuppressWildcards Map<String, Any>
    ): Response<Map<String, Any>>

    @POST("api/v1/admin/tasks/{id}/reassign")
    suspend fun adminReassignTask(
        @Path("id") id: String,
        @Body body: @JvmSuppressWildcards Map<String, Any>
    ): Response<Map<String, Any>>

    @GET("api/v1/admin/status-events")
    suspend fun listStatusEvents(): Response<List<StatusEventDto>>

    @GET("api/v1/admin/actions")
    suspend fun listAdminActions(): Response<List<Map<String, Any>>>

    @GET("api/v1/admin/audit-logs")
    suspend fun listAuditLogs(): Response<List<Map<String, Any>>>

    // Impact & Notifications
    @GET("api/v1/impact/metrics")
    suspend fun getImpactMetrics(): Response<ImpactMetricsDto>

    @GET("api/v1/notifications/")
    suspend fun listNotifications(): Response<List<NotificationItemDto>>

    @POST("api/v1/notifications/{id}/read")
    suspend fun markNotificationRead(@Path("id") id: String): Response<NotificationItemDto>

    @POST("api/v1/notifications/read-all")
    suspend fun markAllNotificationsRead(): Response<Map<String, Any>>
}
