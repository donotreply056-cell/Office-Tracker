package com.officetrack.data.tracking

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.officetrack.data.auth.SecureSessionStore
import com.officetrack.data.database.OfficeTrackDatabaseProvider

object TrackingRecovery {
    suspend fun recover(context: Context) {
        if (!hasLocationPermission(context)) {
            return
        }
        val stateStore = TrackingStateStore(context)
        val storedState = stateStore.getActive()
        val controller = AndroidTrackingController(context, stateStore)
        if (storedState != null) {
            controller.start(
                sessionId = storedState.sessionId,
                employeeId = storedState.employeeId,
                deviceId = storedState.deviceId,
            )
            return
        }

        val profile = SecureSessionStore(context).getProfile() ?: return
        val activeSession = OfficeTrackDatabaseProvider.get(context)
            .trackingSessionDao()
            .getActiveByEmployee(profile.id)
            ?: return
        stateStore.setActive(
            ActiveTrackingState(
                sessionId = activeSession.id,
                employeeId = activeSession.employeeId,
                deviceId = activeSession.deviceId,
                startedAt = activeSession.startedAt,
            ),
        )
        controller.start(
            sessionId = activeSession.id,
            employeeId = activeSession.employeeId,
            deviceId = activeSession.deviceId,
        )
    }

    private fun hasLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
}
