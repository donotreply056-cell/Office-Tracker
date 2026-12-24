package com.officetrack.domain.repository

import com.officetrack.domain.model.GpsPointData
import com.officetrack.domain.model.GpsQualityStatus
import com.officetrack.domain.model.LocationFix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsLocationValidatorTest {
    private val validator = GpsLocationValidator()

    @Test
    fun acceptsFirstPoint() {
        val result = validator.validate(
            fix = fix(
                latitude = 12.9716,
                longitude = 77.5946,
            ),
            previous = null,
        )

        assertTrue(result.isAccepted)
        assertEquals(GpsQualityStatus.ACCEPTED, result.qualityStatus)
    }

    @Test
    fun rejectsPoorAccuracy() {
        val result = validator.validate(
            fix = fix(accuracy = 21f),
            previous = null,
        )

        assertFalse(result.isAccepted)
        assertEquals(
            GpsQualityStatus.EXCLUDED_POOR_ACCURACY,
            result.qualityStatus,
        )
    }

    @Test
    fun rejectsStationaryDrift() {
        val result = validator.validate(
            fix = fix(
                latitude = 12.9716,
                longitude = 77.5946,
                timestamp = 1_700_000_030_000L,
            ),
            previous = point(
                latitude = 12.9716,
                longitude = 77.5946,
            ),
        )

        assertFalse(result.isAccepted)
        assertEquals(
            GpsQualityStatus.EXCLUDED_MINIMUM_DISPLACEMENT,
            result.qualityStatus,
        )
    }

    @Test
    fun rejectsGpsGap() {
        val result = validator.validate(
            fix = fix(
                latitude = 12.9800,
                longitude = 77.6000,
                timestamp = 1_700_000_400_000L,
            ),
            previous = point(),
        )

        assertFalse(result.isAccepted)
        assertEquals(
            GpsQualityStatus.EXCLUDED_GPS_GAP,
            result.qualityStatus,
        )
    }

    @Test
    fun acceptsMovementAboveMinimumDisplacement() {
        val result = validator.validate(
            fix = fix(
                latitude = 12.9800,
                longitude = 77.6000,
                timestamp = 1_700_000_030_000L,
            ),
            previous = point(),
        )

        assertTrue(result.isAccepted)
        assertTrue((result.distanceFromPreviousMeters ?: 0.0) > 50.0)
    }

    @Test
    fun rejectsImpossibleSpeed() {
        val result = validator.validate(
            fix = fix(
                latitude = 12.9800,
                longitude = 77.6000,
                timestamp = 1_700_000_001_000L,
            ),
            previous = point(),
        )

        assertFalse(result.isAccepted)
        assertEquals(
            GpsQualityStatus.EXCLUDED_IMPOSSIBLE_SPEED,
            result.qualityStatus,
        )
    }

    @Test
    fun haversineCalculatesKnownDistance() {
        val distance = validator.haversineMeters(
            latitude1 = 0.0,
            longitude1 = 0.0,
            latitude2 = 0.0,
            longitude2 = 1.0,
        )

        assertTrue(distance in 111_000.0..112_000.0)
    }

    private fun fix(
        latitude: Double = 12.9716,
        longitude: Double = 77.5946,
        timestamp: Long = 1_700_000_000_000L,
        accuracy: Float = 8f,
    ): LocationFix =
        LocationFix(
            latitude = latitude,
            longitude = longitude,
            accuracyMeters = accuracy,
            timestamp = timestamp,
        )

    private fun point(
        latitude: Double = 12.9716,
        longitude: Double = 77.5946,
        timestamp: Long = 1_700_000_000_000L,
    ): GpsPointData =
        GpsPointData(
            id = "point-1",
            sessionId = "session-1",
            sequenceNumber = 1L,
            timestamp = timestamp,
            latitude = latitude,
            longitude = longitude,
            accuracyMeters = 8f,
            speedMetersPerSecond = null,
            altitudeMeters = null,
            qualityStatus = GpsQualityStatus.ACCEPTED,
            excludedReason = null,
            distanceFromPreviousMeters = null,
            isAccepted = true,
        )
}
