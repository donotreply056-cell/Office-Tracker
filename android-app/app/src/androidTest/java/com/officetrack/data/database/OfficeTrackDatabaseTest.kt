package com.officetrack.data.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.officetrack.data.database.entities.AttachmentEntity
import com.officetrack.data.database.entities.AttendanceEventEntity
import com.officetrack.data.database.entities.DeviceEntity
import com.officetrack.data.database.entities.EmployeeEntity
import com.officetrack.data.database.entities.SyncMetadata
import com.officetrack.data.repository.RoomOfficeTrackRepository
import com.officetrack.data.tracking.RoomTrackingRepository
import com.officetrack.domain.model.LocationFix
import com.officetrack.domain.model.SyncStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfficeTrackDatabaseTest {
    private lateinit var context: Context
    private lateinit var database: OfficeTrackDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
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
    fun repositorySavesAttendanceAndDurableQueueInOneTransaction() {
        runBlocking {
            val now = 1_700_000_000_000L
            database.employeeDao().upsert(
                EmployeeEntity(
                    id = "employee-1",
                    employeeCode = "EMP-001",
                    name = "Demo Employee",
                    email = "employee@example.test",
                    role = "EMPLOYEE",
                    departmentId = null,
                    syncMetadata = syncMetadata(now),
                ),
            )
            database.deviceDao().upsert(
                DeviceEntity(
                    id = "device-1",
                    installationId = "installation-1",
                    status = "ACTIVE",
                    lastSeenAt = now,
                    syncMetadata = syncMetadata(now),
                ),
            )
            val repository = RoomOfficeTrackRepository(
                database = database,
                nowProvider = { now },
            )

            repository.saveAttendanceTransaction(
                AttachmentEntity(
                    id = "attachment-1",
                    fileUri = "file:///attendance.jpg",
                    mimeType = "image/jpeg",
                    checksum = "checksum",
                    sizeBytes = 1024L,
                    syncMetadata = syncMetadata(now),
                ),
                AttendanceEventEntity(
                    id = "attendance-1",
                    employeeId = "employee-1",
                    deviceId = "device-1",
                    eventType = "SIGN_IN",
                    deviceTimestamp = now,
                    timezone = "Asia/Kolkata",
                    latitude = 12.9716,
                    longitude = 77.5946,
                    accuracy = 8f,
                    photoAttachmentId = "attachment-1",
                    syncMetadata = syncMetadata(now),
                ),
            )

            assertNotNull(
                database.attendanceEventDao().getById("attendance-1"),
            )
            assertNotNull(
                database.attachmentDao().getById("attachment-1"),
            )
            val pending = repository.pendingQueueItems(limit = 10)
            assertEquals(3, pending.size)
            assertEquals(
                listOf(
                    "ATTACHMENT",
                    "ATTENDANCE_EVENT",
                    "TRACKING_SESSION",
                ),
                pending.map { it.entityType },
            )
            assertEquals(
                listOf(30, 20, 10),
                pending.map { it.priority },
            )
            assertEquals(
                setOf("PENDING"),
                pending.map { it.status }.toSet(),
            )
        }
    }

    @Test
    fun queueSurvivesDatabaseCloseAndReopen() {
        runBlocking {
            context.deleteDatabase(TEST_DB)
            val now = 1_700_000_000_000L
            val first = Room.databaseBuilder(
                context,
                OfficeTrackDatabase::class.java,
                TEST_DB,
            ).addMigrations(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
            ).build()
            val repository = RoomOfficeTrackRepository(
                database = first,
                nowProvider = { now },
            )

            repository.saveEmployee(
                EmployeeEntity(
                    id = "employee-1",
                    employeeCode = "EMP-001",
                    name = "Demo Employee",
                    email = "employee@example.test",
                    role = "EMPLOYEE",
                    departmentId = null,
                    syncMetadata = syncMetadata(now),
                ),
            )
            first.close()

            val reopened = Room.databaseBuilder(
                context,
                OfficeTrackDatabase::class.java,
                TEST_DB,
            ).addMigrations(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
            ).build()
            val pending = reopened.syncQueueItemDao().getPending(
                now = now,
                limit = 10,
            )

            assertEquals(1, pending.size)
            assertEquals("employee-1", pending.single().entityId)
            reopened.close()
            context.deleteDatabase(TEST_DB)
        }
    }

    @Test
    fun trackingRepositoryPersistsAcceptedPointsAndQueue() {
            runBlocking {
                val now = 1_700_000_000_000L
                database.employeeDao().upsert(
                    EmployeeEntity(
                        id = "employee-1",
                        employeeCode = "EMP-001",
                        name = "Demo Employee",
                        email = "employee@example.test",
                        role = "EMPLOYEE",
                        departmentId = null,
                        syncMetadata = syncMetadata(now),
                    ),
                )
                database.deviceDao().upsert(
                    DeviceEntity(
                        id = "device-1",
                        installationId = "installation-1",
                        status = "ACTIVE",
                        lastSeenAt = now,
                        syncMetadata = syncMetadata(now),
                    ),
                )
                val repository = RoomTrackingRepository(
                    database = database,
                    nowProvider = { now },
                )
                val session = repository.startSession(
                    employeeId = "employee-1",
                    deviceId = "device-1",
                )

                repository.savePoint(
                    sessionId = session.id,
                    fix = LocationFix(
                        latitude = 12.9716,
                        longitude = 77.5946,
                        accuracyMeters = 8f,
                        timestamp = now,
                    ),
                )
                repository.savePoint(
                    sessionId = session.id,
                    fix = LocationFix(
                        latitude = 12.9800,
                        longitude = 77.6000,
                        accuracyMeters = 8f,
                        timestamp = now + 30_000L,
                    ),
                )
                val trackingQueue = database.syncQueueItemDao().getByEntity(
                    session.id,
                    "TRACKING_SESSION",
                    "UPSERT",
                )
                repository.closeSession(session.id)
                val closeQueue = database.syncQueueItemDao().getByEntity(
                    session.id,
                    "TRACKING_SESSION_CLOSE",
                    "CLOSE",
                )
                val updatedTrackingQueue = database.syncQueueItemDao().getByEntity(
                    session.id,
                    "TRACKING_SESSION",
                    "UPSERT",
                )
                assertEquals(trackingQueue?.id, updatedTrackingQueue?.id)
                assertNotNull(closeQueue)

                val points = repository.getPoints(session.id)
                assertEquals(2, points.size)
                assertEquals(1L, points[0].sequenceNumber)
                assertEquals(2L, points[1].sequenceNumber)
                assertEquals(
                    4,
                    database.syncQueueItemDao().getPending(
                        now = now,
                        limit = 10,
                    ).size,
                )
            }
        }

    private fun syncMetadata(now: Long): SyncMetadata {
        return SyncMetadata(
            createdAt = now,
            updatedAt = now,
            syncStatus = SyncStatus.PENDING,
        )
    }

    companion object {
        private const val TEST_DB = "officetrack-repository-test.db"
    }
}
