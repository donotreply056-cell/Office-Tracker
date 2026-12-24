package com.officetrack.navigation

import com.officetrack.domain.model.AttendanceEventType
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Place
import androidx.compose.ui.graphics.vector.ImageVector

object OfficeTrackRoutes {
    const val LOGIN = "login"
    const val DASHBOARD = "dashboard"
    const val ATTENDANCE = "attendance"
    const val ATTENDANCE_CAMERA = "attendance_camera/{eventType}"
    const val TRAVEL = "travel"
    const val EXPENSES = "expenses"
    const val CLAIMS = "claims"
    const val PROFILE = "profile"
    const val SETTINGS = "settings"
    const val SYNC = "sync"
    const val MORE = "more"

    fun attendanceCameraRoute(eventType: AttendanceEventType): String =
        "attendance_camera/${eventType.name}"

    val topLevelRoutes = setOf(
        DASHBOARD,
        ATTENDANCE,
        TRAVEL,
        EXPENSES,
        MORE,
    )

    val nestedRoutes = setOf(
        CLAIMS,
        PROFILE,
        SETTINGS,
        SYNC,
        ATTENDANCE_CAMERA,
    )

    fun titleFor(route: String?): String {
        return when (route) {
            DASHBOARD -> "Dashboard"
            ATTENDANCE -> "Attendance"
            ATTENDANCE_CAMERA -> "Attendance camera"
            TRAVEL -> "Travel"
            EXPENSES -> "Expenses"
            CLAIMS -> "Monthly claims"
            PROFILE -> "Profile"
            SETTINGS -> "Settings"
            SYNC -> "Sync status"
            MORE -> "More"
            else -> "OfficeTrack"
        }
    }
}

data class TopLevelDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

val topLevelDestinations = listOf(
    TopLevelDestination(
        OfficeTrackRoutes.DASHBOARD,
        "Dashboard",
        Icons.Filled.Home,
    ),
    TopLevelDestination(
        OfficeTrackRoutes.ATTENDANCE,
        "Attendance",
        Icons.Filled.CheckCircle,
    ),
    TopLevelDestination(
        OfficeTrackRoutes.TRAVEL,
        "Travel",
        Icons.Filled.Place,
    ),
    TopLevelDestination(
        OfficeTrackRoutes.EXPENSES,
        "Expenses",
        Icons.AutoMirrored.Filled.ReceiptLong,
    ),
    TopLevelDestination(
        OfficeTrackRoutes.MORE,
        "More",
        Icons.Filled.MoreHoriz,
    ),
)
