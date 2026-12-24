package com.officetrack.domain.repository

import com.officetrack.domain.model.GpsPointData
import com.officetrack.domain.model.GpsQualityStatus
import com.officetrack.domain.model.GpsValidationResult
import com.officetrack.domain.model.LocationFix
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class GpsLocationValidator(
    private val maximumAccuracyMeters: Float = 20f,
    private val minimumDisplacementMeters: Double = 50.0,
    private val maximumSpeedMetersPerSecond: Double = 50.0,
    private val gapThresholdMillis: Long = 5L * 60L * 1000L,
) {
    fun validate(
        fix: LocationFix,
        previous: GpsPointData?,
    ): GpsValidationResult {
        if (fix.timestamp <= 0L) {
            return excluded(
                status = GpsQualityStatus.EXCLUDED_INVALID_TIMESTAMP,
                reason = "Location timestamp is invalid",
            )
        }
        if (
            fix.latitude !in -90.0..90.0 ||
            fix.longitude !in -180.0..180.0
        ) {
            return excluded(
                status = GpsQualityStatus.EXCLUDED_INVALID_COORDINATES,
                reason = "Location coordinates are invalid",
            )
        }
        if (fix.accuracyMeters > maximumAccuracyMeters) {
            return excluded(
                status = GpsQualityStatus.EXCLUDED_POOR_ACCURACY,
                reason = "Location accuracy exceeds ${maximumAccuracyMeters.toInt()} metres",
            )
        }

        val previousPoint = previous ?: return accepted()
        val elapsedMillis = fix.timestamp - previousPoint.timestamp
        if (elapsedMillis <= 0L) {
            return excluded(
                status = GpsQualityStatus.EXCLUDED_INVALID_TIMESTAMP,
                reason = "Location timestamp is not newer than the previous point",
            )
        }
        if (elapsedMillis > gapThresholdMillis) {
            return excluded(
                status = GpsQualityStatus.EXCLUDED_GPS_GAP,
                reason = "Location gap exceeds five minutes",
            )
        }

        val distance = haversineMeters(
            previousPoint.latitude,
            previousPoint.longitude,
            fix.latitude,
            fix.longitude,
        )
        if (distance < minimumDisplacementMeters) {
            return excluded(
                status = GpsQualityStatus.EXCLUDED_MINIMUM_DISPLACEMENT,
                reason = "Location movement is below 50 metres",
                distance = distance,
            )
        }

        val speed = distance / (elapsedMillis / 1000.0)
        val reportedSpeed = fix.speedMetersPerSecond?.toDouble()
        if (
            speed > maximumSpeedMetersPerSecond ||
            (reportedSpeed != null && reportedSpeed > maximumSpeedMetersPerSecond)
        ) {
            return excluded(
                status = GpsQualityStatus.EXCLUDED_IMPOSSIBLE_SPEED,
                reason = "Location speed exceeds 50 metres per second",
                distance = distance,
            )
        }

        return GpsValidationResult(
            qualityStatus = GpsQualityStatus.ACCEPTED,
            excludedReason = null,
            distanceFromPreviousMeters = distance,
            isAccepted = true,
        )
    }

    fun haversineMeters(
        latitude1: Double,
        longitude1: Double,
        latitude2: Double,
        longitude2: Double,
    ): Double {
        val latitudeRadians1 = Math.toRadians(latitude1)
        val latitudeRadians2 = Math.toRadians(latitude2)
        val latitudeDelta = Math.toRadians(latitude2 - latitude1)
        val longitudeDelta = Math.toRadians(longitude2 - longitude1)
        val haversine = sin(latitudeDelta / 2.0) * sin(latitudeDelta / 2.0) +
            cos(latitudeRadians1) * cos(latitudeRadians2) *
            sin(longitudeDelta / 2.0) * sin(longitudeDelta / 2.0)
        val angularDistance = 2.0 * atan2(
            sqrt(haversine),
            sqrt(1.0 - haversine),
        )
        return EARTH_RADIUS_METERS * angularDistance
    }

    private fun accepted(): GpsValidationResult =
        GpsValidationResult(
            qualityStatus = GpsQualityStatus.ACCEPTED,
            excludedReason = null,
            distanceFromPreviousMeters = null,
            isAccepted = true,
        )

    private fun excluded(
        status: GpsQualityStatus,
        reason: String,
        distance: Double? = null,
    ): GpsValidationResult =
        GpsValidationResult(
            qualityStatus = status,
            excludedReason = reason,
            distanceFromPreviousMeters = distance,
            isAccepted = false,
        )

    companion object {
        private const val EARTH_RADIUS_METERS = 6_371_000.0
    }
}
