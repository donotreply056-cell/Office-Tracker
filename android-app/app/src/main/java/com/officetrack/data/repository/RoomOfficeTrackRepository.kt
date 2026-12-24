package com.officetrack.data.repository

import androidx.room.withTransaction
import com.officetrack.data.database.OfficeTrackDatabase
import com.officetrack.data.database.entities.AttachmentEntity
import com.officetrack.data.database.entities.AttendanceEventEntity
import com.officetrack.data.database.entities.ClaimItemEntity
import com.officetrack.data.database.entities.DailyTravelSummaryEntity
import com.officetrack.data.database.entities.DeviceEntity
import com.officetrack.data.database.entities.EmployeeEntity
import com.officetrack.data.database.entities.ExpenseCategoryEntity
import com.officetrack.data.database.entities.ExpenseEntity
import com.officetrack.data.database.entities.GpsLocationEntity
import com.officetrack.data.database.entities.MonthlyClaimEntity
import com.officetrack.data.database.entities.ReimbursementRateEntity
import com.officetrack.data.database.entities.SyncAttemptLogEntity
import com.officetrack.data.database.entities.SyncMetadata
import com.officetrack.data.database.entities.SyncQueueItemEntity
import com.officetrack.data.database.entities.TrackingSessionEntity
import com.officetrack.data.database.entities.VehicleEntity
import com.officetrack.domain.model.AttendanceEventType
import com.officetrack.domain.model.AttendanceTransactionResult
import com.officetrack.domain.model.SyncStatus
import com.officetrack.domain.model.TrackingSessionStatus
import com.officetrack.domain.repository.AttendanceStateMachine
import java.util.UUID

