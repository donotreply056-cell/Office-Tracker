package com.officetrack.data.database.entities

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.officetrack.domain.model.SyncStatus

data class SyncMetadata(
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "sync_status") val syncStatus: SyncStatus,
    @ColumnInfo(name = "server_id") val serverId: String? = null,
    @ColumnInfo(name = "last_sync_attempt") val lastSyncAttempt: Long? = null,
    @ColumnInfo(name = "sync_error") val syncError: String? = null,
)

object SyncStatusConverter {
    @TypeConverter
    @JvmStatic
    fun toString(status: SyncStatus): String = status.name

    @TypeConverter
    @JvmStatic
    fun fromString(value: String): SyncStatus = SyncStatus.valueOf(value)
}

@Entity(
    tableName = "employees",
    indices = [Index(value = ["employee_code"], unique = true)],
)
data class EmployeeEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "employee_code") val employeeCode: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "email") val email: String,
    @ColumnInfo(name = "role") val role: String,
    @ColumnInfo(name = "department_id") val departmentId: String?,
    @Embedded val syncMetadata: SyncMetadata,
)

@Entity(
    tableName = "devices",
    indices = [Index(value = ["installation_id"], unique = true)],
)
data class DeviceEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "installation_id") val installationId: String,
    @ColumnInfo(name = "status") val status: String,
    @ColumnInfo(name = "last_seen_at") val lastSeenAt: Long?,
    @Embedded val syncMetadata: SyncMetadata,
)

@Entity(
    tableName = "attachments",
)
data class AttachmentEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "file_uri") val fileUri: String,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "checksum") val checksum: String,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @Embedded val syncMetadata: SyncMetadata,
)

@Entity(
    tableName = "attendance_events",
    foreignKeys = [
        ForeignKey(
            entity = EmployeeEntity::class,
            parentColumns = ["id"],
            childColumns = ["employee_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = DeviceEntity::class,
            parentColumns = ["id"],
            childColumns = ["device_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = AttachmentEntity::class,
            parentColumns = ["id"],
            childColumns = ["photo_attachment_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["employee_id", "device_timestamp"]),
        Index(value = ["device_id"]),
        Index(value = ["photo_attachment_id"]),
    ],
)
data class AttendanceEventEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "employee_id") val employeeId: String,
    @ColumnInfo(name = "device_id") val deviceId: String,
    @ColumnInfo(name = "event_type") val eventType: String,
    @ColumnInfo(name = "device_timestamp") val deviceTimestamp: Long,
    @ColumnInfo(name = "timezone") val timezone: String,
    @ColumnInfo(name = "latitude") val latitude: Double,
    @ColumnInfo(name = "longitude") val longitude: Double,
    @ColumnInfo(name = "accuracy") val accuracy: Float,
    @ColumnInfo(name = "photo_attachment_id") val photoAttachmentId: String?,
    @Embedded val syncMetadata: SyncMetadata,
)

@Entity(
    tableName = "tracking_sessions",
    foreignKeys = [
        ForeignKey(
            entity = EmployeeEntity::class,
            parentColumns = ["id"],
            childColumns = ["employee_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = DeviceEntity::class,
            parentColumns = ["id"],
            childColumns = ["device_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["employee_id", "started_at"]),
        Index(value = ["device_id"]),
    ],
)
data class TrackingSessionEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "employee_id") val employeeId: String,
    @ColumnInfo(name = "device_id") val deviceId: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "ended_at") val endedAt: Long?,
    @ColumnInfo(name = "status") val status: String,
    @Embedded val syncMetadata: SyncMetadata,
)

@Entity(
    tableName = "gps_locations",
    foreignKeys = [
        ForeignKey(
            entity = TrackingSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(
            value = ["session_id", "sequence_number"],
            unique = true,
        ),
        Index(value = ["session_id", "timestamp"]),
    ],
)
data class GpsLocationEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "session_id") val sessionId: String,
    @ColumnInfo(name = "sequence_number") val sequenceNumber: Long,
    @ColumnInfo(name = "timestamp") val timestamp: Long,
    @ColumnInfo(name = "latitude") val latitude: Double,
    @ColumnInfo(name = "longitude") val longitude: Double,
    @ColumnInfo(name = "accuracy") val accuracy: Float,
    @ColumnInfo(name = "speed") val speed: Float?,
    @ColumnInfo(name = "altitude") val altitude: Double?,
    @ColumnInfo(name = "quality_status") val qualityStatus: String,
    @ColumnInfo(name = "excluded_reason") val excludedReason: String?,
    @ColumnInfo(name = "distance_from_previous_m") val distanceFromPreviousMeters: Double?,
    @ColumnInfo(name = "is_accepted") val isAccepted: Boolean,
    @Embedded val syncMetadata: SyncMetadata,
)

@Entity(
    tableName = "daily_travel_summaries",
    foreignKeys = [
        ForeignKey(
            entity = EmployeeEntity::class,
            parentColumns = ["id"],
            childColumns = ["employee_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(
            value = ["employee_id", "summary_date"],
            unique = true,
        ),
    ],
)
data class DailyTravelSummaryEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "employee_id") val employeeId: String,
    @ColumnInfo(name = "summary_date") val summaryDate: Long,
    @ColumnInfo(name = "raw_distance_km") val rawDistanceKm: Double,
    @ColumnInfo(name = "validated_distance_km") val validatedDistanceKm: Double,
    @ColumnInfo(name = "approval_status", defaultValue = "'PENDING'")
    val approvalStatus: String = "PENDING",
    @ColumnInfo(name = "approved_distance_km") val approvedDistanceKm: Double? = null,
    @ColumnInfo(name = "rate_per_km_cents") val ratePerKmCents: Long? = null,
    @ColumnInfo(name = "amount_cents") val amountCents: Long? = null,
    @ColumnInfo(name = "currency") val currency: String? = null,
    @ColumnInfo(name = "approved_by_id") val approvedById: String? = null,
    @ColumnInfo(name = "approved_at") val approvedAt: Long? = null,
    @ColumnInfo(name = "rejection_comment") val rejectionComment: String? = null,
    @Embedded val syncMetadata: SyncMetadata,
)

