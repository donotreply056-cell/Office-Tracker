package com.officetrack.domain.repository

import com.officetrack.domain.model.AttendanceEventType
import com.officetrack.domain.model.AttendanceData
import com.officetrack.domain.model.ClaimsData
import com.officetrack.domain.model.DashboardData
import com.officetrack.domain.model.ExpenseDraft
import com.officetrack.domain.model.ExpensesData
import com.officetrack.domain.model.ProfileData
import com.officetrack.domain.model.SettingsData
import com.officetrack.domain.model.SyncStatusData
import com.officetrack.domain.model.TravelData
import com.officetrack.domain.model.TrackingSessionData
import com.officetrack.domain.model.GpsPointData
import com.officetrack.domain.model.LocationFix
import java.io.File

interface LoginRepository {
    suspend fun signIn(username: String, password: String): Result<Unit>
    suspend fun restoreSession(): Boolean
    suspend fun logout(): Result<Unit>
    suspend fun revokeDevice(): Result<Unit>
}

interface DashboardRepository {
    suspend fun load(): DashboardData
}

interface AttendanceRepository {
    suspend fun load(): AttendanceData
    suspend fun recordAttendance(
        eventType: AttendanceEventType,
        location: LocationFix,
        photoFile: File,
    ): Result<Unit>
}

interface TravelRepository {
    suspend fun load(): TravelData
    suspend fun loadSessions(): List<TrackingSessionData>
    suspend fun loadPoints(sessionId: String): List<GpsPointData>
}

interface ExpensesRepository {
    suspend fun load(): ExpensesData
    suspend fun saveDraft(draft: ExpenseDraft): String
    suspend fun deleteDraft(expenseId: String)
}

interface ClaimsRepository {
    suspend fun load(): ClaimsData
    suspend fun saveDraft(
        claimMonth: Int,
        claimYear: Int,
        selectedItemKeys: Set<String>,
    ): String
    suspend fun submitClaim(claimId: String)
}

interface ProfileRepository {
    suspend fun load(): ProfileData
}

interface SettingsRepository {
    suspend fun load(): SettingsData
}

interface SyncRepository {
    suspend fun load(): SyncStatusData
    suspend fun syncNow(): SyncStatusData
}
