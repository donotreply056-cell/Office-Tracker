package com.officetrack.data.sync

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class ClaimsApiTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun loadsApprovedTravelAndCreatesClaimWithSourceReferences() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """[{"id":"travel-1","travel_date":"2026-12-22","raw_distance_km":"3.000","validated_distance_km":"2.500","approved_distance_km":"2.500","approval_status":"APPROVED","approved_by_id":"manager-1","approved_at":"2026-12-23T10:00:00Z","rejection_comment":null,"rate_per_km":"10.00","currency":"INR","amount":"25.00"}]""",
                    ),
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(201)
                    .setBody(
                        """{"id":"claim-1","claim_month":12,"claim_year":2026,"status":"DRAFT","total_amount":"0.00","currency":"INR","submitted_at":null,"rejection_comment":null}""",
                    ),
            )
            server.start()
            val api = Retrofit.Builder()
                .baseUrl(server.url("/api/v1/"))
                .addConverterFactory(
                    json.asConverterFactory("application/json".toMediaType()),
                )
                .build()
                .create(ClaimsApi::class.java)

            val summaries = api.getApprovedTravelSummaries()
            val created = api.createClaim(
                ClaimCreateRequest(
                    id = "claim-1",
                    claimMonth = 12,
                    claimYear = 2026,
                    items = listOf(
                        ClaimItemUploadRequest(
                            description = "Approved travel",
                            amount = "25.00",
                            currency = "INR",
                            travelSummaryId = "travel-1",
                        ),
                    ),
                ),
            )

            val summaryRequest = server.takeRequest()
            val claimRequest = server.takeRequest()
            val body = json.parseToJsonElement(claimRequest.body.readUtf8()).jsonObject
            val item = body["items"]!!.jsonArray.single().jsonObject
            assertEquals("/api/v1/travel/my-approved-summaries", summaryRequest.path)
            assertEquals("25.00", summaries.single().amount)
            assertEquals("POST", claimRequest.method)
            assertEquals("/api/v1/claims", claimRequest.path)
            assertEquals("12", body["claim_month"]?.jsonPrimitive?.content)
            assertEquals(
                "travel-1",
                item["travel_summary_id"]?.jsonPrimitive?.content,
            )
            assertEquals("claim-1", created.id)
        }
    }
}