@Entity(
    tableName = "vehicles",
    foreignKeys = [
        ForeignKey(
            entity = EmployeeEntity::class,
            parentColumns = ["id"],
            childColumns = ["employee_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["employee_id"])],
)
data class VehicleEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "employee_id") val employeeId: String,
    @ColumnInfo(name = "registration_number") val registrationNumber: String,
    @ColumnInfo(name = "make") val make: String,
    @ColumnInfo(name = "model") val model: String,
    @Embedded val syncMetadata: SyncMetadata,
)

@Entity(tableName = "reimbursement_rates")
data class ReimbursementRateEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "effective_from") val effectiveFrom: Long,
    @ColumnInfo(name = "effective_to") val effectiveTo: Long?,
    @ColumnInfo(name = "rate_per_km") val ratePerKm: Long,
    @ColumnInfo(name = "currency") val currency: String,
    @Embedded val syncMetadata: SyncMetadata,
)

@Entity(tableName = "expense_categories")
data class ExpenseCategoryEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "active") val active: Boolean,
    @Embedded val syncMetadata: SyncMetadata,
)

@Entity(
    tableName = "expenses",
    foreignKeys = [
        ForeignKey(
            entity = EmployeeEntity::class,
            parentColumns = ["id"],
            childColumns = ["employee_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ExpenseCategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = AttachmentEntity::class,
            parentColumns = ["id"],
            childColumns = ["receipt_attachment_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["employee_id", "expense_date"]),
        Index(value = ["category_id"]),
        Index(value = ["receipt_attachment_id"]),
    ],
)
data class ExpenseEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "employee_id") val employeeId: String,
    @ColumnInfo(name = "expense_date") val expenseDate: Long,
    @ColumnInfo(name = "category_id") val categoryId: String,
    @ColumnInfo(name = "amount_cents") val amountCents: Long,
    @ColumnInfo(name = "currency") val currency: String,
    @ColumnInfo(name = "description") val description: String,
    @ColumnInfo(name = "payment_mode") val paymentMode: String,
    @ColumnInfo(name = "receipt_attachment_id") val receiptAttachmentId: String?,
    @ColumnInfo(name = "status") val status: String,
    @ColumnInfo(name = "approval_status", defaultValue = "'PENDING'")
    val approvalStatus: String = "PENDING",
    @ColumnInfo(name = "rejection_comment") val rejectionComment: String? = null,
    @Embedded val syncMetadata: SyncMetadata,
)

@Entity(
    tableName = "monthly_claims",
    foreignKeys = [
        ForeignKey(
            entity = EmployeeEntity::class,
            parentColumns = ["id"],
            childColumns = ["employee_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(
            value = ["employee_id", "claim_month", "claim_year"],
            unique = true,
        ),
        Index(value = ["status", "created_at"]),
    ],
)
data class MonthlyClaimEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "employee_id") val employeeId: String,
    @ColumnInfo(name = "claim_month") val claimMonth: Int,
    @ColumnInfo(name = "claim_year") val claimYear: Int,
    @ColumnInfo(name = "status") val status: String,
    @ColumnInfo(name = "total_amount_cents") val totalAmountCents: Long,
    @ColumnInfo(name = "currency") val currency: String,
    @ColumnInfo(name = "submitted_at") val submittedAt: Long? = null,
    @ColumnInfo(name = "rejection_comment") val rejectionComment: String? = null,
    @Embedded val syncMetadata: SyncMetadata,
)

