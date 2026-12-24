package com.officetrack.data.travel

import com.officetrack.domain.model.GpsPointData
import com.officetrack.domain.model.TrackingSessionData
import com.officetrack.domain.model.TravelData
import com.officetrack.domain.repository.SessionStore
import com.officetrack.domain.repository.TrackingRepository
import com.officetrack.domain.repository.TravelRepository

class RoomTravelRepository(
    private val trackingRepository: TrackingRepository,
    private val sessionStore: SessionStore,
) : TravelRepository {
    override suspend fun load(): TravelData {
        val profile = sessionStore.getProfile()
            ?: return TravelData(
                todayDistance = "0.0 km",
                routeStatus = "No active route",
                routePoints = 0,
            )
        val active = trackingRepository.getActiveSession(profile.id)
        val sessions = trackingRepository.getSessions(profile.id)
        val today = sessions.firstOrNull()
        return TravelData(
            todayDistance = formatDistance(
                today?.provisionalDistanceMeters ?: 0.0,
            ),
            routeStatus = if (active != null) {
                "Active route"
            } else {
                "No active route"
            },
            routePoints = active?.pointCount ?: 0,
        )
    }

    override suspend fun loadSessions(): List<TrackingSessionData> {
        val profile = sessionStore.getProfile() ?: return emptyList()
        return trackingRepository.getSessions(profile.id)
    }

    override suspend fun loadPoints(
        sessionId: String,
    ): List<GpsPointData> =
        trackingRepository.getPoints(sessionId)

    private fun formatDistance(meters: Double): String =
        String.format("%.1f km", meters / 1000.0)
}
