package com.officetrack.data.auth

import com.officetrack.domain.model.EmployeeProfile
import com.officetrack.domain.model.StoredAuthTokens
import com.officetrack.domain.repository.SessionStore

class FakeSessionStore(
    @JvmField var accessToken: String? = null,
    @JvmField var refreshToken: String? = null,
    var accessExpired: Boolean = false,
    var offlineGraceValid: Boolean = true,
) : SessionStore {
    @JvmField var profile: EmployeeProfile? = null
    var serverAuthAt: Long = 0L
    var clearCount: Int = 0
    var savedTokens: StoredAuthTokens? = null
    @JvmField var deviceId: String = "device-1"

    override fun getAccessToken(): String? = accessToken

    override fun getRefreshToken(): String? = refreshToken

    override fun getDeviceId(): String = deviceId

    override fun getProfile(): EmployeeProfile? = profile

    override fun hasSession(): Boolean =
        accessToken != null && refreshToken != null

    override fun isAccessTokenExpired(now: Long): Boolean = accessExpired

    override fun saveTokens(tokens: StoredAuthTokens) {
        savedTokens = tokens
        accessToken = tokens.accessToken
        refreshToken = tokens.refreshToken
    }

    override fun saveProfile(profile: EmployeeProfile) {
        this.profile = profile
    }

    override fun clearCredentials() {
        accessToken = null
        refreshToken = null
        profile = null
    }

    override suspend fun saveServerAuthAt(timestamp: Long) {
        serverAuthAt = timestamp
    }

    override suspend fun isOfflineGraceValid(now: Long): Boolean =
        offlineGraceValid

    override suspend fun clear() {
        clearCount++
        accessToken = null
        refreshToken = null
        profile = null
        serverAuthAt = 0L
    }
}
