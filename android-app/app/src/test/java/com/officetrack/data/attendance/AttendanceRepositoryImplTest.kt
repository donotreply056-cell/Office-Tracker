package com.officetrack.data.attendance

import com.officetrack.data.auth.FakeSessionStore
import com.officetrack.data.database.entities.AttachmentEntity
import com.officetrack.data.database.entities.AttendanceEventEntity
import com.officetrack.data.repository.AttendanceStorage
import com.officetrack.domain.model.AttendanceEventType
import com.officetrack.domain.model.AttendanceTransactionResult
import com.officetrack.domain.model.EmployeeProfile
import com.officetrack.domain.model.LocationFix
import com.officetrack.domain.repository.PhotoStorage
import com.officetrack.domain.repository.TrackingController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class AttendanceRepositoryImplTest {
    private val location = LocationFix(
        latitude = 12.9716,
        longitude = 77.5946,
        accuracyMeters = 8f,
        timestamp = 1_700_000_000_000L,
    )

    @Test
    fun signInCreatesAttachmentAndAttendanceEvent() {
        kotlinx.coroutines.runBlocking {
            val storage = FakeAttendanceStorage()
            val sessionStore = FakeSessionStore()
            sessionStore.saveProfile(
                EmployeeProfile(
                    id = "employee-1",
                    name = "Demo Employee",
                    email = "employee@example.test",
                    role = "EMPLOYEE",
                ),
            )
            val photoStorage = FakePhotoStorage()
            val photo = photoStorage.createPhotoFile().apply {
                writeText("attendance-photo")
            }
            val repository = AttendanceRepositoryImpl(
                storage = storage,
                sessionStore = sessionStore,
                photoStorage = photoStorage,
                clock = FakeClock(time = 1_700_000_000_000L),
                trackingController = FakeTrackingController(),
            )

            val result = repository.recordAttendance(
                eventType = AttendanceEventType.SIGN_IN,
                location = location,
                photoFile = photo,
            )

            assertTrue(result.isSuccess)
            assertEquals("SIGN_IN", storage.savedEvent?.eventType)
            assertEquals("employee-1", storage.savedEvent?.employeeId)
            assertEquals("device-1", storage.savedEvent?.deviceId)
            assertEquals("image/jpeg", storage.savedAttachment?.mimeType)
            assertTrue(storage.savedAttachment?.checksum?.isNotBlank() == true)
            photoStorage.delete(photo)
        }
    }

    @Test
    fun duplicateSignInIsRejectedBeforeSaving() {
        kotlinx.coroutines.runBlocking {
            val storage = FakeAttendanceStorage(
                latestEventType = AttendanceEventType.SIGN_IN,
            )
            val sessionStore = authenticatedSessionStore()
            val photoStorage = FakePhotoStorage()
            val photo = photoStorage.createPhotoFile()
            val repository = AttendanceRepositoryImpl(
                storage = storage,
                sessionStore = sessionStore,
                photoStorage = photoStorage,
                clock = FakeClock(time = 1_700_000_000_000L),
                trackingController = FakeTrackingController(),
            )

            val result = repository.recordAttendance(
                eventType = AttendanceEventType.SIGN_IN,
                location = location,
                photoFile = photo,
            )

            assertFalse(result.isSuccess)
            assertEquals(null, storage.savedEvent)
            photoStorage.delete(photo)
        }
    }

    @Test
    fun signOutWithoutSignInIsRejected() {
        kotlinx.coroutines.runBlocking {
            val storage = FakeAttendanceStorage()
            val sessionStore = authenticatedSessionStore()
            val photoStorage = FakePhotoStorage()
            val photo = photoStorage.createPhotoFile()
            val repository = AttendanceRepositoryImpl(
                storage = storage,
                sessionStore = sessionStore,
                photoStorage = photoStorage,
                clock = FakeClock(time = 1_700_000_000_000L),
                trackingController = FakeTrackingController(),
            )

            val result = repository.recordAttendance(
                eventType = AttendanceEventType.SIGN_OUT,
                location = location,
                photoFile = photo,
            )

            assertFalse(result.isSuccess)
            assertEquals(null, storage.savedEvent)
            photoStorage.delete(photo)
        }
    }

    @Test
    fun signOutAfterSignInIsSaved() {
        kotlinx.coroutines.runBlocking {
            val storage = FakeAttendanceStorage(
                latestEventType = AttendanceEventType.SIGN_IN,
            )
            val sessionStore = authenticatedSessionStore()
            val photoStorage = FakePhotoStorage()
            val photo = photoStorage.createPhotoFile()
            val repository = AttendanceRepositoryImpl(
                storage = storage,
                sessionStore = sessionStore,
                photoStorage = photoStorage,
                clock = FakeClock(time = 1_700_000_000_000L),
                trackingController = FakeTrackingController(),
            )

            val result = repository.recordAttendance(
                eventType = AttendanceEventType.SIGN_OUT,
                location = location,
                photoFile = photo,
            )

            assertTrue(result.isSuccess)
            assertEquals("SIGN_OUT", storage.savedEvent?.eventType)
            photoStorage.delete(photo)
        }
    }

    private fun authenticatedSessionStore(): FakeSessionStore {
        val store = FakeSessionStore()
        store.saveProfile(
            EmployeeProfile(
                id = "employee-1",
                name = "Demo Employee",
                email = "employee@example.test",
                role = "EMPLOYEE",
            ),
        )
        return store
    }

    private class FakeAttendanceStorage(
        private val latestEventType: AttendanceEventType? = null,
    ) : AttendanceStorage {
        var savedAttachment: AttachmentEntity? = null
        var savedEvent: AttendanceEventEntity? = null

        override suspend fun getLatestAttendanceEvent(
            employeeId: String,
        ): AttendanceEventEntity? {
            val eventType = latestEventType ?: return null
            return AttendanceEventEntity(
                id = "latest",
                employeeId = employeeId,
                deviceId = "device-1",
                eventType = eventType.name,
                deviceTimestamp = 1_700_000_000_000L,
                timezone = "UTC",
                latitude = 0.0,
                longitude = 0.0,
                accuracy = 1f,
                photoAttachmentId = null,
                syncMetadata = com.officetrack.data.database.entities.SyncMetadata(
                    createdAt = 1_700_000_000_000L,
                    updatedAt = 1_700_000_000_000L,
                    syncStatus = com.officetrack.domain.model.SyncStatus.PENDING,
                ),
            )
        }

        override suspend fun saveAttendanceTransaction(
            attachment: AttachmentEntity,
            event: AttendanceEventEntity,
        ): AttendanceTransactionResult {
            savedAttachment = attachment
            savedEvent = event
            return AttendanceTransactionResult(
                eventId = event.id,
                employeeId = event.employeeId,
                deviceId = event.deviceId,
                trackingSessionId = if (
                    event.eventType == AttendanceEventType.SIGN_IN.name
                ) {
                    "session-1"
                } else {
                    null
                },
            )
        }
    }

    private class FakeClock(
        private val time: Long,
    ) : com.officetrack.domain.repository.Clock {
        override fun now(): Long = time
    }

    private class FakeTrackingController : TrackingController {
        override suspend fun start(
            sessionId: String,
            employeeId: String,
            deviceId: String,
        ) = Unit

        override suspend fun stop() = Unit
    }
}
