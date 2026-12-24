package com.officetrack.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.officetrack.domain.model.SettingsData
import com.officetrack.ui.components.OfficeTrackCard
import com.officetrack.ui.components.OfficeTrackStateContent
import com.officetrack.ui.viewmodel.OfficeTrackViewModelFactory
import com.officetrack.ui.viewmodel.SettingsViewModel

@Composable
fun SettingsRoute(factory: OfficeTrackViewModelFactory) {
    val viewModel = viewModel<SettingsViewModel>(factory = factory)
    val uiState by viewModel.uiState.collectAsState()

    OfficeTrackStateContent(
        state = uiState.state,
        emptyTitle = "No settings",
        emptyDescription = "Settings will appear here.",
        onRetry = viewModel::load,
    ) { data ->
        SettingsScreen(
            data = data,
            syncOnWifi = uiState.syncOnWifi,
            notificationsEnabled = uiState.notificationsEnabled,
            locationConsent = uiState.locationConsent,
            onSyncOnWifiChanged = viewModel::setSyncOnWifi,
            onNotificationsChanged = viewModel::setNotificationsEnabled,
            onLocationConsentChanged = viewModel::setLocationConsent,
        )
    }
}

@Composable
private fun SettingsScreen(
    data: SettingsData,
    syncOnWifi: Boolean,
    notificationsEnabled: Boolean,
    locationConsent: Boolean,
    onSyncOnWifiChanged: (Boolean) -> Unit,
    onNotificationsChanged: (Boolean) -> Unit,
    onLocationConsentChanged: (Boolean) -> Unit,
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
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingSwitch(
                    label = "Sync on Wi-Fi",
                    checked = syncOnWifi,
                    onCheckedChange = onSyncOnWifiChanged,
                )
                SettingSwitch(
                    label = "Notifications",
                    checked = notificationsEnabled,
                    onCheckedChange = onNotificationsChanged,
                )
                SettingSwitch(
                    label = "Location consent preview",
                    checked = locationConsent,
                    onCheckedChange = onLocationConsentChanged,
                )
            }
        }

        Text("Demo settings: ${data.notificationsEnabled}")
    }
}

@Composable
private fun SettingSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}
