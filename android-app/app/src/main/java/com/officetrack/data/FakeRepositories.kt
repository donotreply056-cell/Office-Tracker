package com.officetrack.data

import com.officetrack.domain.model.AttendanceData
import com.officetrack.domain.model.AttendanceEventType
import com.officetrack.domain.model.ClaimItem
import com.officetrack.domain.model.ClaimsData
import com.officetrack.domain.model.DashboardData
import com.officetrack.domain.model.ExpenseCategoryOption
import com.officetrack.domain.model.ExpenseDraft
import com.officetrack.domain.model.ExpenseItem
import com.officetrack.domain.model.ExpensesData
import com.officetrack.domain.model.ProfileData
import com.officetrack.domain.model.SettingsData
import com.officetrack.domain.model.SyncStatusData
import com.officetrack.domain.model.TravelData
import com.officetrack.domain.model.TrackingSessionData
import com.officetrack.domain.model.GpsPointData
import com.officetrack.domain.model.TrackingSessionStatus
import com.officetrack.domain.model.LocationFix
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
import com.officetrack.domain.repository.TrackingRepository
import com.officetrack.domain.repository.TrackingController
import com.officetrack.domain.repository.LocationProvider
import com.officetrack.domain.repository.PhotoStorage
import com.officetrack.domain.repository.AttendanceStateMachine
import kotlinx.coroutines.delay
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.time.LocalDate
import java.util.UUID

class FakeLoginRepository : LoginRepository {
    override suspend fun signIn(username: String, password: String): Result<Unit> {
        delay(150)
        return if (username.isBlank() || password.isBlank()) {
            Result.failure(IllegalArgumentException("Enter both username and password"))
        } else {
            Result.success(Unit)
        }
    }

    override suspend fun restoreSession(): Boolean = false

    override suspend fun logout(): Result<Unit> = Result.success(Unit)

    override suspend fun revokeDevice(): Result<Unit> = Result.success(Unit)
}

class FakeDashboardRepository : DashboardRepository {
    override suspend fun load(): DashboardData {
        delay(200)
        return DashboardData(
            employeeName = "Demo Employee",
            dutyStatus = "Off duty",
            todayHours = "0h 00m",
            pendingItems = 3,
            lastSync = "Not synced",
        )
    }
}

class FakeAttendanceRepository(
    initialEvent: AttendanceEventType? = null,
) : AttendanceRepository {
    private var latestEvent = initialEvent
    val recordedEvents = mutableListOf<AttendanceEventType>()

    override suspend fun load(): AttendanceData {
        delay(200)
        val isOnDuty = latestEvent == AttendanceEventType.SIGN_IN
        return AttendanceData(
            status = if (isOnDuty) "On duty" else "Off duty",
            lastEvent = when (latestEvent) {
                AttendanceEventType.SIGN_IN -> "Signed in"
                AttendanceEventType.SIGN_OUT -> "Signed out"
                null -> "No attendance event today"
            },
        )
    }

    override suspend fun recordAttendance(
        eventType: AttendanceEventType,
        location: LocationFix,
        photoFile: File,
    ): Result<Unit> {
        delay(150)
        return runCatching {
            AttendanceStateMachine.validate(latestEvent, eventType)
            latestEvent = eventType
            recordedEvents += eventType
        }
    }
}

class FakeTravelRepository : TravelRepository {
    override suspend fun load(): TravelData {
        delay(200)
        return TravelData(
            todayDistance = "0.0 km",
            routeStatus = "No active route",
            routePoints = 0,
        )
    }

    override suspend fun loadSessions(): List<TrackingSessionData> =
        listOf(
            TrackingSessionData(
                id = "demo-session",
                employeeId = "employee-1",
                deviceId = "device-1",
                startedAt = 1_700_000_000_000L,
                endedAt = 1_700_000_003_600L,
                status = TrackingSessionStatus.CLOSED,
                pointCount = 6,
                provisionalDistanceMeters = 1_250.0,
            ),
        )

    override suspend fun loadPoints(
        sessionId: String,
    ): List<GpsPointData> = emptyList()
}

class FakeTrackingRepository : TrackingRepository {
    override suspend fun startSession(
        employeeId: String,
        deviceId: String,
    ): TrackingSessionData =
        TrackingSessionData(
            id = "demo-session",
            employeeId = employeeId,
            deviceId = deviceId,
            startedAt = 1_700_000_000_000L,
            endedAt = null,
            status = TrackingSessionStatus.ACTIVE,
            pointCount = 0,
            provisionalDistanceMeters = 0.0,
        )

    override suspend fun closeSession(sessionId: String) = Unit

    override suspend fun savePoint(
        sessionId: String,
        fix: LocationFix,
    ): GpsPointData =
        GpsPointData(
            id = "demo-point",
            sessionId = sessionId,
            sequenceNumber = 1L,
            timestamp = fix.timestamp,
            latitude = fix.latitude,
            longitude = fix.longitude,
            accuracyMeters = fix.accuracyMeters,
            speedMetersPerSecond = fix.speedMetersPerSecond,
            altitudeMeters = null,
            qualityStatus = com.officetrack.domain.model.GpsQualityStatus.ACCEPTED,
            excludedReason = null,
            distanceFromPreviousMeters = null,
            isAccepted = true,
        )

