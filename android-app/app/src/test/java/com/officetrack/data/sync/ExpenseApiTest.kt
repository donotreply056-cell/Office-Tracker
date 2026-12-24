package com.officetrack.data.sync

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.time.LocalDate

class ExpenseApiTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun getMyExpensesReadsApprovalStateAndRejectionReason() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        [{
                          "id": "expense-1",
                          "spent_on": "2026-12-22",
                          "category_id": "category-1",
                          "amount": 123.40,
                          "currency": "INR",
                          "description": "Parking",
                          "payment_mode": "UPI",
                          "attachment_id": null,
                          "submitted": false,
                          "approval_status": "REJECTED",
                          "rejection_comment": "Receipt is unreadable"
                        }]
                        """.trimIndent(),
                    ),
            )
            val expenses = api(server).getMyExpenses()
            val request = server.takeRequest()

            assertEquals("GET", request.method)
            assertEquals("/api/v1/expenses/my-expenses?limit=500", request.path)
            assertEquals("2026-12-22", expenses.single().spentOn)
            assertEquals(12340L, expenses.single().amount.content.toBigDecimal()
                .movePointRight(2).longValueExact())
            assertEquals("REJECTED", expenses.single().approvalStatus)
            assertEquals("Receipt is unreadable", expenses.single().rejectionComment)
        }
    }

    @Test
    fun expenseCreateUsesBackendFieldNamesAndDeleteIsIdempotent() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setResponseCode(201)
                    .setBody("""{"id":"expense-1","submitted":false}"""),
            )
            server.enqueue(MockResponse().setResponseCode(204))
            val api = api(server)

            val created = api.createExpense(
                ExpenseUploadRequest(
                    id = "expense-1",
                    spentOn = LocalDate.of(2026, 12, 22).toString(),
                    categoryId = "category-1",
                    amount = "123.40",
                    currency = "INR",
                    description = "Parking",
                    paymentMode = "UPI",
                    attachmentId = "receipt-1",
                ),
            )
            val createRequest = server.takeRequest()
            val body = json.parseToJsonElement(createRequest.body.readUtf8()).jsonObject

            assertEquals("POST", createRequest.method)
            assertEquals("/api/v1/expenses", createRequest.path)
            assertEquals("2026-12-22", body["spent_on"]?.jsonPrimitive?.content)
            assertEquals("123.40", body["amount"]?.jsonPrimitive?.content)
            assertEquals("receipt-1", body["attachment_id"]?.jsonPrimitive?.content)
            assertEquals("expense-1", created.id)
            assertFalse(created.submitted)

            val deleted = api.deleteExpense("expense-1")
            val deleteRequest = server.takeRequest()
            assertEquals("DELETE", deleteRequest.method)
            assertEquals("/api/v1/expenses/expense-1", deleteRequest.path)
            assertTrue(deleted.isSuccessful)
        }
    }

    private fun api(server: MockWebServer): ExpenseApi {
        server.start()
        return Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .addConverterFactory(
                json.asConverterFactory("application/json".toMediaType()),
            )
            .build()
            .create(ExpenseApi::class.java)
    }
}
