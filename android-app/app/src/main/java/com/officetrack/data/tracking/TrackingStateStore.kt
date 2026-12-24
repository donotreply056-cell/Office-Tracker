package com.officetrack.data.tracking

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

data class ActiveTrackingState(
    val sessionId: String,
    val employeeId: String,
    val deviceId: String,
    val startedAt: Long,
)

class TrackingStateStore(
    context: Context,
    private val dataStore: DataStore<Preferences> =
        context.trackingStateDataStore,
) {
    suspend fun setActive(state: ActiveTrackingState) {
        dataStore.edit { preferences ->
            preferences[SESSION_ID] = state.sessionId
            preferences[EMPLOYEE_ID] = state.employeeId
            preferences[DEVICE_ID] = state.deviceId
            preferences[STARTED_AT] = state.startedAt
        }
    }

    suspend fun getActive(): ActiveTrackingState? {
        val preferences = dataStore.data.first()
        val sessionId = preferences[SESSION_ID] ?: return null
        val employeeId = preferences[EMPLOYEE_ID] ?: return null
        val deviceId = preferences[DEVICE_ID] ?: return null
        val startedAt = preferences[STARTED_AT] ?: return null
        return ActiveTrackingState(
            sessionId = sessionId,
            employeeId = employeeId,
            deviceId = deviceId,
            startedAt = startedAt,
        )
    }

    suspend fun clear() {
        dataStore.edit { preferences ->
            preferences.clear()
        }
    }

    companion object {
        private val SESSION_ID = stringPreferencesKey("active_session_id")
        private val EMPLOYEE_ID = stringPreferencesKey("active_employee_id")
        private val DEVICE_ID = stringPreferencesKey("active_device_id")
        private val STARTED_AT = longPreferencesKey("active_started_at")
    }
}

private val Context.trackingStateDataStore: DataStore<Preferences>
    by preferencesDataStore(name = "officetrack_tracking_state")