    override suspend fun getActiveSession(
        employeeId: String,
    ): TrackingSessionData? = null

    override suspend fun getSessions(
        employeeId: String,
    ): List<TrackingSessionData> = emptyList()

    override suspend fun getPoints(
        sessionId: String,
    ): List<GpsPointData> = emptyList()

    override fun observeSessions(
        employeeId: String,
    ): Flow<List<TrackingSessionData>> = flowOf(emptyList())

    override fun observePoints(
        sessionId: String,
    ): Flow<List<GpsPointData>> = flowOf(emptyList())
}

class FakeTrackingController : TrackingController {
    override suspend fun start(
        sessionId: String,
        employeeId: String,
        deviceId: String,
    ) = Unit

    override suspend fun stop() = Unit
}

class FakeExpensesRepository : ExpensesRepository {
    private val categories = listOf(
        ExpenseCategoryOption("parking", "Parking"),
        ExpenseCategoryOption("meeting", "Customer meeting"),
    )
    private val items = mutableListOf(
        ExpenseItem(
            id = "demo-parking",
            spentOn = LocalDate.now(),
            categoryId = "parking",
            categoryName = "Parking",
            amountCents = 12_000,
            currency = "INR",
            description = "",
            paymentMode = "CASH",
            receiptAttachmentId = null,
            status = "DRAFT",
            syncStatus = SyncStatus.PENDING,
            syncError = null,
        ),
        ExpenseItem(
            id = "demo-meeting",
            spentOn = LocalDate.now(),
            categoryId = "meeting",
            categoryName = "Customer meeting",
            amountCents = 35_000,
            currency = "INR",
            description = "",
            paymentMode = "UPI",
            receiptAttachmentId = null,
            status = "DRAFT",
            syncStatus = SyncStatus.PENDING,
            syncError = null,
        ),
    )

    override suspend fun load(): ExpensesData {
        delay(200)
        return ExpensesData(
            totalCents = items.sumOf { it.amountCents },
            currency = "INR",
            categories = categories,
            items = items.toList(),
        )
    }

    override suspend fun saveDraft(draft: ExpenseDraft): String {
        val id = draft.id ?: UUID.randomUUID().toString()
        val category = categories.firstOrNull { it.id == draft.categoryId }
            ?: throw IllegalArgumentException("Select a valid expense category")
        val previous = items.indexOfFirst { it.id == id }
        val item = ExpenseItem(
            id = id,
            spentOn = draft.spentOn,
            categoryId = category.id,
            categoryName = category.name,
            amountCents = draft.amountCents,
            currency = draft.currency,
            description = draft.description,
            paymentMode = draft.paymentMode,
            receiptAttachmentId = draft.receiptAttachmentId,
            status = "DRAFT",
            syncStatus = SyncStatus.PENDING,
            syncError = null,
        )
        if (previous >= 0) items[previous] = item else items.add(item)
        return id
    }

    override suspend fun deleteDraft(expenseId: String) {
        val item = items.firstOrNull { it.id == expenseId }
            ?: throw IllegalArgumentException("Expense not found")
        check(item.status == "DRAFT") { "Only draft expenses can be deleted" }
        items.remove(item)
    }
}

class FakeClaimsRepository : ClaimsRepository {
    override suspend fun load(): ClaimsData {
        delay(200)
        return ClaimsData(
            claims = emptyList(),
            candidates = emptyList(),
        )
    }

    override suspend fun saveDraft(
        claimMonth: Int,
        claimYear: Int,
        selectedItemKeys: Set<String>,
    ): String = "fake-claim"

    override suspend fun submitClaim(claimId: String) = Unit
}

class FakeProfileRepository : ProfileRepository {
    override suspend fun load(): ProfileData {
        delay(200)
        return ProfileData(
            name = "Demo Employee",
            employeeId = "EMP-001",
            department = "Operations",
            email = "employee@example.test",
        )
    }
}

class FakeSettingsRepository : SettingsRepository {
    override suspend fun load(): SettingsData {
        delay(200)
        return SettingsData(
            syncOnWifi = true,
            notificationsEnabled = true,
            locationConsent = false,
        )
    }
}

class FakeSyncRepository : SyncRepository {
    override suspend fun load(): SyncStatusData {
        delay(200)
        return SyncStatusData(
            state = "Idle",
            lastSync = "Not synced",
            pendingItems = 3,
            failedItems = 0,
        )
    }

    override suspend fun syncNow(): SyncStatusData {
        delay(300)
        return SyncStatusData(
            state = "Demo sync complete",
            lastSync = "Just now",
            pendingItems = 0,
            failedItems = 0,
        )
    }
}
