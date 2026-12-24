package com.officetrack.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.officetrack.data.database.dao.AttachmentDao
import com.officetrack.data.database.dao.AttendanceEventDao
import com.officetrack.data.database.dao.ClaimItemDao
import com.officetrack.data.database.dao.ClaimPaymentDao
import com.officetrack.data.database.dao.DailyTravelSummaryDao
import com.officetrack.data.database.dao.DeviceDao
import com.officetrack.data.database.dao.EmployeeDao
import com.officetrack.data.database.dao.ExpenseCategoryDao
import com.officetrack.data.database.dao.ExpenseDao
import com.officetrack.data.database.dao.GpsLocationDao
import com.officetrack.data.database.dao.MonthlyClaimDao
import com.officetrack.data.database.dao.ReimbursementRateDao
import com.officetrack.data.database.dao.SyncQueueItemDao
import com.officetrack.data.database.dao.SyncAttemptLogDao
import com.officetrack.data.database.dao.TrackingSessionDao
import com.officetrack.data.database.dao.VehicleDao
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
import com.officetrack.data.database.entities.SyncStatusConverter
import com.officetrack.data.database.entities.TrackingSessionEntity
import com.officetrack.data.database.entities.VehicleEntity

@Database(
    entities = [
        EmployeeEntity::class,
        DeviceEntity::class,
        AttachmentEntity::class,
        AttendanceEventEntity::class,
        TrackingSessionEntity::class,
        GpsLocationEntity::class,
        DailyTravelSummaryEntity::class,
        VehicleEntity::class,
        ReimbursementRateEntity::class,
        ExpenseCategoryEntity::class,
        ExpenseEntity::class,
        MonthlyClaimEntity::class,
        ClaimItemEntity::class,
        ClaimPaymentEntity::class,
        SyncQueueItemEntity::class,
        SyncAttemptLogEntity::class,
    ],
    version = 5,
    exportSchema = true,
)
@TypeConverters(SyncStatusConverter::class)
abstract class OfficeTrackDatabase : RoomDatabase() {
    abstract fun employeeDao(): EmployeeDao
    abstract fun deviceDao(): DeviceDao
    abstract fun attachmentDao(): AttachmentDao
    abstract fun attendanceEventDao(): AttendanceEventDao
    abstract fun trackingSessionDao(): TrackingSessionDao
    abstract fun gpsLocationDao(): GpsLocationDao
    abstract fun dailyTravelSummaryDao(): DailyTravelSummaryDao
    abstract fun vehicleDao(): VehicleDao
    abstract fun reimbursementRateDao(): ReimbursementRateDao
    abstract fun expenseCategoryDao(): ExpenseCategoryDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun monthlyClaimDao(): MonthlyClaimDao
    abstract fun claimItemDao(): ClaimItemDao
    abstract fun claimPaymentDao(): ClaimPaymentDao
    abstract fun syncQueueItemDao(): SyncQueueItemDao
    abstract fun syncAttemptLogDao(): SyncAttemptLogDao
}

object OfficeTrackDatabaseProvider {
    @Volatile
    private var instance: OfficeTrackDatabase? = null

    fun get(context: Context): OfficeTrackDatabase {
        return instance ?: synchronized(this) {
            instance ?: build(context.applicationContext).also {
                instance = it
            }
        }
    }

    fun build(context: Context): OfficeTrackDatabase {
        return Room.databaseBuilder(
            context,
            OfficeTrackDatabase::class.java,
            "officetrack.db",
        ).addMigrations(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
        ).build()
    }
}
