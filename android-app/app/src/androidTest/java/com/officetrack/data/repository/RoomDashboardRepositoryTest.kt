package com.officetrack.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.officetrack.data.database.OfficeTrackDatabase
import com.officetrack.data.database.entities.AttendanceEventEntity
import com.officetrack.data.database.entities.DeviceEntity
import com.officetrack.data.database.entities.EmployeeEntity
import com.officetrack.data.database.entities.SyncAttemptLogEntity
import com.officetrack.data.database.entities.SyncMetadata
import com.officetrack.data.database.entities.SyncQueueItemEntity
import com.officetrack.data.database.entities.TrackingSessionEntity
import com.officetrack.domain.model.EmployeeProfile
import com.officetrack.domain.model.StoredAuthTokens
import com.officetrack.domain.model.SyncStatus
import com.officetrack.domain.repository.SessionStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.ZoneId
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@RunWith(AndroidJUnit4::class)
class RoomDashboardRepositoryTest {
    private lateinit var database: OfficeTrackDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(
            context,
            OfficeTrackDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun dashboardUsesSavedEmployeeDutySessionAndSyncData() = runBlocking {
        val zoneId = ZoneId.of("UTC")
        val dayStart = Instant.parse("2026-12-23T00:00:00Z").toEpochMilli()
        val now = Instant.parse("2026-12-23T18:00:00Z").toEpochMilli()
        database.employeeDao().upsert(
            EmployeeEntity(
                id = EMPLOYEE_ID,
                employeeCode = "EMP-001",
                name = "Priya Employee",
                email = "priya@example.test",
                role = "EMPLOYEE",
                departmentId = null,
                syncMetadata = metadata(now),
            ),
        )
        database.deviceDao().upsert(
            DeviceEntity(
                id = DEVICE_ID,
                installationId = DEVICE_ID,
                status = "ACTIVE",
                lastSeenAt = now,
                syncMetadata = metadata(now),
            ),
        )
        database.attendanceEventDao().upsert(
            AttendanceEventEntity(
                id = "event-out",
                employeeId = EMPLOYEE_ID,
                deviceId = DEVICE_ID,
                eventType = "SIGN_OUT",
                deviceTimestamp = Instant.parse("2026-12-23T17:00:00Z").toEpochMilli(),
                timezone = "UTC",
                latitude = 0.0,
                longitude = 0.0,
                accuracy = 5f,
                photoAttachmentId = null,
                syncMetadata = metadata(now),
            ),
        )
        database.trackingSessionDao().upsert(
            TrackingSessionEntity(
                id = "session-1",
                employeeId = EMPLOYEE_ID,
                deviceId = DEVICE_ID,
                startedAt = Instant.parse("2026-12-23T09:00:00Z").toEpochMilli(),
                endedAt = Instant.parse("2026-12-23T17:00:00Z").toEpochMilli(),
                status = "CLOSED",
                syncMetadata = metadata(now),
            ),
        )
        database.syncQueueItemDao().upsert(
            SyncQueueItemEntity(
                id = "queue-1",
                entityId = "event-out",
                entityType = "ATTENDANCE_EVENT",
                operation = "UPSERT",
                priority = 1,
                retryCount = 0,
                nextRetryAt = null,
                status = "SYNCED",
                lastError = null,
                createdAt = now,
                updatedAt = now,
            ),
        )
        database.syncAttemptLogDao().insert(
            SyncAttemptLogEntity(
                id = "sync-1",
                queueItemId = "queue-1",
                attemptedAt = Instant.parse("2026-12-23T17:30:00Z").toEpochMilli(),
                result = "SYNCED",
                errorMessage = null,
            ),
        )

        val dashboard = RoomDashboardRepository(
            database = database,
            sessionStore = TestSessionStore(),
            nowProvider = { now },
            zoneId = zoneId,
        ).load()

        assertEquals("Priya Employee", dashboard.employeeName)
        assertEquals("Off duty", dashboard.dutyStatus)
        assertEquals("8h 00m", dashboard.todayHours)
        assertEquals(0, dashboard.pendingItems)
        val expectedLastSync = SimpleDateFormat(
            "d MMM, h:mm a",
            Locale.getDefault(),
        ).apply {
            timeZone = TimeZone.getTimeZone(zoneId)
        }.format(Date(Instant.parse("2026-12-23T17:30:00Z").toEpochMilli()))
        assertEquals(expectedLastSync, dashboard.lastSync)
    }

    private fun metadata(now: Long) = SyncMetadata(
        createdAt = now,
        updatedAt = now,
        syncStatus = SyncStatus.SYNCED,
    )

    private class TestSessionStore : SessionStore {
        override fun getAccessToken(): String? = null
        override fun getRefreshToken(): String? = null
        override fun getDeviceId(): String = DEVICE_ID
        override fun getProfile() = EmployeeProfile(
            id = EMPLOYEE_ID,
            name = "Priya Employee",
            email = "priya@example.test",
            role = "EMPLOYEE",
        )
        override fun hasSession(): Boolean = false
        override fun isAccessTokenExpired(now: Long): Boolean = true
        override fun saveTokens(tokens: StoredAuthTokens) = Unit
        override fun saveProfile(profile: EmployeeProfile) = Unit
        override fun clearCredentials() = Unit
        override suspend fun saveServerAuthAt(timestamp: Long) = Unit
        override suspend fun isOfflineGraceValid(now: Long): Boolean = false
        override suspend fun clear() = Unit
    }

    private companion object {
        const val EMPLOYEE_ID = "employee-1"
        const val DEVICE_ID = "device-1"
    }
}
