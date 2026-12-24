package com.officetrack.domain.repository

import com.officetrack.domain.model.GpsPointData
import com.officetrack.domain.model.LocationFix
import com.officetrack.domain.model.TrackingSessionData
import kotlinx.coroutines.flow.Flow

interface TrackingRepository {
    suspend fun startSession(
        employeeId: String,
        deviceId: String,
    ): TrackingSessionData

    suspend fun closeSession(sessionId: String)

    suspend fun savePoint(
        sessionId: String,
        fix: LocationFix,
    ): GpsPointData

    suspend fun getActiveSession(
        employeeId: String,
    ): TrackingSessionData?

    suspend fun getSessions(
        employeeId: String,
    ): List<TrackingSessionData>

    suspend fun getPoints(
        sessionId: String,
    ): List<GpsPointData>

    fun observeSessions(
        employeeId: String,
    ): Flow<List<TrackingSessionData>>

    fun observePoints(
        sessionId: String,
    ): Flow<List<GpsPointData>>
}

interface TrackingController {
    suspend fun start(
        sessionId: String,
        employeeId: String,
        deviceId: String,
    )

    suspend fun stop()
}
