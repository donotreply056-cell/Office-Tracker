package com.officetrack.data.repository

import com.officetrack.data.database.OfficeTrackDatabase
import com.officetrack.data.tasks.TaskApi
import com.officetrack.domain.model.AttendanceEventType
import com.officetrack.domain.model.DashboardData
import com.officetrack.domain.model.DayTask
import com.officetrack.domain.repository.DashboardRepository
import com.officetrack.domain.repository.SessionStore
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class RoomDashboardRepository(
    private val database: OfficeTrackDatabase,
    private val sessionStore: SessionStore,
    private val taskApi: TaskApi? = null,
    private val nowProvider: () -> Long = System::currentTimeMillis,
    private val zoneId: ZoneId = ZoneId.systemDefault(),
) : DashboardRepository {
    override suspend fun load(): DashboardData {
        val profile = sessionStore.getProfile()
            ?: throw IllegalStateException("Employee profile is unavailable")
        val now = nowProvider()
        val dayStart = Instant.ofEpochMilli(now)
            .atZone(zoneId)
            .toLocalDate()
            .atStartOfDay(zoneId)
            .toInstant()
            .toEpochMilli()
        val attendanceEvent = database.attendanceEventDao()
            .getLatestByEmployee(profile.id)
        val eventType = attendanceEvent?.let {
            AttendanceEventType.fromString(it.eventType)
        }
        val sessions = database.trackingSessionDao()
            .getOverlappingEmployeeSessions(profile.id, dayStart, now)
        val workedMillis = sessions.fold(0L) { total, session ->
            val start = maxOf(session.startedAt, dayStart)
            val end = minOf(session.endedAt ?: now, now)
            Math.addExact(total, (end - start).coerceAtLeast(0L))
        }
        val workedMinutes = workedMillis / MILLIS_PER_MINUTE
        val lastSyncAt = database.syncAttemptLogDao()
            .getLatestSuccessfulAttemptAt()
        val pendingItems =
            database.syncQueueItemDao().countUnfinished() +
                database.syncQueueItemDao().countFailed()

        val tasks = if (taskApi != null) {
            try {
                val localDate = Instant.ofEpochMilli(now).atZone(zoneId).toLocalDate().toString()
                taskApi.myTasks(localDate).map {
                    DayTask(
                        id = it.id,
                        title = it.title,
                        description = it.description,
                        taskDate = it.taskDate,
                        priority = it.priority,
                        status = it.status,
                    )
                }
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }

        return DashboardData(
            employeeName = profile.name,
            dutyStatus = if (eventType == AttendanceEventType.SIGN_IN) {
                "On duty"
            } else {
                "Off duty"
            },
            todayHours = String.format(
                Locale.getDefault(),
                "%dh %02dm",
                workedMinutes / MINUTES_PER_HOUR,
                workedMinutes % MINUTES_PER_HOUR,
            ),
            pendingItems = pendingItems,
            lastSync = lastSyncAt?.let {
                SimpleDateFormat("d MMM, h:mm a", Locale.getDefault())
                    .apply { timeZone = TimeZone.getTimeZone(zoneId) }
                    .format(Date(it))
            } ?: "Not synced yet",
            tasks = tasks,
        )
    }

    private companion object {
        const val MILLIS_PER_MINUTE = 60_000L
        const val MINUTES_PER_HOUR = 60L
    }
}
