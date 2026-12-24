package com.officetrack.data.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.officetrack.domain.model.EmployeeProfile
import com.officetrack.domain.model.StoredAuthTokens
import com.officetrack.domain.repository.SessionStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

class SecureSessionStore(
    context: Context,
    private val dataStore: DataStore<Preferences> = context.officeTrackSessionDataStore,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    },
) : SessionStore {
    private val preferences: SharedPreferences

    init {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        preferences = EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    override fun getAccessToken(): String? =
        preferences.getString(KEY_ACCESS_TOKEN, null)

    override fun getRefreshToken(): String? =
        preferences.getString(KEY_REFRESH_TOKEN, null)

    override fun getDeviceId(): String {
        preferences.getString(KEY_DEVICE_ID, null)?.let { return it }

        val deviceId = UUID.randomUUID().toString()
        val saved = preferences.edit()
            .putString(KEY_DEVICE_ID, deviceId)
            .commit()
        check(saved) { "Unable to persist OfficeTrack device UUID" }
        return deviceId
    }

    override fun getProfile(): EmployeeProfile? {
        val value = preferences.getString(KEY_PROFILE, null) ?: return null
        return json.decodeFromString<EmployeeProfile>(value)
    }

    override fun hasSession(): Boolean =
        getAccessToken() != null && getRefreshToken() != null

    override fun isAccessTokenExpired(now: Long): Boolean {
        val expiresAt = preferences.getLong(KEY_ACCESS_EXPIRES_AT, 0L)
        return expiresAt <= now
    }

    override fun saveTokens(tokens: StoredAuthTokens) {
        val saved = preferences.edit()
            .putString(KEY_ACCESS_TOKEN, tokens.accessToken)
            .putString(KEY_REFRESH_TOKEN, tokens.refreshToken)
            .putLong(KEY_ACCESS_EXPIRES_AT, tokens.accessExpiresAt)
            .putLong(KEY_REFRESH_EXPIRES_AT, tokens.refreshExpiresAt)
            .commit()
        check(saved) { "Unable to persist OfficeTrack auth tokens" }
    }

    override fun saveProfile(profile: EmployeeProfile) {
        val saved = preferences.edit()
            .putString(KEY_PROFILE, json.encodeToString(profile))
            .commit()
        check(saved) { "Unable to persist OfficeTrack profile" }
    }

    override fun clearCredentials() {
        val cleared = preferences.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_ACCESS_EXPIRES_AT)
            .remove(KEY_REFRESH_EXPIRES_AT)
            .remove(KEY_PROFILE)
            .commit()
        check(cleared) { "Unable to clear OfficeTrack credentials" }
    }

    override suspend fun saveServerAuthAt(timestamp: Long) {
        dataStore.edit { preferences ->
            preferences[KEY_SERVER_AUTH_AT] = timestamp
        }
    }

    override suspend fun isOfflineGraceValid(now: Long): Boolean {
        val serverAuthAt = dataStore.data.first()[KEY_SERVER_AUTH_AT] ?: 0L
        return serverAuthAt > 0L &&
            now >= serverAuthAt &&
            now - serverAuthAt <= OFFLINE_GRACE_MS
    }

    override suspend fun clear() {
        val deviceId = preferences.getString(KEY_DEVICE_ID, null)
        val editor = preferences.edit().clear()
        if (deviceId != null) {
            editor.putString(KEY_DEVICE_ID, deviceId)
        }
        val cleared = editor.commit()
        check(cleared) { "Unable to clear OfficeTrack secure session" }
        dataStore.edit { preferences ->
            preferences.clear()
        }
    }

    companion object {
        private const val PREFS_NAME = "officetrack_secure_session"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_ACCESS_EXPIRES_AT = "access_expires_at"
        private const val KEY_REFRESH_EXPIRES_AT = "refresh_expires_at"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_PROFILE = "profile"
        private val KEY_SERVER_AUTH_AT = longPreferencesKey("server_auth_at")
        const val OFFLINE_GRACE_MS = 30L * 24L * 60L * 60L * 1000L
    }
}
