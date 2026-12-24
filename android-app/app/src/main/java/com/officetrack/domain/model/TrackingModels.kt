package com.officetrack.domain.model

enum class TrackingSessionStatus {
    ACTIVE,
    CLOSED,
}

enum class GpsQualityStatus {
    ACCEPTED,
    EXCLUDED_MINIMUM_DISPLACEMENT,
    EXCLUDED_POOR_ACCURACY,
    EXCLUDED_INVALID_COORDINATES,
    EXCLUDED_INVALID_TIMESTAMP,
    EXCLUDED_IMPOSSIBLE_SPEED,
    EXCLUDED_GPS_GAP,
}

data class TrackingSessionData(
    val id: String,
    val employeeId: String,
    val deviceId: String,
    val startedAt: Long,
    val endedAt: Long?,
    val status: TrackingSessionStatus,
    val pointCount: Int,
    val provisionalDistanceMeters: Double,
)

data class GpsPointData(
    val id: String,
    val sessionId: String,
    val sequenceNumber: Long,
    val timestamp: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val speedMetersPerSecond: Float?,
    val altitudeMeters: Double?,
    val qualityStatus: GpsQualityStatus,
    val excludedReason: String?,
    val distanceFromPreviousMeters: Double?,
    val isAccepted: Boolean,
)

data class GpsValidationResult(
    val qualityStatus: GpsQualityStatus,
    val excludedReason: String?,
    val distanceFromPreviousMeters: Double?,
    val isAccepted: Boolean,
)
