package com.officetrack.data.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

@Serializable
data class ClaimItemUploadRequest(
    val description: String,
    val amount: String,
    val currency: String,
    val snapshot: Map<String, String> = emptyMap(),
    @SerialName("expense_id") val expenseId: String? = null,
    @SerialName("travel_summary_id") val travelSummaryId: String? = null,
)

@Serializable
data class ClaimCreateRequest(
    val id: String,
    @SerialName("claim_month") val claimMonth: Int,
    @SerialName("claim_year") val claimYear: Int,
    val items: List<ClaimItemUploadRequest>,
)

@Serializable
data class ClaimUpdateRequest(
    val items: List<ClaimItemUploadRequest>,
)

@Serializable
data class ClaimApiResponse(
    val id: String,
    @SerialName("claim_month") val claimMonth: Int,
    @SerialName("claim_year") val claimYear: Int,
    val status: String,
    @SerialName("total_amount") val totalAmount: String,
    val currency: String? = null,
    @SerialName("submitted_at") val submittedAt: String? = null,
    @SerialName("rejection_comment") val rejectionComment: String? = null,
)

@Serializable
data class ClaimItemApiResponse(
    val id: String,
    @SerialName("expense_id") val expenseId: String? = null,
    @SerialName("travel_summary_id") val travelSummaryId: String? = null,
    val description: String,
    val amount: String,
    val currency: String,
    val snapshot: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class TravelSummaryApiResponse(
    val id: String,
    @SerialName("travel_date") val travelDate: String,
    @SerialName("raw_distance_km") val rawDistanceKm: String,
    @SerialName("validated_distance_km") val validatedDistanceKm: String,
    @SerialName("approved_distance_km") val approvedDistanceKm: String? = null,
    @SerialName("approval_status") val approvalStatus: String,
    @SerialName("approved_by_id") val approvedById: String? = null,
    @SerialName("approved_at") val approvedAt: String? = null,
    @SerialName("rejection_comment") val rejectionComment: String? = null,
    @SerialName("rate_per_km") val ratePerKm: String? = null,
    val currency: String? = null,
    val amount: String? = null,
)

@Serializable
data class ClaimPaymentApiResponse(
    val id: String,
    val amount: String,
    val currency: String,
    @SerialName("paid_on") val paidOn: String,
    val reference: String,
)

interface ClaimsApi {
    @GET("travel/my-approved-summaries")
    suspend fun getApprovedTravelSummaries(): List<TravelSummaryApiResponse>

    @GET("claims/my-claims")
    suspend fun getMyClaims(): List<ClaimApiResponse>

    @GET("claims/{claimId}")
    suspend fun getClaim(
        @Path("claimId") claimId: String,
    ): ClaimApiResponse

    @GET("claims/{claimId}/items")
    suspend fun getClaimItems(
        @Path("claimId") claimId: String,
    ): List<ClaimItemApiResponse>

    @GET("claims/{claimId}/payments")
    suspend fun getClaimPayments(
        @Path("claimId") claimId: String,
    ): List<ClaimPaymentApiResponse>

    @POST("claims")
    suspend fun createClaim(
        @Body request: ClaimCreateRequest,
    ): ClaimApiResponse

    @PUT("claims/{claimId}")
    suspend fun updateClaim(
        @Path("claimId") claimId: String,
        @Body request: ClaimUpdateRequest,
    ): ClaimApiResponse

    @POST("claims/{claimId}/submit")
    suspend fun submitClaim(
        @Path("claimId") claimId: String,
    ): ClaimApiResponse
}

object ClaimsApiFactory {
    fun create(authenticatedRetrofit: Retrofit): ClaimsApi =
        authenticatedRetrofit.create(ClaimsApi::class.java)
}
