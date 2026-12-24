package com.officetrack.data.attendance

import com.officetrack.data.database.entities.AttachmentEntity
import com.officetrack.data.database.entities.AttendanceEventEntity
import com.officetrack.data.database.entities.SyncMetadata
import com.officetrack.data.repository.AttendanceStorage
import com.officetrack.domain.model.AttendanceData
import com.officetrack.domain.model.AttendanceEventType
import com.officetrack.domain.model.LocationFix
import com.officetrack.domain.model.SyncStatus
import com.officetrack.domain.repository.AttendanceRepository
import com.officetrack.domain.repository.AttendanceStateMachine
import com.officetrack.domain.repository.AttendanceStateException
import com.officetrack.domain.repository.Clock
import com.officetrack.domain.repository.PhotoStorage
import com.officetrack.domain.repository.SessionStore
import com.officetrack.domain.repository.TrackingController
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

class AttendanceRepositoryImpl(
    private val storage: AttendanceStorage,
    private val sessionStore: SessionStore,
    private val photoStorage: PhotoStorage,
    private val clock: Clock,
    private val trackingController: TrackingController,
) : AttendanceRepository {
    override suspend fun load(): AttendanceData {
        val profile = sessionStore.getProfile()
            ?: return AttendanceData(
                status = "Off duty",
                lastEvent = "No attendance event today",
            )
        val latest = storage.getLatestAttendanceEvent(profile.id)
            ?: return AttendanceData(
                status = "Off duty",
                lastEvent = "No attendance event today",
            )
        val eventType = AttendanceEventType.fromString(latest.eventType)
        val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(
            latest.deviceTimestamp,
        )
        return AttendanceData(
            status = if (eventType == AttendanceEventType.SIGN_IN) {
                "On duty"
            } else {
                "Off duty"
            },
            lastEvent = if (eventType == AttendanceEventType.SIGN_IN) {
                "Signed in at $time"
            } else {
                "Signed out at $time"
            },
        )
    }

    override suspend fun recordAttendance(
        eventType: AttendanceEventType,
        location: LocationFix,
        photoFile: File,
    ): Result<Unit> {
        return try {
            val profile = sessionStore.getProfile()
                ?: throw IllegalStateException("Employee profile is unavailable")
            val previous = storage.getLatestAttendanceEvent(profile.id)
                ?.let { AttendanceEventType.fromString(it.eventType) }
            AttendanceStateMachine.validate(previous, eventType)

            val now = clock.now()
            val attachmentId = UUID.randomUUID().toString()
            val eventId = UUID.randomUUID().toString()
            val attachment = AttachmentEntity(
                id = attachmentId,
                fileUri = photoFile.toURI().toString(),
                mimeType = "image/jpeg",
                checksum = photoStorage.checksum(photoFile),
                sizeBytes = photoFile.length(),
                syncMetadata = pendingMetadata(now),
            )
            val event = AttendanceEventEntity(
                id = eventId,
                employeeId = profile.id,
                deviceId = sessionStore.getDeviceId(),
                eventType = eventType.name,
                deviceTimestamp = now,
                timezone = TimeZone.getDefault().id,
                latitude = location.latitude,
                longitude = location.longitude,
                accuracy = location.accuracyMeters,
                photoAttachmentId = attachmentId,
                syncMetadata = pendingMetadata(now),
            )
            val transaction = storage.saveAttendanceTransaction(
                attachment,
                event,
            )
            if (eventType == AttendanceEventType.SIGN_IN) {
                val sessionId = transaction.trackingSessionId
                    ?: throw IllegalStateException(
                        "Sign-in did not create a tracking session",
                    )
                trackingController.start(
                    sessionId = sessionId,
                    employeeId = transaction.employeeId,
                    deviceId = transaction.deviceId,
                )
            } else {
                trackingController.stop()
            }
            Result.success(Unit)
        } catch (
            exception: AttendanceStateException,
        ) {
            Result.failure(exception)
        } catch (
            exception: IllegalStateException,
        ) {
            Result.failure(exception)
        } catch (
            exception: IOException,
        ) {
            Result.failure(exception)
        } catch (
            exception: SecurityException,
        ) {
            Result.failure(exception)
        }
    }

    private fun pendingMetadata(now: Long): SyncMetadata {
        return SyncMetadata(
            createdAt = now,
            updatedAt = now,
            syncStatus = SyncStatus.PENDING,
        )
    }
}
