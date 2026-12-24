package com.officetrack.data.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.officetrack.data.database.OfficeTrackDatabase
import com.officetrack.data.database.entities.SyncQueueItemEntity
import com.officetrack.domain.model.EmployeeProfile
import com.officetrack.domain.model.StoredAuthTokens
import com.officetrack.domain.repository.SessionStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomSyncRepositoryTest {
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
    fun loadReportsFailedItemsAndTheirReasons() = runBlocking {
        val now = 1_800_000_000_000L
        database.syncQueueItemDao().upsert(
            SyncQueueItemEntity(
                id = "attendance-queue",
                entityId = "attendance-event",
                entityType = "ATTENDANCE_EVENT",
                operation = "UPSERT",
                priority = 10,
                retryCount = 0,
                nextRetryAt = null,
                status = "CONFLICT",
                lastError = "Duty session is already active",
                createdAt = now,
                updatedAt = now,
            ),
        )
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = RoomSyncRepository(context, database, TestSessionStore())

        val status = repository.load()

        assertEquals("Synchronization errors", status.state)
        assertEquals(0, status.pendingItems)
        assertEquals(1, status.failedItems)
        assertEquals(listOf("Duty session is already active"), status.failureMessages)
    }

    @Test
    fun manualSyncRequeuesFailedItemsWithoutDiscardingTheirError() = runBlocking {
        val now = 1_800_000_000_000L
        database.syncQueueItemDao().upsert(
            SyncQueueItemEntity(
                id = "attendance-queue",
                entityId = "attendance-event",
                entityType = "ATTENDANCE_EVENT",
                operation = "UPSERT",
                priority = 10,
                retryCount = 0,
                nextRetryAt = null,
                status = "CONFLICT",
                lastError = "Duty session is already active",
                createdAt = now,
                updatedAt = now,
            ),
        )
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = RoomSyncRepository(context, database, TestSessionStore())

        assertEquals(1, repository.requeueTerminalFailures())

        val queueItem = database.syncQueueItemDao().getById("attendance-queue")
        val status = repository.load()
        assertEquals("PENDING", queueItem?.status)
        assertEquals("Duty session is already active", queueItem?.lastError)
        assertEquals(1, status.pendingItems)
        assertEquals(0, status.failedItems)
        assertEquals(listOf("Duty session is already active"), status.failureMessages)
    }

    private class TestSessionStore : SessionStore {
        override fun getAccessToken(): String? = null
        override fun getRefreshToken(): String? = null
        override fun getDeviceId(): String = "device-1"
        override fun getProfile(): EmployeeProfile? = null
        override fun hasSession(): Boolean = false
        override fun isAccessTokenExpired(now: Long): Boolean = true
        override fun saveTokens(tokens: StoredAuthTokens) = Unit
        override fun saveProfile(profile: EmployeeProfile) = Unit
        override fun clearCredentials() = Unit
        override suspend fun saveServerAuthAt(timestamp: Long) = Unit
        override suspend fun isOfflineGraceValid(now: Long): Boolean = false
        override suspend fun clear() = Unit
    }
}
