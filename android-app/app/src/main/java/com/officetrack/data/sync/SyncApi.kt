package com.officetrack.data.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

@Serializable
data class AttachmentUploadRequest(
    val id: String,
    val filename: String,
    @SerialName("content_type") val contentType: String,
    val purpose: String,
    @SerialName("size_bytes") val sizeBytes: Long,
    @SerialName("sha256") val sha256: String,
)

@Serializable
data class AttachmentUploadResponse(
    val id: String,
    val status: String,
)

@Serializable
data class AttendanceUploadRequest(
    val id: String,
    @SerialName("event_type") val eventType: String,
    @SerialName("device_timestamp") val deviceTimestamp: String,
    val timezone: String,
    val latitude: Double,
    val longitude: Double,
    @SerialName("accuracy_m") val accuracyMeters: Float,
    @SerialName("device_id") val deviceId: String,
    @SerialName("attachment_id") val attachmentId: String,
)

@Serializable
data class AttendanceUploadResponse(
    val id: String,
    val status: String,
)

@Serializable
data class TrackingSessionUploadRequest(
    val id: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("device_id") val deviceId: String,
)

@Serializable
data class TrackingSessionUploadResponse(
    val id: String,
    val status: String,
)

@Serializable
data class TrackingSessionCloseRequest(
    @SerialName("ended_at") val endedAt: String,
)

@Serializable
data class TrackingSessionCloseResponse(
    val id: String,
    val status: String,
)

@Serializable
data class GpsBatchUploadRequest(
    val locations: List<GpsLocationUploadRequest>,
)

@Serializable
data class GpsLocationUploadRequest(
    val id: String,
    @SerialName("sequence_number") val sequenceNumber: Long,
    @SerialName("recorded_at") val recordedAt: String,
    val latitude: Double,
    val longitude: Double,
    @SerialName("accuracy_m") val accuracyMeters: Float,
    @SerialName("speed_mps") val speedMetersPerSecond: Float?,
    @SerialName("altitude_m") val altitudeMeters: Double?,
)

@Serializable
data class GpsBatchUploadResponse(
    val results: List<GpsLocationUploadResult>,
)

@Serializable
data class GpsLocationUploadResult(
    val id: String,
    val status: String,
    @SerialName("excluded_reason") val excludedReason: String? = null,
)

interface SyncApi {
    @POST("attachments/initiate")
    suspend fun initiateAttachment(
        @Body request: AttachmentUploadRequest,
    ): AttachmentUploadResponse

    @PUT("attachments/{attachmentId}/content")
    suspend fun uploadAttachment(
        @Path("attachmentId") attachmentId: String,
        @Header("Content-Type") contentType: String,
        @Body content: RequestBody,
    ): Response<Unit>

    @DELETE("attachments/{attachmentId}")
    suspend fun deleteAttachment(
        @Path("attachmentId") attachmentId: String,
    ): Response<Unit>

    @POST("attendance/events")
    suspend fun uploadAttendance(
        @Body request: AttendanceUploadRequest,
    ): AttendanceUploadResponse

    @POST("tracking/sessions")
    suspend fun createTrackingSession(
        @Body request: TrackingSessionUploadRequest,
    ): TrackingSessionUploadResponse

    @POST("tracking/sessions/{sessionId}/close")
    suspend fun closeTrackingSession(
        @Path("sessionId") sessionId: String,
        @Body request: TrackingSessionCloseRequest,
    ): TrackingSessionCloseResponse

    @POST("tracking/sessions/{sessionId}/locations/batch")
    suspend fun uploadGpsBatch(
        @Path("sessionId") sessionId: String,
        @Body request: GpsBatchUploadRequest,
    ): GpsBatchUploadResponse
}

object SyncApiFactory {
    fun create(authenticatedRetrofit: Retrofit): SyncApi =
        authenticatedRetrofit.create(SyncApi::class.java)
}
