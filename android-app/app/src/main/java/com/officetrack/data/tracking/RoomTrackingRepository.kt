package com.officetrack.data.tracking

import androidx.room.withTransaction
import com.officetrack.data.database.OfficeTrackDatabase
import com.officetrack.data.database.entities.GpsLocationEntity
import com.officetrack.data.database.entities.SyncMetadata
import com.officetrack.data.database.entities.SyncQueueItemEntity
import com.officetrack.data.database.entities.TrackingSessionEntity
import com.officetrack.data.repository.RoomOfficeTrackRepository
import com.officetrack.domain.model.GpsPointData
import com.officetrack.domain.model.GpsQualityStatus
import com.officetrack.domain.model.LocationFix
import com.officetrack.domain.model.SyncStatus
import com.officetrack.domain.model.TrackingSessionData
import com.officetrack.domain.model.TrackingSessionStatus
import com.officetrack.domain.repository.GpsLocationValidator
import com.officetrack.domain.repository.TrackingRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

class RoomTrackingRepository(
    private val database: OfficeTrackDatabase,
    private val nowProvider: () -> Long = System::currentTimeMillis,
    private val validator: GpsLocationValidator = GpsLocationValidator(),
    private val onQueueChanged: () -> Unit = {},
) : TrackingRepository {
    private val officeTrackRepository = RoomOfficeTrackRepository(
        database = database,
        nowProvider = nowProvider,
        onQueueChanged = onQueueChanged,
    )

    override suspend fun startSession(
        employeeId: String,
        deviceId: String,
    ): TrackingSessionData {
        val now = nowProvider()
        val session = TrackingSessionEntity(
            id = UUID.randomUUID().toString(),
            employeeId = employeeId,
            deviceId = deviceId,
            startedAt = now,
            endedAt = null,
            status = TrackingSessionStatus.ACTIVE.name,
            syncMetadata = SyncMetadata(
                createdAt = now,
                updatedAt = now,
                syncStatus = SyncStatus.PENDING,
            ),
        )
        officeTrackRepository.saveTrackingSession(session)
        return session.toData(pointCount = 0, distanceMeters = 0.0)
    }

    override suspend fun closeSession(sessionId: String) {
        val session = database.trackingSessionDao().getById(sessionId)
            ?: throw IllegalStateException("Tracking session not found")
        val now = nowProvider()
        database.withTransaction {
            val endedAt = session.endedAt ?: now
            database.trackingSessionDao().upsert(
                session.copy(
                    endedAt = endedAt,
                    status = TrackingSessionStatus.CLOSED.name,
                    syncMetadata = session.syncMetadata.copy(updatedAt = now),
                ),
            )
            val existing = database.syncQueueItemDao().getByEntity(
                entityId = sessionId,
                entityType = ENTITY_TRACKING_SESSION_CLOSE,
                operation = OPERATION_CLOSE,
            )
            if (existing?.status != SyncStatus.SYNCED.name) {
                database.syncQueueItemDao().upsert(
                    SyncQueueItemEntity(
                        id = existing?.id ?: UUID.randomUUID().toString(),
                        entityId = sessionId,
                        entityType = ENTITY_TRACKING_SESSION_CLOSE,
                        operation = OPERATION_CLOSE,
                        priority = -20,
                        retryCount = 0,
                        nextRetryAt = null,
                        status = "PENDING",
                        lastError = null,
                        createdAt = existing?.createdAt ?: now,
                        updatedAt = now,
                    ),
                )
            }
        }
        onQueueChanged()
    }

    override suspend fun savePoint(
        sessionId: String,
        fix: LocationFix,
    ): GpsPointData {
        val previous = database.gpsLocationDao().getLastAccepted(sessionId)
        val validation = validator.validate(
            fix = fix,
            previous = previous?.toData(),
        )
        val sequence = database.gpsLocationDao().getNextSequence(sessionId)
        val now = nowProvider()
        val entity = GpsLocationEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            sequenceNumber = sequence,
            timestamp = fix.timestamp,
            latitude = fix.latitude,
            longitude = fix.longitude,
            accuracy = fix.accuracyMeters,
            speed = fix.speedMetersPerSecond,
            altitude = null,
            qualityStatus = validation.qualityStatus.name,
            excludedReason = validation.excludedReason,
            distanceFromPreviousMeters =
                validation.distanceFromPreviousMeters,
            isAccepted = validation.isAccepted,
            syncMetadata = SyncMetadata(
                createdAt = now,
                updatedAt = now,
                syncStatus = SyncStatus.PENDING,
            ),
        )
        officeTrackRepository.saveGpsLocation(entity)
        return entity.toData()
    }

    override suspend fun getActiveSession(
        employeeId: String,
    ): TrackingSessionData? {
        val session = database.trackingSessionDao()
            .getActiveByEmployee(employeeId) ?: return null
        return session.toData(
            pointCount = pointCountFor(session.id),
            distanceMeters = distanceFor(session.id),
        )
    }

    override suspend fun getSessions(
        employeeId: String,
    ): List<TrackingSessionData> =
        database.trackingSessionDao()
            .observeByEmployee(employeeId)
            .first()
            .map { session ->
                session.toData(
                    pointCount = pointCountFor(session.id),
                    distanceMeters = distanceFor(session.id),
                )
            }

    override suspend fun getPoints(
        sessionId: String,
    ): List<GpsPointData> =
        database.gpsLocationDao()
            .observeBySession(sessionId)
            .first()
            .map { it.toData() }

    override fun observeSessions(
        employeeId: String,
    ): Flow<List<TrackingSessionData>> =
        database.trackingSessionDao()
            .observeByEmployee(employeeId)
            .map { sessions ->
                sessions.map { session ->
                    session.toData(
                        pointCount = pointCountFor(session.id),
                        distanceMeters = distanceFor(session.id),
                    )
                }
            }

    override fun observePoints(
        sessionId: String,
    ): Flow<List<GpsPointData>> =
        database.gpsLocationDao()
            .observeBySession(sessionId)
            .map { points -> points.map { it.toData() } }

    private suspend fun pointCountFor(sessionId: String): Int =
        database.gpsLocationDao()
            .observeBySession(sessionId)
            .first()
            .size

    private suspend fun distanceFor(sessionId: String): Double =
        database.gpsLocationDao()
            .getAcceptedBySession(sessionId)
            .sumOf {
                it.distanceFromPreviousMeters ?: 0.0
            }

    private fun TrackingSessionEntity.toData(
        pointCount: Int,
        distanceMeters: Double,
    ): TrackingSessionData =
        TrackingSessionData(
            id = id,
            employeeId = employeeId,
            deviceId = deviceId,
            startedAt = startedAt,
            endedAt = endedAt,
            status = TrackingSessionStatus.valueOf(status),
            pointCount = pointCount,
            provisionalDistanceMeters = distanceMeters,
        )

    private fun GpsLocationEntity.toData(): GpsPointData =
        GpsPointData(
            id = id,
            sessionId = sessionId,
            sequenceNumber = sequenceNumber,
            timestamp = timestamp,
            latitude = latitude,
            longitude = longitude,
            accuracyMeters = accuracy,
            speedMetersPerSecond = speed,
            altitudeMeters = altitude,
            qualityStatus = GpsQualityStatus.valueOf(qualityStatus),
            excludedReason = excludedReason,
            distanceFromPreviousMeters = distanceFromPreviousMeters,
            isAccepted = isAccepted,
        )

    private companion object {
        const val ENTITY_TRACKING_SESSION_CLOSE = "TRACKING_SESSION_CLOSE"
        const val OPERATION_CLOSE = "CLOSE"
    }
}
