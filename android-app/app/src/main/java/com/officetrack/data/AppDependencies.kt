package com.officetrack.data

import android.content.Context
import androidx.room.withTransaction
import com.officetrack.BuildConfig
import com.officetrack.data.auth.AuthApiFactory
import com.officetrack.data.auth.AuthRepositoryImpl
import com.officetrack.data.auth.SecureSessionStore
import com.officetrack.data.attendance.AttendanceRepositoryImpl
import com.officetrack.data.attendance.FakeLocationProvider
import com.officetrack.data.attendance.FakePhotoStorage
import com.officetrack.data.attendance.FusedLocationProviderImpl
import com.officetrack.data.attendance.PrivatePhotoStorage
import com.officetrack.data.expense.RoomExpensesRepository
import com.officetrack.data.claims.RoomClaimsRepository
import com.officetrack.data.tracking.AndroidTrackingController
import com.officetrack.data.tracking.RoomTrackingRepository
import com.officetrack.data.sync.RoomSyncRepository
import com.officetrack.data.sync.ExpenseApiFactory
import com.officetrack.data.sync.ClaimsApiFactory
import com.officetrack.data.sync.SyncWorkScheduler
import com.officetrack.data.travel.RoomTravelRepository
import com.officetrack.data.tasks.TaskApiFactory
import com.officetrack.data.database.OfficeTrackDatabaseProvider
import com.officetrack.data.repository.RoomOfficeTrackRepository
import com.officetrack.data.repository.RoomDashboardRepository
import com.officetrack.data.database.entities.DeviceEntity
import com.officetrack.data.database.entities.EmployeeEntity
import com.officetrack.data.database.entities.SyncMetadata
import com.officetrack.domain.model.SyncStatus
import com.officetrack.domain.repository.AttendanceRepository
import com.officetrack.domain.repository.ClaimsRepository
import com.officetrack.domain.repository.DashboardRepository
import com.officetrack.domain.repository.ExpensesRepository
import com.officetrack.domain.repository.LoginRepository
import com.officetrack.domain.repository.ProfileRepository
import com.officetrack.domain.repository.SettingsRepository
import com.officetrack.domain.repository.SyncRepository
import com.officetrack.domain.repository.TravelRepository
import com.officetrack.domain.repository.LocationProvider
import com.officetrack.domain.repository.PhotoStorage
import com.officetrack.domain.repository.SystemClock
import com.officetrack.domain.repository.TrackingController
import com.officetrack.domain.repository.TrackingRepository

data class AppDependencies(
    val loginRepository: LoginRepository = FakeLoginRepository(),
    val dashboardRepository: DashboardRepository = FakeDashboardRepository(),
    val attendanceRepository: AttendanceRepository = FakeAttendanceRepository(),
    val travelRepository: TravelRepository = FakeTravelRepository(),
    val expensesRepository: ExpensesRepository = FakeExpensesRepository(),
    val claimsRepository: ClaimsRepository = FakeClaimsRepository(),
    val profileRepository: ProfileRepository = FakeProfileRepository(),
    val settingsRepository: SettingsRepository = FakeSettingsRepository(),
    val syncRepository: SyncRepository = FakeSyncRepository(),
    val locationProvider: LocationProvider = FakeLocationProvider(),
    val photoStorage: PhotoStorage = FakePhotoStorage(),
    val receiptStorage: PhotoStorage = FakePhotoStorage(),
    val cameraPreviewEnabled: Boolean = true,
    val permissionOverride: Boolean? = null,
    val trackingRepository: TrackingRepository = FakeTrackingRepository(),
    val trackingController: TrackingController = FakeTrackingController(),
) {
    companion object {
        fun production(context: Context): AppDependencies {
            val sessionStore = SecureSessionStore(context)
            val database = OfficeTrackDatabaseProvider.get(context)
            val queueChanged = { SyncWorkScheduler.enqueue(context) }
            val authComponents = AuthApiFactory.create(
                baseUrl = BuildConfig.OFFICETRACK_API_BASE_URL,
                sessionStore = sessionStore,
                clock = SystemClock,
            )
            val authRepository = AuthRepositoryImpl(
                authApi = authComponents.authApi,
                tokenRefresher = authComponents.tokenRefresher,
                sessionStore = sessionStore,
                clock = SystemClock,
                appVersion = BuildConfig.VERSION_NAME,
                onDeviceRegistered = { profile, status ->
                    val now = System.currentTimeMillis()
                    database.withTransaction {
                        database.employeeDao().upsert(
                            EmployeeEntity(
                                id = profile.id,
                                employeeCode = profile.id,
                                name = profile.name,
                                email = profile.email,
                                role = profile.role,
                                departmentId = null,
                                syncMetadata = SyncMetadata(
                                    createdAt = now,
                                    updatedAt = now,
                                    syncStatus = SyncStatus.SYNCED,
                                    serverId = profile.id,
                                ),
                            ),
                        )
                        val deviceId = sessionStore.getDeviceId()
                        database.deviceDao().upsert(
                            DeviceEntity(
                                id = deviceId,
                                installationId = deviceId,
                                status = status,
                                lastSeenAt = now,
                                syncMetadata = SyncMetadata(
                                    createdAt = now,
                                    updatedAt = now,
                                    syncStatus = SyncStatus.SYNCED,
                                    serverId = deviceId,
                                ),
                            ),
                        )
                    }
                    queueChanged()
                },
            )
            val officeTrackRepository = RoomOfficeTrackRepository(
                database,
                onQueueChanged = queueChanged,
            )
            val trackingRepository = RoomTrackingRepository(
                database = database,
                onQueueChanged = queueChanged,
            )
            val trackingController = AndroidTrackingController(context)
            val attendanceRepository = AttendanceRepositoryImpl(
                storage = officeTrackRepository,
                sessionStore = sessionStore,
                photoStorage = PrivatePhotoStorage(context),
                clock = SystemClock,
                trackingController = trackingController,
            )
            val receiptStorage = PrivatePhotoStorage(
                context = context,
                directoryName = "expense_receipts",
                filePrefix = "receipt",
            )
            val expenseApi = ExpenseApiFactory.create(
                authComponents.authenticatedRetrofit,
            )
            return AppDependencies(
                loginRepository = authRepository,
                dashboardRepository = RoomDashboardRepository(
                    database = database,
                    sessionStore = sessionStore,
                    taskApi = TaskApiFactory.create(authComponents.authenticatedRetrofit),
                ),
                attendanceRepository = attendanceRepository,
                locationProvider = FusedLocationProviderImpl(context),
                photoStorage = PrivatePhotoStorage(context),
                receiptStorage = receiptStorage,
                expensesRepository = RoomExpensesRepository(
                    database = database,
                    sessionStore = sessionStore,
                    expenseApi = expenseApi,
                    receiptStorage = receiptStorage,
                    onQueueChanged = queueChanged,
                ),
                claimsRepository = RoomClaimsRepository(
                    database = database,
                    sessionStore = sessionStore,
                    claimsApi = ClaimsApiFactory.create(
                        authComponents.authenticatedRetrofit,
                    ),
                    expenseApi = expenseApi,
                    onQueueChanged = queueChanged,
                ),
                trackingRepository = trackingRepository,
                trackingController = trackingController,
                travelRepository = RoomTravelRepository(
                    trackingRepository = trackingRepository,
                    sessionStore = sessionStore,
                ),
                syncRepository = RoomSyncRepository(context, database, sessionStore),
            )
        }
    }
}
