package com.officetrack.data.repository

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
import com.officetrack.data.database.entities.SyncQueueItemEntity
import com.officetrack.data.database.entities.TrackingSessionEntity
import com.officetrack.data.database.entities.VehicleEntity
import com.officetrack.domain.model.AttendanceTransactionResult

interface AttendanceStorage {
    suspend fun getLatestAttendanceEvent(
        employeeId: String,
    ): AttendanceEventEntity?

    suspend fun saveAttendanceTransaction(
        attachment: AttachmentEntity,
        event: AttendanceEventEntity,
    ): AttendanceTransactionResult
}

interface OfficeTrackRepository : AttendanceStorage {
    suspend fun saveEmployee(entity: EmployeeEntity): String
    suspend fun saveDevice(entity: DeviceEntity): String
    suspend fun saveAttachment(entity: AttachmentEntity): String
    suspend fun saveAttendanceEvent(entity: AttendanceEventEntity): String
    suspend fun saveTrackingSession(entity: TrackingSessionEntity): String
    suspend fun saveGpsLocation(entity: GpsLocationEntity): String
    suspend fun saveDailyTravelSummary(entity: DailyTravelSummaryEntity): String
    suspend fun saveVehicle(entity: VehicleEntity): String
    suspend fun saveReimbursementRate(entity: ReimbursementRateEntity): String
    suspend fun saveExpenseCategory(entity: ExpenseCategoryEntity): String
    suspend fun saveExpense(entity: ExpenseEntity): String
    suspend fun saveMonthlyClaim(
        entity: MonthlyClaimEntity,
        items: List<ClaimItemEntity>,
    ): String
    suspend fun pendingQueueItems(limit: Int): List<SyncQueueItemEntity>
    suspend fun markQueueStatus(
        id: String,
        status: String,
        error: String?,
    )
    suspend fun recordSyncAttempt(entity: SyncAttemptLogEntity)
}
