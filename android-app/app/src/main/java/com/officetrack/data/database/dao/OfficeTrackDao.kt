package com.officetrack.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.officetrack.data.database.entities.AttachmentEntity
import com.officetrack.data.database.entities.AttendanceEventEntity
import com.officetrack.data.database.entities.ClaimItemEntity
import com.officetrack.data.database.entities.ClaimPaymentEntity
import com.officetrack.data.database.entities.DailyTravelSummaryEntity
import com.officetrack.data.database.entities.DeviceEntity
import com.officetrack.data.database.entities.EmployeeEntity
import com.officetrack.data.database.entities.ExpenseCategoryEntity
import com.officetrack.data.database.entities.ExpenseEntity
import com.officetrack.data.database.entities.GpsLocationEntity
import com.officetrack.data.database.entities.MonthlyClaimEntity
import com.officetrack.data.database.entities.ReimbursementRateEntity
import com.officetrack.data.database.entities.SyncQueueItemEntity
import com.officetrack.data.database.entities.SyncAttemptLogEntity
import com.officetrack.data.database.entities.TrackingSessionEntity
import com.officetrack.data.database.entities.VehicleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface EmployeeDao {
    @Upsert
    suspend fun upsert(entity: EmployeeEntity)

    @Query("SELECT * FROM employees WHERE id = :id")
    suspend fun getById(id: String): EmployeeEntity?

    @Query("SELECT * FROM employees ORDER BY name")
    fun observeAll(): Flow<List<EmployeeEntity>>

    @Query("DELETE FROM employees WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface DeviceDao {
    @Upsert
    suspend fun upsert(entity: DeviceEntity)

    @Query("SELECT * FROM devices WHERE installation_id = :installationId")
    suspend fun getByInstallationId(installationId: String): DeviceEntity?

    @Query("DELETE FROM devices WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface AttendanceEventDao {
    @Upsert
    suspend fun upsert(entity: AttendanceEventEntity)

    @Query("SELECT * FROM attendance_events WHERE id = :id")
    suspend fun getById(id: String): AttendanceEventEntity?

    @Query(
        "SELECT * FROM attendance_events " +
            "WHERE employee_id = :employeeId " +
            "ORDER BY device_timestamp DESC",
    )
    fun observeByEmployee(employeeId: String): Flow<List<AttendanceEventEntity>>

    @Query("DELETE FROM attendance_events WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query(
        "SELECT * FROM attendance_events " +
            "WHERE employee_id = :employeeId " +
            "ORDER BY device_timestamp DESC LIMIT 1",
    )
    suspend fun getLatestByEmployee(employeeId: String): AttendanceEventEntity?

    @Query(
        "SELECT * FROM attendance_events WHERE employee_id = :employeeId " +
            "AND device_timestamp <= :timestamp ORDER BY device_timestamp DESC LIMIT 1",
    )
    suspend fun getLatestByEmployeeAt(
        employeeId: String,
        timestamp: Long,
    ): AttendanceEventEntity?

    @Query(
        "SELECT EXISTS(SELECT 1 FROM attendance_events " +
            "WHERE photo_attachment_id = :attachmentId)",
    )
    suspend fun referencesPhoto(attachmentId: String): Boolean

    @Query(
        "UPDATE attendance_events SET sync_status = :status, server_id = :serverId, " +
            "last_sync_attempt = :attemptedAt, sync_error = :error, updated_at = :attemptedAt " +
            "WHERE id = :id",
    )
    suspend fun updateSyncMetadata(
        id: String,
        status: String,
        serverId: String?,
        attemptedAt: Long,
        error: String?,
    )
}

@Dao
interface AttachmentDao {
    @Upsert
    suspend fun upsert(entity: AttachmentEntity)

    @Query("SELECT * FROM attachments WHERE id = :id")
    suspend fun getById(id: String): AttachmentEntity?

    @Query(
        "UPDATE attachments SET sync_status = :status, server_id = :serverId, " +
            "last_sync_attempt = :attemptedAt, sync_error = :error, updated_at = :attemptedAt " +
            "WHERE id = :id",
    )
    suspend fun updateSyncMetadata(
        id: String,
        status: String,
        serverId: String?,
        attemptedAt: Long,
        error: String?,
    )

    @Query("DELETE FROM attachments WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface TrackingSessionDao {
    @Upsert
    suspend fun upsert(entity: TrackingSessionEntity)

    @Query("SELECT * FROM tracking_sessions WHERE id = :id")
    suspend fun getById(id: String): TrackingSessionEntity?

    @Query(
        "SELECT * FROM tracking_sessions " +
            "WHERE employee_id = :employeeId " +
            "ORDER BY started_at DESC",
    )
    fun observeByEmployee(employeeId: String): Flow<List<TrackingSessionEntity>>

    @Query(
        "SELECT * FROM tracking_sessions " +
            "WHERE employee_id = :employeeId AND status = 'ACTIVE' " +
            "ORDER BY started_at DESC LIMIT 1",
    )
    suspend fun getActiveByEmployee(employeeId: String): TrackingSessionEntity?

    @Query(
        "SELECT * FROM tracking_sessions WHERE employee_id = :employeeId " +
            "AND started_at <= :endAt AND (ended_at IS NULL OR ended_at >= :startAt) " +
            "ORDER BY started_at",
    )
    suspend fun getOverlappingEmployeeSessions(
        employeeId: String,
        startAt: Long,
        endAt: Long,
    ): List<TrackingSessionEntity>

    @Query(
        "UPDATE tracking_sessions SET sync_status = :status, server_id = :serverId, " +
            "last_sync_attempt = :attemptedAt, sync_error = :error, updated_at = :attemptedAt " +
            "WHERE id = :id",
    )
    suspend fun updateSyncMetadata(
        id: String,
        status: String,
        serverId: String?,
        attemptedAt: Long,
        error: String?,
    )

    @Query(
        "UPDATE tracking_sessions " +
            "SET status = :status, ended_at = :endedAt, updated_at = :updatedAt " +
            "WHERE id = :sessionId",
    )
    suspend fun closeSession(
        sessionId: String,
        status: String,
        endedAt: Long,
        updatedAt: Long,
    )
}

@Dao
interface GpsLocationDao {
    @Upsert
    suspend fun upsert(entity: GpsLocationEntity)

    @Query(
        "SELECT * FROM gps_locations " +
            "WHERE session_id = :sessionId " +
            "ORDER BY sequence_number",
    )
    fun observeBySession(sessionId: String): Flow<List<GpsLocationEntity>>

    @Query(
        "SELECT * FROM gps_locations " +
            "WHERE session_id = :sessionId AND sequence_number = :sequenceNumber",
    )
    suspend fun getBySessionSequence(
        sessionId: String,
        sequenceNumber: Long,
    ): GpsLocationEntity?

    @Query("SELECT * FROM gps_locations WHERE id = :id")
    suspend fun getById(id: String): GpsLocationEntity?

    @Query(
        "SELECT * FROM gps_locations " +
            "WHERE session_id = :sessionId ORDER BY sequence_number",
    )
    suspend fun getBySession(sessionId: String): List<GpsLocationEntity>

    @Query(
        "SELECT COALESCE(MAX(sequence_number), 0) + 1 " +
            "FROM gps_locations WHERE session_id = :sessionId",
    )
    suspend fun getNextSequence(sessionId: String): Long

    @Query(
        "SELECT * FROM gps_locations " +
            "WHERE session_id = :sessionId AND is_accepted = 1 " +
            "ORDER BY timestamp DESC LIMIT 1",
    )
    suspend fun getLastAccepted(sessionId: String): GpsLocationEntity?

    @Query(
        "SELECT * FROM gps_locations " +
            "WHERE session_id = :sessionId AND is_accepted = 1 " +
            "ORDER BY sequence_number",
    )
    suspend fun getAcceptedBySession(sessionId: String): List<GpsLocationEntity>

    @Query(
        "SELECT * FROM gps_locations WHERE session_id = :sessionId " +
            "AND id IN (:ids) ORDER BY sequence_number",
    )
    suspend fun getBySessionAndIds(
        sessionId: String,
        ids: List<String>,
    ): List<GpsLocationEntity>

    @Query(
        "UPDATE gps_locations SET sync_status = :status, server_id = :serverId, " +
            "last_sync_attempt = :attemptedAt, sync_error = :error, updated_at = :attemptedAt " +
            "WHERE id = :id",
    )
    suspend fun updateSyncMetadata(
        id: String,
        status: String,
        serverId: String?,
        attemptedAt: Long,
        error: String?,
    )
}

@Dao
interface DailyTravelSummaryDao {
    @Upsert
    suspend fun upsert(entity: DailyTravelSummaryEntity)

    @Query("SELECT * FROM daily_travel_summaries WHERE id = :id")
    suspend fun getById(id: String): DailyTravelSummaryEntity?

    @Query(
        "SELECT * FROM daily_travel_summaries " +
            "WHERE employee_id = :employeeId AND summary_date = :summaryDate",
    )
    suspend fun getByEmployeeDate(
        employeeId: String,
        summaryDate: Long,
    ): DailyTravelSummaryEntity?

    @Query(
        "SELECT * FROM daily_travel_summaries " +
            "WHERE employee_id = :employeeId ORDER BY summary_date DESC",
    )
    suspend fun getByEmployee(employeeId: String): List<DailyTravelSummaryEntity>
}

@Dao
interface VehicleDao {
    @Upsert
    suspend fun upsert(entity: VehicleEntity)

    @Query("SELECT * FROM vehicles WHERE employee_id = :employeeId")
    suspend fun getByEmployee(employeeId: String): List<VehicleEntity>

    @Query("DELETE FROM vehicles WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ReimbursementRateDao {
    @Upsert
    suspend fun upsert(entity: ReimbursementRateEntity)

    @Query(
        "SELECT * FROM reimbursement_rates " +
            "WHERE effective_from <= :timestamp " +
            "AND (effective_to IS NULL OR effective_to >= :timestamp) " +
            "ORDER BY effective_from DESC LIMIT 1",
    )
    suspend fun getActiveAt(timestamp: Long): ReimbursementRateEntity?
}

@Dao
interface ExpenseCategoryDao {
    @Upsert
    suspend fun upsert(entity: ExpenseCategoryEntity)

    @Query("SELECT * FROM expense_categories WHERE id = :id")
    suspend fun getById(id: String): ExpenseCategoryEntity?

    @Query("SELECT * FROM expense_categories ORDER BY name")
    suspend fun getAll(): List<ExpenseCategoryEntity>

    @Query("SELECT * FROM expense_categories WHERE active = 1 ORDER BY name")
    suspend fun getActive(): List<ExpenseCategoryEntity>

    @Query("UPDATE expense_categories SET active = 0")
    suspend fun deactivateAll()
}

@Dao
interface ExpenseDao {
    @Upsert
    suspend fun upsert(entity: ExpenseEntity)

    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun getById(id: String): ExpenseEntity?

    @Query(
        "SELECT * FROM expenses " +
            "WHERE employee_id = :employeeId " +
            "ORDER BY expense_date DESC",
    )
    suspend fun getByEmployee(employeeId: String): List<ExpenseEntity>

    @Query(
        "UPDATE expenses SET status = :status, approval_status = :approvalStatus, " +
            "rejection_comment = :rejectionComment WHERE id = :expenseId",
    )
    suspend fun updateServerState(
        expenseId: String,
        status: String,
        approvalStatus: String,
        rejectionComment: String?,
    )

    @Query(
        "SELECT EXISTS(SELECT 1 FROM expenses " +
            "WHERE receipt_attachment_id = :attachmentId)",
    )
    suspend fun referencesReceipt(attachmentId: String): Boolean

    @Query(
        "SELECT * FROM expenses " +
            "WHERE employee_id = :employeeId " +
            "ORDER BY expense_date DESC",
    )
    fun observeByEmployee(employeeId: String): Flow<List<ExpenseEntity>>

    @Query(
        "UPDATE expenses SET sync_status = :status, server_id = :serverId, " +
            "last_sync_attempt = :attemptedAt, sync_error = :error, updated_at = :attemptedAt " +
            "WHERE id = :id",
    )
    suspend fun updateSyncMetadata(
        id: String,
        status: String,
        serverId: String?,
        attemptedAt: Long,
        error: String?,
    )

    @Query("DELETE FROM expenses WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface MonthlyClaimDao {
    @Upsert
    suspend fun upsert(entity: MonthlyClaimEntity)

    @Query("SELECT * FROM monthly_claims WHERE id = :id")
    suspend fun getById(id: String): MonthlyClaimEntity?

    @Query(
        "SELECT * FROM monthly_claims " +
            "WHERE employee_id = :employeeId " +
            "AND claim_month = :claimMonth " +
            "AND claim_year = :claimYear",
    )
    suspend fun getByEmployeeMonthYear(
        employeeId: String,
        claimMonth: Int,
        claimYear: Int,
    ): MonthlyClaimEntity?

    @Query(
        "SELECT * FROM monthly_claims " +
            "WHERE employee_id = :employeeId " +
            "ORDER BY claim_year DESC, claim_month DESC",
    )
    fun observeByEmployee(employeeId: String): Flow<List<MonthlyClaimEntity>>

    @Query(
        "UPDATE monthly_claims SET sync_status = :status, server_id = :serverId, " +
            "last_sync_attempt = :attemptedAt, sync_error = :error, updated_at = :attemptedAt " +
            "WHERE id = :id",
    )
    suspend fun updateSyncMetadata(
        id: String,
        status: String,
        serverId: String?,
        attemptedAt: Long,
        error: String?,
    )

    @Query(
        "UPDATE monthly_claims SET status = :status, total_amount_cents = :totalAmountCents, " +
            "currency = :currency, submitted_at = :submittedAt, " +
            "rejection_comment = :rejectionComment WHERE id = :id",
    )
    suspend fun updateServerState(
        id: String,
        status: String,
        totalAmountCents: Long,
        currency: String?,
        submittedAt: Long?,
        rejectionComment: String?,
    )
}

@Dao
interface ClaimItemDao {
    @Upsert
    suspend fun upsert(entity: ClaimItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<ClaimItemEntity>)

    @Query("SELECT * FROM claim_items WHERE claim_id = :claimId")
    suspend fun getByClaim(claimId: String): List<ClaimItemEntity>

    @Query("DELETE FROM claim_items WHERE claim_id = :claimId")
    suspend fun deleteByClaim(claimId: String)

    @Query(
        "SELECT EXISTS(SELECT 1 FROM claim_items " +
            "WHERE reference_id = :referenceId AND item_type = 'EXPENSE')",
    )
    suspend fun referencesExpense(referenceId: String): Boolean

    @Query(
        "SELECT EXISTS(SELECT 1 FROM claim_items " +
            "WHERE reference_id = :referenceId AND item_type = 'TRAVEL')",
    )
    suspend fun referencesTravelSummary(referenceId: String): Boolean
}

@Dao
interface ClaimPaymentDao {
    @Upsert
    suspend fun upsert(entity: ClaimPaymentEntity)

    @Query("SELECT * FROM claim_payments WHERE claim_id = :claimId ORDER BY paid_on DESC")
    suspend fun getByClaim(claimId: String): List<ClaimPaymentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<ClaimPaymentEntity>)

    @Query("DELETE FROM claim_payments WHERE claim_id = :claimId")
    suspend fun deleteByClaim(claimId: String)
}

@Dao
interface SyncQueueItemDao {
    @Upsert
    suspend fun upsert(entity: SyncQueueItemEntity)

    @Query("SELECT * FROM sync_queue_items WHERE id = :id")
    suspend fun getById(id: String): SyncQueueItemEntity?

    @Query(
        "SELECT * FROM sync_queue_items " +
            "WHERE entity_id = :entityId AND entity_type = :entityType " +
            "AND operation = :operation LIMIT 1",
    )
    suspend fun getByEntity(
        entityId: String,
        entityType: String,
        operation: String,
    ): SyncQueueItemEntity?

    @Query(
        "SELECT * FROM sync_queue_items " +
            "WHERE entity_id = :entityId AND entity_type = :entityType LIMIT 1",
    )
    suspend fun getByEntityAndType(
        entityId: String,
        entityType: String,
    ): SyncQueueItemEntity?

    @Query(
        "DELETE FROM sync_queue_items " +
            "WHERE entity_id = :entityId AND entity_type = :entityType",
    )
    suspend fun deleteByEntityAndType(
        entityId: String,
        entityType: String,
    )

    @Query(
        "SELECT * FROM sync_queue_items " +
            "WHERE status IN ('PENDING', 'RETRY') " +
            "AND (next_retry_at IS NULL OR next_retry_at <= :now) " +
            "ORDER BY priority DESC, created_at, id " +
            "LIMIT :limit",
    )
    suspend fun getPending(
        now: Long,
        limit: Int,
    ): List<SyncQueueItemEntity>

    @Query(
        "UPDATE sync_queue_items " +
            "SET status = :status, last_error = :error, updated_at = :updatedAt " +
            "WHERE id = :id",
    )
    suspend fun updateStatus(
        id: String,
        status: String,
        error: String?,
        updatedAt: Long,
    )

    @Query(
        "UPDATE sync_queue_items SET status = :status, retry_count = :retryCount, " +
            "next_retry_at = :nextRetryAt, last_error = :error, updated_at = :updatedAt " +
            "WHERE id = :id",
    )
    suspend fun updateState(
        id: String,
        status: String,
        retryCount: Int,
        nextRetryAt: Long?,
        error: String?,
        updatedAt: Long,
    )

    @Query(
        "UPDATE sync_queue_items SET status = 'RETRY', next_retry_at = NULL, " +
            "updated_at = :updatedAt WHERE status = 'UPLOADING'",
    )
    suspend fun recoverInterruptedUploads(updatedAt: Long)

    @Query(
        "UPDATE sync_queue_items SET status = 'PENDING', next_retry_at = NULL, " +
            "updated_at = :updatedAt WHERE status IN ('FAILED', 'CONFLICT')",
    )
    suspend fun requeueTerminalFailures(updatedAt: Long): Int

    @Query(
        "SELECT COUNT(*) FROM sync_queue_items WHERE status IN ('PENDING', 'UPLOADING', 'RETRY')",
    )
    suspend fun countUnfinished(): Int

    @Query(
        "SELECT COUNT(*) FROM sync_queue_items WHERE status IN ('FAILED', 'CONFLICT')",
    )
    suspend fun countFailed(): Int

    @Query(
        "SELECT last_error FROM sync_queue_items " +
            "WHERE last_error IS NOT NULL " +
            "ORDER BY updated_at DESC LIMIT 20",
    )
    suspend fun getRecentSyncErrors(): List<String>

    @Query("DELETE FROM sync_queue_items WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface SyncAttemptLogDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SyncAttemptLogEntity)

    @Query(
        "SELECT * FROM sync_attempt_logs " +
            "WHERE queue_item_id = :queueItemId " +
            "ORDER BY attempted_at DESC",
    )
    suspend fun getByQueueItem(queueItemId: String): List<SyncAttemptLogEntity>

    @Query("SELECT MAX(attempted_at) FROM sync_attempt_logs")
    suspend fun getLatestAttemptAt(): Long?

    @Query(
        "SELECT MAX(attempted_at) FROM sync_attempt_logs WHERE result = 'SYNCED'",
    )
    suspend fun getLatestSuccessfulAttemptAt(): Long?
}
