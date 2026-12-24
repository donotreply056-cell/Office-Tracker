package com.officetrack.data.sync

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class SyncApiTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun attendanceUploadUsesBackendFieldNamesAndAcknowledgement() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setResponseCode(202)
                    .setBody(
                        """{"id":"event-1","status":"acknowledged","received_at":"2026-12-22T00:00:00Z"}""",
                    ),
            )
            val api = api(server)

            val response = api.uploadAttendance(
                AttendanceUploadRequest(
                    id = "event-1",
                    eventType = "SIGN_IN",
                    deviceTimestamp = "2026-12-22T00:00:00Z",
                    timezone = "Asia/Kolkata",
                    latitude = 12.9,
                    longitude = 77.5,
                    accuracyMeters = 8f,
                    deviceId = "device-1",
                    attachmentId = "attachment-1",
                ),
            )

            val request = server.takeRequest()
            val body = json.parseToJsonElement(request.body.readUtf8()).jsonObject
            assertEquals("/api/v1/attendance/events", request.path)
            assertEquals("event-1", body["id"]?.jsonPrimitive?.content)
            assertEquals("SIGN_IN", body["event_type"]?.jsonPrimitive?.content)
            assertEquals("device-1", body["device_id"]?.jsonPrimitive?.content)
            assertEquals("attachment-1", body["attachment_id"]?.jsonPrimitive?.content)
            assertEquals("acknowledged", response.status)
        }
    }

    @Test
    fun gpsUploadUsesBoundedBatchContractAndReadsPerPointAcknowledgements() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """{"results":[{"id":"point-1","status":"accepted"},{"id":"point-2","status":"rejected","excluded_reason":"sequence_conflict"}]}""",
                    ),
            )
            val api = api(server)

            val response = api.uploadGpsBatch(
                "session-1",
                GpsBatchUploadRequest(
                    listOf(
                        GpsLocationUploadRequest(
                            "point-1", 1, "2026-12-22T00:00:00Z", 12.9, 77.5, 8f, null, null,
                        ),
                        GpsLocationUploadRequest(
                            "point-2", 2, "2026-12-22T00:01:00Z", 12.91, 77.5, 9f, 2f, 910.0,
                        ),
                    ),
                ),
            )

            val request = server.takeRequest()
            val body = json.parseToJsonElement(request.body.readUtf8()).jsonObject
            assertEquals(
                "/api/v1/tracking/sessions/session-1/locations/batch",
                request.path,
            )
            assertEquals(2, body["locations"]?.jsonArray?.size)
            assertEquals("point-1", response.results.first().id)
            assertEquals("accepted", response.results.first().status)
            assertEquals("sequence_conflict", response.results.last().excludedReason)
        }
    }

    @Test
    fun attachmentContentIsSentAsRawBytesWithItsDeclaredMediaType() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(204))
            val api = api(server)
            val bytes = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte(), 0x01)

            val response = api.uploadAttachment(
                "attachment-1",
                "image/jpeg",
                bytes.toRequestBody("image/jpeg".toMediaType()),
            )

            val request = server.takeRequest()
            assertEquals("/api/v1/attachments/attachment-1/content", request.path)
            assertEquals("image/jpeg", request.getHeader("Content-Type"))
            assertTrue(response.isSuccessful)
            assertEquals(bytes.toList(), request.body.readByteArray().toList())
        }
    }

    @Test
    fun attachmentDeletionUsesTheOwnedAttachmentEndpoint() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(204))
            val api = api(server)

            val response = api.deleteAttachment("receipt-1")

            val request = server.takeRequest()
            assertEquals("DELETE", request.method)
            assertEquals("/api/v1/attachments/receipt-1", request.path)
            assertTrue(response.isSuccessful)
        }
    }

    @Test
    fun trackingSessionClosesOnlyThroughExplicitFinalizationRequest() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """{"id":"session-1","status":"closed","validated_distance_km":"2.100"}""",
                    ),
            )
            val api = api(server)

            val response = api.closeTrackingSession(
                "session-1",
                TrackingSessionCloseRequest("2026-12-22T17:00:00Z"),
            )

            val request = server.takeRequest()
            val body = json.parseToJsonElement(request.body.readUtf8()).jsonObject
            assertEquals("POST", request.method)
            assertEquals("/api/v1/tracking/sessions/session-1/close", request.path)
            assertEquals(
                "2026-12-22T17:00:00Z",
                body["ended_at"]?.jsonPrimitive?.content,
            )
            assertEquals("closed", response.status)
        }
    }

    private fun api(server: MockWebServer): SyncApi {
        server.start()
        return Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .addConverterFactory(
                json.asConverterFactory("application/json".toMediaType()),
            )
            .build()
            .create(SyncApi::class.java)
    }
}
