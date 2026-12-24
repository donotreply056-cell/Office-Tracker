package com.officetrack.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.officetrack.navigation.OfficeTrackRoutes
import com.officetrack.ui.components.OfficeTrackCard
import com.officetrack.ui.components.OfficeTrackSecondaryButton
import com.officetrack.ui.viewmodel.LoginViewModel
import com.officetrack.ui.viewmodel.OfficeTrackViewModelFactory

@Composable
fun MoreRoute(
    factory: OfficeTrackViewModelFactory,
    onNavigate: (String) -> Unit,
    onLoggedOut: () -> Unit,
) {
    val viewModel = viewModel<LoginViewModel>(factory = factory)
    val uiState by viewModel.uiState.collectAsState()

    LaunchedEffect(uiState.logoutCompleted) {
        if (uiState.logoutCompleted) {
            onLoggedOut()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("More OfficeTrack features")

        OfficeTrackCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OfficeTrackSecondaryButton(
                    text = "Claims",
                    onClick = { onNavigate(OfficeTrackRoutes.CLAIMS) },
                )
                OfficeTrackSecondaryButton(
                    text = "Profile",
                    onClick = { onNavigate(OfficeTrackRoutes.PROFILE) },
                )
                OfficeTrackSecondaryButton(
                    text = "Settings",
                    onClick = { onNavigate(OfficeTrackRoutes.SETTINGS) },
                )
                OfficeTrackSecondaryButton(
                    text = "Sync status",
                    onClick = { onNavigate(OfficeTrackRoutes.SYNC) },
                )
                OfficeTrackSecondaryButton(
                    text = if (uiState.isSubmitting) "Signing out..." else "Sign out",
                    onClick = viewModel::logout,
                )
                OfficeTrackSecondaryButton(
                    text = "Revoke device",
                    onClick = viewModel::revokeDevice,
                )
            }
        }

        uiState.errorMessage?.let { message ->
            Text(message)
        }
    }
}
