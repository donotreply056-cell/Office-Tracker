package com.officetrack.data.attendance

import android.annotation.SuppressLint
import android.content.Context
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.officetrack.domain.model.LocationFix
import com.officetrack.domain.repository.LocationProvider
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

class FusedLocationProviderImpl(
    context: Context,
) : LocationProvider {
    private val client = LocationServices.getFusedLocationProviderClient(context)

    @SuppressLint("MissingPermission")
    override suspend fun getCurrentLocation(): LocationFix? =
        suspendCancellableCoroutine { continuation ->
            val tokenSource = com.google.android.gms.tasks.CancellationTokenSource()
            continuation.invokeOnCancellation {
                tokenSource.cancel()
            }
            client.getCurrentLocation(
                Priority.PRIORITY_HIGH_ACCURACY,
                tokenSource.token,
            ).addOnSuccessListener { location ->
                if (location == null) {
                    continuation.resume(null)
                } else {
                    continuation.resume(
                        LocationFix(
                            latitude = location.latitude,
                            longitude = location.longitude,
                            accuracyMeters = location.accuracy,
                            timestamp = location.time,
                            speedMetersPerSecond = location.speed,
                        ),
                    )
                }
            }.addOnFailureListener { exception ->
                continuation.cancel(exception)
            }
        }
}