class RoomOfficeTrackRepository(
    private val database: OfficeTrackDatabase,
    private val nowProvider: () -> Long = System::currentTimeMillis,
    private val onQueueChanged: () -> Unit = {},
) : OfficeTrackRepository {
    override suspend fun saveEmployee(entity: EmployeeEntity): String =
        saveAndQueue(entity.id, "EMPLOYEE", "UPSERT") {
            database.employeeDao().upsert(entity)
        }

    override suspend fun saveDevice(entity: DeviceEntity): String =
        saveAndQueue(entity.id, "DEVICE", "UPSERT") {
            database.deviceDao().upsert(entity)
        }

    override suspend fun saveAttachment(entity: AttachmentEntity): String =
        saveAndQueue(entity.id, "ATTACHMENT", "UPSERT") {
            database.attachmentDao().upsert(entity)
        }

    override suspend fun saveAttendanceEvent(
        entity: AttendanceEventEntity,
    ): String =
        saveAndQueue(entity.id, "ATTENDANCE_EVENT", "UPSERT") {
            database.attendanceEventDao().upsert(entity)
        }

    override suspend fun getLatestAttendanceEvent(
        employeeId: String,
    ): AttendanceEventEntity? =
        database.attendanceEventDao().getLatestByEmployee(employeeId)

    override suspend fun saveAttendanceTransaction(
        attachment: AttachmentEntity,
        event: AttendanceEventEntity,
    ): AttendanceTransactionResult {
        val now = nowProvider()
        val result = database.withTransaction {
            val previous = database.attendanceEventDao()
                .getLatestByEmployee(event.employeeId)
                ?.let { AttendanceEventType.fromString(it.eventType) }
            AttendanceStateMachine.validate(
                previous = previous,
                requested = AttendanceEventType.fromString(event.eventType),
            )
            val activeSession = database.trackingSessionDao()
                .getActiveByEmployee(event.employeeId)
            val requestedEvent = AttendanceEventType.fromString(event.eventType)
            if (
                requestedEvent == AttendanceEventType.SIGN_IN &&
                activeSession != null
            ) {
                throw com.officetrack.domain.repository.AttendanceStateException(
                    "An active duty session already exists",
                )
            }
            if (
                requestedEvent == AttendanceEventType.SIGN_OUT &&
                activeSession == null
            ) {
                throw com.officetrack.domain.repository.AttendanceStateException(
                    "No active duty session exists",
                )
            }

            database.attachmentDao().upsert(attachment)
            database.attendanceEventDao().upsert(event)
            database.syncQueueItemDao().upsert(
                createQueueItem(
                    entityId = attachment.id,
                    entityType = "ATTACHMENT",
                    operation = "UPSERT",
                    now = now,
                ),
            )
            database.syncQueueItemDao().upsert(
                createQueueItem(
                    entityId = event.id,
                    entityType = "ATTENDANCE_EVENT",
                    operation = "UPSERT",
                    now = now,
                ),
            )
            var trackingSessionId: String? = null
            if (requestedEvent == AttendanceEventType.SIGN_IN) {
                trackingSessionId = UUID.randomUUID().toString()
                database.trackingSessionDao().upsert(
                    TrackingSessionEntity(
                        id = trackingSessionId,
                        employeeId = event.employeeId,
                        deviceId = event.deviceId,
                        startedAt = now,
                        endedAt = null,
                        status = TrackingSessionStatus.ACTIVE.name,
                        syncMetadata = SyncMetadata(
                            createdAt = now,
                            updatedAt = now,
                            syncStatus = SyncStatus.PENDING,
                        ),
                    ),
                )
                database.syncQueueItemDao().upsert(
                    createQueueItem(
                        entityId = trackingSessionId,
                        entityType = "TRACKING_SESSION",
                        operation = "UPSERT",
                        now = now,
                    ),
                )
            } else {
                val session = activeSession!!
                trackingSessionId = session.id
                database.trackingSessionDao().upsert(
                    session.copy(
                        endedAt = now,
                        status = TrackingSessionStatus.CLOSED.name,
                        syncMetadata = session.syncMetadata.copy(
                            updatedAt = now,
                            syncStatus = SyncStatus.PENDING,
                        ),
                    ),
                )
                database.syncQueueItemDao().upsert(
                    createQueueItem(
                        entityId = session.id,
                        entityType = "TRACKING_SESSION",
                        operation = "UPSERT",
                        now = now,
                    ),
                )
            }

            AttendanceTransactionResult(
                eventId = event.id,
                employeeId = event.employeeId,
                deviceId = event.deviceId,
                trackingSessionId = trackingSessionId,
            )
        }
        onQueueChanged()
        return result
    }

    override suspend fun saveTrackingSession(
        entity: TrackingSessionEntity,
    ): String =
        saveAndQueue(entity.id, "TRACKING_SESSION", "UPSERT") {
            database.trackingSessionDao().upsert(entity)
        }

    override suspend fun saveGpsLocation(entity: GpsLocationEntity): String =
        saveAndQueue(entity.id, "GPS_LOCATION", "UPSERT") {
            database.gpsLocationDao().upsert(entity)
        }

    override suspend fun saveDailyTravelSummary(
        entity: DailyTravelSummaryEntity,
    ): String =
        saveAndQueue(entity.id, "DAILY_TRAVEL_SUMMARY", "UPSERT") {
            database.dailyTravelSummaryDao().upsert(entity)
        }

    override suspend fun saveVehicle(entity: VehicleEntity): String =
        saveAndQueue(entity.id, "VEHICLE", "UPSERT") {
            database.vehicleDao().upsert(entity)
        }

    override suspend fun saveReimbursementRate(
        entity: ReimbursementRateEntity,
    ): String =
        saveAndQueue(entity.id, "REIMBURSEMENT_RATE", "UPSERT") {
            database.reimbursementRateDao().upsert(entity)
        }

    override suspend fun saveExpenseCategory(
        entity: ExpenseCategoryEntity,
    ): String =
        saveAndQueue(entity.id, "EXPENSE_CATEGORY", "UPSERT") {
            database.expenseCategoryDao().upsert(entity)
        }

    override suspend fun saveExpense(entity: ExpenseEntity): String =
        saveAndQueue(entity.id, "EXPENSE", "UPSERT") {
            database.expenseDao().upsert(entity)
        }

    override suspend fun saveMonthlyClaim(
        entity: MonthlyClaimEntity,
        items: List<ClaimItemEntity>,
    ): String {
        val now = nowProvider()
        database.withTransaction {
            database.monthlyClaimDao().upsert(entity)
            database.claimItemDao().insertAll(items)
            database.syncQueueItemDao().upsert(
                createQueueItem(
                    entityId = entity.id,
                    entityType = "MONTHLY_CLAIM",
                    operation = "UPSERT",
                    now = now,
                ),
            )
        }
        onQueueChanged()
        return entity.id
    }

    override suspend fun pendingQueueItems(
        limit: Int,
    ): List<SyncQueueItemEntity> =
        database.syncQueueItemDao().getPending(
            now = nowProvider(),
            limit = limit,
        )

    override suspend fun markQueueStatus(
        id: String,
        status: String,
        error: String?,
    ) {
        database.syncQueueItemDao().updateStatus(
            id = id,
            status = status,
            error = error,
            updatedAt = nowProvider(),
        )
    }

    override suspend fun recordSyncAttempt(entity: SyncAttemptLogEntity) {
        database.syncAttemptLogDao().insert(entity)
    }

    private suspend fun saveAndQueue(
        entityId: String,
        entityType: String,
        operation: String,
        save: suspend () -> Unit,
    ): String {
        val now = nowProvider()
        database.withTransaction {
            save()
            database.syncQueueItemDao().upsert(
                createQueueItem(
                    entityId = entityId,
                    entityType = entityType,
                    operation = operation,
                    now = now,
                ),
            )
        }
        onQueueChanged()
        return entityId
    }

    private suspend fun createQueueItem(
        entityId: String,
        entityType: String,
        operation: String,
        now: Long,
    ): SyncQueueItemEntity {
        val existing = database.syncQueueItemDao().getByEntity(
            entityId = entityId,
            entityType = entityType,
            operation = operation,
        )
        return SyncQueueItemEntity(
            id = existing?.id ?: UUID.randomUUID().toString(),
            entityId = entityId,
            entityType = entityType,
            operation = operation,
            priority = when (entityType) {
                "ATTACHMENT" -> 30
                "ATTENDANCE_EVENT" -> 20
                "TRACKING_SESSION" -> 10
                "GPS_LOCATION" -> 0
                else -> -10
            },
            retryCount = 0,
            nextRetryAt = null,
            status = "PENDING",
            lastError = null,
            createdAt = now,
            updatedAt = now,
        )
    }
}
