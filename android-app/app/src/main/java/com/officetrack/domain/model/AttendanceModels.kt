package com.officetrack.domain.model

enum class AttendanceEventType {
    SIGN_IN,
    SIGN_OUT,
    ;

    companion object {
        fun fromString(value: String): AttendanceEventType =
            valueOf(value)
    }
}

data class LocationFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val timestamp: Long,
    val speedMetersPerSecond: Float? = null,
)

data class AttendanceTransactionResult(
    val eventId: String,
    val employeeId: String,
    val deviceId: String,
    val trackingSessionId: String?,
)
