package com.officetrack.data.tracking

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.officetrack.MainActivity
import com.officetrack.R
import com.officetrack.domain.model.LocationFix
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DutyTrackingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var stateStore: TrackingStateStore
    private lateinit var repository: RoomTrackingRepository
    private var locationJob: Job? = null

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val sessionId = activeSessionId ?: return
            result.locations.forEach { location ->
                scope.launch {
                    repository.savePoint(
                        sessionId = sessionId,
                        fix = LocationFix(
                            latitude = location.latitude,
                            longitude = location.longitude,
                            accuracyMeters = location.accuracy,
                            timestamp = location.time,
                            speedMetersPerSecond = location.speed,
                        ),
                    )
                }
            }
        }
    }

    private var activeSessionId: String? = null

    override fun onCreate() {
        super.onCreate()
        stateStore = TrackingStateStore(this)
        repository = TrackingRepositoryProvider.create(this)
        createNotificationChannel()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (intent?.action == ACTION_STOP) {
            stopTracking()
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, createNotification())
        locationJob?.cancel()
        locationJob = scope.launch {
            val state = stateStore.getActive()
            val sessionId = intent?.getStringExtra(EXTRA_SESSION_ID)
                ?: state?.sessionId
            if (sessionId == null) {
                stopTracking()
                return@launch
            }
            activeSessionId = sessionId
            startLocationUpdates()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopLocationUpdates()
        scope.cancel()
        super.onDestroy()
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        if (!hasLocationPermission()) {
            stopTracking()
            return
        }
        val request = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY,
            LOCATION_INTERVAL_MILLIS,
        ).setMinUpdateIntervalMillis(LOCATION_INTERVAL_MILLIS)
            .setMinUpdateDistanceMeters(MINIMUM_DISPLACEMENT_METERS)
            .setMaxUpdateDelayMillis(MAX_UPDATE_DELAY_MILLIS)
            .build()
        LocationServices.getFusedLocationProviderClient(this)
            .requestLocationUpdates(
                request,
                locationCallback,
                mainLooper,
            )
    }

    private fun stopLocationUpdates() {
        LocationServices.getFusedLocationProviderClient(this)
            .removeLocationUpdates(locationCallback)
    }

    private fun stopTracking() {
        stopLocationUpdates()
        locationJob?.cancel()
        scope.launch {
            stateStore.clear()
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "OfficeTrack duty tracking",
            NotificationManager.IMPORTANCE_LOW,
        )
        channel.description = "Shows when duty location tracking is active"
        manager.createNotificationChannel(channel)
    }

    private fun createNotification(): Notification {
        val launchIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_officetrack_notification)
            .setContentTitle("OfficeTrack duty tracking")
            .setContentText("Location tracking is active during duty")
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    companion object {
        const val ACTION_START = "com.officetrack.action.TRACKING_START"
        const val ACTION_STOP = "com.officetrack.action.TRACKING_STOP"
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_EMPLOYEE_ID = "employee_id"
        const val EXTRA_DEVICE_ID = "device_id"

        private const val CHANNEL_ID = "officetrack_duty_tracking"
        private const val NOTIFICATION_ID = 1001
        private const val LOCATION_INTERVAL_MILLIS = 30_000L
        private const val MAX_UPDATE_DELAY_MILLIS = 60_000L
        private const val MINIMUM_DISPLACEMENT_METERS = 50f
    }
}
