package com.officetrack.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.officetrack.domain.model.SyncStatusData
import com.officetrack.ui.components.OfficeTrackCard
import com.officetrack.ui.components.OfficeTrackPrimaryButton
import com.officetrack.ui.components.OfficeTrackStateContent
import com.officetrack.ui.viewmodel.OfficeTrackViewModelFactory
import com.officetrack.ui.viewmodel.SyncStatusViewModel

@Composable
fun SyncStatusRoute(factory: OfficeTrackViewModelFactory) {
    val viewModel = viewModel<SyncStatusViewModel>(factory = factory)
    val uiState by viewModel.uiState.collectAsState()

    OfficeTrackStateContent(
        state = uiState.state,
        emptyTitle = "No sync status",
        emptyDescription = "Sync status will appear here.",
        onRetry = viewModel::load,
    ) { data ->
        SyncStatusScreen(
            data = data,
            isSyncing = uiState.isSyncing,
            onSyncNow = viewModel::syncNow,
        )
    }
}

@Composable
private fun SyncStatusScreen(
    data: SyncStatusData,
    isSyncing: Boolean,
    onSyncNow: () -> Unit,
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
                Text("State: ${data.state}")
                Text("Last attempt: ${data.lastSync}")
                Text("Pending items: ${data.pendingItems}")
                Text("Failed items: ${data.failedItems}")
                data.failureMessages.forEach { message ->
                    Text(
                        "Sync issue: $message",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        OfficeTrackPrimaryButton(
            text = if (isSyncing) "Syncing..." else "Sync now",
            onClick = onSyncNow,
            enabled = !isSyncing,
        )
        Text(
            "Sync now retries failed and conflicted records. Resolve any listed " +
                "server conflict first; records remain on this device until acknowledged.",
        )
    }
}
