package com.officetrack.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.officetrack.domain.model.ProfileData
import com.officetrack.ui.components.OfficeTrackCard
import com.officetrack.ui.components.OfficeTrackPrimaryButton
import com.officetrack.ui.components.OfficeTrackSecondaryButton
import com.officetrack.ui.components.OfficeTrackStateContent
import com.officetrack.ui.viewmodel.OfficeTrackViewModelFactory
import com.officetrack.ui.viewmodel.ProfileViewModel

@Composable
fun ProfileRoute(factory: OfficeTrackViewModelFactory) {
    val viewModel = viewModel<ProfileViewModel>(factory = factory)
    val uiState by viewModel.uiState.collectAsState()

    OfficeTrackStateContent(
        state = uiState.state,
        emptyTitle = "No profile",
        emptyDescription = "Profile data will appear here.",
        onRetry = viewModel::load,
    ) { data ->
        ProfileScreen(
            data = data,
            isEditing = uiState.isEditing,
            onEdit = { viewModel.setEditing(true) },
            onCancel = { viewModel.setEditing(false) },
            onSave = { viewModel.setEditing(false) },
        )
    }
}

@Composable
private fun ProfileScreen(
    data: ProfileData,
    isEditing: Boolean,
    onEdit: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        OfficeTrackCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(data.name)
                Text("Employee ID: ${data.employeeId}")
                Text("Department: ${data.department}")
                Text("Email: ${data.email}")
            }
        }

        if (isEditing) {
            OfficeTrackCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Profile editing preview")
                    OfficeTrackPrimaryButton(
                        text = "Save changes",
                        onClick = onSave,
                    )
                    OfficeTrackSecondaryButton(
                        text = "Cancel",
                        onClick = onCancel,
                    )
                }
            }
        } else {
            OfficeTrackPrimaryButton(
                text = "Edit profile",
                onClick = onEdit,
            )
        }
    }
}
