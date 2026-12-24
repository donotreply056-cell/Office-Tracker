package com.officetrack.data.tracking

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.officetrack.domain.repository.TrackingController

class AndroidTrackingController(
    private val context: Context,
    private val stateStore: TrackingStateStore =
        TrackingStateStore(context),
) : TrackingController {
    override suspend fun start(
        sessionId: String,
        employeeId: String,
        deviceId: String,
    ) {
        if (!hasLocationPermission()) {
            throw SecurityException(
                "Location permission is required for duty tracking",
            )
        }
        stateStore.setActive(
            ActiveTrackingState(
                sessionId = sessionId,
                employeeId = employeeId,
                deviceId = deviceId,
                startedAt = System.currentTimeMillis(),
            ),
        )
        try {
            ContextCompat.startForegroundService(
                context,
                Intent(context, DutyTrackingService::class.java).apply {
                    action = DutyTrackingService.ACTION_START
                    putExtra(DutyTrackingService.EXTRA_SESSION_ID, sessionId)
                    putExtra(DutyTrackingService.EXTRA_EMPLOYEE_ID, employeeId)
                    putExtra(DutyTrackingService.EXTRA_DEVICE_ID, deviceId)
                },
            )
        } catch (exception: Exception) {
            stateStore.clear()
            throw exception
        }
    }

    override suspend fun stop() {
        stateStore.clear()
        context.stopService(
            Intent(context, DutyTrackingService::class.java),
        )
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
}
