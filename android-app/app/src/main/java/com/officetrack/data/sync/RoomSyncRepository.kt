package com.officetrack.data.sync

import android.content.Context
import com.officetrack.data.database.OfficeTrackDatabase
import com.officetrack.domain.model.SyncStatusData
import com.officetrack.domain.repository.SessionStore
import com.officetrack.domain.repository.SyncRepository
import java.text.DateFormat
import java.util.Date

class RoomSyncRepository(
    private val context: Context,
    private val database: OfficeTrackDatabase,
    private val sessionStore: SessionStore,
) : SyncRepository {
    override suspend fun load(): SyncStatusData {
        val unfinished = database.syncQueueItemDao().countUnfinished()
        val failed = database.syncQueueItemDao().countFailed()
        val failureMessages = database.syncQueueItemDao()
            .getRecentSyncErrors()
            .distinct()
            .take(MAX_FAILURE_MESSAGES)
        val latestSync = database.syncAttemptLogDao().getLatestAttemptAt()
            ?.let { DateFormat.getDateTimeInstance().format(Date(it)) }
            ?: "Not synced"
        val device = database.deviceDao().getByInstallationId(sessionStore.getDeviceId())
        val state = when {
            device?.status == "PENDING" -> "Device approval pending"
            device?.status == "REVOKED" -> "Device revoked"
            !sessionStore.hasSession() && unfinished > 0 -> "Sign in to synchronize"
            unfinished > 0 -> "Waiting to synchronize"
            failed > 0 -> "Synchronization errors"
            else -> "Idle"
        }
        return SyncStatusData(
            state = state,
            lastSync = latestSync,
            pendingItems = unfinished,
            failedItems = failed,
            failureMessages = failureMessages,
        )
    }

    override suspend fun syncNow(): SyncStatusData {
        if (!sessionStore.hasSession()) {
            return load().copy(state = "Sign in to synchronize")
        }
        requeueTerminalFailures()
        SyncWorkScheduler.enqueue(context, replaceExisting = true)
        return load().copy(state = "Queued for synchronization")
    }

    internal suspend fun requeueTerminalFailures(): Int =
        database.syncQueueItemDao().requeueTerminalFailures(System.currentTimeMillis())

    private companion object {
        const val MAX_FAILURE_MESSAGES = 3
    }
}
