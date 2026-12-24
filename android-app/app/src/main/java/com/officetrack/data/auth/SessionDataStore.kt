package com.officetrack.data.auth

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore

val Context.officeTrackSessionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "officetrack_session",
)