@Entity(
    tableName = "claim_items",
    foreignKeys = [
        ForeignKey(
            entity = MonthlyClaimEntity::class,
            parentColumns = ["id"],
            childColumns = ["claim_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["claim_id"])],
)
data class ClaimItemEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "claim_id") val claimId: String,
    @ColumnInfo(name = "item_type") val itemType: String,
    @ColumnInfo(name = "reference_id") val referenceId: String,
    @ColumnInfo(name = "amount_cents") val amountCents: Long,
    @ColumnInfo(name = "description") val description: String,
    @Embedded val syncMetadata: SyncMetadata,
)

@Entity(
    tableName = "claim_payments",
    foreignKeys = [
        ForeignKey(
            entity = MonthlyClaimEntity::class,
            parentColumns = ["id"],
            childColumns = ["claim_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["claim_id"])],
)
data class ClaimPaymentEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "claim_id") val claimId: String,
    @ColumnInfo(name = "amount_cents") val amountCents: Long,
    @ColumnInfo(name = "currency") val currency: String,
    @ColumnInfo(name = "paid_on") val paidOn: Long,
    @ColumnInfo(name = "reference") val reference: String,
    @ColumnInfo(name = "paid_by_id") val paidById: String?,
)

@Entity(
    tableName = "sync_queue_items",
    indices = [
        Index(
            value = ["entity_id", "entity_type", "operation"],
            unique = true,
        ),
        Index(value = ["status", "next_retry_at"]),
    ],
)
data class SyncQueueItemEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "entity_id") val entityId: String,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "operation") val operation: String,
    @ColumnInfo(name = "priority") val priority: Int,
    @ColumnInfo(name = "retry_count") val retryCount: Int,
    @ColumnInfo(name = "next_retry_at") val nextRetryAt: Long?,
    @ColumnInfo(name = "status") val status: String,
    @ColumnInfo(name = "last_error") val lastError: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "sync_attempt_logs",
    foreignKeys = [
        ForeignKey(
            entity = SyncQueueItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["queue_item_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["queue_item_id", "attempted_at"])],
)
data class SyncAttemptLogEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "queue_item_id") val queueItemId: String,
    @ColumnInfo(name = "attempted_at") val attemptedAt: Long,
    @ColumnInfo(name = "result") val result: String,
    @ColumnInfo(name = "error_message") val errorMessage: String?,
)
