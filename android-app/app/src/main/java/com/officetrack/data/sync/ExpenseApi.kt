package com.officetrack.data.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

@Serializable
data class ExpenseCategoryResponse(
    val id: String,
    val name: String,
)

@Serializable
data class ExpenseUploadRequest(
    val id: String? = null,
    @SerialName("spent_on") val spentOn: String,
    @SerialName("category_id") val categoryId: String,
    val amount: String,
    val currency: String,
    val description: String,
    @SerialName("payment_mode") val paymentMode: String,
    @SerialName("attachment_id") val attachmentId: String? = null,
)

@Serializable
data class ExpenseUploadResponse(
    val id: String,
    val submitted: Boolean,
    @SerialName("approval_status") val approvalStatus: String = "PENDING",
    @SerialName("rejection_comment") val rejectionComment: String? = null,
)

@Serializable
data class ExpenseRecordResponse(
    val id: String,
    @SerialName("spent_on") val spentOn: String,
    @SerialName("category_id") val categoryId: String,
    val amount: JsonPrimitive,
    val currency: String,
    val description: String,
    @SerialName("payment_mode") val paymentMode: String,
    @SerialName("attachment_id") val attachmentId: String? = null,
    val submitted: Boolean,
    @SerialName("approval_status") val approvalStatus: String = "PENDING",
    @SerialName("rejection_comment") val rejectionComment: String? = null,
)

interface ExpenseApi {
    @GET("expenses/my-expenses")
    suspend fun getMyExpenses(
        @Query("limit") limit: Int = 500,
    ): List<ExpenseRecordResponse>

    @GET("expenses/categories")
    suspend fun getCategories(): List<ExpenseCategoryResponse>

    @POST("expenses")
    suspend fun createExpense(
        @Body request: ExpenseUploadRequest,
    ): ExpenseUploadResponse

    @PUT("expenses/{expenseId}")
    suspend fun updateExpense(
        @Path("expenseId") expenseId: String,
        @Body request: ExpenseUploadRequest,
    ): ExpenseUploadResponse

    @DELETE("expenses/{expenseId}")
    suspend fun deleteExpense(
        @Path("expenseId") expenseId: String,
    ): Response<Unit>
}

object ExpenseApiFactory {
    fun create(authenticatedRetrofit: Retrofit): ExpenseApi =
        authenticatedRetrofit.create(ExpenseApi::class.java)
}
