package com.officetrack.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.officetrack.domain.model.TravelData
import com.officetrack.domain.model.GpsPointData
import com.officetrack.domain.model.TrackingSessionData
import com.officetrack.ui.components.OfficeTrackCard
import com.officetrack.ui.components.OfficeTrackPrimaryButton
import com.officetrack.ui.components.OfficeTrackStateContent
import com.officetrack.ui.viewmodel.OfficeTrackViewModelFactory
import com.officetrack.ui.viewmodel.TravelViewModel

@Composable
fun TravelRoute(factory: OfficeTrackViewModelFactory) {
    val viewModel = viewModel<TravelViewModel>(factory = factory)
    val uiState by viewModel.uiState.collectAsState()

    OfficeTrackStateContent(
        state = uiState.state,
        emptyTitle = "No travel data",
        emptyDescription = "Travel data will appear here.",
        onRetry = viewModel::load,
    ) { data ->
        TravelScreen(
            data = data,
            showRouteDetails = uiState.showRouteDetails,
            onToggleDetails = viewModel::toggleRouteDetails,
            sessions = uiState.sessions,
            points = uiState.points,
            selectedSessionId = uiState.selectedSessionId,
            onSelectSession = viewModel::selectSession,
        )
    }
}

@Composable
private fun TravelScreen(
    data: TravelData,
    showRouteDetails: Boolean,
    onToggleDetails: () -> Unit,
    sessions: List<TrackingSessionData>,
    points: List<GpsPointData>,
    selectedSessionId: String?,
    onSelectSession: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        OfficeTrackCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Today: ${data.todayDistance}")
                Text(data.routeStatus)
                Text("Route points: ${data.routePoints}")
            }
        }

        OfficeTrackPrimaryButton(
            text = if (showRouteDetails) "Hide route details" else "View route details",
            onClick = onToggleDetails,
        )

        if (showRouteDetails) {
            OfficeTrackCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Route history")
                    if (sessions.isEmpty()) {
                        Text("No duty routes recorded")
                    } else {
                        sessions.forEach { session ->
                            Surface(
                                onClick = { onSelectSession(session.id) },
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                color = if (selectedSessionId == session.id) {
                                    androidx.compose.material3.MaterialTheme
                                        .colorScheme.primaryContainer
                                } else {
                                    androidx.compose.material3.MaterialTheme
                                        .colorScheme.surfaceContainerLow
                                },
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = session.status.name.lowercase()
                                            .replaceFirstChar { it.uppercase() },
                                    )
                                    Text(
                                        text = "Points: ${session.pointCount}",
                                    )
                                    Text(
                                        text = "Distance: ${
                                            String.format(
                                                "%.1f",
                                                session.provisionalDistanceMeters / 1000.0,
                                            )
                                        } km",
                                    )
                                }
                            }
                        }
                    }

                    if (points.isNotEmpty()) {
                        Text("Recorded GPS points")
                        points.take(25).forEach { point ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("#${point.sequenceNumber}")
                                Text(point.qualityStatus.name)
                                Text(
                                    text = String.format(
                                        "%.5f, %.5f",
                                        point.latitude,
                                        point.longitude,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
