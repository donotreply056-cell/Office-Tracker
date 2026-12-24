package com.officetrack.domain.model

data class DashboardData(
    val employeeName: String,
    val dutyStatus: String,
    val todayHours: String,
    val pendingItems: Int,
    val lastSync: String,
    val tasks: List<DayTask> = emptyList(),
)

data class DayTask(
    val id: String,
    val title: String,
    val description: String,
    val taskDate: String,
    val priority: String,
    val status: String,
)

data class AttendanceData(
    val status: String,
    val lastEvent: String,
)

data class TravelData(
    val todayDistance: String,
    val routeStatus: String,
    val routePoints: Int,
)

data class ClaimItem(
    val id: String,
    val sourceType: String,
    val description: String,
    val amountCents: Long,
    val currency: String,
    val receiptAttachmentId: String? = null,
)

data class ClaimPayment(
    val id: String,
    val amountCents: Long,
    val currency: String,
    val paidOn: String,
    val reference: String,
)

data class ClaimSummary(
    val id: String,
    val claimMonth: Int,
    val claimYear: Int,
    val status: String,
    val totalAmountCents: Long,
    val currency: String?,
    val submittedAt: Long?,
    val rejectionComment: String?,
    val syncStatus: SyncStatus,
    val syncError: String?,
    val items: List<ClaimItem>,
    val payments: List<ClaimPayment>,
)

data class ClaimCandidate(
    val selectionKey: String,
    val sourceType: String,
    val referenceId: String,
    val date: String,
    val description: String,
    val amountCents: Long,
    val currency: String,
    val receiptAttachmentId: String? = null,
)

data class ClaimsData(
    val claims: List<ClaimSummary>,
    val candidates: List<ClaimCandidate>,
    val isShowingCachedData: Boolean = false,
)

data class ProfileData(
    val name: String,
    val employeeId: String,
    val department: String,
    val email: String,
)

data class SettingsData(
    val syncOnWifi: Boolean,
    val notificationsEnabled: Boolean,
    val locationConsent: Boolean,
)

data class SyncStatusData(
    val state: String,
    val lastSync: String,
    val pendingItems: Int,
    val failedItems: Int = 0,
    val failureMessages: List<String> = emptyList(),
)
